package com.baguse.sshworkspace.domain.connection

import kotlinx.coroutines.flow.Flow

interface ServerRepository {
    fun observeServers(): Flow<List<SshConnectionProfile>>
    fun observeGroups(): Flow<List<ServerGroup>>
    suspend fun getServer(id: String): SshConnectionProfile?
    suspend fun upsertServer(profile: SshConnectionProfile)
    suspend fun deleteServer(id: String)
    suspend fun upsertGroup(group: ServerGroup)
    suspend fun deleteGroup(id: String)
}
