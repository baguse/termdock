package com.baguse.sshworkspace.feature.home.di

import com.baguse.sshworkspace.feature.home.HomeViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val homeFeatureModule = module {
    viewModel { HomeViewModel(get(), get(), get(), get()) }
}
