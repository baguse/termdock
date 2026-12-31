package id.my.baguse.termdock.transport.sshjump

import id.my.baguse.termdock.core.common.AppDispatchers
import id.my.baguse.termdock.core.common.SshError
import id.my.baguse.termdock.core.common.SshException
import id.my.baguse.termdock.ssh.api.SshSessionManager
import id.my.baguse.termdock.transport.api.SshTransport
import id.my.baguse.termdock.transport.api.SshTransportConfig
import id.my.baguse.termdock.transport.api.SshTransportProvider
import id.my.baguse.termdock.transport.api.TransportState
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream

/**
 * SSH Jump Host (`ProxyJump`) [SshTransportProvider].
 * Establishes an SSH session to the jump host and opens a `direct-tcpip` tunnel to the target.
 */
class JumpHostTransportProvider(
    private val sessionManagerProvider: () -> SshSessionManager,
    private val dispatchers: AppDispatchers,
) : SshTransportProvider {

    override val id: String = PROVIDER_ID

    override fun supports(config: SshTransportConfig): Boolean =
        config is SshTransportConfig.JumpHost

    override suspend fun connect(config: SshTransportConfig): SshTransport {
        require(config is SshTransportConfig.JumpHost) {
            "JumpHostTransportProvider only supports JumpHost config, got ${config::class.simpleName}"
        }

        return withContext(dispatchers.io) {
            val sessionManager = sessionManagerProvider()
            val jumpSession = try {
                sessionManager.connect(config.jumpProfileId)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: SshException) {
                throw e
            } catch (e: Exception) {
                throw SshException(
                    SshError.ProxyConnectionFailed(PROVIDER_ID, "Jump host connection failed: ${e.message}"),
                    cause = e,
                )
            }

            try {
                val tunnel = jumpSession.openDirectTcpIp(config.targetHost, config.targetPort)
                object : SshTransport {
                    override val input: InputStream = tunnel.input
                    override val output: OutputStream = tunnel.output
                    override val state: StateFlow<TransportState> = tunnel.state

                    override suspend fun close() {
                        runCatching { tunnel.close() }
                        runCatching { sessionManager.disconnect(jumpSession.sessionId) }
                    }
                }
            } catch (e: Exception) {
                runCatching { sessionManager.disconnect(jumpSession.sessionId) }
                if (e is SshException) throw e
                throw SshException(
                    SshError.ProxyConnectionFailed(PROVIDER_ID, "Jump tunnel failed: ${e.message}"),
                    cause = e,
                )
            }
        }
    }

    companion object {
        const val PROVIDER_ID = "ssh-jump"
    }
}
