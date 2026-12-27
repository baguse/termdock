package id.my.baguse.termdock.feature.workspace.di

import id.my.baguse.termdock.feature.workspace.WorkspaceSessionCoordinator
import id.my.baguse.termdock.feature.workspace.WorkspaceViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val workspaceFeatureModule = module {
    single { WorkspaceSessionCoordinator(get(), get()) }
    viewModel { WorkspaceViewModel(get(), get(), get(), get(), get(), get(), get()) }
}
