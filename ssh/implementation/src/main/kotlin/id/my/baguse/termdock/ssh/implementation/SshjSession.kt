package id.my.baguse.termdock.ssh.implementation

import id.my.baguse.termdock.core.common.AppDispatchers
import id.my.baguse.termdock.core.common.ConnectionLogBuffer
import id.my.baguse.termdock.core.common.SshError
import id.my.baguse.termdock.core.common.SshException
import id.my.baguse.termdock.ssh.api.ActivePortForward
import id.my.baguse.termdock.ssh.api.CommandExecResult
import id.my.baguse.termdock.ssh.api.PtyConfig
import id.my.baguse.termdock.ssh.api.SftpChannel
import id.my.baguse.termdock.ssh.api.SshSession
import id.my.baguse.termdock.ssh.api.SshSessionState
import id.my.baguse.termdock.ssh.api.SshShellChannel
import id.my.baguse.termdock.transport.api.SshTransport
import id.my.baguse.termdock.transport.api.TransportState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.schmizz.sshj.SSHClient
import net.schmizz.sshj.connection.channel.direct.Parameters
import net.schmizz.sshj.connection.channel.direct.Session
import net.schmizz.sshj.connection.channel.forwarded.RemotePortForwarder
import net.schmizz.sshj.connection.channel.forwarded.SocketForwardingConnectListener
import java.io.DataInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.TimeUnit

internal class SshjSession(
    override val sessionId: String,
    override val profileId: String,
    private val client: SSHClient,
    private val transport: SshTransport,
    private val dispatchers: AppDispatchers,
    private val onDisconnect: (String) -> Unit,
) : SshSession {

    private val _state = MutableStateFlow<SshSessionState>(SshSessionState.Connected)
    override val state: StateFlow<SshSessionState> = _state.asStateFlow()
    private val forwardScope = CoroutineScope(SupervisorJob() + dispatchers.io)

    override suspend fun openShell(pty: PtyConfig): SshShellChannel = withContext(dispatchers.io) {
        try {
            val sshSession = client.startSession()
            sshSession.allocatePTY(
                pty.terminalType,
                pty.columns,
                pty.rows,
                pty.widthPx,
                pty.heightPx,
                emptyMap(),
            )
            val shell = sshSession.startShell()
            SshjShellChannel(sshSession, shell, dispatchers)
        } catch (e: Exception) {
            throw SshException(SshError.Unknown("Failed to open PTY shell: ${e.message}", e), cause = e)
        }
    }

    override suspend fun openSftp(): SftpChannel = withContext(dispatchers.io) {
        try {
            SshjSftpChannel(client.newSFTPClient(), dispatchers)
        } catch (e: Exception) {
            throw SshException(SshError.Unknown("Failed to open SFTP channel: ${e.message}", e), cause = e)
        }
    }

    override suspend fun openDirectTcpIp(targetHost: String, targetPort: Int): SshTransport =
        withContext(dispatchers.io) {
            try {
                val direct = client.newDirectConnection(targetHost, targetPort)
                object : SshTransport {
                    private val _tState = MutableStateFlow<TransportState>(TransportState.Connected)
                    override val state: StateFlow<TransportState> = _tState.asStateFlow()
                    override val input: InputStream = direct.inputStream
                    override val output: OutputStream = direct.outputStream

                    override suspend fun close() {
                        withContext(dispatchers.io) {
                            runCatching { direct.close() }
                            _tState.value = TransportState.Disconnected()
                        }
                    }
                }
            } catch (e: Exception) {
                throw SshException(
                    SshError.ProxyConnectionFailed("ssh-jump", "Failed to open direct-tcpip to $targetHost:$targetPort: ${e.message}"),
                    cause = e,
                )
            }
        }

    override suspend fun executeCommand(command: String, timeoutMs: Long): CommandExecResult =
        withContext(dispatchers.io) {
            val sshSession = client.startSession()
            val cmd = sshSession.exec(command)
            val readerScope = CoroutineScope(SupervisorJob() + dispatchers.io)
            val outDeferred = readerScope.async { readBoundedText(cmd.inputStream, MAX_EXEC_OUTPUT_BYTES) }
            val errDeferred = readerScope.async { readBoundedText(cmd.errorStream, MAX_EXEC_OUTPUT_BYTES) }
            try {
                cmd.join(timeoutMs, TimeUnit.MILLISECONDS)
                val exitCode = cmd.exitStatus ?: -1
                CommandExecResult(
                    exitCode = exitCode,
                    stdout = outDeferred.await(),
                    stderr = errDeferred.await(),
                )
            } finally {
                runCatching { cmd.close() }
                runCatching { sshSession.close() }
                readerScope.cancel()
            }
        }

    private fun readBoundedText(stream: InputStream, maxBytes: Int): String {
        val buf = ByteArray(4096)
        val out = java.io.ByteArrayOutputStream()
        var total = 0
        var truncated = false
        while (true) {
            val read = stream.read(buf)
            if (read <= 0) break
            val remaining = maxBytes - total
            if (remaining > 0) {
                val toWrite = minOf(read, remaining)
                out.write(buf, 0, toWrite)
                total += toWrite
            }
            if (total >= maxBytes && read > remaining) {
                truncated = true
            }
        }
        val text = out.toString(Charsets.UTF_8.name())
        return if (truncated) "$text\n[output truncated at ${maxBytes / 1024} KB]" else text
    }

    override suspend fun startLocalForward(
        localHost: String,
        localPort: Int,
        remoteHost: String,
        remotePort: Int,
    ): ActivePortForward = withContext(dispatchers.io) {
        val bindAddr = resolveLoopbackBindAddress(localHost)
        val serverSocket = ServerSocket(localPort, 50, bindAddr)
        val params = Parameters(localHost, localPort, remoteHost, remotePort)
        val forwarder = client.newLocalPortForwarder(params, serverSocket)
        val job: Job = forwardScope.launch {
            runCatching { forwarder.listen() }.onFailure { e ->
                if (!serverSocket.isClosed) {
                    ConnectionLogBuffer.log("Forward", "Local forward error ($localPort): ${e.message}")
                }
            }
        }
        object : ActivePortForward {
            override val id: String = UUID.randomUUID().toString()
            override val description: String = "L $localHost:$localPort -> $remoteHost:$remotePort"
            override suspend fun close() {
                withContext(dispatchers.io) {
                    runCatching { serverSocket.close() }
                    job.cancel()
                }
            }
        }
    }

    override suspend fun startRemoteForward(
        remoteHost: String,
        remotePort: Int,
        localHost: String,
        localPort: Int,
    ): ActivePortForward = withContext(dispatchers.io) {
        val forward = RemotePortForwarder.Forward(remoteHost, remotePort)
        val bound = client.remotePortForwarder.bind(
            forward,
            SocketForwardingConnectListener(InetSocketAddress(localHost, localPort)),
        )
        object : ActivePortForward {
            override val id: String = UUID.randomUUID().toString()
            override val description: String = "R $remoteHost:${bound.port} -> $localHost:$localPort"
            override suspend fun close() {
                withContext(dispatchers.io) {
                    runCatching { client.remotePortForwarder.cancel(bound) }
                }
            }
        }
    }

    override suspend fun startDynamicForward(
        localHost: String,
        localPort: Int,
    ): ActivePortForward = withContext(dispatchers.io) {
        val bindAddr = resolveLoopbackBindAddress(localHost)
        val serverSocket = ServerSocket(localPort, 50, bindAddr)
        val tunnelScope = CoroutineScope(SupervisorJob(forwardScope.coroutineContext[Job]) + dispatchers.io)
        tunnelScope.launch {
            while (!serverSocket.isClosed) {
                val accepted = runCatching { serverSocket.accept() }.getOrNull() ?: break
                launch { handleDynamicSocks5Client(accepted, tunnelScope) }
            }
        }
        object : ActivePortForward {
            override val id: String = UUID.randomUUID().toString()
            override val description: String = "D $localHost:$localPort (SOCKS5)"
            override suspend fun close() {
                withContext(dispatchers.io) {
                    runCatching { serverSocket.close() }
                    tunnelScope.coroutineContext[Job]?.cancel()
                }
            }
        }
    }

    private suspend fun handleDynamicSocks5Client(socket: Socket, tunnelScope: CoroutineScope) = withContext(dispatchers.io) {
        socket.use { sock ->
            runCatching {
                sock.soTimeout = 15_000
                val input = DataInputStream(sock.getInputStream())
                val out = sock.getOutputStream()
                val ver = input.readUnsignedByte()
                val nMethods = input.readUnsignedByte()
                input.readNBytes(nMethods)
                if (ver != 0x05) return@runCatching
                out.write(byteArrayOf(0x05, 0x00))
                out.flush()

                val reqVer = input.readUnsignedByte()
                val cmd = input.readUnsignedByte()
                input.readUnsignedByte() // RSV
                val atyp = input.readUnsignedByte()
                if (reqVer != 0x05 || cmd != 0x01) return@runCatching

                val targetHost = when (atyp) {
                    0x01 -> InetAddress.getByAddress(input.readNBytes(4)).hostAddress ?: return@runCatching
                    0x03 -> String(input.readNBytes(input.readUnsignedByte()), Charsets.UTF_8)
                    0x04 -> InetAddress.getByAddress(input.readNBytes(16)).hostAddress ?: return@runCatching
                    else -> return@runCatching
                }
                val targetPort = (input.readUnsignedByte() shl 8) or input.readUnsignedByte()

                val direct = client.newDirectConnection(targetHost, targetPort)
                sock.soTimeout = 0
                out.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
                out.flush()

                val cancelHandle = tunnelScope.coroutineContext[Job]?.invokeOnCompletion {
                    runCatching { sock.close() }
                    runCatching { direct.close() }
                }
                try {
                    val upJob = tunnelScope.launch {
                        runCatching { input.copyTo(direct.outputStream) }
                    }
                    runCatching { direct.inputStream.copyTo(out) }
                    upJob.cancel()
                } finally {
                    cancelHandle?.dispose()
                    runCatching { direct.close() }
                }
            }.onFailure { e ->
                ConnectionLogBuffer.log("Forward", "SOCKS5 dynamic forward error: ${e.message}")
            }
        }
    }

    override suspend fun measureLatencyMs(): Long? = withContext(dispatchers.io) {
        if (!client.isConnected) return@withContext null
        val startNs = System.nanoTime()
        try {
            client.connection.sendGlobalRequest("keepalive@openssh.com", true, ByteArray(0))
                .retrieve(5, TimeUnit.SECONDS)
            ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
        } catch (_: net.schmizz.sshj.connection.ConnectionException) {
            // OpenSSH replies to keepalive@openssh.com with SSH_MSG_REQUEST_FAILURE,
            // which SSHJ surfaces as ConnectionException — a valid server RTT reply.
            ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
        } catch (_: Exception) {
            null
        }
    }

    override suspend fun disconnect() {
        withContext(dispatchers.io) {
            forwardScope.cancel()
            runCatching { client.disconnect() }
            runCatching { client.close() }
            runCatching { transport.close() }
            _state.value = SshSessionState.Disconnected
            onDisconnect(sessionId)
        }
    }

    private fun resolveLoopbackBindAddress(localHost: String): InetAddress {
        val addr = InetAddress.getByName(localHost)
        require(addr.isLoopbackAddress) {
            "Unauthenticated port forwarding only allows loopback bind addresses (got $localHost)"
        }
        return addr
    }

    private companion object {
        const val MAX_EXEC_OUTPUT_BYTES = 262_144
    }
}

private class SshjShellChannel(
    private val session: Session,
    private val shell: Session.Shell,
    private val dispatchers: AppDispatchers,
) : SshShellChannel {

    override val stdout: InputStream = shell.inputStream
    override val stderr: InputStream = shell.errorStream
    override val stdin: OutputStream = shell.outputStream

    override suspend fun resizePty(columns: Int, rows: Int, widthPx: Int, heightPx: Int) {
        withContext(dispatchers.io) {
            runCatching {
                shell.changeWindowDimensions(columns, rows, widthPx, heightPx)
            }
        }
    }

    override suspend fun close() {
        withContext(dispatchers.io) {
            runCatching { shell.close() }
            runCatching { session.close() }
        }
    }
}
