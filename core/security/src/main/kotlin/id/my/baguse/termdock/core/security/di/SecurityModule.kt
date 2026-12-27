package id.my.baguse.termdock.core.security.di

import id.my.baguse.termdock.core.security.CredentialStore
import id.my.baguse.termdock.core.security.KeystoreCredentialStore
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

val securityModule = module {
    single<CredentialStore> { KeystoreCredentialStore(androidContext(), get()) }
}
