package com.baguse.sshworkspace.edition

import com.baguse.sshworkspace.domain.connection.ConnectorRegistry
import com.baguse.sshworkspace.domain.connection.NetworkConnector
import com.baguse.sshworkspace.integrations.cloudflared.AndroidBrowserCloudflareAuthHandler
import com.baguse.sshworkspace.integrations.cloudflared.CloudflareAuthHandler
import com.baguse.sshworkspace.integrations.cloudflared.CloudflaredTransportProvider
import com.baguse.sshworkspace.ssh.implementation.StreamTransportProvider
import com.baguse.sshworkspace.transport.api.SshTransportProvider
import com.baguse.sshworkspace.transport.directtcp.DirectTcpTransportProvider
import org.koin.android.ext.koin.androidContext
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
    single<CloudflareAuthHandler> { AndroidBrowserCloudflareAuthHandler(androidContext()) }
    single { CloudflaredTransportProvider(androidContext(), get(), get()) }
    single<List<SshTransportProvider>> {
        listOf(
            get<DirectTcpTransportProvider>(),
            get<StreamTransportProvider>(),
            get<CloudflaredTransportProvider>(),
        )
    }
}
