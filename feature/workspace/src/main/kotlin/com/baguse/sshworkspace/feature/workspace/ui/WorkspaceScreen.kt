package com.baguse.sshworkspace.feature.workspace.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.baguse.sshworkspace.domain.connection.SshConnectionProfile
import com.baguse.sshworkspace.domain.workspace.PaneTreeOps
import com.baguse.sshworkspace.domain.workspace.SplitDirection
import com.baguse.sshworkspace.domain.workspace.WorkspaceTab
import com.baguse.sshworkspace.feature.workspace.WorkspaceViewModel
import com.baguse.sshworkspace.terminal.api.TerminalKey

@Composable
fun WorkspaceScreen(
    edition: String,
    viewModel: WorkspaceViewModel,
) {
    val state by viewModel.uiState.collectAsState()
    val workspace = state.workspace
    val activeTab = workspace?.tabs?.firstOrNull { it.id == workspace.activeTabId }
        ?: workspace?.tabs?.firstOrNull()

    state.serverPickerTargetPaneId?.let { targetPaneId ->
        ServerPickerDialog(
            servers = state.servers,
            supportsCloudflared = state.supportsCloudflared,
            onSelectServer = { profile -> viewModel.connectPaneToProfile(targetPaneId, profile) },
            onCreateAndConnect = { name, host, port, user, pass, useCloudflared ->
                viewModel.createAndConnectServer(targetPaneId, name, host, port, user, pass, useCloudflared)
            },
            onDismiss = viewModel::dismissServerPicker,
        )
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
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
                    onCloseTab = viewModel::closeTab,
                    onCreateTab = viewModel::createTab,
                    onSplitHorizontal = { viewModel.splitFocusedPane(SplitDirection.HORIZONTAL) },
                    onSplitVertical = { viewModel.splitFocusedPane(SplitDirection.VERTICAL) },
                )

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
                        onFocusPane = viewModel::focusPane,
                        onResizeSplit = viewModel::updateSplitRatio,
                        onConnectClick = viewModel::openServerPicker,
                        onDisconnectClick = viewModel::disconnectPane,
                        onClosePaneClick = viewModel::closePane,
                    )
                }

                TerminalAccessoryBar(
                    ctrlActive = state.ctrlActive,
                    altActive = state.altActive,
                    onToggleCtrl = viewModel::toggleCtrl,
                    onToggleAlt = viewModel::toggleAlt,
                    onKey = viewModel::sendAccessoryKey,
                    onCtrlC = { viewModel.sendCtrlChar('c') },
                )
            }
        }
    }
}

@Composable
private fun WorkspaceTabBar(
    edition: String,
    tabs: List<WorkspaceTab>,
    activeTabId: String,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onCreateTab: () -> Unit,
    onSplitHorizontal: () -> Unit,
    onSplitVertical: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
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
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.clickable { onSelectTab(tab.id) },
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
                        Text(
                            text = "×",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.clickable { onCloseTab(tab.id) },
                        )
                    }
                }
            }
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.clickable(onClick = onCreateTab),
            ) {
                Text(
                    text = "+",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.small,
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
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.clickable(onClick = onSplitVertical),
            ) {
                Text(
                    text = "Split V",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                )
            }
            Text(
                text = edition,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
    }
}

@Composable
private fun TerminalAccessoryBar(
    ctrlActive: Boolean,
    altActive: Boolean,
    onToggleCtrl: () -> Unit,
    onToggleAlt: () -> Unit,
    onKey: (TerminalKey) -> Unit,
    onCtrlC: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        AccessoryChip("ESC", false) { onKey(TerminalKey.ESCAPE) }
        AccessoryChip("CTRL", ctrlActive, onToggleCtrl)
        AccessoryChip("ALT", altActive, onToggleAlt)
        AccessoryChip("TAB", false) { onKey(TerminalKey.TAB) }
        AccessoryChip("^C", false, onCtrlC)
        AccessoryChip("↑", false) { onKey(TerminalKey.ARROW_UP) }
        AccessoryChip("↓", false) { onKey(TerminalKey.ARROW_DOWN) }
        AccessoryChip("←", false) { onKey(TerminalKey.ARROW_LEFT) }
        AccessoryChip("→", false) { onKey(TerminalKey.ARROW_RIGHT) }
    }
}

@Composable
private fun AccessoryChip(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun ServerPickerDialog(
    servers: List<SshConnectionProfile>,
    supportsCloudflared: Boolean,
    onSelectServer: (SshConnectionProfile) -> Unit,
    onCreateAndConnect: (name: String, host: String, port: Int, user: String, pass: String, useCloudflared: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var host by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("22") }
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var useCloudflared by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Connect Server") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            Text(
                                text = "${server.name} (${server.username}@${server.hostname}:${server.port})",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }
                }
                Text("New Server", style = MaterialTheme.typography.titleMedium)
                if (supportsCloudflared) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AccessoryChip("Direct TCP", !useCloudflared) { useCloudflared = false }
                        AccessoryChip("Cloudflare Tunnel", useCloudflared) { useCloudflared = true }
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
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (host.isNotBlank() && user.isNotBlank()) {
                        onCreateAndConnect(name, host, port.toIntOrNull() ?: 22, user, password, useCloudflared)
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
