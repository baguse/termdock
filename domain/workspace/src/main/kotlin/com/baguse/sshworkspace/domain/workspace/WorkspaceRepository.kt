package com.baguse.sshworkspace.domain.workspace

import kotlinx.coroutines.flow.Flow

interface WorkspaceRepository {
    fun observeWorkspaces(): Flow<List<Workspace>>
    suspend fun getWorkspace(id: String): Workspace?
    suspend fun upsertWorkspace(workspace: Workspace)
    suspend fun deleteWorkspace(id: String)
}
