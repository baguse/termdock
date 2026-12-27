package com.baguse.sshworkspace.transport.directtcp

import com.baguse.sshworkspace.core.common.AppDispatchers
import com.baguse.sshworkspace.transport.api.SshTransportConfig
import com.baguse.sshworkspace.transport.api.TransportState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket

class DirectTcpTransportProviderTest {

    private val testDispatchers = object : AppDispatchers {
        override val io: CoroutineDispatcher = Dispatchers.IO
        override val default: CoroutineDispatcher = Dispatchers.Default
        override val main: CoroutineDispatcher = Dispatchers.Unconfined
    }

    @Test
    fun connectsToLocalSocketAndTransfersBytes() = runTest {
        ServerSocket(0).use { server ->
            val provider = DirectTcpTransportProvider(testDispatchers)
            val config = SshTransportConfig.DirectTcp(hostname = "127.0.0.1", port = server.localPort)
            assertTrue(provider.supports(config))

            val transport = provider.connect(config)
            assertEquals(TransportState.Connected, transport.state.value)

            server.accept().use { accepted ->
                transport.output.write("ping\n".toByteArray())
                transport.output.flush()
                val received = accepted.getInputStream().bufferedReader().readLine()
                assertEquals("ping", received)
            }

            transport.close()
            assertTrue(transport.state.value is TransportState.Disconnected)
        }
    }
}
