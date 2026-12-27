package com.baguse.sshworkspace.feature.workspace.di

import com.baguse.sshworkspace.feature.workspace.WorkspaceSessionCoordinator
import com.baguse.sshworkspace.feature.workspace.WorkspaceViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val workspaceFeatureModule = module {
    single { WorkspaceSessionCoordinator(get(), get()) }
    viewModel { WorkspaceViewModel(get(), get(), get(), get(), get(), get(), get()) }
}
