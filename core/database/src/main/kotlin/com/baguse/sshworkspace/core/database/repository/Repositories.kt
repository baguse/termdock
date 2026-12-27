package com.baguse.sshworkspace.core.database.repository

import com.baguse.sshworkspace.core.database.dao.CommandSnippetDao
import com.baguse.sshworkspace.core.database.dao.ServerDao
import com.baguse.sshworkspace.core.database.dao.SshKeyDao
import com.baguse.sshworkspace.core.database.dao.WorkspaceDao
import com.baguse.sshworkspace.core.database.entity.CommandSnippetEntity
import com.baguse.sshworkspace.core.database.entity.ServerEntity
import com.baguse.sshworkspace.core.database.entity.ServerGroupEntity
import com.baguse.sshworkspace.core.database.entity.SshKeyEntity
import com.baguse.sshworkspace.core.database.entity.WorkspaceEntity
import com.baguse.sshworkspace.domain.connection.AuthenticationConfig
import com.baguse.sshworkspace.domain.connection.ServerGroup
import com.baguse.sshworkspace.domain.connection.ServerRepository
import com.baguse.sshworkspace.domain.connection.SshConnectionProfile
import com.baguse.sshworkspace.domain.connection.SshKeyMetadata
import com.baguse.sshworkspace.domain.connection.SshKeyRepository
import com.baguse.sshworkspace.domain.connection.TerminalSettings
import com.baguse.sshworkspace.domain.connection.TransportConfig
import com.baguse.sshworkspace.domain.workspace.CommandSnippet
import com.baguse.sshworkspace.domain.workspace.SnippetRepository
import com.baguse.sshworkspace.domain.workspace.Workspace
import com.baguse.sshworkspace.domain.workspace.WorkspaceRepository
import com.baguse.sshworkspace.domain.workspace.WorkspaceTab
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

internal class RoomServerRepository(
    private val dao: ServerDao,
    private val json: Json,
) : ServerRepository {

    override fun observeServers(): Flow<List<SshConnectionProfile>> =
        dao.observeServers().map { entities -> entities.map { it.toDomain() } }

    override fun observeGroups(): Flow<List<ServerGroup>> =
        dao.observeGroups().map { entities ->
            entities.map { ServerGroup(id = it.id, name = it.name, sortOrder = it.sortOrder) }
        }

    override suspend fun getServer(id: String): SshConnectionProfile? =
        dao.getServer(id)?.toDomain()

    override suspend fun upsertServer(profile: SshConnectionProfile) {
        dao.upsertServer(profile.toEntity())
    }

    override suspend fun deleteServer(id: String) {
        dao.deleteServer(id)
    }

    override suspend fun upsertGroup(group: ServerGroup) {
        dao.upsertGroup(ServerGroupEntity(id = group.id, name = group.name, sortOrder = group.sortOrder))
    }

    override suspend fun deleteGroup(id: String) {
        dao.deleteGroup(id)
    }

    private fun ServerEntity.toDomain(): SshConnectionProfile = SshConnectionProfile(
        id = id,
        name = name,
        hostname = hostname,
        port = port,
        username = username,
        authentication = json.decodeFromString<AuthenticationConfig>(authenticationJson),
        transport = json.decodeFromString<TransportConfig>(transportJson),
        groupId = groupId,
        tags = json.decodeFromString<List<String>>(tagsJson),
        description = description,
        connectTimeoutMs = connectTimeoutMs,
        keepAliveIntervalSeconds = keepAliveIntervalSeconds,
        terminalSettings = terminalSettingsJson?.let { json.decodeFromString<TerminalSettings>(it) },
        isFavorite = isFavorite,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

    private fun SshConnectionProfile.toEntity(): ServerEntity = ServerEntity(
        id = id,
        name = name,
        hostname = hostname,
        port = port,
        username = username,
        authenticationJson = json.encodeToString(authentication),
        transportJson = json.encodeToString(transport),
        groupId = groupId,
        tagsJson = json.encodeToString(tags),
        description = description,
        connectTimeoutMs = connectTimeoutMs,
        keepAliveIntervalSeconds = keepAliveIntervalSeconds,
        terminalSettingsJson = terminalSettings?.let { json.encodeToString(it) },
        isFavorite = isFavorite,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )
}

internal class RoomWorkspaceRepository(
    private val dao: WorkspaceDao,
    private val json: Json,
) : WorkspaceRepository {

    override fun observeWorkspaces(): Flow<List<Workspace>> =
        dao.observeWorkspaces().map { entities -> entities.map { it.toDomain() } }

    override suspend fun getWorkspace(id: String): Workspace? =
        dao.getWorkspace(id)?.toDomain()

    override suspend fun upsertWorkspace(workspace: Workspace) {
        dao.upsertWorkspace(workspace.toEntity())
    }

    override suspend fun deleteWorkspace(id: String) {
        dao.deleteWorkspace(id)
    }

    private fun WorkspaceEntity.toDomain(): Workspace = Workspace(
        id = id,
        name = name,
        tabs = json.decodeFromString<List<WorkspaceTab>>(tabsJson),
        activeTabId = activeTabId,
        schemaVersion = schemaVersion,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

    private fun Workspace.toEntity(): WorkspaceEntity = WorkspaceEntity(
        id = id,
        name = name,
        tabsJson = json.encodeToString(tabs),
        activeTabId = activeTabId,
        schemaVersion = schemaVersion,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )
}

internal class RoomSshKeyRepository(
    private val dao: SshKeyDao,
) : SshKeyRepository {

    override fun observeKeys(): Flow<List<SshKeyMetadata>> =
        dao.observeKeys().map { list ->
            list.map {
                SshKeyMetadata(
                    id = it.id,
                    name = it.name,
                    algorithm = it.algorithm,
                    credentialId = it.credentialId,
                    passphraseCredentialId = it.passphraseCredentialId,
                    createdAt = it.createdAt,
                )
            }
        }

    override suspend fun getKey(id: String): SshKeyMetadata? =
        dao.getKey(id)?.let {
            SshKeyMetadata(
                id = it.id,
                name = it.name,
                algorithm = it.algorithm,
                credentialId = it.credentialId,
                passphraseCredentialId = it.passphraseCredentialId,
                createdAt = it.createdAt,
            )
        }

    override suspend fun upsertKey(key: SshKeyMetadata) {
        dao.upsertKey(
            SshKeyEntity(
                id = key.id,
                name = key.name,
                algorithm = key.algorithm,
                credentialId = key.credentialId,
                passphraseCredentialId = key.passphraseCredentialId,
                createdAt = key.createdAt,
            ),
        )
    }

    override suspend fun deleteKey(id: String) {
        dao.deleteKey(id)
    }
}

internal class RoomSnippetRepository(
    private val dao: CommandSnippetDao,
) : SnippetRepository {

    override fun observeSnippets(): Flow<List<CommandSnippet>> =
        dao.observeSnippets().map { list ->
            list.map {
                CommandSnippet(
                    id = it.id,
                    name = it.name,
                    command = it.command,
                    category = it.category,
                    isFavorite = it.isFavorite,
                    requiresConfirmation = it.requiresConfirmation,
                )
            }
        }

    override suspend fun upsertSnippet(snippet: CommandSnippet) {
        dao.upsertSnippet(
            CommandSnippetEntity(
                id = snippet.id,
                name = snippet.name,
                command = snippet.command,
                category = snippet.category,
                isFavorite = snippet.isFavorite,
                requiresConfirmation = snippet.requiresConfirmation,
            ),
        )
    }

    override suspend fun deleteSnippet(id: String) {
        dao.deleteSnippet(id)
    }
}
