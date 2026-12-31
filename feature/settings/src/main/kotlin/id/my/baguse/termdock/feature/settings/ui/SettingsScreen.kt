package id.my.baguse.termdock.feature.settings.ui

import android.content.ClipData
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import id.my.baguse.termdock.core.common.ExtraKeysPreset
import id.my.baguse.termdock.core.common.TerminalColorTheme
import id.my.baguse.termdock.core.designsystem.PasswordOutlinedTextField
import id.my.baguse.termdock.domain.connection.SshKeyMetadata
import id.my.baguse.termdock.feature.settings.GeneratedKeyAlgorithm
import id.my.baguse.termdock.feature.settings.SettingsViewModel
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsState()
    val clipboard = LocalClipboard.current
    val clipboardScope = rememberCoroutineScope()
    val context = LocalContext.current
    var keyName by remember { mutableStateOf("") }
    var selectedAlgo by remember { mutableStateOf(GeneratedKeyAlgorithm.ED25519) }
    var pushTargetKey by remember { mutableStateOf<SshKeyMetadata?>(null) }
    var deleteKeyTarget by remember { mutableStateOf<SshKeyMetadata?>(null) }
    var pendingExportBytes by remember { mutableStateOf<ByteArray?>(null) }
    var showExportPassphraseDialog by remember { mutableStateOf(false) }
    var includeCredentialsInBackup by remember { mutableStateOf(true) }
    var pendingImportBytes by remember { mutableStateOf<ByteArray?>(null) }
    var backupPassphrase by remember { mutableStateOf("") }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        val data = pendingExportBytes
        pendingExportBytes = null
        if (uri != null && data != null) {
            clipboardScope.launch(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(data) }
                        ?: error("Unable to open backup destination")
                }.onFailure { e ->
                    viewModel.reportActionMessage("Backup export failed: ${e.message}")
                }
            }
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            clipboardScope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: error("Unable to read selected backup file")
                    }
                }
                result.onSuccess { bytes ->
                    backupPassphrase = ""
                    pendingImportBytes = bytes
                }.onFailure { e ->
                    viewModel.reportActionMessage("Backup import failed: ${e.message}")
                }
            }
        }
    }

    deleteKeyTarget?.let { key ->
        AlertDialog(
            onDismissRequest = { deleteKeyTarget = null },
            title = { Text("Delete SSH Key?") },
            text = {
                Text(
                    "Delete \"${key.name}\" (${key.algorithm}) from the keystore? Servers using this key will no longer be able to authenticate with it.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteKey(key)
                        deleteKeyTarget = null
                    },
                ) { Text("Delete") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { deleteKeyTarget = null }) { Text("Cancel") }
            },
        )
    }

    if (showExportPassphraseDialog) {
        AlertDialog(
            onDismissRequest = { showExportPassphraseDialog = false },
            title = { Text("Encrypt Backup") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PasswordOutlinedTextField(
                        value = backupPassphrase,
                        onValueChange = { backupPassphrase = it },
                        label = "Backup Passphrase",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable {
                            includeCredentialsInBackup = !includeCredentialsInBackup
                        },
                    ) {
                        Checkbox(
                            checked = includeCredentialsInBackup,
                            onCheckedChange = { includeCredentialsInBackup = it },
                        )
                        Text(
                            text = "Include SSH keys, passwords & known hosts",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val pass = backupPassphrase
                        val includeCreds = includeCredentialsInBackup
                        backupPassphrase = ""
                        showExportPassphraseDialog = false
                        viewModel.exportBackup(pass, includeCredentials = includeCreds) { bytes ->
                            pendingExportBytes = bytes
                            exportBackupLauncher.launch("termdock-backup.tdkb")
                        }
                    },
                    enabled = backupPassphrase.isNotEmpty(),
                ) { Text("Export") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { showExportPassphraseDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    pendingImportBytes?.let { bytesToImport ->
        AlertDialog(
            onDismissRequest = { pendingImportBytes = null },
            title = { Text("Decrypt & Restore Backup") },
            text = {
                PasswordOutlinedTextField(
                    value = backupPassphrase,
                    onValueChange = { backupPassphrase = it },
                    label = "Backup Passphrase",
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val pass = backupPassphrase
                        backupPassphrase = ""
                        pendingImportBytes = null
                        viewModel.importBackup(bytesToImport, pass)
                    },
                    enabled = backupPassphrase.isNotEmpty(),
                ) { Text("Restore") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { pendingImportBytes = null }) {
                    Text("Cancel")
                }
            },
        )
    }

    pushTargetKey?.let { keyToPush ->
        AlertDialog(
            onDismissRequest = { pushTargetKey = null },
            title = { Text("Push ${keyToPush.name} to Server") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.servers.isEmpty()) {
                        Text("No saved servers yet.", style = MaterialTheme.typography.bodyMedium)
                    } else {
                        Text(
                            text = "Appends the public key to ~/.ssh/authorized_keys:",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        state.servers.forEach { server ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewModel.pushKeyToServer(keyToPush, server)
                                        pushTargetKey = null
                                    },
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(server.name, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        text = "${server.username}@${server.hostname}:${server.port}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { pushTargetKey = null }) {
                    Text("Close")
                }
            },
        )
    }

    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Settings & Keys", style = MaterialTheme.typography.titleMedium)
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.clickable(onClick = onBack),
                ) {
                    Text(
                        text = "Back",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Text("Appearance & Terminal", style = MaterialTheme.typography.titleMedium)
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Dark Theme", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = state.preferences.darkTheme,
                            onCheckedChange = viewModel::setDarkTheme,
                        )
                    }
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Keep Screen On", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "Prevent screen sleep while Termdock is open",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = state.preferences.keepScreenOn,
                            onCheckedChange = viewModel::setKeepScreenOn,
                        )
                    }
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Haptic Keypress Feedback", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "Vibrate on accessory & macro key taps",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = state.preferences.hapticKeyFeedback,
                            onCheckedChange = viewModel::setHapticKeyFeedback,
                        )
                    }
                }
                item {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Terminal Font Size: ${state.preferences.fontSizeSp.roundToInt()} sp",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Slider(
                            value = state.preferences.fontSizeSp,
                            onValueChange = viewModel::setFontSizeSp,
                            valueRange = 10f..22f,
                        )
                    }
                }
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("Terminal Color Theme", style = MaterialTheme.typography.bodyMedium)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TerminalColorTheme.entries.forEach { preset ->
                                val selected = state.preferences.terminalThemeId == preset.id
                                Surface(
                                    color = Color(preset.backgroundArgb),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .border(
                                            width = if (selected) 2.dp else 1.dp,
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                            shape = RoundedCornerShape(8.dp),
                                        )
                                        .clickable { viewModel.setTerminalThemeId(preset.id) },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(10.dp)
                                                .clip(CircleShape)
                                                .background(Color(preset.accentArgb)),
                                        )
                                        Text(
                                            text = preset.displayName,
                                            color = Color(preset.foregroundArgb),
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("Extra-Keys Layout", style = MaterialTheme.typography.bodyMedium)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ExtraKeysPreset.entries.forEach { preset ->
                                val selected = state.preferences.extraKeysPreset == preset.id
                                id.my.baguse.termdock.core.designsystem.TermdockChip(
                                    label = preset.label,
                                    active = selected,
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                    onClick = { viewModel.setExtraKeysPreset(preset.id) },
                                )
                            }
                        }
                    }
                }

                item {
                    HorizontalDivider()
                    Text("Encrypted Backup & Restore", style = MaterialTheme.typography.titleMedium)
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                backupPassphrase = ""
                                showExportPassphraseDialog = true
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Export Backup")
                        }
                        OutlinedButton(
                            onClick = { importBackupLauncher.launch(arrayOf("*/*")) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Import Backup")
                        }
                    }
                }

                item {
                    Text("Security", style = MaterialTheme.typography.titleMedium)
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Biometric App Lock", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "Require fingerprint or device PIN on launch",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = state.preferences.biometricLockEnabled,
                            onCheckedChange = viewModel::setBiometricLockEnabled,
                        )
                    }
                }

                item {
                    Text("Generate SSH Key Pair", style = MaterialTheme.typography.titleMedium)
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = keyName,
                            onValueChange = { keyName = it },
                            label = { Text("Key Name (e.g. Homelab Ed25519)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GeneratedKeyAlgorithm.entries.forEach { algo ->
                                val selected = algo == selectedAlgo
                                Surface(
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.clickable { selectedAlgo = algo },
                                ) {
                                    Text(
                                        text = algo.label,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                        Button(
                            onClick = {
                                viewModel.generateKey(keyName, selectedAlgo)
                                keyName = ""
                            },
                            enabled = !state.isGeneratingKey,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (state.isGeneratingKey) "Generating..." else "Generate Key Pair")
                        }
                    }
                }

                state.lastGeneratedPublicKey?.let { pubKey ->
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text("Public Key (add to ~/.ssh/authorized_keys)", style = MaterialTheme.typography.labelMedium)
                                Text(pubKey, style = MaterialTheme.typography.labelMedium)
                                OutlinedButton(
                                    onClick = {
                                        clipboardScope.launch {
                                            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("SSH Public Key", pubKey)))
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("Copy Public Key")
                                }
                            }
                        }
                    }
                }

                state.keyActionMessage?.let { msg ->
                    item {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }

                item {
                    Text("Stored SSH Keys (${state.keys.size})", style = MaterialTheme.typography.titleMedium)
                }

                items(state.keys, key = { it.id }) { key ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(key.name, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        text = key.algorithm,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Surface(
                                    color = MaterialTheme.colorScheme.surface,
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.clickable { deleteKeyTarget = key },
                                ) {
                                    Text(
                                        text = "Delete",
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        viewModel.copyAndShowPublicKey(key) { pub ->
                                            clipboardScope.launch {
                                                clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("SSH Public Key", pub)))
                                            }
                                        }
                                    },
                                ) {
                                    Text("Copy Pub")
                                }
                                OutlinedButton(
                                    onClick = { pushTargetKey = key },
                                    enabled = !state.isPushingKey,
                                ) {
                                    Text(if (state.isPushingKey) "Pushing..." else "Push to Server")
                                }
                            }
                        }
                    }
                }

                item {
                    HorizontalDivider()
                    Text("Trusted SSH Hosts (${state.knownHosts.size})", style = MaterialTheme.typography.titleMedium)
                }

                if (state.knownHosts.isEmpty()) {
                    item {
                        Text(
                            text = "No trusted SSH host fingerprints stored yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    items(state.knownHosts, key = { "${it.hostname}:${it.port}" }) { host ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${host.hostname}:${host.port}", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        text = "${host.algorithm} · ${host.fingerprint}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Surface(
                                    color = MaterialTheme.colorScheme.surface,
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.clickable { viewModel.removeKnownHost(host) },
                                ) {
                                    Text(
                                        text = "Remove",
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
