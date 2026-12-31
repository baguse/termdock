package id.my.baguse.termdock.transport.directtcp

import id.my.baguse.termdock.core.common.AppDispatchers
import id.my.baguse.termdock.core.common.DefaultAppDispatchers
import id.my.baguse.termdock.core.common.SshError
import id.my.baguse.termdock.core.common.SshException
import id.my.baguse.termdock.transport.api.SshTransport
import id.my.baguse.termdock.transport.api.SshTransportConfig
import id.my.baguse.termdock.transport.api.SshTransportProvider
import id.my.baguse.termdock.transport.api.TransportState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Direct TCP socket [SshTransportProvider].
 */
class DirectTcpTransportProvider(
    private val dispatchers: AppDispatchers = DefaultAppDispatchers(),
    private val socketFactory: () -> Socket = { Socket() },
) : SshTransportProvider {

    override val id: String = PROVIDER_ID

    override fun supports(config: SshTransportConfig): Boolean =
        config is SshTransportConfig.DirectTcp

    override suspend fun connect(config: SshTransportConfig): SshTransport {
        require(config is SshTransportConfig.DirectTcp) {
            "DirectTcpTransportProvider only supports DirectTcp config, got ${config::class.simpleName}"
        }

        return withContext(dispatchers.io) {
            val socket = socketFactory()
            try {
                socket.soTimeout = config.readTimeoutMs
                socket.tcpNoDelay = true
                socket.connect(
                    InetSocketAddress(config.hostname, config.port),
                    config.connectTimeoutMs,
                )
                SocketSshTransport(socket, dispatchers)
            } catch (e: UnknownHostException) {
                runCatching { socket.close() }
                throw SshException(SshError.DnsResolutionFailed(config.hostname), cause = e)
            } catch (e: SocketTimeoutException) {
                runCatching { socket.close() }
                throw SshException(SshError.ConnectionTimeout(config.hostname, config.port), cause = e)
            } catch (e: IOException) {
                runCatching { socket.close() }
                throw SshException(SshError.Unknown("Failed to connect to ${config.hostname}:${config.port}", e), cause = e)
            }
        }
    }

    companion object {
        const val PROVIDER_ID = "direct-tcp"
    }
}

private class SocketSshTransport(
    private val socket: Socket,
    private val dispatchers: AppDispatchers,
) : SshTransport {
    private val _state = MutableStateFlow<TransportState>(TransportState.Connected)
    override val state: StateFlow<TransportState> = _state.asStateFlow()

    override val input: InputStream = socket.getInputStream()
    override val output: OutputStream = socket.getOutputStream()

    override fun setReadTimeout(timeoutMs: Int) {
        runCatching { socket.soTimeout = timeoutMs.coerceAtLeast(0) }
    }

    override fun setTcpNoDelay(enabled: Boolean) {
        runCatching { socket.tcpNoDelay = enabled }
    }

    override fun setKeepAlive(enabled: Boolean) {
        runCatching { socket.keepAlive = enabled }
    }

    override suspend fun close() {
        withContext(dispatchers.io) {
            runCatching { socket.close() }
            _state.value = TransportState.Disconnected()
        }
    }
}
