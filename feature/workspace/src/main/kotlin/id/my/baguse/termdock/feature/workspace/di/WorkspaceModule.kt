package id.my.baguse.termdock.feature.workspace.di

import id.my.baguse.termdock.feature.workspace.WorkspaceSessionCoordinator
import id.my.baguse.termdock.feature.workspace.WorkspaceViewModel
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val workspaceFeatureModule = module {
    single { WorkspaceSessionCoordinator(get(), get(), androidContext()) }
    viewModel {
        WorkspaceViewModel(
            workspaceRepository = get(),
            serverRepository = get(),
            sshKeyRepository = get(),
            snippetRepository = get(),
            credentialStore = get(),
            connectorRegistry = get(),
            coordinator = get(),
            localHomeDir = java.io.File(androidContext().filesDir, "local_home").apply { mkdirs() }.absolutePath,
        )
    }
}
