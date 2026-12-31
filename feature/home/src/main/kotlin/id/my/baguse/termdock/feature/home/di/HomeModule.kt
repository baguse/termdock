package id.my.baguse.termdock.feature.home.di

import id.my.baguse.termdock.feature.home.HomeViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val homeFeatureModule = module {
    viewModel { HomeViewModel(get(), get(), get(), get(), get()) }
}
