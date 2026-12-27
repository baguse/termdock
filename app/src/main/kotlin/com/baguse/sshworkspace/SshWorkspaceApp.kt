package com.baguse.sshworkspace

import android.app.Application
import com.baguse.sshworkspace.core.common.AppDispatchers
import com.baguse.sshworkspace.core.common.DefaultAppDispatchers
import com.baguse.sshworkspace.core.database.di.databaseModule
import com.baguse.sshworkspace.core.security.CredentialStore
import com.baguse.sshworkspace.core.security.di.securityModule
import com.baguse.sshworkspace.edition.editionModule
import com.baguse.sshworkspace.feature.home.di.homeFeatureModule
import com.baguse.sshworkspace.feature.settings.di.settingsFeatureModule
import com.baguse.sshworkspace.feature.sftp.di.sftpFeatureModule
import com.baguse.sshworkspace.feature.workspace.di.workspaceFeatureModule
import com.baguse.sshworkspace.poc.DirectSshPocViewModel
import com.baguse.sshworkspace.service.SshServiceController
import com.baguse.sshworkspace.ssh.api.SshSessionManager
import com.baguse.sshworkspace.ssh.implementation.DefaultSshSessionManager
import com.baguse.sshworkspace.ssh.implementation.SecretResolver
import com.baguse.sshworkspace.ssh.implementation.StreamTransportProvider
import com.baguse.sshworkspace.ssh.implementation.UnknownHostPrompt
import com.baguse.sshworkspace.transport.api.SshTransportProvider
import com.baguse.sshworkspace.transport.directtcp.DirectTcpTransportProvider
import com.baguse.sshworkspace.transport.httpconnect.HttpConnectTransportProvider
import com.baguse.sshworkspace.transport.socks5.Socks5TransportProvider
import com.baguse.sshworkspace.transport.sshjump.JumpHostTransportProvider
import kotlinx.coroutines.flow.MutableStateFlow
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

class SshWorkspaceApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val koinApp = startKoin {
            androidContext(this@SshWorkspaceApp)
            modules(
                appModule,
                databaseModule,
                securityModule,
                editionModule,
                workspaceFeatureModule,
                sftpFeatureModule,
                homeFeatureModule,
                settingsFeatureModule,
            )
        }
        koinApp.koin.get<SshServiceController>().startObserving()
    }
}

/**
 * Bridges [DefaultSshSessionManager]'s unknown-host callback to the active UI prompt.
 */
class HostTrustBridge {
    val activeHandler = MutableStateFlow<(suspend (String, Int, String, String) -> Boolean)?>(null)

    suspend fun confirm(hostname: String, port: Int, algorithm: String, fingerprint: String): Boolean {
        val handler = activeHandler.value ?: return false
        return handler(hostname, port, algorithm, fingerprint)
    }
}

val appModule = module {
    single<AppDispatchers> { DefaultAppDispatchers() }
    single { DirectTcpTransportProvider(get()) }
    single { StreamTransportProvider() }
    single { Socks5TransportProvider(get()) }
    single { HttpConnectTransportProvider(get()) }
    single { JumpHostTransportProvider({ get<SshSessionManager>() }, get()) }
    single { HostTrustBridge() }
    single {
        val credentialStore: CredentialStore = get()
        SecretResolver { id -> credentialStore.getSecret(id)?.toString(Charsets.UTF_8) }
    }
    single {
        val bridge: HostTrustBridge = get()
        UnknownHostPrompt { host, port, algo, fp -> bridge.confirm(host, port, algo, fp) }
    }
    single {
        DefaultSshSessionManager(
            serverRepository = get(),
            transportProviders = get(),
            hostKeyVerifier = get(),
            secretResolver = get(),
            unknownHostPrompt = get(),
            dispatchers = get(),
        )
    }
    single<SshSessionManager> { get<DefaultSshSessionManager>() }
    single { SshServiceController(androidContext(), get(), get()) }
    viewModel { DirectSshPocViewModel(get(), get(), get()) }
}
