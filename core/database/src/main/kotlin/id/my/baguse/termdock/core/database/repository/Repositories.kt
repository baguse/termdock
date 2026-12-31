package id.my.baguse.termdock.core.database.repository

import id.my.baguse.termdock.core.database.dao.CommandSnippetDao
import id.my.baguse.termdock.core.database.dao.ServerDao
import id.my.baguse.termdock.core.database.dao.SshKeyDao
import id.my.baguse.termdock.core.database.dao.WorkspaceDao
import id.my.baguse.termdock.core.database.entity.CommandSnippetEntity
import id.my.baguse.termdock.core.database.entity.ServerEntity
import id.my.baguse.termdock.core.database.entity.ServerGroupEntity
import id.my.baguse.termdock.core.database.entity.SshKeyEntity
import id.my.baguse.termdock.core.database.entity.WorkspaceEntity
import id.my.baguse.termdock.domain.connection.AuthenticationConfig
import id.my.baguse.termdock.domain.connection.ServerGroup
import id.my.baguse.termdock.domain.connection.ServerRepository
import id.my.baguse.termdock.domain.connection.SshConnectionProfile
import id.my.baguse.termdock.domain.connection.SshKeyMetadata
import id.my.baguse.termdock.domain.connection.SshKeyRepository
import id.my.baguse.termdock.domain.connection.TerminalSettings
import id.my.baguse.termdock.domain.connection.TransportConfig
import id.my.baguse.termdock.domain.workspace.CommandSnippet
import id.my.baguse.termdock.domain.workspace.SnippetRepository
import id.my.baguse.termdock.domain.workspace.Workspace
import id.my.baguse.termdock.domain.workspace.WorkspaceRepository
import id.my.baguse.termdock.domain.workspace.WorkspaceTab
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

internal class RoomServerRepository(
    private val dao: ServerDao,
    private val json: Json,
) : ServerRepository {

    override fun observeServers(): Flow<List<SshConnectionProfile>> =
        dao.observeServers()
            .map { entities -> entities.map { it.toDomain() } }
            .flowOn(Dispatchers.Default)

    override fun observeGroups(): Flow<List<ServerGroup>> =
        dao.observeGroups().map { entities ->
            entities.map { ServerGroup(id = it.id, name = it.name, sortOrder = it.sortOrder) }
        }

    override suspend fun getServer(id: String): SshConnectionProfile? {
        val entity = dao.getServer(id) ?: return null
        return withContext(Dispatchers.Default) { entity.toDomain() }
    }

    override suspend fun upsertServer(profile: SshConnectionProfile) {
        val entity = withContext(Dispatchers.Default) { profile.toEntity() }
        dao.upsertServer(entity)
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
        dao.observeWorkspaces()
            .map { entities -> entities.map { it.toDomain() } }
            .flowOn(Dispatchers.Default)

    override suspend fun getWorkspace(id: String): Workspace? {
        val entity = dao.getWorkspace(id) ?: return null
        return withContext(Dispatchers.Default) { entity.toDomain() }
    }

    override suspend fun upsertWorkspace(workspace: Workspace) {
        val entity = withContext(Dispatchers.Default) { workspace.toEntity() }
        dao.upsertWorkspace(entity)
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
