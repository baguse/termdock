package id.my.baguse.termdock.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import id.my.baguse.termdock.core.database.entity.CommandSnippetEntity
import id.my.baguse.termdock.core.database.entity.KnownHostEntity
import id.my.baguse.termdock.core.database.entity.ServerEntity
import id.my.baguse.termdock.core.database.entity.ServerGroupEntity
import id.my.baguse.termdock.core.database.entity.SshKeyEntity
import id.my.baguse.termdock.core.database.entity.WorkspaceEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ServerDao {
    @Query("SELECT * FROM servers ORDER BY isFavorite DESC, name ASC")
    fun observeServers(): Flow<List<ServerEntity>>

    @Query("SELECT * FROM servers WHERE id = :id")
    suspend fun getServer(id: String): ServerEntity?

    @Upsert
    suspend fun upsertServer(entity: ServerEntity)

    @Query("DELETE FROM servers WHERE id = :id")
    suspend fun deleteServer(id: String)

    @Query("SELECT * FROM server_groups ORDER BY sortOrder ASC, name ASC")
    fun observeGroups(): Flow<List<ServerGroupEntity>>

    @Upsert
    suspend fun upsertGroup(entity: ServerGroupEntity)

    @Query("DELETE FROM server_groups WHERE id = :id")
    suspend fun deleteGroup(id: String)
}

@Dao
interface WorkspaceDao {
    @Query("SELECT * FROM workspaces ORDER BY updatedAt DESC")
    fun observeWorkspaces(): Flow<List<WorkspaceEntity>>

    @Query("SELECT * FROM workspaces WHERE id = :id")
    suspend fun getWorkspace(id: String): WorkspaceEntity?

    @Upsert
    suspend fun upsertWorkspace(entity: WorkspaceEntity)

    @Query("DELETE FROM workspaces WHERE id = :id")
    suspend fun deleteWorkspace(id: String)
}

@Dao
interface KnownHostDao {
    @Query("SELECT * FROM known_hosts ORDER BY hostname ASC, port ASC")
    fun observeKnownHosts(): Flow<List<KnownHostEntity>>

    @Query("SELECT * FROM known_hosts WHERE hostname = :hostname AND port = :port")
    suspend fun getKnownHost(hostname: String, port: Int): KnownHostEntity?

    @Upsert
    suspend fun upsertKnownHost(entity: KnownHostEntity)

    @Query("DELETE FROM known_hosts WHERE hostname = :hostname AND port = :port")
    suspend fun deleteKnownHost(hostname: String, port: Int)
}

@Dao
interface SshKeyDao {
    @Query("SELECT * FROM ssh_keys ORDER BY name ASC")
    fun observeKeys(): Flow<List<SshKeyEntity>>

    @Query("SELECT * FROM ssh_keys WHERE id = :id")
    suspend fun getKey(id: String): SshKeyEntity?

    @Upsert
    suspend fun upsertKey(entity: SshKeyEntity)

    @Query("DELETE FROM ssh_keys WHERE id = :id")
    suspend fun deleteKey(id: String)
}

@Dao
interface CommandSnippetDao {
    @Query("SELECT * FROM command_snippets ORDER BY isFavorite DESC, name ASC")
    fun observeSnippets(): Flow<List<CommandSnippetEntity>>

    @Upsert
    suspend fun upsertSnippet(entity: CommandSnippetEntity)

    @Query("DELETE FROM command_snippets WHERE id = :id")
    suspend fun deleteSnippet(id: String)
}
