package id.my.baguse.termdock.feature.workspace

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import id.my.baguse.termdock.core.common.AppDispatchers
import id.my.baguse.termdock.core.common.ConnectionLogBuffer
import id.my.baguse.termdock.core.common.SshException
import id.my.baguse.termdock.domain.connection.SshConnectionProfile
import id.my.baguse.termdock.domain.connection.TransportConfig
import id.my.baguse.termdock.integrations.localshell.LocalPtySession
import id.my.baguse.termdock.ssh.api.ActivePortForward
import id.my.baguse.termdock.ssh.api.PtyConfig
import id.my.baguse.termdock.ssh.api.SshSession
import id.my.baguse.termdock.ssh.api.SshShellChannel
import id.my.baguse.termdock.ssh.implementation.DefaultSshSessionManager
import id.my.baguse.termdock.terminal.api.TerminalKey
import id.my.baguse.termdock.terminal.api.TerminalModifiers
import id.my.baguse.termdock.terminal.renderer.TermuxTerminalAdapter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference

sealed interface PaneConnectionState {
    data object Disconnected : PaneConnectionState
    data object Connecting : PaneConnectionState
    data object Connected : PaneConnectionState
    data class Failed(val message: String) : PaneConnectionState
}

data class PaneConnectionMeta(
    val transportLabel: String,
    val connectLatencyMs: Long? = null,
    val terminalTitle: String? = null,
)

/**
 * Owns active SSH sessions and terminal emulators per pane independently of Compose UI lifecycles.
 */
class WorkspaceSessionCoordinator(
    private val sessionManager: DefaultSshSessionManager,
    private val dispatchers: AppDispatchers,
    context: Context? = null,
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.default)

    private class PaneRuntime(
        val adapter: TermuxTerminalAdapter,
        var session: SshSession? = null,
        var shell: SshShellChannel? = null,
        var localPty: LocalPtySession? = null,
        var connectJob: Job? = null,
        var reconnectJob: Job? = null,
        var lastProfile: SshConnectionProfile? = null,
        @Volatile var userDisconnected: Boolean = false,
        var ioJobs: List<Job> = emptyList(),
        val forwards: MutableList<ActivePortForward> = CopyOnWriteArrayList(),
        val lifecycleMutex: Mutex = Mutex(),
        val stdinLock: Any = Any(),
    )

    @Volatile
    private var lastNetwork: Network? = null
    private var connectivityManager: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    init {
        if (context != null) {
            registerNetworkCallback(context.applicationContext)
        }
    }

    private fun registerNetworkCallback(appContext: Context) {
        val cm = appContext.getSystemService(ConnectivityManager::class.java) ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val previous = lastNetwork
                lastNetwork = network
                if (previous != null && previous != network) {
                    ConnectionLogBuffer.log("Network", "Default network changed; checking disconnected SSH panes")
                    reconnectDroppedPanes()
                }
            }
        }
        runCatching {
            cm.registerDefaultNetworkCallback(callback)
            connectivityManager = cm
            networkCallback = callback
        }
    }

    fun close() {
        networkCallback?.let { cb ->
            runCatching { connectivityManager?.unregisterNetworkCallback(cb) }
        }
        networkCallback = null
        connectivityManager = null
        val snapshot = runtimes.values.toList()
        runtimes.clear()
        snapshot.forEach { runtime ->
            runtime.connectJob?.cancel()
            runtime.reconnectJob?.cancel()
            runtime.adapter.close()
        }
        scope.coroutineContext[Job]?.cancel()
        if (snapshot.isNotEmpty()) {
            val cleanupScope = CoroutineScope(SupervisorJob() + dispatchers.io)
            cleanupScope.launch {
                try {
                    snapshot.forEach { cleanupRuntimeIo(it) }
                } finally {
                    cleanupScope.coroutineContext[Job]?.cancel()
                }
            }
        }
    }

    private fun reconnectDroppedPanes() {
        runtimes.forEach { (paneId, runtime) ->
            val profile = runtime.lastProfile ?: return@forEach
            if (runtime.userDisconnected) return@forEach
            val state = _paneStates.value[paneId]
            if (state is PaneConnectionState.Disconnected || state is PaneConnectionState.Failed) {
                ConnectionLogBuffer.log("Reconnect", "Auto-reconnecting ${profile.name} after network change")
                connectPane(paneId, profile, fromReconnect = true)
            }
        }
    }

    private fun scheduleReconnect(paneId: String, runtime: PaneRuntime, profile: SshConnectionProfile) {
        runtime.reconnectJob?.cancel()
        runtime.reconnectJob = scope.launch {
            val delaysMs = longArrayOf(2_000L, 4_000L, 8_000L)
            for ((index, waitMs) in delaysMs.withIndex()) {
                if (runtime.userDisconnected) return@launch
                ConnectionLogBuffer.log(
                    "Reconnect",
                    "Attempt ${index + 1}/${delaysMs.size} for ${profile.name} in ${waitMs / 1000}s",
                )
                delay(waitMs)
                if (runtime.userDisconnected) return@launch
                if (_paneStates.value[paneId] is PaneConnectionState.Connected ||
                    _paneStates.value[paneId] is PaneConnectionState.Connecting
                ) {
                    return@launch
                }
                connectPane(paneId, profile, fromReconnect = true)
                // Wait for connection attempt to settle before deciding whether to retry
                delay(5_000L)
                if (_paneStates.value[paneId] is PaneConnectionState.Connected) {
                    return@launch
                }
            }
        }
    }

    private val runtimes = ConcurrentHashMap<String, PaneRuntime>()
    private val _paneStates = MutableStateFlow<Map<String, PaneConnectionState>>(emptyMap())
    val paneStates: StateFlow<Map<String, PaneConnectionState>> = _paneStates.asStateFlow()

    private val _activeForwards = MutableStateFlow<Map<String, List<ActivePortForward>>>(emptyMap())
    val activeForwards: StateFlow<Map<String, List<ActivePortForward>>> = _activeForwards.asStateFlow()

    private val _paneMeta = MutableStateFlow<Map<String, PaneConnectionMeta>>(emptyMap())
    val paneMeta: StateFlow<Map<String, PaneConnectionMeta>> = _paneMeta.asStateFlow()

    private val ctrlOneShotForPane = AtomicReference<String?>(null)
    private val altOneShotForPane = AtomicReference<String?>(null)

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
                synchronized(runtime.stdinLock) {
                    out.write(command.toByteArray(Charsets.UTF_8))
                    out.flush()
                }
            }
        }
    }

    private fun getOrCreateRuntime(paneId: String): PaneRuntime =
        runtimes.computeIfAbsent(paneId) {
            PaneRuntime(
                adapter = TermuxTerminalAdapter().apply {
                    onTitleChangedCallback = { title ->
                        _paneMeta.update { map ->
                            val existing = map[paneId] ?: return@update map
                            if (existing.terminalTitle == title) map else map + (paneId to existing.copy(terminalTitle = title))
                        }
                    }
                },
            )
        }

    fun getOrCreateTerminal(paneId: String): TermuxTerminalAdapter =
        getOrCreateRuntime(paneId).adapter

    fun connectPane(paneId: String, profile: SshConnectionProfile, fromReconnect: Boolean = false) {
        val runtime = getOrCreateRuntime(paneId)
        if (_paneStates.value[paneId] is PaneConnectionState.Connecting) return

        updatePaneState(paneId, PaneConnectionState.Connecting)
        runtime.userDisconnected = false
        runtime.lastProfile = profile
        if (!fromReconnect) {
            runtime.reconnectJob?.cancel()
            runtime.reconnectJob = null
        }
        runtime.connectJob?.cancel()
        lateinit var launchedJob: Job
        launchedJob = scope.launch {
            try {
                cleanupRuntimeIo(runtime)
                val startNs = System.nanoTime()
                val session = sessionManager.connectWithProfile(profile)
                runtime.session = session
                val dims = runtime.adapter.dimensions
                val shell = session.openShell(PtyConfig(columns = dims.columns, rows = dims.rows))
                val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                runtime.shell = shell
                startIoPump(paneId, runtime, shell)
                _paneMeta.update {
                    it + (paneId to PaneConnectionMeta(transportLabelFor(profile), latencyMs))
                }
                updatePaneState(paneId, PaneConnectionState.Connected)
            } catch (_: kotlinx.coroutines.CancellationException) {
                cleanupRuntimeIo(runtime)
                updatePaneState(paneId, PaneConnectionState.Disconnected)
            } catch (e: SshException) {
                cleanupRuntimeIo(runtime)
                updatePaneState(paneId, PaneConnectionState.Failed(e.message ?: "SSH error"))
            } catch (e: Exception) {
                cleanupRuntimeIo(runtime)
                updatePaneState(paneId, PaneConnectionState.Failed(e.message ?: "Connection failed"))
            } finally {
                if (runtime.connectJob === launchedJob) {
                    runtime.connectJob = null
                }
            }
        }
        runtime.connectJob = launchedJob
    }

    fun cancelConnect(paneId: String) {
        val runtime = runtimes[paneId] ?: return
        runtime.userDisconnected = true
        runtime.reconnectJob?.cancel()
        runtime.reconnectJob = null
        runtime.connectJob?.cancel()
        runtime.connectJob = null
        scope.launch {
            cleanupRuntimeIo(runtime)
            updatePaneState(paneId, PaneConnectionState.Disconnected)
        }
    }

    fun connectLocalShell(paneId: String, homeDir: String) {
        val runtime = getOrCreateRuntime(paneId)
        if (_paneStates.value[paneId] is PaneConnectionState.Connecting) return

        updatePaneState(paneId, PaneConnectionState.Connecting)
        runtime.userDisconnected = false
        runtime.lastProfile = null
        runtime.reconnectJob?.cancel()
        runtime.reconnectJob = null
        runtime.connectJob?.cancel()
        lateinit var launchedJob: Job
        launchedJob = scope.launch(dispatchers.io) {
            try {
                cleanupRuntimeIo(runtime)
                val startNs = System.nanoTime()
                val dims = runtime.adapter.dimensions
                val pty = LocalPtySession.start(homeDir, dims.columns, dims.rows)
                val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                runtime.localPty = pty
                startLocalIoPump(paneId, runtime, pty)
                _paneMeta.update {
                    it + (paneId to PaneConnectionMeta("PTY", latencyMs))
                }
                updatePaneState(paneId, PaneConnectionState.Connected)
            } catch (_: kotlinx.coroutines.CancellationException) {
                cleanupRuntimeIo(runtime)
                updatePaneState(paneId, PaneConnectionState.Disconnected)
            } catch (e: Exception) {
                cleanupRuntimeIo(runtime)
                updatePaneState(paneId, PaneConnectionState.Failed(e.message ?: "Local shell failed"))
            } finally {
                if (runtime.connectJob === launchedJob) {
                    runtime.connectJob = null
                }
            }
        }
        runtime.connectJob = launchedJob
    }

    fun disconnectPane(paneId: String) {
        val runtime = runtimes[paneId] ?: return
        runtime.userDisconnected = true
        runtime.reconnectJob?.cancel()
        runtime.reconnectJob = null
        runtime.connectJob?.cancel()
        runtime.connectJob = null
        scope.launch {
            cleanupRuntimeIo(runtime)
            updatePaneState(paneId, PaneConnectionState.Disconnected)
        }
    }

    fun closePane(paneId: String) {
        val runtime = runtimes.remove(paneId) ?: return
        runtime.userDisconnected = true
        runtime.reconnectJob?.cancel()
        runtime.reconnectJob = null
        runtime.connectJob?.cancel()
        runtime.connectJob = null
        _paneStates.update { it - paneId }
        _paneMeta.update { it - paneId }
        _activeForwards.update { it - paneId }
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
        ctrlOneShotForPane.set(if (armed) paneId else null)
    }

    fun setAltArmed(paneId: String, armed: Boolean) {
        altOneShotForPane.set(if (armed) paneId else null)
    }

    fun searchPane(paneId: String, query: String, caseSensitive: Boolean): List<String> =
        runtimes[paneId]?.adapter?.searchOutput(query, caseSensitive).orEmpty()

    fun getPaneTranscript(paneId: String): String =
        runtimes[paneId]?.adapter?.getRecentPlainText().orEmpty()

    fun getPaneUrls(paneId: String): List<String> =
        runtimes[paneId]?.adapter?.extractUrls().orEmpty()

    suspend fun fetchHostStats(paneId: String): Result<String> {
        val session = runtimes[paneId]?.session
            ?: return Result.failure(IllegalStateException("No active SSH session on focused pane"))
        return runCatching {
            val res = session.executeCommand(
                "uname -srm && uptime && (free -h 2>/dev/null || true) && df -h /",
                timeoutMs = 8_000L,
            )
            res.stdout.ifBlank { res.stderr }.ifBlank { "No output (exit=${res.exitCode})" }
        }
    }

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
                val profile = runtime.lastProfile
                if (!runtime.userDisconnected && profile != null) {
                    scheduleReconnect(paneId, runtime, profile)
                }
            }
        }
        val stderrJob = scope.launch(dispatchers.io) {
            pumpStreamToTerminal(runtime.adapter, shell.stderr)
        }
        val stdinJob = scope.launch(dispatchers.io) {
            runtime.adapter.outgoingBytes.collect { bytes ->
                val payload = applyOneShotModifiers(paneId, bytes)
                val targets = if (broadcastTargets.isNotEmpty() && paneId in broadcastTargets) {
                    broadcastTargets.mapNotNull { id -> runtimes[id]?.let { rt -> rt.shell?.let { rt to it } } }
                } else {
                    listOf(runtime to shell)
                }
                targets.forEach { (targetRuntime, targetShell) ->
                    runCatching {
                        synchronized(targetRuntime.stdinLock) {
                            targetShell.stdin.write(payload)
                            targetShell.stdin.flush()
                        }
                        if (android.util.Log.isLoggable("TermdockIO", android.util.Log.DEBUG)) {
                            android.util.Log.d("TermdockIO", "SSH stdin wrote ${payload.size}B pane=$paneId")
                        }
                    }.onFailure { e ->
                        android.util.Log.e("TermdockIO", "SSH stdin write failed pane=$paneId", e)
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
        val latencyJob = scope.launch(dispatchers.io) {
            var consecutiveTimeouts = 0
            while (true) {
                delay(10_000L)
                val rtt = runtime.session?.measureLatencyMs()
                if (rtt != null) {
                    consecutiveTimeouts = 0
                    _paneMeta.update { map ->
                        val existing = map[paneId] ?: return@update map
                        map + (paneId to existing.copy(connectLatencyMs = rtt))
                    }
                } else {
                    consecutiveTimeouts++
                    if (consecutiveTimeouts >= 2 &&
                        _paneStates.value[paneId] is PaneConnectionState.Connected &&
                        !runtime.userDisconnected
                    ) {
                        ConnectionLogBuffer.log("Keepalive", "SSH connection timed out ($consecutiveTimeouts probes); reconnecting")
                        scope.launch {
                            cleanupRuntimeIo(runtime)
                            updatePaneState(paneId, PaneConnectionState.Disconnected)
                            runtime.lastProfile?.let { profile ->
                                scheduleReconnect(paneId, runtime, profile)
                            }
                        }
                        break
                    }
                }
            }
        }
        runtime.ioJobs = listOf(stdoutJob, stderrJob, stdinJob, resizeJob, latencyJob)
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
                val payload = applyOneShotModifiers(paneId, bytes)
                runCatching {
                    synchronized(runtime.stdinLock) {
                        pty.stdin.write(payload)
                        pty.stdin.flush()
                    }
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

    private fun applyOneShotModifiers(paneId: String, bytes: ByteArray): ByteArray {
        var result = bytes
        if (result.size == 1 && ctrlOneShotForPane.compareAndSet(paneId, null)) {
            val b = result[0].toInt() and 0xFF
            result = when (b) {
                in 0x61..0x7A -> byteArrayOf((b - 0x60).toByte())
                in 0x41..0x5A -> byteArrayOf((b - 0x40).toByte())
                else -> result
            }
        }
        if (result.isNotEmpty() && altOneShotForPane.compareAndSet(paneId, null)) {
            result = byteArrayOf(0x1B) + result
        }
        return result
    }

    private suspend fun pumpStreamToTerminal(adapter: TermuxTerminalAdapter, stream: InputStream) =
        withContext(dispatchers.io) {
            val buffer = ByteArray(8192)
            while (true) {
                val read = runCatching { stream.read(buffer) }.getOrDefault(-1)
                if (read <= 0) break
                adapter.writeOutput(buffer, read)
            }
        }

    private suspend fun cleanupRuntimeIo(runtime: PaneRuntime) {
        runtime.lifecycleMutex.withLock {
            runtime.ioJobs.forEach { it.cancel() }
            runtime.ioJobs = emptyList()
            val forwardsSnapshot = runtime.forwards.toList()
            runtime.forwards.clear()
            forwardsSnapshot.forEach { runCatching { it.close() } }
            runCatching { runtime.localPty?.close() }
            runtime.localPty = null
            runCatching { runtime.shell?.close() }
            runtime.shell = null
            runtime.session?.let { session ->
                runCatching { sessionManager.disconnect(session.sessionId) }
            }
            runtime.session = null
        }
    }

    private fun updatePaneState(paneId: String, state: PaneConnectionState) {
        if (state !is PaneConnectionState.Connected) {
            _paneMeta.update { it - paneId }
            _activeForwards.update { it - paneId }
        }
        _paneStates.update { it + (paneId to state) }
    }

    private fun transportLabelFor(profile: SshConnectionProfile): String = when (profile.transport) {
        is TransportConfig.Cloudflared -> "CF"
        is TransportConfig.JumpHost -> "Jump"
        is TransportConfig.Socks5 -> "SOCKS5"
        is TransportConfig.HttpConnect -> "HTTP"
        is TransportConfig.Direct -> if (profile.hostname == "127.0.0.1" || profile.hostname == "localhost") {
            "Termux"
        } else {
            "SSH"
        }
    }
}
