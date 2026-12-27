package id.my.baguse.termdock.feature.workspace

import id.my.baguse.termdock.core.common.AppDispatchers
import id.my.baguse.termdock.core.common.ConnectionLogBuffer
import id.my.baguse.termdock.core.common.SshException
import id.my.baguse.termdock.domain.connection.SshConnectionProfile
import id.my.baguse.termdock.integrations.localshell.LocalPtySession
import id.my.baguse.termdock.ssh.api.ActivePortForward
import id.my.baguse.termdock.ssh.api.PtyConfig
import id.my.baguse.termdock.ssh.api.SshSession
import id.my.baguse.termdock.ssh.api.SshShellChannel
import id.my.baguse.termdock.ssh.implementation.DefaultSshSessionManager
import id.my.baguse.termdock.terminal.api.TerminalKey
import id.my.baguse.termdock.terminal.api.TerminalModifiers
import id.my.baguse.termdock.terminal.renderer.TermlibTerminalAdapter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap

sealed interface PaneConnectionState {
    data object Disconnected : PaneConnectionState
    data object Connecting : PaneConnectionState
    data object Connected : PaneConnectionState
    data class Failed(val message: String) : PaneConnectionState
}

/**
 * Owns active SSH sessions and terminal emulators per pane independently of Compose UI lifecycles.
 */
class WorkspaceSessionCoordinator(
    private val sessionManager: DefaultSshSessionManager,
    private val dispatchers: AppDispatchers,
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.default)

    private class PaneRuntime(
        val adapter: TermlibTerminalAdapter,
        var session: SshSession? = null,
        var shell: SshShellChannel? = null,
        var localPty: LocalPtySession? = null,
        var connectJob: Job? = null,
        var ioJobs: List<Job> = emptyList(),
        val forwards: MutableList<ActivePortForward> = mutableListOf(),
    )

    private val runtimes = ConcurrentHashMap<String, PaneRuntime>()
    private val _paneStates = MutableStateFlow<Map<String, PaneConnectionState>>(emptyMap())
    val paneStates: StateFlow<Map<String, PaneConnectionState>> = _paneStates.asStateFlow()

    private val _activeForwards = MutableStateFlow<Map<String, List<ActivePortForward>>>(emptyMap())
    val activeForwards: StateFlow<Map<String, List<ActivePortForward>>> = _activeForwards.asStateFlow()

    @Volatile
    private var ctrlOneShotForPane: String? = null

    @Volatile
    private var broadcastTargets: Set<String> = emptySet()

    fun setBroadcastTargets(paneIds: Set<String>) {
        broadcastTargets = paneIds
    }

    fun writeRawCommand(paneId: String, command: String) {
        val runtime = runtimes[paneId] ?: return
        val out = runtime.shell?.stdin ?: runtime.localPty?.stdin ?: return
        scope.launch(dispatchers.io) {
            runCatching {
                out.write(command.toByteArray(Charsets.UTF_8))
                out.flush()
            }
        }
    }

    fun getOrCreateTerminal(paneId: String): TermlibTerminalAdapter =
        runtimes.computeIfAbsent(paneId) {
            PaneRuntime(adapter = TermlibTerminalAdapter())
        }.adapter

    fun connectPane(paneId: String, profile: SshConnectionProfile) {
        val runtime = runtimes.computeIfAbsent(paneId) {
            PaneRuntime(adapter = TermlibTerminalAdapter())
        }
        if (_paneStates.value[paneId] is PaneConnectionState.Connecting) return

        updatePaneState(paneId, PaneConnectionState.Connecting)
        runtime.connectJob?.cancel()
        runtime.connectJob = scope.launch {
            try {
                cleanupRuntimeIo(runtime)
                val session = sessionManager.connectWithProfile(profile)
                val dims = runtime.adapter.dimensions
                val shell = session.openShell(PtyConfig(columns = dims.columns, rows = dims.rows))
                runtime.session = session
                runtime.shell = shell
                startIoPump(paneId, runtime, shell)
                updatePaneState(paneId, PaneConnectionState.Connected)
            } catch (_: kotlinx.coroutines.CancellationException) {
                cleanupRuntimeIo(runtime)
                updatePaneState(paneId, PaneConnectionState.Disconnected)
            } catch (e: SshException) {
                updatePaneState(paneId, PaneConnectionState.Failed(e.message ?: "SSH error"))
            } catch (e: Exception) {
                updatePaneState(paneId, PaneConnectionState.Failed(e.message ?: "Connection failed"))
            } finally {
                runtime.connectJob = null
            }
        }
    }

    fun cancelConnect(paneId: String) {
        val runtime = runtimes[paneId] ?: return
        runtime.connectJob?.cancel()
        runtime.connectJob = null
        scope.launch {
            cleanupRuntimeIo(runtime)
            updatePaneState(paneId, PaneConnectionState.Disconnected)
        }
    }

    fun connectLocalShell(paneId: String, homeDir: String) {
        val runtime = runtimes.computeIfAbsent(paneId) {
            PaneRuntime(adapter = TermlibTerminalAdapter())
        }
        if (_paneStates.value[paneId] is PaneConnectionState.Connecting) return

        updatePaneState(paneId, PaneConnectionState.Connecting)
        scope.launch(dispatchers.io) {
            try {
                cleanupRuntimeIo(runtime)
                val dims = runtime.adapter.dimensions
                val pty = LocalPtySession.start(homeDir, dims.columns, dims.rows)
                runtime.localPty = pty
                startLocalIoPump(paneId, runtime, pty)
                updatePaneState(paneId, PaneConnectionState.Connected)
            } catch (e: Exception) {
                updatePaneState(paneId, PaneConnectionState.Failed(e.message ?: "Local shell failed"))
            }
        }
    }

    fun disconnectPane(paneId: String) {
        val runtime = runtimes[paneId] ?: return
        runtime.connectJob?.cancel()
        runtime.connectJob = null
        scope.launch {
            cleanupRuntimeIo(runtime)
            updatePaneState(paneId, PaneConnectionState.Disconnected)
        }
    }

    fun closePane(paneId: String) {
        val runtime = runtimes.remove(paneId) ?: return
        runtime.connectJob?.cancel()
        runtime.connectJob = null
        _paneStates.update { it - paneId }
        scope.launch {
            cleanupRuntimeIo(runtime)
            runtime.adapter.close()
        }
    }

    fun sendKey(paneId: String, key: TerminalKey, modifiers: TerminalModifiers) {
        getOrCreateTerminal(paneId).sendKey(key, modifiers)
    }

    fun sendCtrlChar(paneId: String, ch: Char) {
        getOrCreateTerminal(paneId).sendText(ch.toString(), TerminalModifiers(ctrl = true))
    }

    fun setCtrlArmed(paneId: String, armed: Boolean) {
        ctrlOneShotForPane = if (armed) paneId else null
    }

    fun searchPane(paneId: String, query: String, caseSensitive: Boolean): List<String> =
        runtimes[paneId]?.adapter?.searchOutput(query, caseSensitive).orEmpty()

    fun getPaneTranscript(paneId: String): String =
        runtimes[paneId]?.adapter?.getRecentPlainText().orEmpty()

    fun getPaneUrls(paneId: String): List<String> =
        runtimes[paneId]?.adapter?.extractUrls().orEmpty()

    fun startLocalForward(
        paneId: String,
        localPort: Int,
        remoteHost: String,
        remotePort: Int,
    ) {
        val runtime = runtimes[paneId] ?: return
        val session = runtime.session ?: return
        scope.launch {
            runCatching {
                val forward = session.startLocalForward(
                    localPort = localPort,
                    remoteHost = remoteHost,
                    remotePort = remotePort,
                )
                runtime.forwards.add(forward)
                _activeForwards.update { it + (paneId to runtime.forwards.toList()) }
            }
        }
    }

    fun startRemoteForward(
        paneId: String,
        remotePort: Int,
        localHost: String,
        localPort: Int,
    ) {
        val runtime = runtimes[paneId] ?: return
        val session = runtime.session ?: return
        scope.launch {
            runCatching {
                val forward = session.startRemoteForward(
                    remotePort = remotePort,
                    localHost = localHost,
                    localPort = localPort,
                )
                runtime.forwards.add(forward)
                _activeForwards.update { it + (paneId to runtime.forwards.toList()) }
            }
        }
    }

    fun startDynamicForward(
        paneId: String,
        localPort: Int,
    ) {
        val runtime = runtimes[paneId] ?: return
        val session = runtime.session ?: return
        scope.launch {
            runCatching {
                val forward = session.startDynamicForward(localPort = localPort)
                runtime.forwards.add(forward)
                _activeForwards.update { it + (paneId to runtime.forwards.toList()) }
            }
        }
    }

    fun stopForward(paneId: String, forwardId: String) {
        val runtime = runtimes[paneId] ?: return
        val target = runtime.forwards.firstOrNull { it.id == forwardId } ?: return
        runtime.forwards.remove(target)
        _activeForwards.update { it + (paneId to runtime.forwards.toList()) }
        scope.launch {
            runCatching { target.close() }
        }
    }

    private fun startIoPump(paneId: String, runtime: PaneRuntime, shell: SshShellChannel) {
        val stdoutJob = scope.launch(dispatchers.io) {
            pumpStreamToTerminal(runtime.adapter, shell.stdout)
            if (_paneStates.value[paneId] is PaneConnectionState.Connected) {
                updatePaneState(paneId, PaneConnectionState.Disconnected)
            }
        }
        val stderrJob = scope.launch(dispatchers.io) {
            pumpStreamToTerminal(runtime.adapter, shell.stderr)
        }
        val stdinJob = scope.launch(dispatchers.io) {
            runtime.adapter.outgoingBytes.collect { bytes ->
                val payload = if (ctrlOneShotForPane == paneId && bytes.size == 1) {
                    ctrlOneShotForPane = null
                    val b = bytes[0].toInt() and 0xFF
                    when (b) {
                        in 0x61..0x7A -> byteArrayOf((b - 0x60).toByte())
                        in 0x41..0x5A -> byteArrayOf((b - 0x40).toByte())
                        else -> bytes
                    }
                } else {
                    bytes
                }
                val targets = if (broadcastTargets.isNotEmpty() && paneId in broadcastTargets) {
                    broadcastTargets.mapNotNull { runtimes[it]?.shell }
                } else {
                    listOf(shell)
                }
                targets.forEach { targetShell ->
                    runCatching {
                        targetShell.stdin.write(payload)
                        targetShell.stdin.flush()
                    }.onFailure { e ->
                        ConnectionLogBuffer.log("Terminal", "SSH stdin write failed: ${e.message}")
                    }
                }
            }
        }
        @OptIn(FlowPreview::class)
        val resizeJob = scope.launch {
            runtime.adapter.resizedDimensions
                .debounce(150)
                .collect { dims ->
                    shell.resizePty(dims.columns, dims.rows)
                }
        }
        runtime.ioJobs = listOf(stdoutJob, stderrJob, stdinJob, resizeJob)
    }

    private fun startLocalIoPump(paneId: String, runtime: PaneRuntime, pty: LocalPtySession) {
        val stdoutJob = scope.launch(dispatchers.io) {
            pumpStreamToTerminal(runtime.adapter, pty.stdout)
            if (_paneStates.value[paneId] is PaneConnectionState.Connected) {
                updatePaneState(paneId, PaneConnectionState.Disconnected)
            }
        }
        val stdinJob = scope.launch(dispatchers.io) {
            runtime.adapter.outgoingBytes.collect { bytes ->
                val payload = if (ctrlOneShotForPane == paneId && bytes.size == 1) {
                    ctrlOneShotForPane = null
                    val b = bytes[0].toInt() and 0xFF
                    when (b) {
                        in 0x61..0x7A -> byteArrayOf((b - 0x60).toByte())
                        in 0x41..0x5A -> byteArrayOf((b - 0x40).toByte())
                        else -> bytes
                    }
                } else {
                    bytes
                }
                runCatching {
                    pty.stdin.write(payload)
                    pty.stdin.flush()
                }.onFailure { e ->
                    ConnectionLogBuffer.log("Terminal", "Local PTY stdin write failed: ${e.message}")
                }
            }
        }
        @OptIn(FlowPreview::class)
        val resizeJob = scope.launch {
            runtime.adapter.resizedDimensions
                .debounce(150)
                .collect { dims ->
                    pty.resize(dims.columns, dims.rows)
                }
        }
        runtime.ioJobs = listOf(stdoutJob, stdinJob, resizeJob)
    }

    private suspend fun pumpStreamToTerminal(adapter: TermlibTerminalAdapter, stream: InputStream) =
        withContext(dispatchers.io) {
            val buffer = ByteArray(8192)
            while (true) {
                val read = runCatching { stream.read(buffer) }.getOrDefault(-1)
                if (read <= 0) break
                adapter.writeOutput(buffer, read)
            }
        }

    private suspend fun cleanupRuntimeIo(runtime: PaneRuntime) {
        runtime.ioJobs.forEach { it.cancel() }
        runtime.ioJobs = emptyList()
        runtime.forwards.forEach { runCatching { it.close() } }
        runtime.forwards.clear()
        runCatching { runtime.localPty?.close() }
        runtime.localPty = null
        runCatching { runtime.shell?.close() }
        runtime.shell = null
        runtime.session?.let { session ->
            runCatching { sessionManager.disconnect(session.sessionId) }
        }
        runtime.session = null
    }

    private fun updatePaneState(paneId: String, state: PaneConnectionState) {
        _paneStates.update { it + (paneId to state) }
    }
}
