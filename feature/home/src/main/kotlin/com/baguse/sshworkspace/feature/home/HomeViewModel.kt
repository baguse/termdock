package com.baguse.sshworkspace.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.baguse.sshworkspace.domain.connection.ServerGroup
import com.baguse.sshworkspace.domain.connection.ServerRepository
import com.baguse.sshworkspace.domain.connection.SshConnectionProfile
import com.baguse.sshworkspace.domain.workspace.PaneNode
import com.baguse.sshworkspace.domain.workspace.Workspace
import com.baguse.sshworkspace.domain.workspace.WorkspaceRepository
import com.baguse.sshworkspace.domain.workspace.WorkspaceTab
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

sealed interface ServerFilter {
    data object All : ServerFilter
    data object Favorites : ServerFilter
    data class Group(val groupId: String) : ServerFilter
}

data class HomeUiState(
    val workspaces: List<Workspace> = emptyList(),
    val groups: List<ServerGroup> = emptyList(),
    val filteredServers: List<SshConnectionProfile> = emptyList(),
    val filter: ServerFilter = ServerFilter.All,
    val searchQuery: String = "",
)

class HomeViewModel(
    private val serverRepository: ServerRepository,
    private val workspaceRepository: WorkspaceRepository,
) : ViewModel() {

    private val filterState = MutableStateFlow<ServerFilter>(ServerFilter.All)
    private val queryState = MutableStateFlow("")

    val uiState: StateFlow<HomeUiState> = combine(
        workspaceRepository.observeWorkspaces(),
        serverRepository.observeGroups(),
        serverRepository.observeServers(),
        filterState,
        queryState,
    ) { workspaces, groups, servers, filter, query ->
        val trimmed = query.trim()
        val filtered = servers.filter { server ->
            val matchesFilter = when (filter) {
                is ServerFilter.All -> true
                is ServerFilter.Favorites -> server.isFavorite
                is ServerFilter.Group -> server.groupId == filter.groupId
            }
            val matchesQuery = trimmed.isEmpty() ||
                server.name.contains(trimmed, ignoreCase = true) ||
                server.hostname.contains(trimmed, ignoreCase = true) ||
                server.tags.any { it.contains(trimmed, ignoreCase = true) }
            matchesFilter && matchesQuery
        }
        HomeUiState(
            workspaces = workspaces,
            groups = groups,
            filteredServers = filtered,
            filter = filter,
            searchQuery = query,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState(),
    )

    fun setFilter(filter: ServerFilter) {
        filterState.value = filter
    }

    fun setSearchQuery(query: String) {
        queryState.value = query
    }

    fun toggleFavorite(profile: SshConnectionProfile) {
        viewModelScope.launch {
            serverRepository.upsertServer(
                profile.copy(
                    isFavorite = !profile.isFavorite,
                    updatedAt = System.currentTimeMillis(),
                ),
            )
        }
    }

    fun assignGroup(profile: SshConnectionProfile, groupId: String?) {
        viewModelScope.launch {
            serverRepository.upsertServer(
                profile.copy(
                    groupId = groupId,
                    updatedAt = System.currentTimeMillis(),
                ),
            )
        }
    }

    fun deleteServer(profileId: String) {
        viewModelScope.launch {
            serverRepository.deleteServer(profileId)
        }
    }

    fun createGroup(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            serverRepository.upsertGroup(
                ServerGroup(
                    id = UUID.randomUUID().toString(),
                    name = trimmed,
                ),
            )
        }
    }

    fun deleteGroup(groupId: String) {
        viewModelScope.launch {
            serverRepository.deleteGroup(groupId)
            if ((filterState.value as? ServerFilter.Group)?.groupId == groupId) {
                filterState.value = ServerFilter.All
            }
        }
    }

    fun createWorkspace(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val paneId = UUID.randomUUID().toString()
            val tabId = UUID.randomUUID().toString()
            workspaceRepository.upsertWorkspace(
                Workspace(
                    id = UUID.randomUUID().toString(),
                    name = trimmed,
                    tabs = listOf(
                        WorkspaceTab(
                            id = tabId,
                            name = "Tab 1",
                            rootPane = PaneNode.Terminal(paneId = paneId, serverProfileId = null, title = "Shell"),
                            focusedPaneId = paneId,
                        ),
                    ),
                    activeTabId = tabId,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
        }
    }

    fun deleteWorkspace(workspaceId: String) {
        viewModelScope.launch {
            workspaceRepository.deleteWorkspace(workspaceId)
        }
    }
}
