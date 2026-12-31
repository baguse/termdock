package id.my.baguse.termdock.transport.socks5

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
import java.io.DataInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket

/**
 * RFC 1928 SOCKS5 [SshTransportProvider] (no-auth CONNECT with domain name addressing).
 */
class Socks5TransportProvider(
    private val dispatchers: AppDispatchers = DefaultAppDispatchers(),
    private val socketFactory: () -> Socket = { Socket() },
) : SshTransportProvider {

    override val id: String = PROVIDER_ID

    override fun supports(config: SshTransportConfig): Boolean =
        config is SshTransportConfig.Socks5

    override suspend fun connect(config: SshTransportConfig): SshTransport {
        require(config is SshTransportConfig.Socks5) {
            "Socks5TransportProvider only supports Socks5 config, got ${config::class.simpleName}"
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

                val out = socket.getOutputStream()
                val input = DataInputStream(socket.getInputStream())

                // 1. Greeting: VER=5, NMETHODS=1, METHOD=0x00 (No Authentication)
                out.write(byteArrayOf(0x05, 0x01, 0x00))
                out.flush()

                val ver = input.readUnsignedByte()
                val method = input.readUnsignedByte()
                if (ver != 0x05 || method != 0x00) {
                    throw SshException(
                        SshError.ProxyConnectionFailed(PROVIDER_ID, "SOCKS5 auth negotiation failed (ver=$ver, method=$method)"),
                    )
                }

                // 2. CONNECT request: VER=5, CMD=1, RSV=0, ATYP=3 (Domain)
                val hostBytes = config.targetHost.toByteArray(Charsets.UTF_8)
                if (hostBytes.size > 255) {
                    throw SshException(SshError.ProxyConnectionFailed(PROVIDER_ID, "Target hostname too long for SOCKS5"))
                }
                out.write(0x05)
                out.write(0x01)
                out.write(0x00)
                out.write(0x03)
                out.write(hostBytes.size)
                out.write(hostBytes)
                out.write((config.targetPort shr 8) and 0xFF)
                out.write(config.targetPort and 0xFF)
                out.flush()

                val repVer = input.readUnsignedByte()
                val repCode = input.readUnsignedByte()
                input.readUnsignedByte() // RSV
                val atyp = input.readUnsignedByte()
                if (repVer != 0x05 || repCode != 0x00) {
                    throw SshException(
                        SshError.ProxyConnectionFailed(PROVIDER_ID, "SOCKS5 CONNECT failed with reply code $repCode"),
                    )
                }

                // Drain bound address + port
                when (atyp) {
                    0x01 -> input.readNBytes(4)
                    0x03 -> {
                        val len = input.readUnsignedByte()
                        input.readNBytes(len)
                    }
                    0x04 -> input.readNBytes(16)
                    else -> throw SshException(
                        SshError.ProxyConnectionFailed(PROVIDER_ID, "Unsupported SOCKS5 ATYP $atyp"),
                    )
                }
                input.readNBytes(2) // BND.PORT

                socket.soTimeout = 0
                Socks5SocketTransport(socket, dispatchers)
            } catch (e: SshException) {
                runCatching { socket.close() }
                throw e
            } catch (e: Exception) {
                runCatching { socket.close() }
                throw SshException(
                    SshError.ProxyConnectionFailed(PROVIDER_ID, "SOCKS5 connection failed: ${e.message}"),
                    cause = e,
                )
            }
        }
    }

    companion object {
        const val PROVIDER_ID = "socks5"
    }
}

private class Socks5SocketTransport(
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
