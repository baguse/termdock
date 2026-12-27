package com.baguse.sshworkspace

import android.app.Application
import com.baguse.sshworkspace.core.common.AppDispatchers
import com.baguse.sshworkspace.core.common.DefaultAppDispatchers
import com.baguse.sshworkspace.core.database.di.databaseModule
import com.baguse.sshworkspace.core.security.di.securityModule
import com.baguse.sshworkspace.edition.editionModule
import com.baguse.sshworkspace.transport.api.SshTransportProvider
import com.baguse.sshworkspace.transport.directtcp.DirectTcpTransportProvider
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.dsl.module

class SshWorkspaceApp : Application() {
    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@SshWorkspaceApp)
            modules(
                appModule,
                databaseModule,
                securityModule,
                editionModule,
            )
        }
    }
}

val appModule = module {
    single<AppDispatchers> { DefaultAppDispatchers() }
    single<SshTransportProvider> { DirectTcpTransportProvider(get()) }
}
