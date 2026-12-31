package id.my.baguse.termdock.transport.httpconnect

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
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket

/**
 * HTTP CONNECT tunnel [SshTransportProvider].
 */
class HttpConnectTransportProvider(
    private val dispatchers: AppDispatchers = DefaultAppDispatchers(),
    private val socketFactory: () -> Socket = { Socket() },
) : SshTransportProvider {

    override val id: String = PROVIDER_ID

    override fun supports(config: SshTransportConfig): Boolean =
        config is SshTransportConfig.HttpConnect

    override suspend fun connect(config: SshTransportConfig): SshTransport {
        require(config is SshTransportConfig.HttpConnect) {
            "HttpConnectTransportProvider only supports HttpConnect config, got ${config::class.simpleName}"
        }

        return withContext(dispatchers.io) {
            val socket = socketFactory()
            try {
                socket.tcpNoDelay = true
                socket.soTimeout = config.connectTimeoutMs.coerceAtLeast(1)
                socket.connect(
                    InetSocketAddress(config.proxyHost, config.proxyPort),
                    config.connectTimeoutMs,
                )

                val targetHost = config.targetHost.trim()
                if (targetHost.isEmpty() ||
                    config.targetPort !in 1..65535 ||
                    targetHost.any { it.isWhitespace() || it.code < 0x20 || it.code == 0x7F || it == '@' }
                ) {
                    throw SshException(
                        SshError.ProxyConnectionFailed(PROVIDER_ID, "Invalid HTTP CONNECT target host or port"),
                    )
                }

                val out = socket.getOutputStream()
                val input = socket.getInputStream()
                val authority = "$targetHost:${config.targetPort}"
                val request = "CONNECT $authority HTTP/1.1\r\nHost: $authority\r\n\r\n"
                out.write(request.toByteArray(Charsets.US_ASCII))
                out.flush()

                val statusLine = readHeaderBlockAndReturnStatus(input)
                if (!HTTP_200_STATUS_REGEX.matches(statusLine)) {
                    throw SshException(
                        SshError.ProxyConnectionFailed(PROVIDER_ID, "HTTP CONNECT rejected: $statusLine"),
                    )
                }

                socket.soTimeout = 0
                HttpConnectSocketTransport(socket, dispatchers)
            } catch (e: SshException) {
                runCatching { socket.close() }
                throw e
            } catch (e: Exception) {
                runCatching { socket.close() }
                throw SshException(
                    SshError.ProxyConnectionFailed(PROVIDER_ID, "HTTP CONNECT failed: ${e.message}"),
                    cause = e,
                )
            }
        }
    }

    private fun readHeaderBlockAndReturnStatus(input: InputStream): String {
        val buffer = ByteArrayOutputStream()
        var matched = 0
        while (true) {
            val b = input.read()
            if (b == -1) break
            buffer.write(b)
            matched = when {
                matched == 0 && b == '\r'.code -> 1
                matched == 1 && b == '\n'.code -> 2
                matched == 2 && b == '\r'.code -> 3
                matched == 3 && b == '\n'.code -> break
                b == '\r'.code -> 1
                else -> 0
            }
            if (buffer.size() > 8192) {
                throw SshException(SshError.ProxyConnectionFailed(PROVIDER_ID, "HTTP CONNECT response header too large"))
            }
        }
        val text = buffer.toString(Charsets.US_ASCII.name())
        return text.lineSequence().firstOrNull()?.trim().orEmpty()
    }

    companion object {
        const val PROVIDER_ID = "http-connect"
        private val HTTP_200_STATUS_REGEX = Regex("""^HTTP/1\.[01] 200(?:\s.*)?$""")
    }
}

private class HttpConnectSocketTransport(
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
