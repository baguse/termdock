package com.baguse.sshworkspace.core.database.di

import androidx.room.Room
import com.baguse.sshworkspace.core.database.AppDatabase
import com.baguse.sshworkspace.core.database.repository.RoomHostKeyVerifier
import com.baguse.sshworkspace.core.database.repository.RoomServerRepository
import com.baguse.sshworkspace.core.database.repository.RoomSnippetRepository
import com.baguse.sshworkspace.core.database.repository.RoomSshKeyRepository
import com.baguse.sshworkspace.core.database.repository.RoomWorkspaceRepository
import com.baguse.sshworkspace.domain.connection.ServerRepository
import com.baguse.sshworkspace.domain.connection.SshKeyRepository
import com.baguse.sshworkspace.domain.workspace.SnippetRepository
import com.baguse.sshworkspace.domain.workspace.WorkspaceRepository
import com.baguse.sshworkspace.ssh.api.HostKeyVerifier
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
