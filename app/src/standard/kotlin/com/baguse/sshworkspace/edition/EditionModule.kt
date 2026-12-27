package com.baguse.sshworkspace.edition

import com.baguse.sshworkspace.domain.connection.ConnectorRegistry
import com.baguse.sshworkspace.domain.connection.NetworkConnector
import com.baguse.sshworkspace.ssh.implementation.StreamTransportProvider
import com.baguse.sshworkspace.transport.api.SshTransportProvider
import com.baguse.sshworkspace.transport.directtcp.DirectTcpTransportProvider
import com.baguse.sshworkspace.transport.httpconnect.HttpConnectTransportProvider
import com.baguse.sshworkspace.transport.socks5.Socks5TransportProvider
import com.baguse.sshworkspace.transport.sshjump.JumpHostTransportProvider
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
