package id.my.baguse.termdock.poc

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import id.my.baguse.termdock.core.common.AppDispatchers
import id.my.baguse.termdock.core.common.SshException
import id.my.baguse.termdock.core.security.CredentialStore
import id.my.baguse.termdock.domain.connection.AuthenticationConfig
import id.my.baguse.termdock.domain.connection.SshConnectionProfile
import id.my.baguse.termdock.domain.connection.TransportConfig
import id.my.baguse.termdock.ssh.api.PtyConfig
import id.my.baguse.termdock.ssh.api.SshSession
import id.my.baguse.termdock.ssh.api.SshShellChannel
import id.my.baguse.termdock.ssh.implementation.DefaultSshSessionManager
import id.my.baguse.termdock.terminal.api.TerminalKey
import id.my.baguse.termdock.terminal.api.TerminalModifiers
import id.my.baguse.termdock.terminal.renderer.TermlibTerminalAdapter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.util.UUID

data class UnknownHostPromptState(
    val hostname: String,
    val port: Int,
    val algorithm: String,
    val fingerprint: String,
    val decision: CompletableDeferred<Boolean>,
)

data class DirectSshUiState(
    val hostname: String = "",
    val port: String = "22",
    val username: String = "",
    val password: String = "",
    val isConnecting: Boolean = false,
    val isConnected: Boolean = false,
    val errorMessage: String? = null,
    val ctrlActive: Boolean = false,
    val altActive: Boolean = false,
    val unknownHostPrompt: UnknownHostPromptState? = null,
)

class DirectSshPocViewModel(
    private val sessionManager: DefaultSshSessionManager,
    private val credentialStore: CredentialStore,
    private val dispatchers: AppDispatchers,
) : ViewModel() {

    private val _uiState = MutableStateFlow(DirectSshUiState())
    val uiState: StateFlow<DirectSshUiState> = _uiState.asStateFlow()

    val terminalAdapter = TermlibTerminalAdapter()

    private var activeSession: SshSession? = null
    private var activeShell: SshShellChannel? = null
    private var ioJobs: List<Job> = emptyList()

    fun onHostnameChange(value: String) = _uiState.update { it.copy(hostname = value, errorMessage = null) }
    fun onPortChange(value: String) = _uiState.update { it.copy(port = value.filter(Char::isDigit), errorMessage = null) }
    fun onUsernameChange(value: String) = _uiState.update { it.copy(username = value, errorMessage = null) }
    fun onPasswordChange(value: String) = _uiState.update { it.copy(password = value, errorMessage = null) }

    fun toggleCtrl() = _uiState.update { it.copy(ctrlActive = !it.ctrlActive) }
    fun toggleAlt() = _uiState.update { it.copy(altActive = !it.altActive) }

    fun sendAccessoryKey(key: TerminalKey) {
        val state = _uiState.value
        terminalAdapter.sendKey(
            key = key,
            modifiers = TerminalModifiers(ctrl = state.ctrlActive, alt = state.altActive),
        )
        if (state.ctrlActive || state.altActive) {
            _uiState.update { it.copy(ctrlActive = false, altActive = false) }
        }
    }

    fun sendCtrlChar(ch: Char) {
        terminalAdapter.sendText(ch.toString(), TerminalModifiers(ctrl = true))
        _uiState.update { it.copy(ctrlActive = false, altActive = false) }
    }

    suspend fun requestHostTrust(
        hostname: String,
        port: Int,
        algorithm: String,
        fingerprint: String,
    ): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        _uiState.update {
            it.copy(
                unknownHostPrompt = UnknownHostPromptState(
                    hostname = hostname,
                    port = port,
                    algorithm = algorithm,
                    fingerprint = fingerprint,
                    decision = deferred,
                ),
            )
        }
        return deferred.await().also {
            _uiState.update { state -> state.copy(unknownHostPrompt = null) }
        }
    }

    fun connect() {
        val snapshot = _uiState.value
        val host = snapshot.hostname.trim()
        val user = snapshot.username.trim()
        val port = snapshot.port.toIntOrNull() ?: 22

        if (host.isEmpty() || user.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Hostname and username are required") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isConnecting = true, errorMessage = null, password = "") }
            val credId = "poc-${UUID.randomUUID()}"
            val passwordBytes = snapshot.password.toByteArray(Charsets.UTF_8)
            try {
                credentialStore.saveSecret(credId, passwordBytes)
                val now = System.currentTimeMillis()
                val profile = SshConnectionProfile(
                    id = "poc-profile",
                    name = "$user@$host",
                    hostname = host,
                    port = port,
                    username = user,
                    authentication = AuthenticationConfig.Password(credentialId = credId),
                    transport = TransportConfig.Direct,
                    createdAt = now,
                    updatedAt = now,
                )

                val session = sessionManager.connectWithProfile(profile)
                val dims = terminalAdapter.dimensions
                val shell = session.openShell(
                    PtyConfig(columns = dims.columns, rows = dims.rows),
                )

                activeSession = session
                activeShell = shell
                startIoPump(shell)
                _uiState.update { it.copy(isConnecting = false, isConnected = true) }
            } catch (e: SshException) {
                _uiState.update {
                    it.copy(isConnecting = false, isConnected = false, errorMessage = e.message)
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isConnecting = false, isConnected = false, errorMessage = e.message ?: "Connection failed")
                }
            } finally {
                passwordBytes.fill(0)
            } finally {
                credentialStore.deleteSecret(credId)
            }
        }
    }

    fun disconnect() {
        viewModelScope.launch {
            ioJobs.forEach { it.cancel() }
            ioJobs = emptyList()
            activeShell?.close()
            activeShell = null
            activeSession?.let { sessionManager.disconnect(it.sessionId) }
            activeSession = null
            _uiState.update { it.copy(isConnected = false, isConnecting = false) }
        }
    }

    private fun startIoPump(shell: SshShellChannel) {
        ioJobs.forEach { it.cancel() }
        val stdoutJob = viewModelScope.launch(dispatchers.io) {
            pumpStreamToTerminal(shell.stdout)
        }
        val stderrJob = viewModelScope.launch(dispatchers.io) {
            pumpStreamToTerminal(shell.stderr)
        }
        val stdinJob = viewModelScope.launch(dispatchers.io) {
            terminalAdapter.outgoingBytes.collect { bytes ->
                val state = _uiState.value
                val payload = if (state.ctrlActive && bytes.size == 1) {
                    val b = bytes[0].toInt() and 0xFF
                    _uiState.update { it.copy(ctrlActive = false) }
                    if (b in 0x61..0x7A) byteArrayOf((b - 0x60).toByte())
                    else if (b in 0x41..0x5A) byteArrayOf((b - 0x40).toByte())
                    else bytes
                } else {
                    bytes
                }
                runCatching {
                    shell.stdin.write(payload)
                    shell.stdin.flush()
                }
            }
        }
        val resizeJob = viewModelScope.launch {
            terminalAdapter.resizedDimensions.collect { dims ->
                shell.resizePty(dims.columns, dims.rows)
            }
        }
        ioJobs = listOf(stdoutJob, stderrJob, stdinJob, resizeJob)
    }

    private suspend fun pumpStreamToTerminal(stream: InputStream) = withContext(dispatchers.io) {
        val buffer = ByteArray(8192)
        while (true) {
            val read = runCatching { stream.read(buffer) }.getOrDefault(-1)
            if (read <= 0) break
            terminalAdapter.writeOutput(buffer.copyOf(read), read)
        }
    }

    override fun onCleared() {
        super.onCleared()
        ioJobs.forEach { it.cancel() }
        terminalAdapter.close()
    }
}
