package com.baguse.sshworkspace.ssh.implementation

import com.baguse.sshworkspace.transport.api.SshTransport
import com.baguse.sshworkspace.transport.api.SshTransportConfig
import com.baguse.sshworkspace.transport.api.SshTransportProvider
import com.baguse.sshworkspace.transport.api.TransportState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.InputStream
import java.io.OutputStream

/**
 * [SshTransportProvider] for pre-established [InputStream]/[OutputStream] pairs.
 * Used for custom stream transports, ProxyCommand pipes, and testing.
 */
class StreamTransportProvider : SshTransportProvider {
    override val id: String = PROVIDER_ID

    override fun supports(config: SshTransportConfig): Boolean =
        config is SshTransportConfig.Stream

    override suspend fun connect(config: SshTransportConfig): SshTransport {
        require(config is SshTransportConfig.Stream) {
            "StreamTransportProvider only supports Stream config, got ${config::class.simpleName}"
        }
        return StreamSshTransport(
            input = config.input,
            output = config.output,
            onClose = config.onClose,
        )
    }

    companion object {
        const val PROVIDER_ID = "stream"
    }
}

private class StreamSshTransport(
    override val input: InputStream,
    override val output: OutputStream,
    private val onClose: suspend () -> Unit,
) : SshTransport {
    private val _state = MutableStateFlow<TransportState>(TransportState.Connected)
    override val state: StateFlow<TransportState> = _state.asStateFlow()

    override suspend fun close() {
        runCatching { input.close() }
        runCatching { output.close() }
        runCatching { onClose() }
        _state.value = TransportState.Disconnected()
    }
}
