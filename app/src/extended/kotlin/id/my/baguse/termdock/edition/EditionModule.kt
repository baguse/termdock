package id.my.baguse.termdock.edition

import id.my.baguse.termdock.domain.connection.ConnectorRegistry
import id.my.baguse.termdock.domain.connection.NetworkConnector
import id.my.baguse.termdock.integrations.cloudflared.AndroidBrowserCloudflareAuthHandler
import id.my.baguse.termdock.integrations.cloudflared.CloudflareAuthHandler
import id.my.baguse.termdock.integrations.cloudflared.CloudflaredTransportProvider
import id.my.baguse.termdock.ssh.implementation.StreamTransportProvider
import id.my.baguse.termdock.transport.api.SshTransportProvider
import id.my.baguse.termdock.transport.directtcp.DirectTcpTransportProvider
import id.my.baguse.termdock.transport.httpconnect.HttpConnectTransportProvider
import id.my.baguse.termdock.transport.socks5.Socks5TransportProvider
import id.my.baguse.termdock.transport.sshjump.JumpHostTransportProvider
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

private class ExtendedConnectorRegistry : ConnectorRegistry {
    override fun availableConnectors(): List<NetworkConnector> = listOf(
        NetworkConnector(id = "direct-tcp", displayName = "Direct TCP", isBundled = true),
        NetworkConnector(id = "cloudflared", displayName = "Cloudflare Tunnel", isBundled = true),
        NetworkConnector(id = "socks5", displayName = "SOCKS5", isBundled = true),
        NetworkConnector(id = "http-connect", displayName = "HTTP CONNECT", isBundled = true),
        NetworkConnector(id = "ssh-jump", displayName = "SSH Jump Host", isBundled = true),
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
            get<Socks5TransportProvider>(),
            get<HttpConnectTransportProvider>(),
            get<JumpHostTransportProvider>(),
            get<CloudflaredTransportProvider>(),
        )
    }
}
