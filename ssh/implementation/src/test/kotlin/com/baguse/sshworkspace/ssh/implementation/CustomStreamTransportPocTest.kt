package com.baguse.sshworkspace.ssh.implementation

import com.baguse.sshworkspace.transport.api.SshTransportConfig
import com.baguse.sshworkspace.transport.api.TransportState
import kotlinx.coroutines.test.runTest
import net.schmizz.sshj.DefaultConfig
import net.schmizz.sshj.SSHClient
import net.schmizz.sshj.transport.verification.PromiscuousVerifier
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.PipedInputStream
import java.io.PipedOutputStream
import kotlin.concurrent.thread

/**
 * Task 5 PoC: Validates that SSHJ can perform its SSH protocol handshake over an arbitrary
 * InputStream/OutputStream pair without using a direct TCP socket.
 */
class CustomStreamTransportPocTest {

    @Test
    fun sshjSendsBannerOverCustomPipedStreams() = runTest {
        val clientToServerOut = PipedOutputStream()
        val serverReadsFromClient = PipedInputStream(clientToServerOut)

        val serverToClientOut = PipedOutputStream()
        val clientReadsFromServer = PipedInputStream(serverToClientOut)

        val provider = StreamTransportProvider()
        val transport = provider.connect(
            SshTransportConfig.Stream(
                input = clientReadsFromServer,
                output = clientToServerOut,
            ),
        )
        assertTrue(transport.state.value is TransportState.Connected)

        var capturedBanner = ""
        val serverThread = thread(start = true) {
            // Send a valid SSH-2.0 server banner and then close to end handshake cleanly
            serverToClientOut.write("SSH-2.0-MockServer_1.0\r\n".toByteArray())
            serverToClientOut.flush()

            capturedBanner = serverReadsFromClient.bufferedReader().readLine() ?: ""
            serverToClientOut.close()
        }

        val client = SSHClient(DefaultConfig())
        client.socketFactory = SshTransportSocketFactory(transport)
        client.addHostKeyVerifier(PromiscuousVerifier())

        // Connect over the custom stream transport; KEX will fail after banner because mock closes,
        // which proves SSHJ read our banner and wrote its own SSH-2.0 banner to our custom stream.
        runCatching {
            client.connect("stream-only.local", 22)
        }
        serverThread.join(3_000)

        assertTrue(
            "Expected SSHJ banner on custom stream, got: '$capturedBanner'",
            capturedBanner.startsWith("SSH-2.0-"),
        )
        transport.close()
        assertTrue(transport.state.value is TransportState.Disconnected)
    }
}
