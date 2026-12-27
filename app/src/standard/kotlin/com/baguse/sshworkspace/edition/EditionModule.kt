package com.baguse.sshworkspace.edition

import com.baguse.sshworkspace.domain.connection.ConnectorRegistry
import com.baguse.sshworkspace.domain.connection.NetworkConnector
import com.baguse.sshworkspace.ssh.implementation.StreamTransportProvider
import com.baguse.sshworkspace.transport.api.SshTransportProvider
import com.baguse.sshworkspace.transport.directtcp.DirectTcpTransportProvider
import org.koin.dsl.module

private class StandardConnectorRegistry : ConnectorRegistry {
    override fun availableConnectors(): List<NetworkConnector> = listOf(
        NetworkConnector(
            id = "direct-tcp",
            displayName = "Direct TCP",
            isBundled = true,
        ),
    )
}

val editionModule = module {
    single<ConnectorRegistry> { StandardConnectorRegistry() }
    single<List<SshTransportProvider>> {
        listOf(
            get<DirectTcpTransportProvider>(),
            get<StreamTransportProvider>(),
        )
    }
}
