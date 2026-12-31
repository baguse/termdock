package id.my.baguse.termdock.feature.workspace.ui

import android.content.ClipData
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import id.my.baguse.termdock.core.common.ConnectionLogBuffer
import id.my.baguse.termdock.core.designsystem.PasswordOutlinedTextField
import id.my.baguse.termdock.domain.connection.SshConnectionProfile
import id.my.baguse.termdock.domain.connection.SshKeyMetadata
import id.my.baguse.termdock.domain.connection.TransportConfig
import id.my.baguse.termdock.domain.workspace.CommandSnippet
import id.my.baguse.termdock.domain.workspace.PaneTreeOps
import id.my.baguse.termdock.domain.workspace.SplitDirection
import id.my.baguse.termdock.domain.workspace.WorkspaceTab
import id.my.baguse.termdock.feature.workspace.OpenSshDocumentContract
import id.my.baguse.termdock.feature.workspace.PendingCredentialPrompt
import id.my.baguse.termdock.feature.workspace.TermuxDetector
import id.my.baguse.termdock.feature.workspace.WorkspaceViewModel
import id.my.baguse.termdock.ssh.api.ActivePortForward
import id.my.baguse.termdock.terminal.api.TerminalKey

@Composable
fun WorkspaceScreen(
    edition: String,
    viewModel: WorkspaceViewModel,
    fontSizeSp: Float = 13f,
    darkTheme: Boolean = true,
    terminalBgColor: Color = if (darkTheme) Color(0xFF0D1117) else Color(0xFFF6F8FA),
    terminalFgColor: Color = if (darkTheme) Color(0xFFE6EDF3) else Color(0xFF1F2328),
    extraKeysPreset: String = "DEFAULT",
    hapticKeyFeedback: Boolean = false,
    onFontSizeChange: (Float) -> Unit = {},
    onOpenHome: () -> Unit = {},
    onOpenFiles: () -> Unit = {},
) {
    val state by viewModel.uiState.collectAsState()
    val workspace = state.workspace
    val activeTab = workspace?.tabs?.firstOrNull { it.id == workspace.activeTabId }
        ?: workspace?.tabs?.firstOrNull()

    state.serverPickerTargetPaneId?.let { targetPaneId ->
        ServerPickerDialog(
            servers = state.servers,
            sshKeys = state.sshKeys,
            supportsCloudflared = state.supportsCloudflared,
            importStatusMessage = state.importStatusMessage,
            onSelectServer = { profile -> viewModel.connectPaneToProfile(targetPaneId, profile) },
            onConnectLocalShell = { viewModel.connectPaneToLocalShell(targetPaneId) },
            onEditServer = viewModel::openEditServer,
            onEditServerCredentials = { profile -> viewModel.promptCredentialsForServer(targetPaneId, profile) },
            onCreateAndConnect = { name, host, port, user, pass, key, transport ->
                viewModel.createAndConnectServer(targetPaneId, name, host, port, user, pass, key, transport)
            },
            onImportKey = viewModel::importSshKey,
            onImportConfig = viewModel::importOpenSshConfig,
            onDismiss = viewModel::dismissServerPicker,
        )
    }

    state.editingServer?.let { server ->
        EditServerDialog(
            server = server,
            allServers = state.servers,
            sshKeys = state.sshKeys,
            supportsCloudflared = state.supportsCloudflared,
            onSave = { name, host, port, user, pass, key, transport ->
                viewModel.saveEditedServer(server, name, host, port, user, pass, key, transport)
            },
            onDelete = { viewModel.deleteServer(server) },
            onDismiss = viewModel::dismissEditServer,
        )
    }

    val focusedPaneId = activeTab?.focusedPaneId
        ?: activeTab?.let { PaneTreeOps.collectPaneIds(it.rootPane).firstOrNull() }

    state.pendingCredentialPrompt?.let { prompt ->
        CredentialPromptDialog(
            prompt = prompt,
            sshKeys = state.sshKeys,
            onSubmit = { user, pass, key -> viewModel.submitCredentialsAndConnect(prompt, user, pass, key) },
            onDismiss = viewModel::dismissCredentialPrompt,
        )
    }

    if (state.showTunnelsDialog) {
        TunnelsDialog(
            forwards = focusedPaneId?.let { state.activeForwards[it] }.orEmpty(),
            onStartLocalForward = viewModel::startLocalForward,
            onStartRemoteForward = viewModel::startRemoteForward,
            onStartDynamicForward = viewModel::startDynamicForward,
            onStopForward = viewModel::stopForward,
            onDismiss = viewModel::dismissTunnelsDialog,
        )
    }

    if (state.showBroadcastConfirm) {
        AlertDialog(
            onDismissRequest = viewModel::dismissBroadcastConfirm,
            title = { Text("Enable Broadcast Input?") },
            text = {
                Text("Keystrokes will be sent to ALL connected panes in the active tab. Use with caution on production servers.")
            },
            confirmButton = {
                Button(onClick = viewModel::confirmBroadcastEnable) { Text("Enable") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissBroadcastConfirm) { Text("Cancel") }
            },
        )
    }

    state.pendingSnippetConfirm?.let { snippet ->
        AlertDialog(
            onDismissRequest = viewModel::dismissSnippetConfirm,
            title = { Text("Confirm Command") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(snippet.name, style = MaterialTheme.typography.titleMedium)
                    Text(snippet.command, style = MaterialTheme.typography.labelMedium)
                }
            },
            confirmButton = {
                Button(onClick = { viewModel.runSnippet(snippet, confirmed = true) }) { Text("Execute") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissSnippetConfirm) { Text("Cancel") }
            },
        )
    }

    state.pendingStartupCommand?.let { pending ->
        AlertDialog(
            onDismissRequest = { viewModel.confirmStartupCommand(false) },
            title = { Text("Run Startup Command?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Execute configured startup command on this pane?")
                    Text(pending.command, style = MaterialTheme.typography.labelMedium)
                }
            },
            confirmButton = {
                Button(onClick = { viewModel.confirmStartupCommand(true) }) { Text("Run") }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.confirmStartupCommand(false) }) { Text("Skip") }
            },
        )
    }

    if (state.showTerminalSearch) {
        TerminalSearchDialog(
            matches = state.terminalSearchMatches,
            onSearch = viewModel::searchFocusedTerminal,
            onDismiss = viewModel::dismissTerminalSearch,
        )
    }

    if (state.showCopyOutputDialog) {
        CopyOutputDialog(
            text = state.copyOutputText,
            urls = state.copyOutputUrls,
            onDismiss = viewModel::dismissCopyOutputDialog,
        )
    }

    if (state.showLogsDialog) {
        ConnectionLogDialog(
            onClear = viewModel::clearConnectionLogs,
            onDismiss = viewModel::dismissLogsDialog,
        )
    }

    state.tabOptionsTarget?.let { tab ->
        TabOptionsDialog(
            tab = tab,
            onRename = { newName -> viewModel.renameTab(tab.id, newName) },
            onMoveLeft = { viewModel.moveTab(tab.id, -1) },
            onMoveRight = { viewModel.moveTab(tab.id, 1) },
            onDismiss = viewModel::dismissTabOptions,
        )
    }

    if (state.showCommandPalette) {
        CommandPaletteDialog(
            snippets = state.snippets,
            broadcastEnabled = state.broadcastEnabled,
            onNewTab = { viewModel.dismissCommandPalette(); viewModel.createTab() },
            onSplitH = { viewModel.dismissCommandPalette(); viewModel.splitFocusedPane(SplitDirection.HORIZONTAL) },
            onSplitV = { viewModel.dismissCommandPalette(); viewModel.splitFocusedPane(SplitDirection.VERTICAL) },
            onOpenTunnels = { viewModel.dismissCommandPalette(); viewModel.openTunnelsDialog() },
            onOpenFiles = { viewModel.dismissCommandPalette(); onOpenFiles() },
            onSearchTerminal = viewModel::openTerminalSearch,
            onCopyOutput = viewModel::openCopyOutputDialog,
            onOpenLogs = viewModel::openLogsDialog,
            onToggleBroadcast = viewModel::requestBroadcastEnable,
            onRunSnippet = { viewModel.runSnippet(it) },
            onSaveSnippet = viewModel::saveSnippet,
            onDeleteSnippet = viewModel::deleteSnippet,
            onDismiss = viewModel::dismissCommandPalette,
        )
    }

    val clipboard = LocalClipboard.current
    val clipboardScope = rememberCoroutineScope()

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.isCtrlPressed) {
                    when {
                        event.isShiftPressed && event.key == Key.T -> {
                            viewModel.createTab()
                            true
                        }
                        event.isShiftPressed && event.key == Key.W -> {
                            viewModel.closeActiveTab()
                            true
                        }
                        event.isShiftPressed && event.key == Key.D -> {
                            viewModel.splitFocusedPane(SplitDirection.HORIZONTAL)
                            true
                        }
                        event.isShiftPressed && event.key == Key.E -> {
                            viewModel.splitFocusedPane(SplitDirection.VERTICAL)
                            true
                        }
                        event.isShiftPressed && event.key == Key.P -> {
                            viewModel.openCommandPalette()
                            true
                        }
                        event.isShiftPressed && event.key == Key.F -> {
                            viewModel.openTerminalSearch()
                            true
                        }
                        event.isShiftPressed && event.key == Key.C -> {
                            viewModel.openCopyOutputDialog()
                            true
                        }
                        event.isShiftPressed && event.key == Key.V -> {
                            clipboardScope.launch {
                                val data = clipboard.getClipEntry()?.clipData
                                val text = if (data != null && data.itemCount > 0) {
                                    data.getItemAt(0)?.text?.toString()
                                } else {
                                    null
                                }
                                if (text != null) viewModel.pasteText(text)
                            }
                            true
                        }
                        !event.isShiftPressed && (event.key == Key.Equals || event.key == Key.Plus) -> {
                            onFontSizeChange((fontSizeSp + 1f).coerceIn(10f, 22f))
                            true
                        }
                        !event.isShiftPressed && event.key == Key.Minus -> {
                            onFontSizeChange((fontSizeSp - 1f).coerceIn(10f, 22f))
                            true
                        }
                        !event.isShiftPressed && event.key == Key.Zero -> {
                            onFontSizeChange(13f)
                            true
                        }
                        event.isShiftPressed && event.key == Key.Tab -> {
                            viewModel.stepTab(-1)
                            true
                        }
                        !event.isShiftPressed && event.key == Key.Tab -> {
                            viewModel.stepTab(1)
                            true
                        }
                        else -> false
                    }
                } else if (event.type == KeyEventType.KeyDown && event.isAltPressed && !event.isCtrlPressed) {
                    when (event.key) {
                        Key.DirectionLeft -> {
                            viewModel.stepFocusedPane(-1)
                            true
                        }
                        Key.DirectionRight -> {
                            viewModel.stepFocusedPane(1)
                            true
                        }
                        else -> false
                    }
                } else {
                    false
                }
            },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (workspace != null && activeTab != null) {
                WorkspaceTabBar(
                    edition = edition,
                    tabs = workspace.tabs,
                    activeTabId = activeTab.id,
                    onSelectTab = viewModel::selectTab,
                    onTabOptions = viewModel::openTabOptions,
                    onCloseTab = viewModel::closeTab,
                    onCreateTab = viewModel::createTab,
                    onSplitHorizontal = { viewModel.splitFocusedPane(SplitDirection.HORIZONTAL) },
                    onSplitVertical = { viewModel.splitFocusedPane(SplitDirection.VERTICAL) },
                    onOpenTunnels = viewModel::openTunnelsDialog,
                    onOpenHome = onOpenHome,
                    onOpenFiles = onOpenFiles,
                    onOpenLogs = viewModel::openLogsDialog,
                    onOpenPalette = viewModel::openCommandPalette,
                    fontSizeSp = fontSizeSp,
                    onFontSizeChange = onFontSizeChange,
                )

                if (state.broadcastEnabled) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.error)
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "BROADCAST INPUT ACTIVE — typing sends to all panes",
                            color = MaterialTheme.colorScheme.onError,
                            style = MaterialTheme.typography.labelMedium,
                        )
                        Text(
                            text = "Disable",
                            color = MaterialTheme.colorScheme.onError,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.clickable(onClick = viewModel::disableBroadcast),
                        )
                    }
                }

                val paneCount = PaneTreeOps.collectPaneIds(activeTab.rootPane).size
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    PaneTreeView(
                        node = activeTab.rootPane,
                        focusedPaneId = activeTab.focusedPaneId,
                        paneStates = state.paneStates,
                        coordinator = viewModel.coordinator,
                        canClosePane = paneCount > 1,
                        fontSizeSp = fontSizeSp,
                        darkTheme = darkTheme,
                        terminalBgColor = terminalBgColor,
                        terminalFgColor = terminalFgColor,
                        onFocusPane = viewModel::focusPane,
                        onResizeSplit = viewModel::updateSplitRatio,
                        onConnectClick = viewModel::openServerPicker,
                        onCancelConnectClick = viewModel::cancelConnecting,
                        onDisconnectClick = viewModel::disconnectPane,
                        onClosePaneClick = viewModel::closePane,
                        onViewLogsClick = viewModel::openLogsDialog,
                    )
                }

                TerminalAccessoryBar(
                    ctrlActive = state.ctrlActive,
                    altActive = state.altActive,
                    extraKeysPreset = extraKeysPreset,
                    hapticKeyFeedback = hapticKeyFeedback,
                    snippets = state.snippets,
                    onToggleCtrl = viewModel::toggleCtrl,
                    onToggleAlt = viewModel::toggleAlt,
                    onKey = viewModel::sendAccessoryKey,
                    onCtrlC = { viewModel.sendCtrlChar('c') },
                    onText = viewModel::sendAccessoryText,
                    onCopyOutput = viewModel::openCopyOutputDialog,
                    onPaste = {
                        clipboardScope.launch {
                            val data = clipboard.getClipEntry()?.clipData
                            val text = if (data != null && data.itemCount > 0) {
                                data.getItemAt(0)?.text?.toString()
                            } else {
                                null
                            }
                            if (text != null) viewModel.pasteText(text)
                        }
                    },
                    onRunSnippet = { viewModel.runSnippet(it) },
                    onInsertSnippet = viewModel::insertSnippet,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WorkspaceTabBar(
    edition: String,
    tabs: List<WorkspaceTab>,
    activeTabId: String,
    onSelectTab: (String) -> Unit,
    onTabOptions: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onCreateTab: () -> Unit,
    onSplitHorizontal: () -> Unit,
    onSplitVertical: () -> Unit,
    onOpenTunnels: () -> Unit,
    onOpenHome: () -> Unit,
    onOpenFiles: () -> Unit,
    onOpenLogs: () -> Unit,
    onOpenPalette: () -> Unit,
    fontSizeSp: Float,
    onFontSizeChange: (Float) -> Unit,
) {
    var showOverflow by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEach { tab ->
                    val selected = tab.id == activeTabId
                    Surface(
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(8.dp),
                        border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.combinedClickable(
                            onClick = { onSelectTab(tab.id) },
                            onLongClick = { onTabOptions(tab.id) },
                        ),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = tab.name,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            )
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close tab",
                                tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .size(14.dp)
                                    .clickable { onCloseTab(tab.id) },
                            )
                        }
                    }
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.clickable(onClick = onCreateTab),
                ) {
                    Text(
                        text = "+",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.clickable(onClick = onSplitHorizontal),
            ) {
                Text(
                    text = "Split H",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                )
            }
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.clickable(onClick = onOpenPalette),
            ) {
                Text(
                    text = "Cmd",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                )
            }
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.clickable(onClick = onOpenHome),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Home,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "Home",
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
            Box {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.clickable { showOverflow = true },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "More workspace actions",
                        modifier = Modifier
                            .padding(horizontal = 6.dp, vertical = 5.dp)
                            .size(16.dp),
                    )
                }
                DropdownMenu(
                    expanded = showOverflow,
                    onDismissRequest = { showOverflow = false },
                ) {
                    DropdownMenuItem(
                        text = { Text("Split Vertically") },
                        onClick = { showOverflow = false; onSplitVertical() },
                    )
                    DropdownMenuItem(
                        text = { Text("Port Forwarding (-L / -R / -D)") },
                        onClick = { showOverflow = false; onOpenTunnels() },
                    )
                    DropdownMenuItem(
                        text = { Text("SFTP Files") },
                        leadingIcon = { Icon(Icons.Rounded.Folder, contentDescription = null) },
                        onClick = { showOverflow = false; onOpenFiles() },
                    )
                    DropdownMenuItem(
                        text = { Text("Connection Logs") },
                        onClick = { showOverflow = false; onOpenLogs() },
                    )
                    DropdownMenuItem(
                        text = { Text("Zoom In Font (Ctrl+=)") },
                        onClick = { showOverflow = false; onFontSizeChange((fontSizeSp + 1f).coerceIn(10f, 22f)) },
                    )
                    DropdownMenuItem(
                        text = { Text("Zoom Out Font (Ctrl+-)") },
                        onClick = { showOverflow = false; onFontSizeChange((fontSizeSp - 1f).coerceIn(10f, 22f)) },
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text("Edition: $edition") },
                        enabled = false,
                        onClick = {},
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TerminalAccessoryBar(
    ctrlActive: Boolean,
    altActive: Boolean,
    extraKeysPreset: String,
    hapticKeyFeedback: Boolean,
    snippets: List<CommandSnippet>,
    onToggleCtrl: () -> Unit,
    onToggleAlt: () -> Unit,
    onKey: (TerminalKey) -> Unit,
    onCtrlC: () -> Unit,
    onText: (String) -> Unit,
    onCopyOutput: () -> Unit,
    onPaste: () -> Unit,
    onRunSnippet: (CommandSnippet) -> Unit,
    onInsertSnippet: (CommandSnippet) -> Unit,
) {
    var showSnippets by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val performHaptic = {
        if (hapticKeyFeedback) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    Column(modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
        if (showSnippets && snippets.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                snippets.forEach { snippet ->
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.combinedClickable(
                            onClick = { performHaptic(); onRunSnippet(snippet) },
                            onLongClick = { performHaptic(); onInsertSnippet(snippet) },
                        ),
                    ) {
                        Text(
                            text = snippet.name,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            AccessoryChip("ESC", false) { performHaptic(); onKey(TerminalKey.ESCAPE) }
            AccessoryChip("CTRL", ctrlActive) { performHaptic(); onToggleCtrl() }
            if (extraKeysPreset != "MINIMAL") {
                AccessoryChip("ALT", altActive) { performHaptic(); onToggleAlt() }
            }
            AccessoryChip("TAB", false) { performHaptic(); onKey(TerminalKey.TAB) }
            AccessoryChip("^C", false) { performHaptic(); onCtrlC() }
            AccessoryChip("↑", false) { performHaptic(); onKey(TerminalKey.ARROW_UP) }
            AccessoryChip("↓", false) { performHaptic(); onKey(TerminalKey.ARROW_DOWN) }
            AccessoryChip("←", false) { performHaptic(); onKey(TerminalKey.ARROW_LEFT) }
            AccessoryChip("→", false) { performHaptic(); onKey(TerminalKey.ARROW_RIGHT) }
            AccessoryChip("COPY", false) { performHaptic(); onCopyOutput() }
            AccessoryChip("PASTE", false) { performHaptic(); onPaste() }
            if (snippets.isNotEmpty()) {
                AccessoryChip("SNIPPETS", showSnippets) { performHaptic(); showSnippets = !showSnippets }
            }
            when (extraKeysPreset) {
                "CODING" -> {
                    listOf("~", "/", "-", "|", "{", "}", "[", "]", "(", ")", "=", "$").forEach { sym ->
                        AccessoryChip(sym, false) { performHaptic(); onText(sym) }
                    }
                }
                "SYSADMIN" -> {
                    listOf("|", "&&", ">", "~", "/", "-").forEach { sym ->
                        AccessoryChip(sym, false) { performHaptic(); onText(sym) }
                    }
                }
                "DEFAULT" -> {
                    listOf("/", "-", "|").forEach { sym ->
                        AccessoryChip(sym, false) { performHaptic(); onText(sym) }
                    }
                }
            }
            if (extraKeysPreset != "MINIMAL") {
                AccessoryChip("HOME", false) { performHaptic(); onKey(TerminalKey.HOME) }
                AccessoryChip("END", false) { performHaptic(); onKey(TerminalKey.END) }
                AccessoryChip("PGUP", false) { performHaptic(); onKey(TerminalKey.PAGE_UP) }
                AccessoryChip("PGDN", false) { performHaptic(); onKey(TerminalKey.PAGE_DOWN) }
            }
        }
    }
}

@Composable
private fun AccessoryChip(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val bg by animateColorAsState(
        targetValue = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        label = "chipBg",
    )
    val fg by animateColorAsState(
        targetValue = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        label = "chipFg",
    )
    Surface(
        color = bg,
        shape = RoundedCornerShape(6.dp),
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            color = fg,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun ServerPickerDialog(
    servers: List<SshConnectionProfile>,
    sshKeys: List<SshKeyMetadata>,
    supportsCloudflared: Boolean,
    importStatusMessage: String?,
    onSelectServer: (SshConnectionProfile) -> Unit,
    onConnectLocalShell: () -> Unit,
    onEditServer: (SshConnectionProfile) -> Unit,
    onEditServerCredentials: (SshConnectionProfile) -> Unit,
    onCreateAndConnect: (
        name: String,
        host: String,
        port: Int,
        user: String,
        pass: String,
        selectedKey: SshKeyMetadata?,
        transport: TransportConfig,
    ) -> Unit,
    onImportKey: (name: String, privateKeyPem: String, passphrase: String?) -> Unit,
    onImportConfig: (configText: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var host by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("22") }
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var transportMode by remember { mutableStateOf("direct") }
    var proxyHost by remember { mutableStateOf("") }
    var proxyPort by remember { mutableStateOf("1080") }
    var jumpProfileId by remember { mutableStateOf<String?>(null) }
    var useKeyAuth by remember { mutableStateOf(false) }
    var selectedKeyId by remember { mutableStateOf<String?>(null) }
    var showKeyImport by remember { mutableStateOf(false) }
    var keyName by remember { mutableStateOf("") }
    var keyPem by remember { mutableStateOf("") }
    var keyPassphrase by remember { mutableStateOf("") }
    var showConfigImport by remember { mutableStateOf(false) }
    var sshConfigText by remember { mutableStateOf("") }

    val context = LocalContext.current
    var termuxStatus by remember(context) {
        mutableStateOf(
            id.my.baguse.termdock.feature.workspace.TermuxEnvironmentStatus(
                isTermuxInstalled = false,
                hasDocumentsProvider = false,
            ),
        )
    }
    androidx.compose.runtime.LaunchedEffect(context) {
        termuxStatus = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            TermuxDetector.detect(context)
        }
    }
    val termuxInitialUri = remember(termuxStatus) {
        if (termuxStatus.hasDocumentsProvider) {
            runCatching { TermuxDetector.buildTermuxSshInitialUri() }.getOrNull()
        } else {
            null
        }
    }

    val ioScope = rememberCoroutineScope()
    val pickConfigLauncher = rememberLauncherForActivityResult(
        contract = OpenSshDocumentContract(termuxInitialUri),
    ) { uri ->
        if (uri != null) {
            ioScope.launch {
                val text = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    }.getOrNull()
                }
                if (text != null) {
                    sshConfigText = text
                    onImportConfig(text)
                    showConfigImport = false
                }
            }
        }
    }

    val pickKeyLauncher = rememberLauncherForActivityResult(
        contract = OpenSshDocumentContract(termuxInitialUri),
    ) { uri ->
        if (uri != null) {
            ioScope.launch {
                val pem = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    }.getOrNull()
                }
                if (pem != null) {
                    keyPem = pem
                    if (keyName.isBlank()) {
                        keyName = uri.lastPathSegment?.substringAfterLast('/') ?: "Termux Key"
                    }
                }
            }
        }
    }

    val selectedKey = sshKeys.firstOrNull { it.id == selectedKeyId } ?: sshKeys.firstOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Connect Server") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onConnectLocalShell,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Local Shell (PTY)")
                    }
                    if (termuxStatus.isTermuxInstalled) {
                        OutlinedButton(
                            onClick = {
                                name = "Termux Local"
                                host = "127.0.0.1"
                                port = "8022"
                                transportMode = "direct"
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Termux :8022")
                        }
                    }
                }
                if (servers.isNotEmpty()) {
                    Text("Saved Servers", style = MaterialTheme.typography.titleMedium)
                    servers.forEach { server ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectServer(server) },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "${server.name} (${server.username}@${server.hostname}:${server.port})",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = { onEditServer(server) }) {
                                    Text("Edit")
                                }
                                TextButton(onClick = { onEditServerCredentials(server) }) {
                                    Text("Key/Pass")
                                }
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("New Server", style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { showConfigImport = !showConfigImport }) {
                        Text(if (showConfigImport) "Hide Import" else "Import SSH Config")
                    }
                }

                if (showConfigImport) {
                    if (termuxStatus.isTermuxInstalled) {
                        Text(
                            text = if (termuxStatus.hasDocumentsProvider) {
                                "Termux detected: select Termux in the file picker to open ~/.ssh/config."
                            } else {
                                "Termux detected: grant/open Termux files via the system file picker or paste below."
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                    OutlinedButton(
                        onClick = { pickConfigLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            if (termuxStatus.isTermuxInstalled) "Pick ~/.ssh/config from Termux / Files"
                            else "Pick ~/.ssh/config File",
                        )
                    }
                    OutlinedTextField(
                        value = sshConfigText,
                        onValueChange = { sshConfigText = it },
                        label = { Text("Or paste ~/.ssh/config") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = {
                            if (sshConfigText.isNotBlank()) {
                                onImportConfig(sshConfigText)
                                showConfigImport = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Parse & Import Hosts")
                    }
                }
                importStatusMessage?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AccessoryChip("Direct TCP", transportMode == "direct") { transportMode = "direct" }
                    if (supportsCloudflared) {
                        AccessoryChip("Cloudflare", transportMode == "cloudflared") { transportMode = "cloudflared" }
                    }
                    AccessoryChip("SOCKS5", transportMode == "socks5") { transportMode = "socks5" }
                    AccessoryChip("HTTP", transportMode == "http") { transportMode = "http" }
                    if (servers.isNotEmpty()) {
                        AccessoryChip("Jump", transportMode == "jump") { transportMode = "jump" }
                    }
                }
                if (transportMode == "socks5" || transportMode == "http") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = proxyHost,
                            onValueChange = { proxyHost = it },
                            label = { Text("Proxy Host") },
                            singleLine = true,
                            modifier = Modifier.weight(3f),
                        )
                        OutlinedTextField(
                            value = proxyPort,
                            onValueChange = { proxyPort = it.filter(Char::isDigit) },
                            label = { Text("Port") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                    }
                } else if (transportMode == "jump" && servers.isNotEmpty()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        servers.forEach { jump ->
                            val selected = (jumpProfileId ?: servers.first().id) == jump.id
                            AccessoryChip("via ${jump.name}", selected) { jumpProfileId = jump.id }
                        }
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        label = { Text("Host") },
                        singleLine = true,
                        modifier = Modifier.weight(3f),
                    )
                    OutlinedTextField(
                        value = port,
                        onValueChange = { port = it.filter(Char::isDigit) },
                        label = { Text("Port") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(
                    value = user,
                    onValueChange = { user = it },
                    label = { Text("Username") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AccessoryChip("Password", !useKeyAuth) { useKeyAuth = false }
                    AccessoryChip("SSH Key", useKeyAuth) { useKeyAuth = true }
                }
                if (useKeyAuth) {
                    if (sshKeys.isNotEmpty()) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            sshKeys.forEach { key ->
                                AccessoryChip(
                                    label = "${key.name} (${key.algorithm})",
                                    active = key.id == selectedKey?.id,
                                ) { selectedKeyId = key.id }
                            }
                        }
                    }
                    TextButton(onClick = { showKeyImport = !showKeyImport }) {
                        Text(if (showKeyImport) "Hide Key Import" else "+ Import Private Key")
                    }
                    if (showKeyImport) {
                        OutlinedButton(
                            onClick = { pickKeyLauncher.launch(arrayOf("*/*")) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                if (termuxStatus.isTermuxInstalled) "Pick Key File from Termux / Files"
                                else "Pick Key File",
                            )
                        }
                        OutlinedTextField(
                            value = keyName,
                            onValueChange = { keyName = it },
                            label = { Text("Key Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = keyPem,
                            onValueChange = { keyPem = it },
                            label = { Text("Private Key PEM") },
                            minLines = 3,
                            maxLines = 5,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        PasswordOutlinedTextField(
                            value = keyPassphrase,
                            onValueChange = { keyPassphrase = it },
                            label = "Passphrase (optional)",
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            onClick = {
                                if (keyPem.isNotBlank()) {
                                    onImportKey(keyName, keyPem, keyPassphrase.ifEmpty { null })
                                    keyName = ""
                                    keyPem = ""
                                    keyPassphrase = ""
                                    showKeyImport = false
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Save Key to Keystore")
                        }
                    }
                } else {
                    PasswordOutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = "Password",
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (host.isNotBlank() && user.isNotBlank()) {
                        val transport = when (transportMode) {
                            "cloudflared" -> TransportConfig.Cloudflared(hostname = host.trim())
                            "socks5" -> TransportConfig.Socks5(
                                proxyHost = proxyHost.trim(),
                                proxyPort = proxyPort.toIntOrNull() ?: 1080,
                            )
                            "http" -> TransportConfig.HttpConnect(
                                proxyHost = proxyHost.trim(),
                                proxyPort = proxyPort.toIntOrNull() ?: 8080,
                            )
                            "jump" -> TransportConfig.JumpHost(
                                jumpProfileId = jumpProfileId ?: servers.firstOrNull()?.id.orEmpty(),
                            )
                            else -> TransportConfig.Direct
                        }
                        onCreateAndConnect(
                            name,
                            host,
                            port.toIntOrNull() ?: 22,
                            user,
                            password,
                            if (useKeyAuth) selectedKey else null,
                            transport,
                        )
                    }
                },
            ) {
                Text("Save & Connect")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun TunnelsDialog(
    forwards: List<ActivePortForward>,
    onStartLocalForward: (localPort: Int, remoteHost: String, remotePort: Int) -> Unit,
    onStartRemoteForward: (remotePort: Int, localHost: String, localPort: Int) -> Unit,
    onStartDynamicForward: (localPort: Int) -> Unit,
    onStopForward: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var mode by remember { mutableStateOf("L") }
    var port1 by remember { mutableStateOf("8080") }
    var destHost by remember { mutableStateOf("127.0.0.1") }
    var port2 by remember { mutableStateOf("3000") }
    val uriHandler = LocalUriHandler.current
    val localPortRegex = remember { Regex("""^L\s+(?:[\d.]+:)?(\d+)\b""") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Port Forwarding (-L / -R / -D)") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AccessoryChip("Local (-L)", mode == "L") { mode = "L" }
                    AccessoryChip("Remote (-R)", mode == "R") { mode = "R" }
                    AccessoryChip("Dynamic (-D)", mode == "D") { mode = "D"; port1 = "1080" }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(3000, 5173, 8000, 8080).forEach { p ->
                        AccessoryChip("+$p", false) {
                            onStartLocalForward(p, "127.0.0.1", p)
                        }
                    }
                    AccessoryChip("+SOCKS 1080", false) {
                        onStartDynamicForward(1080)
                    }
                }
                if (forwards.isEmpty()) {
                    Text(
                        text = "No active tunnels on the focused pane.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    forwards.forEach { fwd ->
                        val localPort = localPortRegex.find(fwd.description)?.groupValues?.getOrNull(1)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(fwd.description, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                            if (localPort != null) {
                                TextButton(onClick = {
                                    runCatching { uriHandler.openUri("http://127.0.0.1:$localPort") }
                                }) {
                                    Text("Open")
                                }
                            }
                            TextButton(onClick = { onStopForward(fwd.id) }) {
                                Text("Stop")
                            }
                        }
                    }
                }
                if (mode == "D") {
                    OutlinedTextField(
                        value = port1,
                        onValueChange = { port1 = it.filter(Char::isDigit) },
                        label = { Text("Local SOCKS5 Port") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = port1,
                            onValueChange = { port1 = it.filter(Char::isDigit) },
                            label = { Text(if (mode == "L") "Local" else "Remote") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = destHost,
                            onValueChange = { destHost = it },
                            label = { Text("Dest Host") },
                            singleLine = true,
                            modifier = Modifier.weight(2f),
                        )
                        OutlinedTextField(
                            value = port2,
                            onValueChange = { port2 = it.filter(Char::isDigit) },
                            label = { Text("Dest Port") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val p1 = port1.toIntOrNull() ?: return@Button
                    when (mode) {
                        "D" -> onStartDynamicForward(p1)
                        "R" -> port2.toIntOrNull()?.let { p2 ->
                            if (destHost.isNotBlank()) onStartRemoteForward(p1, destHost.trim(), p2)
                        }
                        else -> port2.toIntOrNull()?.let { p2 ->
                            if (destHost.isNotBlank()) onStartLocalForward(p1, destHost.trim(), p2)
                        }
                    }
                },
            ) {
                Text("Start Tunnel")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        },
    )
}

@Composable
private fun CommandPaletteDialog(
    snippets: List<CommandSnippet>,
    broadcastEnabled: Boolean,
    onNewTab: () -> Unit,
    onSplitH: () -> Unit,
    onSplitV: () -> Unit,
    onOpenTunnels: () -> Unit,
    onOpenFiles: () -> Unit,
    onSearchTerminal: () -> Unit,
    onCopyOutput: () -> Unit,
    onOpenLogs: () -> Unit,
    onToggleBroadcast: () -> Unit,
    onRunSnippet: (CommandSnippet) -> Unit,
    onSaveSnippet: (name: String, command: String, requiresConfirmation: Boolean) -> Unit,
    onDeleteSnippet: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var showNewSnippet by remember { mutableStateOf(false) }
    var snippetName by remember { mutableStateOf("") }
    var snippetCmd by remember { mutableStateOf("") }
    var requireConfirm by remember { mutableStateOf(false) }

    val actions = listOf(
        "New Tab (Ctrl+Shift+T)" to onNewTab,
        "Split Horizontally (Ctrl+Shift+D)" to onSplitH,
        "Split Vertically (Ctrl+Shift+E)" to onSplitV,
        "Open Port Forwarding Tunnels" to onOpenTunnels,
        "Open SFTP File Manager" to onOpenFiles,
        "Search Terminal (Ctrl+Shift+F)" to onSearchTerminal,
        "Copy Output & URLs (Ctrl+Shift+C)" to onCopyOutput,
        "Connection Logs" to onOpenLogs,
        (if (broadcastEnabled) "Disable Broadcast Input" else "Enable Broadcast Input") to onToggleBroadcast,
    ).filter { query.isBlank() || it.first.contains(query, ignoreCase = true) }

    val filteredSnippets = snippets.filter {
        query.isBlank() ||
            it.name.contains(query, ignoreCase = true) ||
            it.command.contains(query, ignoreCase = true)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Command Palette & Snippets") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Search actions or snippets...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                actions.forEach { (label, action) ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = action),
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Command Snippets", style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { showNewSnippet = !showNewSnippet }) {
                        Text(if (showNewSnippet) "Hide" else "+ New Snippet")
                    }
                }
                if (showNewSnippet) {
                    OutlinedTextField(
                        value = snippetName,
                        onValueChange = { snippetName = it },
                        label = { Text("Snippet Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = snippetCmd,
                        onValueChange = { snippetCmd = it },
                        label = { Text("Command") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { requireConfirm = !requireConfirm },
                    ) {
                        Checkbox(checked = requireConfirm, onCheckedChange = { requireConfirm = it })
                        Text("Require confirmation before running", style = MaterialTheme.typography.bodySmall)
                    }
                    Button(
                        onClick = {
                            if (snippetName.isNotBlank() && snippetCmd.isNotBlank()) {
                                onSaveSnippet(snippetName, snippetCmd, requireConfirm)
                                snippetName = ""
                                snippetCmd = ""
                                requireConfirm = false
                                showNewSnippet = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Save Snippet")
                    }
                }
                filteredSnippets.forEach { snippet ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onRunSnippet(snippet) },
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 10.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(snippet.name, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = snippet.command,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(onClick = { onDeleteSnippet(snippet.id) }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Delete snippet",
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

@Composable
private fun CredentialPromptDialog(
    prompt: PendingCredentialPrompt,
    sshKeys: List<SshKeyMetadata>,
    onSubmit: (username: String, password: String, selectedKey: SshKeyMetadata?) -> Unit,
    onDismiss: () -> Unit,
) {
    var username by remember(prompt.profile.id) { mutableStateOf(prompt.profile.username) }
    var useKey by remember { mutableStateOf(sshKeys.isNotEmpty()) }
    var selectedKeyId by remember { mutableStateOf(sshKeys.firstOrNull()?.id) }
    var password by remember { mutableStateOf("") }
    val selectedKey = sshKeys.firstOrNull { it.id == selectedKeyId } ?: sshKeys.firstOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Credentials for ${prompt.profile.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "${prompt.profile.hostname}:${prompt.profile.port}",
                    style = MaterialTheme.typography.labelMedium,
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AccessoryChip("Password", !useKey) { useKey = false }
                    if (sshKeys.isNotEmpty()) {
                        AccessoryChip("SSH Key", useKey) { useKey = true }
                    }
                }
                if (useKey && sshKeys.isNotEmpty()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        sshKeys.forEach { key ->
                            AccessoryChip(
                                label = "${key.name} (${key.algorithm})",
                                active = key.id == selectedKey?.id,
                            ) { selectedKeyId = key.id }
                        }
                    }
                } else {
                    PasswordOutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = "Password",
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSubmit(username, password, if (useKey) selectedKey else null)
                },
            ) {
                Text("Save & Connect")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun EditServerDialog(
    server: SshConnectionProfile,
    allServers: List<SshConnectionProfile>,
    sshKeys: List<SshKeyMetadata>,
    supportsCloudflared: Boolean,
    onSave: (
        name: String,
        host: String,
        port: Int,
        user: String,
        pass: String?,
        selectedKey: SshKeyMetadata?,
        transport: TransportConfig,
    ) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember(server.id) { mutableStateOf(server.name) }
    var host by remember(server.id) { mutableStateOf(server.hostname) }
    var port by remember(server.id) { mutableStateOf(server.port.toString()) }
    var user by remember(server.id) { mutableStateOf(server.username) }
    var password by remember(server.id) { mutableStateOf("") }
    var transportMode by remember(server.id) {
        mutableStateOf(
            when (server.transport) {
                is TransportConfig.Cloudflared -> "cloudflared"
                is TransportConfig.Socks5 -> "socks5"
                is TransportConfig.HttpConnect -> "http"
                is TransportConfig.JumpHost -> "jump"
                is TransportConfig.Direct -> "direct"
            },
        )
    }
    var proxyHost by remember(server.id) {
        mutableStateOf(
            when (val t = server.transport) {
                is TransportConfig.Socks5 -> t.proxyHost
                is TransportConfig.HttpConnect -> t.proxyHost
                else -> ""
            },
        )
    }
    var proxyPort by remember(server.id) {
        mutableStateOf(
            when (val t = server.transport) {
                is TransportConfig.Socks5 -> t.proxyPort.toString()
                is TransportConfig.HttpConnect -> t.proxyPort.toString()
                else -> "1080"
            },
        )
    }
    var jumpProfileId by remember(server.id) {
        mutableStateOf((server.transport as? TransportConfig.JumpHost)?.jumpProfileId)
    }
    var useKeyAuth by remember(server.id) {
        mutableStateOf(server.authentication is id.my.baguse.termdock.domain.connection.AuthenticationConfig.PrivateKey)
    }
    var selectedKeyId by remember(server.id) {
        val currentCred = (server.authentication as? id.my.baguse.termdock.domain.connection.AuthenticationConfig.PrivateKey)?.keyId
        mutableStateOf(sshKeys.firstOrNull { it.credentialId == currentCred }?.id ?: sshKeys.firstOrNull()?.id)
    }
    val selectedKey = sshKeys.firstOrNull { it.id == selectedKeyId } ?: sshKeys.firstOrNull()
    val jumpCandidates = allServers.filter { it.id != server.id }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Connection") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AccessoryChip("Direct TCP", transportMode == "direct") { transportMode = "direct" }
                    if (supportsCloudflared) {
                        AccessoryChip("Cloudflare", transportMode == "cloudflared") { transportMode = "cloudflared" }
                    }
                    AccessoryChip("SOCKS5", transportMode == "socks5") { transportMode = "socks5" }
                    AccessoryChip("HTTP", transportMode == "http") { transportMode = "http" }
                    if (jumpCandidates.isNotEmpty()) {
                        AccessoryChip("Jump", transportMode == "jump") { transportMode = "jump" }
                    }
                }
                if (transportMode == "socks5" || transportMode == "http") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = proxyHost,
                            onValueChange = { proxyHost = it },
                            label = { Text("Proxy Host") },
                            singleLine = true,
                            modifier = Modifier.weight(3f),
                        )
                        OutlinedTextField(
                            value = proxyPort,
                            onValueChange = { proxyPort = it.filter(Char::isDigit) },
                            label = { Text("Port") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                    }
                } else if (transportMode == "jump" && jumpCandidates.isNotEmpty()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        jumpCandidates.forEach { jump ->
                            val selected = (jumpProfileId ?: jumpCandidates.first().id) == jump.id
                            AccessoryChip("via ${jump.name}", selected) { jumpProfileId = jump.id }
                        }
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        label = { Text("Host") },
                        singleLine = true,
                        modifier = Modifier.weight(3f),
                    )
                    OutlinedTextField(
                        value = port,
                        onValueChange = { port = it.filter(Char::isDigit) },
                        label = { Text("Port") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(
                    value = user,
                    onValueChange = { user = it },
                    label = { Text("Username") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AccessoryChip("Password", !useKeyAuth) { useKeyAuth = false }
                    AccessoryChip("SSH Key", useKeyAuth) { useKeyAuth = true }
                }
                if (useKeyAuth) {
                    if (sshKeys.isEmpty()) {
                        Text(
                            text = "No SSH keys stored yet. Import or generate one first.",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            sshKeys.forEach { key ->
                                AccessoryChip(
                                    label = "${key.name} (${key.algorithm})",
                                    active = key.id == selectedKey?.id,
                                ) { selectedKeyId = key.id }
                            }
                        }
                    }
                } else {
                    PasswordOutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = "New Password (leave blank to keep)",
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (host.isNotBlank() && user.isNotBlank()) {
                        val transport = when (transportMode) {
                            "cloudflared" -> TransportConfig.Cloudflared(hostname = host.trim())
                            "socks5" -> TransportConfig.Socks5(
                                proxyHost = proxyHost.trim(),
                                proxyPort = proxyPort.toIntOrNull() ?: 1080,
                            )
                            "http" -> TransportConfig.HttpConnect(
                                proxyHost = proxyHost.trim(),
                                proxyPort = proxyPort.toIntOrNull() ?: 8080,
                            )
                            "jump" -> TransportConfig.JumpHost(
                                jumpProfileId = jumpProfileId ?: jumpCandidates.firstOrNull()?.id.orEmpty(),
                            )
                            else -> TransportConfig.Direct
                        }
                        onSave(
                            name,
                            host,
                            port.toIntOrNull() ?: 22,
                            user,
                            password.ifEmpty { null },
                            if (useKeyAuth) selectedKey else null,
                            transport,
                        )
                    }
                },
            ) { Text("Save") }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onDelete) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

@Composable
private fun TabOptionsDialog(
    tab: WorkspaceTab,
    onRename: (String) -> Unit,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember(tab.id) { mutableStateOf(tab.name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tab: ${tab.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Tab Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onMoveLeft, modifier = Modifier.weight(1f)) {
                        Text("← Move Left")
                    }
                    OutlinedButton(onClick = onMoveRight, modifier = Modifier.weight(1f)) {
                        Text("Move Right →")
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onRename(name) }) { Text("Rename") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

@Composable
private fun TerminalSearchDialog(
    matches: List<String>,
    onSearch: (query: String, caseSensitive: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var caseSensitive by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Search Terminal Buffer") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = {
                        query = it
                        onSearch(it, caseSensitive)
                    },
                    label = { Text("Search query") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                AccessoryChip("Case Sensitive", caseSensitive) {
                    caseSensitive = !caseSensitive
                    onSearch(query, caseSensitive)
                }
                Text(
                    text = "${matches.size} matching line(s)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                matches.takeLast(20).forEach { line ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = line,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(8.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

@Composable
private fun ConnectionLogDialog(
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    androidx.compose.runtime.LaunchedEffect(Unit) {
        ConnectionLogBuffer.sync()
    }
    val logs by ConnectionLogBuffer.logs.collectAsState()
    val clipboard = LocalClipboard.current
    val clipboardScope = rememberCoroutineScope()
    val context = LocalContext.current
    val formatted = remember(logs) {
        logs.joinToString("\n") { "[${it.timestamp}] ${it.tag}: ${it.message}" }
    }
    var exportStatus by remember { mutableStateOf<String?>(null) }
    val saveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        if (uri != null) {
            clipboardScope.launch {
                runCatching {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(formatted.toByteArray(Charsets.UTF_8))
                        }
                    }
                }.onSuccess {
                    exportStatus = "Saved ${logs.size} log entries."
                }.onFailure { e ->
                    exportStatus = "Export failed: ${e.message}"
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Connection Log (${logs.size})") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                exportStatus?.let { status ->
                    Text(
                        text = status,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (logs.isEmpty()) {
                    Text(
                        text = "No connection logs yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    logs.forEach { entry ->
                        Text(
                            text = "[${entry.timestamp}] ${entry.tag}: ${entry.message}",
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
        },
        confirmButton = {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                TextButton(
                    onClick = {
                        clipboardScope.launch {
                            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Termdock Logs", formatted)))
                        }
                    },
                    enabled = logs.isNotEmpty(),
                ) { Text("Copy") }
                TextButton(
                    onClick = { saveLauncher.launch("termdock-logs.log") },
                    enabled = logs.isNotEmpty(),
                ) { Text("Save") }
                TextButton(
                    onClick = {
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "Termdock Connection Logs")
                            putExtra(Intent.EXTRA_TEXT, formatted)
                        }
                        runCatching { context.startActivity(Intent.createChooser(shareIntent, "Share Logs")) }
                    },
                    enabled = logs.isNotEmpty(),
                ) { Text("Share") }
                TextButton(onClick = onClear, enabled = logs.isNotEmpty()) { Text("Clear") }
                Button(onClick = onDismiss) { Text("Close") }
            }
        },
    )
}

@Composable
private fun CopyOutputDialog(
    text: String,
    urls: List<String>,
    onDismiss: () -> Unit,
) {
    val clipboard = LocalClipboard.current
    val clipboardScope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    var exportStatus by remember { mutableStateOf<String?>(null) }
    val saveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        if (uri != null) {
            clipboardScope.launch {
                runCatching {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(text.toByteArray(Charsets.UTF_8))
                        }
                    }
                }.onSuccess {
                    exportStatus = "Transcript saved."
                }.onFailure { e ->
                    exportStatus = "Export failed: ${e.message}"
                }
            }
        }
    }
    val displayText = remember(text) {
        if (text.length > 16_000) text.takeLast(16_000) else text
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select / Copy Output & URLs") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                exportStatus?.let { status ->
                    Text(
                        text = status,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (urls.isNotEmpty()) {
                    Text("Detected URLs", style = MaterialTheme.typography.titleSmall)
                    urls.take(10).forEach { url ->
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { runCatching { uriHandler.openUri(url) } },
                        ) {
                            Text(
                                text = url,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(8.dp),
                            )
                        }
                    }
                    HorizontalDivider()
                }
                if (displayText.isBlank()) {
                    Text(
                        text = "No terminal output captured yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text("Long-press text below to select:", style = MaterialTheme.typography.labelMedium)
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        SelectionContainer {
                            Text(
                                text = displayText,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                TextButton(
                    onClick = {
                        clipboardScope.launch {
                            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Termdock Output", text)))
                        }
                    },
                    enabled = text.isNotBlank(),
                ) { Text("Copy All") }
                TextButton(
                    onClick = { saveLauncher.launch("termdock-transcript.txt") },
                    enabled = text.isNotBlank(),
                ) { Text("Save") }
                TextButton(
                    onClick = {
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "Termdock Terminal Transcript")
                            putExtra(Intent.EXTRA_TEXT, text)
                        }
                        runCatching { context.startActivity(Intent.createChooser(shareIntent, "Share Transcript")) }
                    },
                    enabled = text.isNotBlank(),
                ) { Text("Share") }
                Button(onClick = onDismiss) { Text("Close") }
            }
        },
    )
}
