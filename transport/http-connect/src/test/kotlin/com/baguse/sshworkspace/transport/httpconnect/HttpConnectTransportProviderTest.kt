package com.baguse.sshworkspace.transport.httpconnect

import com.baguse.sshworkspace.transport.api.SshTransportConfig
import com.baguse.sshworkspace.transport.api.TransportState
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket
import kotlin.concurrent.thread

class HttpConnectTransportProviderTest {

    @Test
    fun performsHttpConnectAndTunnelsBytes() = runTest {
        ServerSocket(0).use { proxyServer ->
            val serverThread = thread(start = true) {
                proxyServer.accept().use { client ->
                    val reader = client.getInputStream().bufferedReader()
                    val firstLine = reader.readLine()
                    assertEquals("CONNECT target.internal:22 HTTP/1.1", firstLine)
                    while (reader.readLine().orEmpty().isNotEmpty()) {
                        // consume headers
                    }

                    val out = client.getOutputStream()
                    out.write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray())
                    out.flush()

                    val payload = reader.readLine()
                    assertEquals("hello-http", payload)
                }
            }

            val provider = HttpConnectTransportProvider()
            val transport = provider.connect(
                SshTransportConfig.HttpConnect(
                    proxyHost = "127.0.0.1",
                    proxyPort = proxyServer.localPort,
                    targetHost = "target.internal",
                    targetPort = 22,
                ),
            )
            assertEquals(TransportState.Connected, transport.state.value)

            transport.output.write("hello-http\n".toByteArray())
            transport.output.flush()
            serverThread.join(3_000)

            transport.close()
            assertTrue(transport.state.value is TransportState.Disconnected)
        }
    }
}
