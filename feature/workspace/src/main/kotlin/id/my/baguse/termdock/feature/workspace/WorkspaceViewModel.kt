package id.my.baguse.termdock.feature.workspace

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import id.my.baguse.termdock.core.common.ConnectionLogBuffer
import id.my.baguse.termdock.core.security.CredentialStore
import id.my.baguse.termdock.domain.connection.AuthenticationConfig
import id.my.baguse.termdock.domain.connection.ConnectorRegistry
import id.my.baguse.termdock.domain.connection.OpenSshConfigParser
import id.my.baguse.termdock.domain.connection.ServerRepository
import id.my.baguse.termdock.domain.connection.SshConnectionProfile
import id.my.baguse.termdock.domain.connection.SshKeyMetadata
import id.my.baguse.termdock.domain.connection.SshKeyRepository
import id.my.baguse.termdock.domain.connection.TransportConfig
import id.my.baguse.termdock.domain.workspace.CommandSnippet
import id.my.baguse.termdock.domain.workspace.PaneNode
import id.my.baguse.termdock.domain.workspace.PaneTreeOps
import id.my.baguse.termdock.domain.workspace.SnippetRepository
import id.my.baguse.termdock.domain.workspace.SplitDirection
import id.my.baguse.termdock.domain.workspace.Workspace
import id.my.baguse.termdock.domain.workspace.WorkspaceRepository
import id.my.baguse.termdock.domain.workspace.WorkspaceTab
import id.my.baguse.termdock.ssh.api.ActivePortForward
import id.my.baguse.termdock.terminal.api.TerminalKey
import id.my.baguse.termdock.terminal.api.TerminalModifiers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class PendingCredentialPrompt(
    val paneId: String,
    val profile: SshConnectionProfile,
)

data class PendingStartupCommand(
    val paneId: String,
    val command: String,
)

data class WorkspaceUiState(
    val workspace: Workspace? = null,
    val allWorkspaces: List<Workspace> = emptyList(),
    val servers: List<SshConnectionProfile> = emptyList(),
    val sshKeys: List<SshKeyMetadata> = emptyList(),
    val snippets: List<CommandSnippet> = emptyList(),
    val paneStates: Map<String, PaneConnectionState> = emptyMap(),
    val activeForwards: Map<String, List<ActivePortForward>> = emptyMap(),
    val ctrlActive: Boolean = false,
    val altActive: Boolean = false,
    val broadcastEnabled: Boolean = false,
    val showBroadcastConfirm: Boolean = false,
    val showCommandPalette: Boolean = false,
    val showTerminalSearch: Boolean = false,
    val terminalSearchMatches: List<String> = emptyList(),
    val showCopyOutputDialog: Boolean = false,
    val copyOutputText: String = "",
    val copyOutputUrls: List<String> = emptyList(),
    val pendingSnippetConfirm: CommandSnippet? = null,
    val pendingStartupCommand: PendingStartupCommand? = null,
    val tabOptionsTarget: WorkspaceTab? = null,
    val editingServer: SshConnectionProfile? = null,
    val serverPickerTargetPaneId: String? = null,
    val pendingCredentialPrompt: PendingCredentialPrompt? = null,
    val showTunnelsDialog: Boolean = false,
    val showLogsDialog: Boolean = false,
    val showHostStatsDialog: Boolean = false,
    val hostStatsLoading: Boolean = false,
    val hostStatsOutput: String? = null,
    val supportsCloudflared: Boolean = false,
    val importStatusMessage: String? = null,
)

class WorkspaceViewModel(
    private val workspaceRepository: WorkspaceRepository,
    private val serverRepository: ServerRepository,
    private val sshKeyRepository: SshKeyRepository,
    private val snippetRepository: SnippetRepository,
    private val credentialStore: CredentialStore,
    private val connectorRegistry: ConnectorRegistry,
    val coordinator: WorkspaceSessionCoordinator,
    private val localHomeDir: String = "/data/local/tmp",
) : ViewModel() {

    private val localUi = MutableStateFlow(LocalUiState())
    private val workspaceMutex = kotlinx.coroutines.sync.Mutex()
    private var terminalSearchJob: kotlinx.coroutines.Job? = null

    private data class LocalUiState(
        val activeWorkspaceId: String? = null,
        val ctrlActive: Boolean = false,
        val altActive: Boolean = false,
        val broadcastEnabled: Boolean = false,
        val showBroadcastConfirm: Boolean = false,
        val showCommandPalette: Boolean = false,
        val showTerminalSearch: Boolean = false,
        val terminalSearchMatches: List<String> = emptyList(),
        val showCopyOutputDialog: Boolean = false,
        val copyOutputText: String = "",
        val copyOutputUrls: List<String> = emptyList(),
        val pendingSnippetConfirm: CommandSnippet? = null,
        val pendingStartupCommand: PendingStartupCommand? = null,
        val tabOptionsTargetId: String? = null,
        val editingServer: SshConnectionProfile? = null,
        val serverPickerTargetPaneId: String? = null,
        val pendingCredentialPrompt: PendingCredentialPrompt? = null,
        val showTunnelsDialog: Boolean = false,
        val showLogsDialog: Boolean = false,
        val showHostStatsDialog: Boolean = false,
        val hostStatsLoading: Boolean = false,
        val hostStatsOutput: String? = null,
        val importStatusMessage: String? = null,
    )

    val uiState: StateFlow<WorkspaceUiState> = combine(
        workspaceRepository.observeWorkspaces(),
        serverRepository.observeServers(),
        sshKeyRepository.observeKeys(),
        snippetRepository.observeSnippets(),
        coordinator.paneStates,
        coordinator.activeForwards,
        localUi,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val workspaces = values[0] as List<Workspace>
        @Suppress("UNCHECKED_CAST")
        val servers = values[1] as List<SshConnectionProfile>
        @Suppress("UNCHECKED_CAST")
        val sshKeys = values[2] as List<SshKeyMetadata>
        @Suppress("UNCHECKED_CAST")
        val snippets = values[3] as List<CommandSnippet>
        @Suppress("UNCHECKED_CAST")
        val paneStates = values[4] as Map<String, PaneConnectionState>
        @Suppress("UNCHECKED_CAST")
        val activeForwards = values[5] as Map<String, List<ActivePortForward>>
        val local = values[6] as LocalUiState
        val selectedWorkspace = local.activeWorkspaceId?.let { id ->
            workspaces.firstOrNull { it.id == id }
        } ?: workspaces.firstOrNull()
        WorkspaceUiState(
            workspace = selectedWorkspace,
            allWorkspaces = workspaces,
            servers = servers,
            sshKeys = sshKeys,
            snippets = snippets,
            paneStates = paneStates,
            activeForwards = activeForwards,
            ctrlActive = local.ctrlActive,
            altActive = local.altActive,
            broadcastEnabled = local.broadcastEnabled,
            showBroadcastConfirm = local.showBroadcastConfirm,
            showCommandPalette = local.showCommandPalette,
            showTerminalSearch = local.showTerminalSearch,
            terminalSearchMatches = local.terminalSearchMatches,
            showCopyOutputDialog = local.showCopyOutputDialog,
            copyOutputText = local.copyOutputText,
            copyOutputUrls = local.copyOutputUrls,
            pendingSnippetConfirm = local.pendingSnippetConfirm,
            pendingStartupCommand = local.pendingStartupCommand,
            tabOptionsTarget = selectedWorkspace?.tabs?.firstOrNull { it.id == local.tabOptionsTargetId },
            editingServer = local.editingServer,
            serverPickerTargetPaneId = local.serverPickerTargetPaneId,
            pendingCredentialPrompt = local.pendingCredentialPrompt,
            showTunnelsDialog = local.showTunnelsDialog,
            showLogsDialog = local.showLogsDialog,
            showHostStatsDialog = local.showHostStatsDialog,
            hostStatsLoading = local.hostStatsLoading,
            hostStatsOutput = local.hostStatsOutput,
            supportsCloudflared = connectorRegistry.availableConnectors().any { it.id == "cloudflared" },
            importStatusMessage = local.importStatusMessage,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = WorkspaceUiState(),
    )

    init {
        viewModelScope.launch {
            uiState
                .map { state ->
                    if (!state.broadcastEnabled) {
                        emptySet()
                    } else {
                        val ws = state.workspace
                        val tab = ws?.tabs?.firstOrNull { it.id == ws.activeTabId } ?: ws?.tabs?.firstOrNull()
                        tab?.let { PaneTreeOps.collectPaneIds(it.rootPane).toSet() }.orEmpty()
                    }
                }
                .distinctUntilChanged()
                .collect { targets ->
                    coordinator.setBroadcastTargets(targets)
                }
        }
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
            if (snippetRepository.observeSnippets().first().isEmpty()) {
                listOf(
                    CommandSnippet("s1", "Docker PS", "docker ps", "Docker"),
                    CommandSnippet("s2", "Disk Usage", "df -h", "System"),
                    CommandSnippet("s3", "Memory Usage", "free -h", "System"),
                    CommandSnippet("s4", "Restart Nginx", "sudo systemctl restart nginx", "Services", requiresConfirmation = true),
                ).forEach { snippetRepository.upsertSnippet(it) }
            }
        }
    }

    fun selectWorkspace(workspaceId: String) {
        localUi.update { it.copy(activeWorkspaceId = workspaceId) }
    }

    fun connectInFocusedPane(profile: SshConnectionProfile) {
        val targetPaneId = focusedPaneId() ?: return
        connectPaneToProfile(targetPaneId, profile)
    }

    fun selectTab(tabId: String) = updateWorkspace { ws ->
        ws.copy(activeTabId = tabId, updatedAt = System.currentTimeMillis())
    }

    fun openTabOptions(tabId: String) = localUi.update { it.copy(tabOptionsTargetId = tabId) }
    fun dismissTabOptions() = localUi.update { it.copy(tabOptionsTargetId = null) }

    fun renameTab(tabId: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        localUi.update { it.copy(tabOptionsTargetId = null) }
        updateWorkspace { ws ->
            ws.copy(
                tabs = ws.tabs.map { if (it.id == tabId) it.copy(name = trimmed) else it },
                updatedAt = System.currentTimeMillis(),
            )
        }
    }

    fun moveTab(tabId: String, delta: Int) {
        updateWorkspace { ws ->
            val idx = ws.tabs.indexOfFirst { it.id == tabId }
            if (idx == -1) return@updateWorkspace ws
            val targetIdx = (idx + delta).coerceIn(0, ws.tabs.lastIndex)
            if (idx == targetIdx) return@updateWorkspace ws
            val mutable = ws.tabs.toMutableList()
            val item = mutable.removeAt(idx)
            mutable.add(targetIdx, item)
            ws.copy(tabs = mutable, updatedAt = System.currentTimeMillis())
        }
    }

    fun confirmStartupCommand(execute: Boolean) {
        val pending = localUi.value.pendingStartupCommand ?: return
        localUi.update { it.copy(pendingStartupCommand = null) }
        if (execute) {
            val cmd = if (pending.command.endsWith("\n")) pending.command else "${pending.command}\n"
            coordinator.writeRawCommand(pending.paneId, cmd)
        }
    }

    fun stepTab(delta: Int) = updateWorkspace { ws ->
        if (ws.tabs.size <= 1) return@updateWorkspace ws
        val currentIdx = ws.tabs.indexOfFirst { it.id == ws.activeTabId }.coerceAtLeast(0)
        val nextIdx = (currentIdx + delta).mod(ws.tabs.size)
        ws.copy(activeTabId = ws.tabs[nextIdx].id, updatedAt = System.currentTimeMillis())
    }

    fun openTunnelsDialog() = localUi.update { it.copy(showTunnelsDialog = true) }
    fun dismissTunnelsDialog() = localUi.update { it.copy(showTunnelsDialog = false) }
    fun openLogsDialog() = localUi.update { it.copy(showLogsDialog = true, showCommandPalette = false) }
    fun dismissLogsDialog() = localUi.update { it.copy(showLogsDialog = false) }
    fun clearConnectionLogs() = ConnectionLogBuffer.clear()

    fun openHostStatsDialog() {
        localUi.update { it.copy(showHostStatsDialog = true, showCommandPalette = false, hostStatsOutput = null) }
        refreshHostStats()
    }

    fun refreshHostStats() {
        val focused = focusedPaneId() ?: return
        viewModelScope.launch {
            localUi.update { it.copy(hostStatsLoading = true) }
            val result = coordinator.fetchHostStats(focused)
            localUi.update {
                it.copy(
                    hostStatsLoading = false,
                    hostStatsOutput = result.getOrElse { e -> "Failed: ${e.message}" },
                )
            }
        }
    }

    fun dismissHostStatsDialog() = localUi.update { it.copy(showHostStatsDialog = false) }

    fun startLocalForward(localPort: Int, remoteHost: String, remotePort: Int) {
        val focused = focusedPaneId() ?: return
        coordinator.startLocalForward(focused, localPort, remoteHost, remotePort)
    }

    fun startRemoteForward(remotePort: Int, localHost: String, localPort: Int) {
        val focused = focusedPaneId() ?: return
        coordinator.startRemoteForward(focused, remotePort, localHost, localPort)
    }

    fun startDynamicForward(localPort: Int) {
        val focused = focusedPaneId() ?: return
        coordinator.startDynamicForward(focused, localPort)
    }

    fun stopForward(forwardId: String) {
        val focused = focusedPaneId() ?: return
        coordinator.stopForward(focused, forwardId)
    }

    fun savePortForwardPreset(mode: String, bindPort: Int, destHost: String, destPort: Int) {
        val focused = focusedPaneId() ?: return
        val serverId = activeTab()?.let { PaneTreeOps.findPane(it.rootPane, focused) }?.serverProfileId ?: return
        viewModelScope.launch {
            val server = serverRepository.getServer(serverId) ?: return@launch
            val settings = server.terminalSettings ?: id.my.baguse.termdock.domain.connection.TerminalSettings()
            val preset = id.my.baguse.termdock.domain.connection.PortForwardPreset(
                id = UUID.randomUUID().toString(),
                mode = mode,
                bindPort = bindPort,
                destHost = destHost,
                destPort = destPort,
            )
            serverRepository.upsertServer(
                server.copy(
                    terminalSettings = settings.copy(portForwardPresets = settings.portForwardPresets + preset),
                    updatedAt = System.currentTimeMillis(),
                ),
            )
        }
    }

    fun deletePortForwardPreset(presetId: String) {
        val focused = focusedPaneId() ?: return
        val serverId = activeTab()?.let { PaneTreeOps.findPane(it.rootPane, focused) }?.serverProfileId ?: return
        viewModelScope.launch {
            val server = serverRepository.getServer(serverId) ?: return@launch
            val settings = server.terminalSettings ?: return@launch
            serverRepository.upsertServer(
                server.copy(
                    terminalSettings = settings.copy(
                        portForwardPresets = settings.portForwardPresets.filterNot { it.id == presetId },
                    ),
                    updatedAt = System.currentTimeMillis(),
                ),
            )
        }
    }

    fun launchPortForwardPreset(preset: id.my.baguse.termdock.domain.connection.PortForwardPreset) {
        when (preset.mode) {
            "D" -> startDynamicForward(preset.bindPort)
            "R" -> startRemoteForward(preset.bindPort, preset.destHost, preset.destPort)
            else -> startLocalForward(preset.bindPort, preset.destHost, preset.destPort)
        }
    }

    fun closeActiveTab() {
        val activeId = uiState.value.workspace?.activeTabId ?: return
        closeTab(activeId)
    }

    fun openCommandPalette() = localUi.update { it.copy(showCommandPalette = true) }
    fun dismissCommandPalette() = localUi.update { it.copy(showCommandPalette = false) }

    fun openTerminalSearch() = localUi.update {
        it.copy(showTerminalSearch = true, showCommandPalette = false, terminalSearchMatches = emptyList())
    }

    fun dismissTerminalSearch() = localUi.update {
        it.copy(showTerminalSearch = false, terminalSearchMatches = emptyList())
    }

    fun searchFocusedTerminal(query: String, caseSensitive: Boolean) {
        val focused = focusedPaneId() ?: return
        terminalSearchJob?.cancel()
        terminalSearchJob = viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            val matches = coordinator.searchPane(focused, query, caseSensitive)
            localUi.update { it.copy(terminalSearchMatches = matches) }
        }
    }

    fun openCopyOutputDialog() {
        val focused = focusedPaneId() ?: return
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            val text = coordinator.getPaneTranscript(focused)
            val urls = coordinator.getPaneUrls(focused)
            localUi.update {
                it.copy(
                    showCopyOutputDialog = true,
                    showCommandPalette = false,
                    copyOutputText = text,
                    copyOutputUrls = urls,
                )
            }
        }
    }

    fun dismissCopyOutputDialog() {
        localUi.update { it.copy(showCopyOutputDialog = false) }
    }

    fun pasteText(text: String) {
        if (text.isEmpty()) return
        writeToFocusedOrBroadcast(text)
    }

    fun stepFocusedPane(delta: Int) {
        val tab = activeTab() ?: return
        val panes = PaneTreeOps.collectPaneIds(tab.rootPane)
        if (panes.size <= 1) return
        val idx = panes.indexOf(tab.focusedPaneId).takeIf { it >= 0 } ?: 0
        val nextIdx = (idx + delta).mod(panes.size)
        focusPane(panes[nextIdx])
    }

    fun requestBroadcastEnable() {
        if (localUi.value.broadcastEnabled) {
            disableBroadcast()
        } else {
            localUi.update { it.copy(showBroadcastConfirm = true, showCommandPalette = false) }
        }
    }

    fun confirmBroadcastEnable() {
        val tab = activeTab() ?: return
        val paneIds = PaneTreeOps.collectPaneIds(tab.rootPane).toSet()
        coordinator.setBroadcastTargets(paneIds)
        localUi.update { it.copy(broadcastEnabled = true, showBroadcastConfirm = false) }
    }

    fun dismissBroadcastConfirm() {
        localUi.update { it.copy(showBroadcastConfirm = false) }
    }

    fun disableBroadcast() {
        coordinator.setBroadcastTargets(emptySet())
        localUi.update { it.copy(broadcastEnabled = false, showBroadcastConfirm = false) }
    }

    fun runSnippet(snippet: CommandSnippet, confirmed: Boolean = false) {
        if (snippet.requiresConfirmation && !confirmed) {
            localUi.update { it.copy(pendingSnippetConfirm = snippet, showCommandPalette = false) }
            return
        }
        localUi.update { it.copy(pendingSnippetConfirm = null, showCommandPalette = false) }
        val payload = if (snippet.command.endsWith("\n")) snippet.command else "${snippet.command}\n"
        writeToFocusedOrBroadcast(payload)
    }

    fun insertSnippet(snippet: CommandSnippet) {
        writeToFocusedOrBroadcast(snippet.command)
    }

    private fun writeToFocusedOrBroadcast(payload: String) {
        val focused = focusedPaneId() ?: return
        if (localUi.value.broadcastEnabled) {
            val tab = activeTab() ?: return
            PaneTreeOps.collectPaneIds(tab.rootPane).forEach { id ->
                coordinator.writeRawCommand(id, payload)
            }
        } else {
            coordinator.writeRawCommand(focused, payload)
        }
    }

    fun dismissSnippetConfirm() {
        localUi.update { it.copy(pendingSnippetConfirm = null) }
    }

    fun saveSnippet(name: String, command: String, requiresConfirmation: Boolean) {
        viewModelScope.launch {
            snippetRepository.upsertSnippet(
                CommandSnippet(
                    id = UUID.randomUUID().toString(),
                    name = name.trim(),
                    command = command.trim(),
                    requiresConfirmation = requiresConfirmation,
                ),
            )
        }
    }

    fun deleteSnippet(id: String) {
        viewModelScope.launch {
            snippetRepository.deleteSnippet(id)
        }
    }

    private fun activeTab(): WorkspaceTab? {
        val ws = uiState.value.workspace ?: return null
        return ws.tabs.firstOrNull { it.id == ws.activeTabId } ?: ws.tabs.firstOrNull()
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

    fun connectPaneToLocalShell(paneId: String) {
        localUi.update { it.copy(serverPickerTargetPaneId = null) }
        updateActiveTab { tab ->
            tab.copy(
                rootPane = PaneTreeOps.updatePaneServer(tab.rootPane, paneId, null, "Local Shell"),
                focusedPaneId = paneId,
            )
        }
        coordinator.connectLocalShell(paneId, localHomeDir)
    }

    fun connectPaneToProfile(paneId: String, profile: SshConnectionProfile) {
        localUi.update { it.copy(serverPickerTargetPaneId = null) }
        viewModelScope.launch {
            val missingCredential = when (val auth = profile.authentication) {
                is AuthenticationConfig.Password -> credentialStore.getSecret(auth.credentialId) == null
                is AuthenticationConfig.PrivateKey -> credentialStore.getSecret(auth.keyId) == null
                is AuthenticationConfig.Agent -> false
            }
            if (missingCredential) {
                localUi.update {
                    it.copy(pendingCredentialPrompt = PendingCredentialPrompt(paneId = paneId, profile = profile))
                }
                return@launch
            }
            updateActiveTab { tab ->
                tab.copy(
                    rootPane = PaneTreeOps.updatePaneServer(tab.rootPane, paneId, profile.id, profile.name),
                    focusedPaneId = paneId,
                )
            }
            coordinator.connectPane(paneId, profile)
            val paneNode = activeTab()?.let { PaneTreeOps.findPane(it.rootPane, paneId) }
            val startup = paneNode?.startupCommand?.trim()?.ifEmpty { null }
                ?: profile.terminalSettings?.startupCommand?.trim()?.ifEmpty { null }
            if (startup != null) {
                viewModelScope.launch {
                    val settled = coordinator.paneStates
                        .map { it[paneId] }
                        .first { state ->
                            state is PaneConnectionState.Connected ||
                                state is PaneConnectionState.Failed ||
                                state is PaneConnectionState.Disconnected
                        }
                    if (settled is PaneConnectionState.Connected) {
                        localUi.update {
                            it.copy(pendingStartupCommand = PendingStartupCommand(paneId = paneId, command = startup))
                        }
                    }
                }
            }
        }
    }

    fun dismissCredentialPrompt() {
        localUi.update { it.copy(pendingCredentialPrompt = null) }
    }

    fun promptCredentialsForServer(paneId: String, profile: SshConnectionProfile) {
        localUi.update {
            it.copy(
                serverPickerTargetPaneId = null,
                pendingCredentialPrompt = PendingCredentialPrompt(paneId = paneId, profile = profile),
            )
        }
    }

    fun openEditServer(profile: SshConnectionProfile) {
        localUi.update { it.copy(editingServer = profile) }
    }

    fun dismissEditServer() {
        localUi.update { it.copy(editingServer = null) }
    }

    fun saveEditedServer(
        original: SshConnectionProfile,
        name: String,
        hostname: String,
        port: Int,
        username: String,
        password: String?,
        selectedKey: SshKeyMetadata?,
        transportConfig: TransportConfig,
        startupCommand: String? = original.terminalSettings?.startupCommand,
    ) {
        viewModelScope.launch {
            val trimmedHost = hostname.trim()
            val updatedAuth = when {
                selectedKey != null -> {
                    val oldAuth = original.authentication
                    if (oldAuth is AuthenticationConfig.Password) {
                        runCatching { credentialStore.deleteSecret(oldAuth.credentialId) }
                    }
                    AuthenticationConfig.PrivateKey(
                        keyId = selectedKey.credentialId,
                        passphraseCredentialId = selectedKey.passphraseCredentialId,
                    )
                }
                !password.isNullOrEmpty() -> {
                    val oldAuth = original.authentication
                    if (oldAuth is AuthenticationConfig.Password) {
                        runCatching { credentialStore.deleteSecret(oldAuth.credentialId) }
                    }
                    val credId = "cred-${UUID.randomUUID()}"
                    credentialStore.saveSecret(credId, password.toByteArray(Charsets.UTF_8))
                    AuthenticationConfig.Password(credentialId = credId)
                }
                else -> original.authentication
            }
            val resolvedTransport = when (transportConfig) {
                is TransportConfig.Cloudflared -> TransportConfig.Cloudflared(hostname = trimmedHost)
                else -> transportConfig
            }
            val updated = original.copy(
                name = name.trim().ifBlank { "${username.trim()}@$trimmedHost" },
                hostname = trimmedHost,
                port = port,
                username = username.trim().ifBlank { original.username },
                authentication = updatedAuth,
                transport = resolvedTransport,
                terminalSettings = (original.terminalSettings ?: id.my.baguse.termdock.domain.connection.TerminalSettings())
                    .copy(startupCommand = startupCommand?.trim()?.ifEmpty { null }),
                updatedAt = System.currentTimeMillis(),
            )
            serverRepository.upsertServer(updated)
            localUi.update { it.copy(editingServer = null) }
        }
    }

    fun submitCredentialsAndConnect(
        prompt: PendingCredentialPrompt,
        username: String,
        password: String,
        selectedKey: SshKeyMetadata?,
    ) {
        viewModelScope.launch {
            val updatedAuth = if (selectedKey != null) {
                AuthenticationConfig.PrivateKey(
                    keyId = selectedKey.credentialId,
                    passphraseCredentialId = selectedKey.passphraseCredentialId,
                )
            } else {
                val credId = "cred-${UUID.randomUUID()}"
                credentialStore.saveSecret(credId, password.toByteArray(Charsets.UTF_8))
                AuthenticationConfig.Password(credentialId = credId)
            }
            val updatedProfile = prompt.profile.copy(
                username = username.trim().ifEmpty { prompt.profile.username },
                authentication = updatedAuth,
                updatedAt = System.currentTimeMillis(),
            )
            serverRepository.upsertServer(updatedProfile)
            localUi.update { it.copy(pendingCredentialPrompt = null) }
            updateActiveTab { tab ->
                tab.copy(
                    rootPane = PaneTreeOps.updatePaneServer(
                        tab.rootPane,
                        prompt.paneId,
                        updatedProfile.id,
                        updatedProfile.name,
                    ),
                    focusedPaneId = prompt.paneId,
                )
            }
            coordinator.connectPane(prompt.paneId, updatedProfile)
        }
    }

    fun createAndConnectServer(
        paneId: String,
        name: String,
        hostname: String,
        port: Int,
        username: String,
        password: String,
        selectedKey: SshKeyMetadata? = null,
        transportConfig: TransportConfig = TransportConfig.Direct,
    ) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val trimmedHost = hostname.trim()
            val auth = if (selectedKey != null) {
                AuthenticationConfig.PrivateKey(
                    keyId = selectedKey.credentialId,
                    passphraseCredentialId = selectedKey.passphraseCredentialId,
                )
            } else {
                val credId = "cred-${UUID.randomUUID()}"
                credentialStore.saveSecret(credId, password.toByteArray(Charsets.UTF_8))
                AuthenticationConfig.Password(credentialId = credId)
            }
            val resolvedTransport = when (transportConfig) {
                is TransportConfig.Cloudflared -> TransportConfig.Cloudflared(hostname = trimmedHost)
                else -> transportConfig
            }
            val profile = SshConnectionProfile(
                id = UUID.randomUUID().toString(),
                name = name.ifBlank { "$username@$trimmedHost" },
                hostname = trimmedHost,
                port = port,
                username = username.trim(),
                authentication = auth,
                transport = resolvedTransport,
                createdAt = now,
                updatedAt = now,
            )
            serverRepository.upsertServer(profile)
            connectPaneToProfile(paneId, profile)
        }
    }

    fun importSshKey(
        name: String,
        privateKeyPem: String,
        passphrase: String?,
    ) {
        viewModelScope.launch {
            val keyCredId = "key-${UUID.randomUUID()}"
            credentialStore.saveSecret(keyCredId, privateKeyPem.toByteArray(Charsets.UTF_8))
            val passCredId = if (!passphrase.isNullOrEmpty()) {
                "pass-${UUID.randomUUID()}".also { id ->
                    credentialStore.saveSecret(id, passphrase.toByteArray(Charsets.UTF_8))
                }
            } else {
                null
            }
            val algorithm = when {
                privateKeyPem.contains("OPENSSH PRIVATE KEY") -> "OpenSSH"
                privateKeyPem.contains("RSA PRIVATE KEY") -> "RSA"
                privateKeyPem.contains("EC PRIVATE KEY") -> "ECDSA"
                else -> "PrivateKey"
            }
            sshKeyRepository.upsertKey(
                SshKeyMetadata(
                    id = UUID.randomUUID().toString(),
                    name = name.ifBlank { "Imported Key" },
                    algorithm = algorithm,
                    credentialId = keyCredId,
                    passphraseCredentialId = passCredId,
                    createdAt = System.currentTimeMillis(),
                ),
            )
        }
    }

    fun importOpenSshConfig(configText: String) {
        viewModelScope.launch {
            val availableIds = connectorRegistry.availableConnectors().map { it.id }.toSet()
            val result = OpenSshConfigParser.parse(configText, availableIds)
            val now = System.currentTimeMillis()
            result.hosts.forEach { host ->
                val placeholderCred = "cred-${UUID.randomUUID()}"
                serverRepository.upsertServer(
                    SshConnectionProfile(
                        id = UUID.randomUUID().toString(),
                        name = host.hostAlias,
                        hostname = host.hostname,
                        port = host.port,
                        username = host.username,
                        authentication = AuthenticationConfig.Password(credentialId = placeholderCred),
                        transport = host.transport,
                        connectTimeoutMs = host.connectTimeoutMs,
                        keepAliveIntervalSeconds = host.keepAliveIntervalSeconds,
                        createdAt = now,
                        updatedAt = now,
                    ),
                )
            }
            val warningCount = result.globalWarnings.size + result.hosts.sumOf { it.warnings.size }
            val identityFiles = result.hosts.mapNotNull { it.identityFile }.distinct()
            val keyHint = if (identityFiles.isNotEmpty()) {
                " Referenced keys: ${identityFiles.joinToString()} (import via + Import Private Key)."
            } else {
                ""
            }
            localUi.update {
                it.copy(
                    importStatusMessage = "Imported ${result.hosts.size} host(s) with $warningCount warning(s).$keyHint",
                )
            }
        }
    }

    fun disconnectPane(paneId: String) {
        coordinator.disconnectPane(paneId)
    }

    fun cancelConnecting(paneId: String) {
        coordinator.cancelConnect(paneId)
    }

    fun deleteServer(profile: SshConnectionProfile) {
        viewModelScope.launch {
            if (profile.authentication is AuthenticationConfig.Password) {
                credentialStore.deleteSecret((profile.authentication as AuthenticationConfig.Password).credentialId)
            }
            serverRepository.deleteServer(profile.id)
            if (localUi.value.editingServer?.id == profile.id) {
                localUi.update { it.copy(editingServer = null) }
            }
        }
    }

    fun toggleCtrl() {
        val focused = focusedPaneId() ?: return
        val next = !localUi.value.ctrlActive
        localUi.update { it.copy(ctrlActive = next) }
        coordinator.setCtrlArmed(focused, next)
    }

    fun toggleAlt() {
        val focused = focusedPaneId() ?: return
        val next = !localUi.value.altActive
        localUi.update { it.copy(altActive = next) }
        coordinator.setAltArmed(focused, next)
    }

    fun sendAccessoryKey(key: TerminalKey) {
        val focused = focusedPaneId() ?: return
        val local = localUi.value
        coordinator.sendKey(focused, key, TerminalModifiers(ctrl = local.ctrlActive, alt = local.altActive))
        if (local.ctrlActive || local.altActive) {
            localUi.update { it.copy(ctrlActive = false, altActive = false) }
            coordinator.setCtrlArmed(focused, false)
            coordinator.setAltArmed(focused, false)
        }
    }

    fun sendCtrlChar(ch: Char) {
        val focused = focusedPaneId() ?: return
        coordinator.sendCtrlChar(focused, ch)
        localUi.update { it.copy(ctrlActive = false, altActive = false) }
        coordinator.setCtrlArmed(focused, false)
        coordinator.setAltArmed(focused, false)
    }

    fun sendAccessoryText(text: String) {
        val focused = focusedPaneId() ?: return
        coordinator.writeRawCommand(focused, text)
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
        val activeId = localUi.value.activeWorkspaceId ?: uiState.value.workspace?.id
        viewModelScope.launch {
            workspaceMutex.lock()
            try {
                val current = (activeId?.let { workspaceRepository.getWorkspace(it) })
                    ?: uiState.value.workspace
                    ?: return@launch
                val updated = transform(current)
                if (updated != current) {
                    workspaceRepository.upsertWorkspace(updated)
                }
            } finally {
                workspaceMutex.unlock()
            }
        }
    }
}
