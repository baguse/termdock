package com.baguse.sshworkspace.feature.settings.di

import com.baguse.sshworkspace.feature.settings.SettingsViewModel
import com.baguse.sshworkspace.feature.settings.TerminalPreferencesRepository
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val settingsFeatureModule = module {
    single { TerminalPreferencesRepository(androidContext()) }
    viewModel { SettingsViewModel(get(), get(), get(), get()) }
}
