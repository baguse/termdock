package id.my.baguse.termdock.feature.sftp.di

import id.my.baguse.termdock.feature.sftp.SftpViewModel
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val sftpFeatureModule = module {
    viewModel { SftpViewModel(androidContext(), get(), get(), get()) }
}
