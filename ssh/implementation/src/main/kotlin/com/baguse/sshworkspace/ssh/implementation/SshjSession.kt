package com.baguse.sshworkspace.ssh.implementation

import com.baguse.sshworkspace.core.common.AppDispatchers
import com.baguse.sshworkspace.core.common.SshError
import com.baguse.sshworkspace.core.common.SshException
import com.baguse.sshworkspace.ssh.api.PtyConfig
import com.baguse.sshworkspace.ssh.api.SshSession
import com.baguse.sshworkspace.ssh.api.SshSessionState
import com.baguse.sshworkspace.ssh.api.SshShellChannel
import com.baguse.sshworkspace.transport.api.SshTransport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import net.schmizz.sshj.SSHClient
import net.schmizz.sshj.connection.channel.direct.Session
import java.io.InputStream
import java.io.OutputStream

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

    override suspend fun disconnect() {
        withContext(dispatchers.io) {
            runCatching { client.disconnect() }
            runCatching { client.close() }
            runCatching { transport.close() }
            _state.value = SshSessionState.Disconnected
            onDisconnect(sessionId)
        }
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
