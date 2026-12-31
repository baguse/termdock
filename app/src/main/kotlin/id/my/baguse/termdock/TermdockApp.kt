package id.my.baguse.termdock

import android.app.Application
import id.my.baguse.termdock.core.common.AppDispatchers
import id.my.baguse.termdock.core.common.DefaultAppDispatchers
import id.my.baguse.termdock.core.database.di.databaseModule
import id.my.baguse.termdock.core.security.CredentialStore
import id.my.baguse.termdock.core.security.di.securityModule
import id.my.baguse.termdock.edition.editionModule
import id.my.baguse.termdock.feature.home.di.homeFeatureModule
import id.my.baguse.termdock.feature.settings.di.settingsFeatureModule
import id.my.baguse.termdock.feature.sftp.di.sftpFeatureModule
import id.my.baguse.termdock.feature.workspace.di.workspaceFeatureModule
import id.my.baguse.termdock.service.SshServiceController
import id.my.baguse.termdock.ssh.api.SshSessionManager
import id.my.baguse.termdock.ssh.implementation.DefaultSshSessionManager
import id.my.baguse.termdock.ssh.implementation.SecretResolver
import id.my.baguse.termdock.ssh.implementation.StreamTransportProvider
import id.my.baguse.termdock.ssh.implementation.UnknownHostPrompt
import id.my.baguse.termdock.transport.api.SshTransportProvider
import id.my.baguse.termdock.transport.directtcp.DirectTcpTransportProvider
import id.my.baguse.termdock.transport.httpconnect.HttpConnectTransportProvider
import id.my.baguse.termdock.transport.socks5.Socks5TransportProvider
import id.my.baguse.termdock.transport.sshjump.JumpHostTransportProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.dsl.module

class TermdockApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val koinApp = startKoin {
            androidContext(this@TermdockApp)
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

data class UnknownHostPromptState(
    val hostname: String,
    val port: Int,
    val algorithm: String,
    val fingerprint: String,
    val decision: CompletableDeferred<Boolean>,
)

/**
 * Bridges [DefaultSshSessionManager]'s unknown-host callback to the active UI prompt.
 */
class HostTrustBridge {
    private val promptMutex = Mutex()
    val activePrompt = MutableStateFlow<UnknownHostPromptState?>(null)

    suspend fun confirm(hostname: String, port: Int, algorithm: String, fingerprint: String): Boolean =
        promptMutex.withLock {
            val deferred = CompletableDeferred<Boolean>()
            val prompt = UnknownHostPromptState(hostname, port, algorithm, fingerprint, deferred)
            activePrompt.value = prompt
            try {
                deferred.await()
            } finally {
                activePrompt.compareAndSet(prompt, null)
            }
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
        SecretResolver { id -> credentialStore.getSecret(id) }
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
    single { SshServiceController(androidContext(), get(), get(), get()) }
}
