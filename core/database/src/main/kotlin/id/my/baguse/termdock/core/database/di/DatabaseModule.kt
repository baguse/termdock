package id.my.baguse.termdock.core.database.di

import androidx.room.Room
import id.my.baguse.termdock.core.database.AppDatabase
import id.my.baguse.termdock.core.database.repository.RoomHostKeyVerifier
import id.my.baguse.termdock.core.database.repository.RoomServerRepository
import id.my.baguse.termdock.core.database.repository.RoomSnippetRepository
import id.my.baguse.termdock.core.database.repository.RoomSshKeyRepository
import id.my.baguse.termdock.core.database.repository.RoomWorkspaceRepository
import id.my.baguse.termdock.domain.connection.ServerRepository
import id.my.baguse.termdock.domain.connection.SshKeyRepository
import id.my.baguse.termdock.domain.workspace.SnippetRepository
import id.my.baguse.termdock.domain.workspace.WorkspaceRepository
import id.my.baguse.termdock.ssh.api.HostKeyVerifier
import kotlinx.serialization.json.Json
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

val databaseModule = module {
    single {
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    }
    single {
        Room.databaseBuilder(
            androidContext(),
            AppDatabase::class.java,
            "ssh_workspace.db",
        ).addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3).build()
    }
    single { get<AppDatabase>().serverDao() }
    single { get<AppDatabase>().workspaceDao() }
    single { get<AppDatabase>().knownHostDao() }
    single { get<AppDatabase>().sshKeyDao() }
    single { get<AppDatabase>().commandSnippetDao() }
    single<ServerRepository> { RoomServerRepository(get(), get()) }
    single<WorkspaceRepository> { RoomWorkspaceRepository(get(), get()) }
    single<HostKeyVerifier> { RoomHostKeyVerifier(get()) }
    single<SshKeyRepository> { RoomSshKeyRepository(get()) }
    single<SnippetRepository> { RoomSnippetRepository(get()) }
}
