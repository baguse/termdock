package com.baguse.sshworkspace.ssh.api

import com.baguse.sshworkspace.core.common.SshError
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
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

interface SshSession {
    val sessionId: String
    val profileId: String
    val state: StateFlow<SshSessionState>

    suspend fun openShell(pty: PtyConfig = PtyConfig()): SshShellChannel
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
}
