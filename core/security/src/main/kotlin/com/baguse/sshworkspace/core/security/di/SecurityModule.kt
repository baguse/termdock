package com.baguse.sshworkspace.core.security.di

import com.baguse.sshworkspace.core.security.CredentialStore
import com.baguse.sshworkspace.core.security.KeystoreCredentialStore
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

val securityModule = module {
    single<CredentialStore> { KeystoreCredentialStore(androidContext(), get()) }
}
