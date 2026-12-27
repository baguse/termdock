package com.baguse.sshworkspace.edition

import com.baguse.sshworkspace.domain.connection.ConnectorRegistry
import com.baguse.sshworkspace.domain.connection.NetworkConnector
import org.koin.dsl.module

private class ExtendedConnectorRegistry : ConnectorRegistry {
    override fun availableConnectors(): List<NetworkConnector> = listOf(
        NetworkConnector(
            id = "direct-tcp",
            displayName = "Direct TCP",
            isBundled = true,
        ),
        NetworkConnector(
            id = "cloudflared",
            displayName = "Cloudflare Tunnel",
            isBundled = true,
        ),
    )
}

val editionModule = module {
    single<ConnectorRegistry> { ExtendedConnectorRegistry() }
}
