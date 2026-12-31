package id.my.baguse.termdock.transport.api

import kotlinx.coroutines.flow.StateFlow
import java.io.InputStream
import java.io.OutputStream

/**
 * Lifecycle state of an active [SshTransport].
 */
sealed interface TransportState {
    data object Connecting : TransportState
    data object Connected : TransportState
    data class Disconnected(val reason: String? = null) : TransportState
    data class Failed(val message: String, val cause: Throwable? = null) : TransportState
}

/**
 * Generic byte-stream transport used by the SSH client.
 * Decouples SSH protocol framing from Direct TCP, Cloudflared, SOCKS5, HTTP CONNECT, or Jump Hosts.
 */
interface SshTransport {
    val input: InputStream
    val output: OutputStream
    val state: StateFlow<TransportState>

    fun setReadTimeout(timeoutMs: Int) {}
    fun setTcpNoDelay(enabled: Boolean) {}
    fun setKeepAlive(enabled: Boolean) {}

    suspend fun close()
}

/**
 * Configuration passed to an [SshTransportProvider] to establish a byte-stream transport.
 */
sealed interface SshTransportConfig {
    val connectTimeoutMs: Int

    data class DirectTcp(
        val hostname: String,
        val port: Int = 22,
        override val connectTimeoutMs: Int = 15_000,
        val readTimeoutMs: Int = 0,
    ) : SshTransportConfig

    data class Stream(
        val input: InputStream,
        val output: OutputStream,
        val onClose: suspend () -> Unit = {},
        override val connectTimeoutMs: Int = 15_000,
    ) : SshTransportConfig

    data class Cloudflared(
        val hostname: String,
        val connectorId: String? = null,
        override val connectTimeoutMs: Int = 30_000,
    ) : SshTransportConfig

    data class Socks5(
        val proxyHost: String,
        val proxyPort: Int,
        val targetHost: String,
        val targetPort: Int,
        override val connectTimeoutMs: Int = 15_000,
    ) : SshTransportConfig

    data class HttpConnect(
        val proxyHost: String,
        val proxyPort: Int,
        val targetHost: String,
        val targetPort: Int,
        override val connectTimeoutMs: Int = 15_000,
    ) : SshTransportConfig

    data class JumpHost(
        val jumpProfileId: String,
        val targetHost: String,
        val targetPort: Int,
        override val connectTimeoutMs: Int = 20_000,
    ) : SshTransportConfig
}

/**
 * Factory interface for establishing [SshTransport] instances.
 */
interface SshTransportProvider {
    val id: String

    fun supports(config: SshTransportConfig): Boolean

    suspend fun connect(config: SshTransportConfig): SshTransport
}
