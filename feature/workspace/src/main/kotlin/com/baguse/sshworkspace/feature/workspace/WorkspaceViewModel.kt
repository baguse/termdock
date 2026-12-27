package com.baguse.sshworkspace.feature.workspace

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.baguse.sshworkspace.core.security.CredentialStore
import com.baguse.sshworkspace.domain.connection.AuthenticationConfig
import com.baguse.sshworkspace.domain.connection.ConnectorRegistry
import com.baguse.sshworkspace.domain.connection.ServerRepository
import com.baguse.sshworkspace.domain.connection.SshConnectionProfile
import com.baguse.sshworkspace.domain.connection.TransportConfig
import com.baguse.sshworkspace.domain.workspace.PaneNode
import com.baguse.sshworkspace.domain.workspace.PaneTreeOps
import com.baguse.sshworkspace.domain.workspace.SplitDirection
import com.baguse.sshworkspace.domain.workspace.Workspace
import com.baguse.sshworkspace.domain.workspace.WorkspaceRepository
import com.baguse.sshworkspace.domain.workspace.WorkspaceTab
import com.baguse.sshworkspace.terminal.api.TerminalKey
import com.baguse.sshworkspace.terminal.api.TerminalModifiers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class WorkspaceUiState(
    val workspace: Workspace? = null,
    val servers: List<SshConnectionProfile> = emptyList(),
    val paneStates: Map<String, PaneConnectionState> = emptyMap(),
    val ctrlActive: Boolean = false,
    val altActive: Boolean = false,
    val serverPickerTargetPaneId: String? = null,
    val supportsCloudflared: Boolean = false,
)

class WorkspaceViewModel(
    private val workspaceRepository: WorkspaceRepository,
    private val serverRepository: ServerRepository,
    private val credentialStore: CredentialStore,
    private val connectorRegistry: ConnectorRegistry,
    val coordinator: WorkspaceSessionCoordinator,
) : ViewModel() {

    private val localUi = MutableStateFlow(LocalUiState())

    private data class LocalUiState(
        val ctrlActive: Boolean = false,
        val altActive: Boolean = false,
        val serverPickerTargetPaneId: String? = null,
    )

    val uiState: StateFlow<WorkspaceUiState> = combine(
        workspaceRepository.observeWorkspaces(),
        serverRepository.observeServers(),
        coordinator.paneStates,
        localUi,
    ) { workspaces, servers, paneStates, local ->
        WorkspaceUiState(
            workspace = workspaces.firstOrNull(),
            servers = servers,
            paneStates = paneStates,
            ctrlActive = local.ctrlActive,
            altActive = local.altActive,
            serverPickerTargetPaneId = local.serverPickerTargetPaneId,
            supportsCloudflared = connectorRegistry.availableConnectors().any { it.id == "cloudflared" },
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = WorkspaceUiState(),
    )

    init {
        viewModelScope.launch {
            val existing = workspaceRepository.observeWorkspaces().first()
            if (existing.isEmpty()) {
                val now = System.currentTimeMillis()
                val firstPaneId = UUID.randomUUID().toString()
                val firstTabId = UUID.randomUUID().toString()
                val defaultWorkspace = Workspace(
                    id = UUID.randomUUID().toString(),
                    name = "Default Workspace",
                    tabs = listOf(
                        WorkspaceTab(
                            id = firstTabId,
                            name = "Tab 1",
                            rootPane = PaneNode.Terminal(
                                paneId = firstPaneId,
                                serverProfileId = null,
                                title = "Shell",
                            ),
                            focusedPaneId = firstPaneId,
                        ),
                    ),
                    activeTabId = firstTabId,
                    createdAt = now,
                    updatedAt = now,
                )
                workspaceRepository.upsertWorkspace(defaultWorkspace)
            }
        }
    }

    fun selectTab(tabId: String) = updateWorkspace { ws ->
        ws.copy(activeTabId = tabId, updatedAt = System.currentTimeMillis())
    }

    fun createTab() = updateWorkspace { ws ->
        val paneId = UUID.randomUUID().toString()
        val tabId = UUID.randomUUID().toString()
        val newTab = WorkspaceTab(
            id = tabId,
            name = "Tab ${ws.tabs.size + 1}",
            rootPane = PaneNode.Terminal(paneId = paneId, serverProfileId = null, title = "Shell"),
            focusedPaneId = paneId,
        )
        ws.copy(
            tabs = ws.tabs + newTab,
            activeTabId = tabId,
            updatedAt = System.currentTimeMillis(),
        )
    }

    fun closeTab(tabId: String) = updateWorkspace { ws ->
        val tab = ws.tabs.firstOrNull { it.id == tabId } ?: return@updateWorkspace ws
        PaneTreeOps.collectPaneIds(tab.rootPane).forEach { coordinator.closePane(it) }

        val remaining = ws.tabs.filterNot { it.id == tabId }
        if (remaining.isEmpty()) {
            val paneId = UUID.randomUUID().toString()
            val freshTabId = UUID.randomUUID().toString()
            ws.copy(
                tabs = listOf(
                    WorkspaceTab(
                        id = freshTabId,
                        name = "Tab 1",
                        rootPane = PaneNode.Terminal(paneId = paneId, serverProfileId = null, title = "Shell"),
                        focusedPaneId = paneId,
                    ),
                ),
                activeTabId = freshTabId,
                updatedAt = System.currentTimeMillis(),
            )
        } else {
            val nextActive = if (ws.activeTabId == tabId) remaining.first().id else ws.activeTabId
            ws.copy(tabs = remaining, activeTabId = nextActive, updatedAt = System.currentTimeMillis())
        }
    }

    fun focusPane(paneId: String) = updateActiveTab { tab ->
        tab.copy(focusedPaneId = paneId)
    }

    fun splitFocusedPane(direction: SplitDirection) = updateActiveTab { tab ->
        val targetId = tab.focusedPaneId ?: PaneTreeOps.collectPaneIds(tab.rootPane).firstOrNull()
            ?: return@updateActiveTab tab
        val newPaneId = UUID.randomUUID().toString()
        val updatedRoot = PaneTreeOps.splitPane(
            root = tab.rootPane,
            targetPaneId = targetId,
            direction = direction,
            newPane = PaneNode.Terminal(paneId = newPaneId, serverProfileId = null, title = "Shell"),
        )
        tab.copy(rootPane = updatedRoot, focusedPaneId = newPaneId)
    }

    fun closePane(paneId: String) = updateActiveTab { tab ->
        val updatedRoot = PaneTreeOps.closePane(tab.rootPane, paneId) ?: return@updateActiveTab tab
        coordinator.closePane(paneId)
        val remainingIds = PaneTreeOps.collectPaneIds(updatedRoot)
        val nextFocus = if (tab.focusedPaneId == paneId) remainingIds.firstOrNull() else tab.focusedPaneId
        tab.copy(rootPane = updatedRoot, focusedPaneId = nextFocus)
    }

    fun updateSplitRatio(splitId: String, newRatio: Float) = updateActiveTab { tab ->
        tab.copy(rootPane = PaneTreeOps.updateSplitRatio(tab.rootPane, splitId, newRatio))
    }

    fun openServerPicker(paneId: String) {
        localUi.update { it.copy(serverPickerTargetPaneId = paneId) }
    }

    fun dismissServerPicker() {
        localUi.update { it.copy(serverPickerTargetPaneId = null) }
    }

    fun connectPaneToProfile(paneId: String, profile: SshConnectionProfile) {
        localUi.update { it.copy(serverPickerTargetPaneId = null) }
        updateActiveTab { tab ->
            tab.copy(
                rootPane = PaneTreeOps.updatePaneServer(tab.rootPane, paneId, profile.id, profile.name),
                focusedPaneId = paneId,
            )
        }
        coordinator.connectPane(paneId, profile)
    }

    fun createAndConnectServer(
        paneId: String,
        name: String,
        hostname: String,
        port: Int,
        username: String,
        password: String,
        useCloudflared: Boolean = false,
    ) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val credId = "cred-${UUID.randomUUID()}"
            credentialStore.saveSecret(credId, password.toByteArray(Charsets.UTF_8))
            val trimmedHost = hostname.trim()
            val transport = if (useCloudflared) {
                TransportConfig.Cloudflared(hostname = trimmedHost)
            } else {
                TransportConfig.Direct
            }
            val profile = SshConnectionProfile(
                id = UUID.randomUUID().toString(),
                name = name.ifBlank { "$username@$trimmedHost" },
                hostname = trimmedHost,
                port = port,
                username = username.trim(),
                authentication = AuthenticationConfig.Password(credentialId = credId),
                transport = transport,
                createdAt = now,
                updatedAt = now,
            )
            serverRepository.upsertServer(profile)
            connectPaneToProfile(paneId, profile)
        }
    }

    fun disconnectPane(paneId: String) {
        coordinator.disconnectPane(paneId)
    }

    fun toggleCtrl() {
        val focused = focusedPaneId() ?: return
        val next = !localUi.value.ctrlActive
        localUi.update { it.copy(ctrlActive = next) }
        coordinator.setCtrlArmed(focused, next)
    }

    fun toggleAlt() {
        localUi.update { it.copy(altActive = !it.altActive) }
    }

    fun sendAccessoryKey(key: TerminalKey) {
        val focused = focusedPaneId() ?: return
        val local = localUi.value
        coordinator.sendKey(focused, key, TerminalModifiers(ctrl = local.ctrlActive, alt = local.altActive))
        if (local.ctrlActive || local.altActive) {
            localUi.update { it.copy(ctrlActive = false, altActive = false) }
            coordinator.setCtrlArmed(focused, false)
        }
    }

    fun sendCtrlChar(ch: Char) {
        val focused = focusedPaneId() ?: return
        coordinator.sendCtrlChar(focused, ch)
        localUi.update { it.copy(ctrlActive = false, altActive = false) }
        coordinator.setCtrlArmed(focused, false)
    }

    private fun focusedPaneId(): String? {
        val ws = uiState.value.workspace ?: return null
        val tab = ws.tabs.firstOrNull { it.id == ws.activeTabId } ?: ws.tabs.firstOrNull() ?: return null
        return tab.focusedPaneId ?: PaneTreeOps.collectPaneIds(tab.rootPane).firstOrNull()
    }

    private fun updateActiveTab(transform: (WorkspaceTab) -> WorkspaceTab) {
        updateWorkspace { ws ->
            val activeId = ws.activeTabId ?: ws.tabs.firstOrNull()?.id ?: return@updateWorkspace ws
            ws.copy(
                tabs = ws.tabs.map { if (it.id == activeId) transform(it) else it },
                updatedAt = System.currentTimeMillis(),
            )
        }
    }

    private fun updateWorkspace(transform: (Workspace) -> Workspace) {
        val current = uiState.value.workspace ?: return
        val updated = transform(current)
        viewModelScope.launch {
            workspaceRepository.upsertWorkspace(updated)
        }
    }
}
