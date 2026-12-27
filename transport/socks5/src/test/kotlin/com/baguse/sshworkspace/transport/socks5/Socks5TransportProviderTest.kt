package com.baguse.sshworkspace.transport.socks5

import com.baguse.sshworkspace.transport.api.SshTransportConfig
import com.baguse.sshworkspace.transport.api.TransportState
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.DataInputStream
import java.net.ServerSocket
import kotlin.concurrent.thread

class Socks5TransportProviderTest {

    @Test
    fun performsSocks5HandshakeAndTunnelsBytes() = runTest {
        ServerSocket(0).use { proxyServer ->
            val serverThread = thread(start = true) {
                proxyServer.accept().use { client ->
                    val input = DataInputStream(client.getInputStream())
                    val out = client.getOutputStream()

                    // Greeting
                    assertEquals(0x05, input.readUnsignedByte())
                    val nMethods = input.readUnsignedByte()
                    input.readNBytes(nMethods)
                    out.write(byteArrayOf(0x05, 0x00))
                    out.flush()

                    // CONNECT
                    assertEquals(0x05, input.readUnsignedByte())
                    assertEquals(0x01, input.readUnsignedByte())
                    assertEquals(0x00, input.readUnsignedByte())
                    assertEquals(0x03, input.readUnsignedByte())
                    val hostLen = input.readUnsignedByte()
                    val host = String(input.readNBytes(hostLen), Charsets.UTF_8)
                    val port = (input.readUnsignedByte() shl 8) or input.readUnsignedByte()
                    assertEquals("target.internal", host)
                    assertEquals(22, port)

                    // Reply success (0x00, IPv4 127.0.0.1:22)
                    out.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 127, 0, 0, 1, 0, 22))
                    out.flush()

                    // Verify tunneled payload
                    val line = input.bufferedReader().readLine()
                    assertEquals("hello-socks5", line)
                }
            }

            val provider = Socks5TransportProvider()
            val transport = provider.connect(
                SshTransportConfig.Socks5(
                    proxyHost = "127.0.0.1",
                    proxyPort = proxyServer.localPort,
                    targetHost = "target.internal",
                    targetPort = 22,
                ),
            )
            assertEquals(TransportState.Connected, transport.state.value)

            transport.output.write("hello-socks5\n".toByteArray())
            transport.output.flush()
            serverThread.join(3_000)

            transport.close()
            assertTrue(transport.state.value is TransportState.Disconnected)
        }
    }
}
