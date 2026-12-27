package com.baguse.sshworkspace

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.baguse.sshworkspace.core.designsystem.SshWorkspaceTheme
import com.baguse.sshworkspace.domain.connection.ConnectorRegistry
import com.baguse.sshworkspace.poc.DirectSshPocViewModel
import com.baguse.sshworkspace.poc.DirectSshUiState
import com.baguse.sshworkspace.terminal.api.TerminalKey
import com.baguse.sshworkspace.terminal.renderer.WorkspaceTerminalView
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel

class MainActivity : ComponentActivity() {
    private val connectorRegistry: ConnectorRegistry by inject()
    private val hostTrustBridge: HostTrustBridge by inject()
    private val pocViewModel: DirectSshPocViewModel by viewModel()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SshWorkspaceTheme(darkTheme = true) {
                val uiState by pocViewModel.uiState.collectAsState()

                DisposableEffect(pocViewModel) {
                    hostTrustBridge.activeHandler.value = pocViewModel::requestHostTrust
                    onDispose {
                        hostTrustBridge.activeHandler.value = null
                    }
                }

                DirectSshPocScreen(
                    edition = BuildConfig.FLAVOR,
                    connectors = connectorRegistry.availableConnectors().map { it.displayName },
                    state = uiState,
                    viewModel = pocViewModel,
                )
            }
        }
    }
}

@Composable
private fun DirectSshPocScreen(
    edition: String,
    connectors: List<String>,
    state: DirectSshUiState,
    viewModel: DirectSshPocViewModel,
) {
    state.unknownHostPrompt?.let { prompt ->
        AlertDialog(
            onDismissRequest = { prompt.decision.complete(false) },
            title = { Text("Verify SSH Host Key") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${prompt.hostname}:${prompt.port} (${prompt.algorithm})")
                    Text(
                        text = prompt.fingerprint,
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Text("Trust this host key for future connections?")
                }
            },
            confirmButton = {
                Button(onClick = { prompt.decision.complete(true) }) {
                    Text("Trust")
                }
            },
            dismissButton = {
                TextButton(onClick = { prompt.decision.complete(false) }) {
                    Text("Reject")
                }
            },
        )
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
    ) { innerPadding ->
        if (state.isConnected) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${state.username}@${state.hostname}:${state.port}",
                        style = MaterialTheme.typography.labelMedium,
                    )
                    OutlinedButton(onClick = viewModel::disconnect) {
                        Text("Disconnect")
                    }
                }
                WorkspaceTerminalView(
                    adapter = viewModel.terminalAdapter,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
                TerminalAccessoryBar(
                    ctrlActive = state.ctrlActive,
                    altActive = state.altActive,
                    onToggleCtrl = viewModel::toggleCtrl,
                    onToggleAlt = viewModel::toggleAlt,
                    onKey = viewModel::sendAccessoryKey,
                    onCtrlC = { viewModel.sendCtrlChar('c') },
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "SSH Workspace PoC ($edition)",
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(
                    text = "Connectors: ${connectors.joinToString()}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = state.hostname,
                        onValueChange = viewModel::onHostnameChange,
                        label = { Text("Host") },
                        singleLine = true,
                        modifier = Modifier.weight(3f),
                    )
                    OutlinedTextField(
                        value = state.port,
                        onValueChange = viewModel::onPortChange,
                        label = { Text("Port") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(
                    value = state.username,
                    onValueChange = viewModel::onUsernameChange,
                    label = { Text("Username") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = state.password,
                    onValueChange = viewModel::onPasswordChange,
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                state.errorMessage?.let { error ->
                    Text(
                        text = error,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Button(
                    onClick = viewModel::connect,
                    enabled = !state.isConnecting,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (state.isConnecting) {
                        CircularProgressIndicator(modifier = Modifier.height(18.dp))
                    } else {
                        Text("Connect (Direct TCP)")
                    }
                }
            }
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
