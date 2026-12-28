package id.my.baguse.termdock.feature.settings.di

import id.my.baguse.termdock.feature.settings.SettingsViewModel
import id.my.baguse.termdock.feature.settings.TerminalPreferencesRepository
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val settingsFeatureModule = module {
    single { TerminalPreferencesRepository(androidContext()) }
    viewModel { SettingsViewModel(get(), get(), get(), get(), get(), get(), get(), get()) }
}
