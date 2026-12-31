package id.my.baguse.termdock.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import id.my.baguse.termdock.core.common.AppDispatchers
import id.my.baguse.termdock.core.security.CredentialStore
import id.my.baguse.termdock.domain.connection.AuthenticationConfig
import id.my.baguse.termdock.domain.connection.ServerGroup
import id.my.baguse.termdock.domain.connection.ServerRepository
import id.my.baguse.termdock.domain.connection.SshConnectionProfile
import id.my.baguse.termdock.domain.workspace.PaneNode
import id.my.baguse.termdock.domain.workspace.Workspace
import id.my.baguse.termdock.domain.workspace.WorkspaceRepository
import id.my.baguse.termdock.domain.workspace.WorkspaceTab
import id.my.baguse.termdock.ssh.api.SshSessionManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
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

enum class MultiExecStatus {
    RUNNING,
    SUCCESS,
    FAILED,
}

data class MultiExecResult(
    val serverId: String,
    val serverName: String,
    val status: MultiExecStatus,
    val output: String = "",
)

data class HomeUiState(
    val workspaces: List<Workspace> = emptyList(),
    val groups: List<ServerGroup> = emptyList(),
    val allServers: List<SshConnectionProfile> = emptyList(),
    val filteredServers: List<SshConnectionProfile> = emptyList(),
    val filter: ServerFilter = ServerFilter.All,
    val searchQuery: String = "",
    val multiExecResults: List<MultiExecResult> = emptyList(),
    val isMultiExecRunning: Boolean = false,
)

class HomeViewModel(
    private val serverRepository: ServerRepository,
    private val workspaceRepository: WorkspaceRepository,
    private val sessionManager: SshSessionManager,
    private val dispatchers: AppDispatchers,
    private val credentialStore: CredentialStore? = null,
) : ViewModel() {

    private val filterState = MutableStateFlow<ServerFilter>(ServerFilter.All)
    private val queryState = MutableStateFlow("")
    private val multiExecResultsState = MutableStateFlow<List<MultiExecResult>>(emptyList())
    private val multiExecRunningState = MutableStateFlow(false)
    private var multiExecJob: Job? = null

    val uiState: StateFlow<HomeUiState> = combine(
        workspaceRepository.observeWorkspaces(),
        serverRepository.observeGroups(),
        serverRepository.observeServers(),
        filterState,
        queryState,
        multiExecResultsState,
        multiExecRunningState,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val workspaces = values[0] as List<Workspace>
        @Suppress("UNCHECKED_CAST")
        val groups = values[1] as List<ServerGroup>
        @Suppress("UNCHECKED_CAST")
        val servers = values[2] as List<SshConnectionProfile>
        val filter = values[3] as ServerFilter
        val query = values[4] as String
        @Suppress("UNCHECKED_CAST")
        val execResults = values[5] as List<MultiExecResult>
        val isExecRunning = values[6] as Boolean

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
            allServers = servers,
            filteredServers = filtered,
            filter = filter,
            searchQuery = query,
            multiExecResults = execResults,
            isMultiExecRunning = isExecRunning,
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
            val server = serverRepository.getServer(profileId)
            val auth = server?.authentication
            if (auth is AuthenticationConfig.Password) {
                runCatching { credentialStore?.deleteSecret(auth.credentialId) }
            }
            serverRepository.deleteServer(profileId)
        }
    }

    fun updateServer(
        original: SshConnectionProfile,
        name: String,
        hostname: String,
        port: Int,
        username: String,
    ) {
        val trimmedHost = hostname.trim()
        if (trimmedHost.isEmpty()) return
        viewModelScope.launch {
            serverRepository.upsertServer(
                original.copy(
                    name = name.trim().ifBlank { "${username.trim()}@$trimmedHost" },
                    hostname = trimmedHost,
                    port = port,
                    username = username.trim().ifBlank { original.username },
                    updatedAt = System.currentTimeMillis(),
                ),
            )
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

    fun runMultiServerCommand(serverIds: Set<String>, command: String) {
        val trimmed = command.trim()
        if (serverIds.isEmpty() || trimmed.isEmpty()) return
        multiExecJob?.cancel()
        val targets = uiState.value.allServers.filter { it.id in serverIds }
        multiExecResultsState.value = targets.map {
            MultiExecResult(it.id, it.name, MultiExecStatus.RUNNING)
        }
        multiExecRunningState.value = true
        multiExecJob = viewModelScope.launch(dispatchers.io) {
            try {
                targets.map { server ->
                    async {
                        val result = runCatching {
                            val session = sessionManager.connect(server.id)
                            try {
                                val exec = session.executeCommand(trimmed)
                                val combined = buildString {
                                    if (exec.stdout.isNotBlank()) append(exec.stdout.trimEnd())
                                    if (exec.stderr.isNotBlank()) {
                                        if (isNotEmpty()) append('\n')
                                        append(exec.stderr.trimEnd())
                                    }
                                }
                                val ok = exec.exitCode == 0
                                MultiExecResult(
                                    serverId = server.id,
                                    serverName = server.name,
                                    status = if (ok) MultiExecStatus.SUCCESS else MultiExecStatus.FAILED,
                                    output = combined.ifBlank { "Exit code ${exec.exitCode}" },
                                )
                            } finally {
                                runCatching { sessionManager.disconnect(session.sessionId) }
                            }
                        }.getOrElse { err ->
                            MultiExecResult(
                                serverId = server.id,
                                serverName = server.name,
                                status = MultiExecStatus.FAILED,
                                output = err.message ?: "Connection failed",
                            )
                        }
                        multiExecResultsState.update { list ->
                            list.map { if (it.serverId == server.id) result else it }
                        }
                    }
                }.awaitAll()
            } finally {
                multiExecRunningState.value = false
            }
        }
    }

    fun cancelMultiExec() {
        multiExecJob?.cancel()
        multiExecRunningState.value = false
    }
}
