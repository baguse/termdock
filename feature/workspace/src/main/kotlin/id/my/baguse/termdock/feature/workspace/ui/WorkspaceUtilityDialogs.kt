package id.my.baguse.termdock.feature.workspace.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import id.my.baguse.termdock.core.common.ConnectionLogBuffer
import id.my.baguse.termdock.core.designsystem.PasswordOutlinedTextField
import id.my.baguse.termdock.domain.connection.SshKeyMetadata
import id.my.baguse.termdock.domain.workspace.CommandSnippet
import id.my.baguse.termdock.domain.workspace.WorkspaceTab
import id.my.baguse.termdock.feature.workspace.PendingCredentialPrompt
import id.my.baguse.termdock.ssh.api.ActivePortForward
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun rememberTextExportLauncher(
    content: () -> String,
    successMessage: () -> String,
    onStatus: (String) -> Unit,
): ManagedActivityResultLauncher<String, android.net.Uri?> {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    return rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val bytes = content().toByteArray(Charsets.UTF_8)
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(bytes)
                        } ?: error("Unable to open output stream")
                    }
                }.onSuccess {
                    onStatus(successMessage())
                }.onFailure { e ->
                    onStatus("Export failed: ${e.message}")
                }
            }
        }
    }
}

private fun sharePlainText(
    context: Context,
    subject: String,
    text: String,
    chooserTitle: String,
) {
    val shareIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, text)
    }
    runCatching { context.startActivity(Intent.createChooser(shareIntent, chooserTitle)) }
}

@Composable
internal fun TunnelsDialog(
    forwards: List<ActivePortForward>,
    presets: List<id.my.baguse.termdock.domain.connection.PortForwardPreset> = emptyList(),
    canSavePreset: Boolean = false,
    onStartLocalForward: (localPort: Int, remoteHost: String, remotePort: Int) -> Unit,
    onStartRemoteForward: (remotePort: Int, localHost: String, localPort: Int) -> Unit,
    onStartDynamicForward: (localPort: Int) -> Unit,
    onSavePreset: (mode: String, bindPort: Int, destHost: String, destPort: Int) -> Unit = { _, _, _, _ -> },
    onDeletePreset: (String) -> Unit = {},
    onLaunchPreset: (id.my.baguse.termdock.domain.connection.PortForwardPreset) -> Unit = {},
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
                if (presets.isNotEmpty()) {
                    Text("Saved Presets", style = MaterialTheme.typography.titleSmall)
                    presets.forEach { preset ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = preset.label(),
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { onLaunchPreset(preset) }) { Text("Start") }
                            TextButton(onClick = { onDeletePreset(preset.id) }) { Text("Remove") }
                        }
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
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (canSavePreset) {
                    TextButton(
                        onClick = {
                            val p1 = port1.toIntOrNull() ?: return@TextButton
                            val p2 = port2.toIntOrNull() ?: 0
                            if (mode == "D" || (destHost.isNotBlank() && p2 > 0)) {
                                onSavePreset(mode, p1, destHost.trim(), p2)
                            }
                        },
                    ) { Text("Save Preset") }
                }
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
internal fun CommandPaletteDialog(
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
internal fun CredentialPromptDialog(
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
internal fun TabOptionsDialog(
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
internal fun TerminalSearchDialog(
    matches: List<String>,
    onSearch: (query: String, caseSensitive: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var caseSensitive by remember { mutableStateOf(false) }
    val recentMatches = remember(matches) { matches.takeLast(20) }
    var selectedIdx by remember(recentMatches) {
        mutableStateOf(if (recentMatches.isNotEmpty()) recentMatches.lastIndex else -1)
    }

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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AccessoryChip("Case Sensitive", caseSensitive) {
                        caseSensitive = !caseSensitive
                        onSearch(query, caseSensitive)
                    }
                    if (recentMatches.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            AccessoryChip("↑ Prev", false) {
                                selectedIdx = (selectedIdx - 1).coerceAtLeast(0)
                            }
                            AccessoryChip("↓ Next", false) {
                                selectedIdx = (selectedIdx + 1).coerceAtMost(recentMatches.lastIndex)
                            }
                        }
                    }
                }
                Text(
                    text = if (recentMatches.isEmpty()) {
                        "${matches.size} matching line(s)"
                    } else {
                        "${selectedIdx + 1}/${recentMatches.size} shown (${matches.size} total)"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                recentMatches.forEachIndexed { idx, line ->
                    val isSelected = idx == selectedIdx
                    Surface(
                        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedIdx = idx },
                    ) {
                        Text(
                            text = line,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ConnectionLogDialog(
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    LaunchedEffect(Unit) {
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
    val saveLauncher = rememberTextExportLauncher(
        content = { formatted },
        successMessage = { "Saved ${logs.size} log entries." },
        onStatus = { exportStatus = it },
    )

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
                        sharePlainText(context, "Termdock Connection Logs", formatted, "Share Logs")
                    },
                    enabled = logs.isNotEmpty(),
                ) { Text("Share") }
                TextButton(onClick = onClear, enabled = logs.isNotEmpty()) { Text("Clear") }
                Button(onClick = onDismiss) { Text("Close") }
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CopyOutputDialog(
    text: String,
    urls: List<String>,
    onDismiss: () -> Unit,
) {
    val clipboard = LocalClipboard.current
    val clipboardScope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    var exportStatus by remember { mutableStateOf<String?>(null) }
    val saveLauncher = rememberTextExportLauncher(
        content = { text },
        successMessage = { "Transcript saved." },
        onStatus = { exportStatus = it },
    )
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
                        sharePlainText(context, "Termdock Terminal Transcript", text, "Share Transcript")
                    },
                    enabled = text.isNotBlank(),
                ) { Text("Share") }
                Button(onClick = onDismiss) { Text("Close") }
            }
        },
    )
}

@Composable
internal fun HostStatsDialog(
    isLoading: Boolean,
    output: String?,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Host Live Stats") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (isLoading) {
                    Text(
                        text = "Querying host metrics...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (!output.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        SelectionContainer {
                            Text(
                                text = output,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onRefresh, enabled = !isLoading) { Text("Refresh") }
                Button(onClick = onDismiss) { Text("Close") }
            }
        },
    )
}
