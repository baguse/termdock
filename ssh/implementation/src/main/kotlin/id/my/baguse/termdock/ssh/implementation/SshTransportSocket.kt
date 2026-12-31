package id.my.baguse.termdock.ssh.implementation

import id.my.baguse.termdock.transport.api.SshTransport
import kotlinx.coroutines.runBlocking
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.Socket
import java.net.SocketAddress
import javax.net.SocketFactory

/**
 * Adapts an already-connected [SshTransport] into a [Socket] so SSHJ can run over
 * arbitrary byte streams (Direct TCP, Cloudflared, ProxyCommand, pipes, etc.).
 */
internal class SshTransportSocket(
    private val transport: SshTransport,
) : Socket() {

    @Volatile
    private var closed = false
    @Volatile
    private var soTimeoutMs = 0
    @Volatile
    private var tcpNoDelayFlag = true
    @Volatile
    private var keepAliveFlag = false
    private var remoteAddress: SocketAddress? = null

    override fun connect(endpoint: SocketAddress?) {
        remoteAddress = endpoint
    }

    override fun connect(endpoint: SocketAddress?, timeout: Int) {
        remoteAddress = endpoint
    }

    override fun getInputStream(): InputStream = transport.input

    override fun getOutputStream(): OutputStream = transport.output

    override fun isConnected(): Boolean = !closed

    override fun isClosed(): Boolean = closed

    override fun getRemoteSocketAddress(): SocketAddress? = remoteAddress

    override fun getInetAddress(): InetAddress = InetAddress.getLoopbackAddress()

    override fun setSoTimeout(timeout: Int) {
        soTimeoutMs = timeout.coerceAtLeast(0)
        transport.setReadTimeout(soTimeoutMs)
    }

    override fun getSoTimeout(): Int = soTimeoutMs

    override fun setTcpNoDelay(on: Boolean) {
        tcpNoDelayFlag = on
        transport.setTcpNoDelay(on)
    }

    override fun getTcpNoDelay(): Boolean = tcpNoDelayFlag

    override fun setKeepAlive(on: Boolean) {
        keepAliveFlag = on
        transport.setKeepAlive(on)
    }

    override fun getKeepAlive(): Boolean = keepAliveFlag

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        runBlocking {
            transport.close()
        }
    }
}

internal class SshTransportSocketFactory(
    private val transport: SshTransport,
) : SocketFactory() {

    override fun createSocket(): Socket = SshTransportSocket(transport)

    override fun createSocket(host: String?, port: Int): Socket = SshTransportSocket(transport)

    override fun createSocket(
        host: String?,
        port: Int,
        localHost: InetAddress?,
        localPort: Int,
    ): Socket = SshTransportSocket(transport)

    override fun createSocket(host: InetAddress?, port: Int): Socket = SshTransportSocket(transport)

    override fun createSocket(
        address: InetAddress?,
        port: Int,
        localAddress: InetAddress?,
        localPort: Int,
    ): Socket = SshTransportSocket(transport)
}
