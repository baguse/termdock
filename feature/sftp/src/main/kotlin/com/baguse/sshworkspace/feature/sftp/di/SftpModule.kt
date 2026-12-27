package com.baguse.sshworkspace.feature.sftp.di

import com.baguse.sshworkspace.feature.sftp.SftpViewModel
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val sftpFeatureModule = module {
    viewModel { SftpViewModel(androidContext(), get(), get()) }
}
