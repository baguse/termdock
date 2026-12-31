package id.my.baguse.termdock.ssh.api

import id.my.baguse.termdock.core.common.SshError
import id.my.baguse.termdock.transport.api.SshTransport
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import java.io.InputStream
import java.io.OutputStream

data class PtyConfig(
    val terminalType: String = "xterm-256color",
    val columns: Int = 80,
    val rows: Int = 24,
    val widthPx: Int = 0,
    val heightPx: Int = 0,
)

sealed interface SshSessionState {
    data object Disconnected : SshSessionState
    data object Connecting : SshSessionState
    data class AuthenticationRequired(val message: String? = null) : SshSessionState
    data object Connected : SshSessionState
    data object Reconnecting : SshSessionState
    data class Failed(val error: SshError) : SshSessionState
}

data class SshSessionSnapshot(
    val sessionId: String,
    val profileId: String,
    val state: SshSessionState,
)

interface SshShellChannel {
    val stdout: InputStream
    val stderr: InputStream
    val stdin: OutputStream

    suspend fun resizePty(columns: Int, rows: Int, widthPx: Int = 0, heightPx: Int = 0)
    suspend fun close()
}

interface ActivePortForward {
    val id: String
    val description: String
    suspend fun close()
}

data class RemoteFileEntry(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val permissions: Int,
    val modifiedAtEpochSec: Long,
)

interface SftpChannel {
    suspend fun canonicalPath(path: String): String
    suspend fun listDirectory(path: String): List<RemoteFileEntry>
    suspend fun stat(path: String): RemoteFileEntry?
    suspend fun createDirectory(path: String)
    suspend fun rename(oldPath: String, newPath: String)
    suspend fun delete(path: String, isDirectory: Boolean)
    suspend fun chmod(path: String, permissions: Int)
    suspend fun downloadFile(
        remotePath: String,
        localOut: OutputStream,
        onProgress: (bytesTransferred: Long, totalBytes: Long) -> Unit = { _, _ -> },
    )

    suspend fun uploadFile(
        localIn: InputStream,
        remotePath: String,
        totalBytes: Long,
        onProgress: (bytesTransferred: Long, totalBytes: Long) -> Unit = { _, _ -> },
    )

    suspend fun close()
}

data class CommandExecResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
)

interface SshSession {
    val sessionId: String
    val profileId: String
    val state: StateFlow<SshSessionState>

    suspend fun openShell(pty: PtyConfig = PtyConfig()): SshShellChannel
    suspend fun openSftp(): SftpChannel
    suspend fun openDirectTcpIp(targetHost: String, targetPort: Int): SshTransport
    suspend fun executeCommand(command: String, timeoutMs: Long = 30_000L): CommandExecResult
    suspend fun startLocalForward(
        localHost: String = "127.0.0.1",
        localPort: Int,
        remoteHost: String,
        remotePort: Int,
    ): ActivePortForward

    suspend fun startRemoteForward(
        remoteHost: String = "127.0.0.1",
        remotePort: Int,
        localHost: String,
        localPort: Int,
    ): ActivePortForward

    suspend fun startDynamicForward(
        localHost: String = "127.0.0.1",
        localPort: Int,
    ): ActivePortForward

    suspend fun measureLatencyMs(): Long? = null

    suspend fun disconnect()
}

interface SshSessionManager {
    suspend fun connect(profileId: String): SshSession
    suspend fun disconnect(sessionId: String)
    fun getSession(sessionId: String): SshSession?
    fun observeSessions(): Flow<List<SshSessionSnapshot>>
}

sealed interface HostKeyVerificationResult {
    data object Trusted : HostKeyVerificationResult
    data class Mismatch(val expectedFingerprint: String, val actualFingerprint: String) : HostKeyVerificationResult
    data class UnknownHost(val fingerprint: String, val algorithm: String) : HostKeyVerificationResult
}

data class TrustedHost(
    val hostname: String,
    val port: Int,
    val algorithm: String,
    val fingerprint: String,
    val trustedAt: Long,
)

interface HostKeyVerifier {
    suspend fun verify(
        hostname: String,
        port: Int,
        algorithm: String,
        fingerprint: String,
    ): HostKeyVerificationResult

    suspend fun trustHost(
        hostname: String,
        port: Int,
        algorithm: String,
        fingerprint: String,
    )

    fun observeKnownHosts(): Flow<List<TrustedHost>> = emptyFlow()

    suspend fun findKnownAlgorithms(hostname: String, port: Int): List<String> = emptyList()

    suspend fun removeKnownHost(hostname: String, port: Int) {}
}
