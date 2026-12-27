package id.my.baguse.termdock.edition

import id.my.baguse.termdock.domain.connection.ConnectorRegistry
import id.my.baguse.termdock.domain.connection.NetworkConnector
import id.my.baguse.termdock.ssh.implementation.StreamTransportProvider
import id.my.baguse.termdock.transport.api.SshTransportProvider
import id.my.baguse.termdock.transport.directtcp.DirectTcpTransportProvider
import id.my.baguse.termdock.transport.httpconnect.HttpConnectTransportProvider
import id.my.baguse.termdock.transport.socks5.Socks5TransportProvider
import id.my.baguse.termdock.transport.sshjump.JumpHostTransportProvider
import org.koin.dsl.module

private class StandardConnectorRegistry : ConnectorRegistry {
    override fun availableConnectors(): List<NetworkConnector> = listOf(
        NetworkConnector(id = "direct-tcp", displayName = "Direct TCP", isBundled = true),
        NetworkConnector(id = "socks5", displayName = "SOCKS5", isBundled = true),
        NetworkConnector(id = "http-connect", displayName = "HTTP CONNECT", isBundled = true),
        NetworkConnector(id = "ssh-jump", displayName = "SSH Jump Host", isBundled = true),
    )
}

val editionModule = module {
    single<ConnectorRegistry> { StandardConnectorRegistry() }
    single<List<SshTransportProvider>> {
        listOf(
            get<DirectTcpTransportProvider>(),
            get<StreamTransportProvider>(),
            get<Socks5TransportProvider>(),
            get<HttpConnectTransportProvider>(),
            get<JumpHostTransportProvider>(),
        )
    }
}
