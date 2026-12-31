package id.my.baguse.termdock.feature.workspace.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import id.my.baguse.termdock.core.designsystem.PasswordOutlinedTextField
import id.my.baguse.termdock.domain.connection.AuthenticationConfig
import id.my.baguse.termdock.domain.connection.SshConnectionProfile
import id.my.baguse.termdock.domain.connection.SshKeyMetadata
import id.my.baguse.termdock.domain.connection.TransportConfig
import id.my.baguse.termdock.feature.workspace.OpenSshDocumentContract
import id.my.baguse.termdock.feature.workspace.TermuxDetector
import id.my.baguse.termdock.feature.workspace.TermuxEnvironmentStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun TransportConfigSection(
    transportMode: String,
    onTransportModeChange: (String) -> Unit,
    supportsCloudflared: Boolean,
    jumpCandidates: List<SshConnectionProfile>,
    proxyHost: String,
    onProxyHostChange: (String) -> Unit,
    proxyPort: String,
    onProxyPortChange: (String) -> Unit,
    jumpProfileId: String?,
    onJumpProfileIdChange: (String) -> Unit,
) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        AccessoryChip("Direct TCP", transportMode == "direct") { onTransportModeChange("direct") }
        if (supportsCloudflared) {
            AccessoryChip("Cloudflare", transportMode == "cloudflared") { onTransportModeChange("cloudflared") }
        }
        AccessoryChip("SOCKS5", transportMode == "socks5") { onTransportModeChange("socks5") }
        AccessoryChip("HTTP", transportMode == "http") { onTransportModeChange("http") }
        if (jumpCandidates.isNotEmpty()) {
            AccessoryChip("Jump", transportMode == "jump") { onTransportModeChange("jump") }
        }
    }
    if (transportMode == "socks5" || transportMode == "http") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = proxyHost,
                onValueChange = onProxyHostChange,
                label = { Text("Proxy Host") },
                singleLine = true,
                modifier = Modifier.weight(3f),
            )
            OutlinedTextField(
                value = proxyPort,
                onValueChange = { onProxyPortChange(it.filter(Char::isDigit)) },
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
                AccessoryChip("via ${jump.name}", selected) { onJumpProfileIdChange(jump.id) }
            }
        }
    }
}

@Composable
private fun SshKeyPickerRow(
    sshKeys: List<SshKeyMetadata>,
    selectedKey: SshKeyMetadata?,
    onSelectKey: (String) -> Unit,
) {
    if (sshKeys.isEmpty()) return
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        sshKeys.forEach { key ->
            AccessoryChip(
                label = "${key.name} (${key.algorithm})",
                active = key.id == selectedKey?.id,
            ) { onSelectKey(key.id) }
        }
    }
}

private fun buildTransportConfig(
    transportMode: String,
    host: String,
    proxyHost: String,
    proxyPort: String,
    jumpProfileId: String?,
    jumpCandidates: List<SshConnectionProfile>,
): TransportConfig = when (transportMode) {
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

@Composable
internal fun ServerPickerDialog(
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
            TermuxEnvironmentStatus(
                isTermuxInstalled = false,
                hasDocumentsProvider = false,
            ),
        )
    }
    LaunchedEffect(context) {
        termuxStatus = withContext(Dispatchers.IO) {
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
                val text = withContext(Dispatchers.IO) {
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
                val pem = withContext(Dispatchers.IO) {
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

                TransportConfigSection(
                    transportMode = transportMode,
                    onTransportModeChange = { transportMode = it },
                    supportsCloudflared = supportsCloudflared,
                    jumpCandidates = servers,
                    proxyHost = proxyHost,
                    onProxyHostChange = { proxyHost = it },
                    proxyPort = proxyPort,
                    onProxyPortChange = { proxyPort = it },
                    jumpProfileId = jumpProfileId,
                    onJumpProfileIdChange = { jumpProfileId = it },
                )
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
                    SshKeyPickerRow(
                        sshKeys = sshKeys,
                        selectedKey = selectedKey,
                        onSelectKey = { selectedKeyId = it },
                    )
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
                        val transport = buildTransportConfig(
                            transportMode = transportMode,
                            host = host,
                            proxyHost = proxyHost,
                            proxyPort = proxyPort,
                            jumpProfileId = jumpProfileId,
                            jumpCandidates = servers,
                        )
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
internal fun EditServerDialog(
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
        startupCommand: String?,
    ) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember(server.id) { mutableStateOf(server.name) }
    var host by remember(server.id) { mutableStateOf(server.hostname) }
    var port by remember(server.id) { mutableStateOf(server.port.toString()) }
    var user by remember(server.id) { mutableStateOf(server.username) }
    var password by remember(server.id) { mutableStateOf("") }
    var startupCommand by remember(server.id) { mutableStateOf(server.terminalSettings?.startupCommand.orEmpty()) }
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
        mutableStateOf(server.authentication is AuthenticationConfig.PrivateKey)
    }
    var selectedKeyId by remember(server.id) {
        val currentCred = (server.authentication as? AuthenticationConfig.PrivateKey)?.keyId
        mutableStateOf(sshKeys.firstOrNull { it.credentialId == currentCred }?.id ?: sshKeys.firstOrNull()?.id)
    }
    val selectedKey = sshKeys.firstOrNull { it.id == selectedKeyId } ?: sshKeys.firstOrNull()
    val jumpCandidates = allServers.filter { it.id != server.id }
    var confirmDelete by remember(server.id) { mutableStateOf(false) }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete Connection?") },
            text = {
                Text(
                    "Delete \"${server.name}\" (${server.username}@${server.hostname}:${server.port}) and its stored password?",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmDelete = false
                        onDelete()
                    },
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            },
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Connection") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TransportConfigSection(
                    transportMode = transportMode,
                    onTransportModeChange = { transportMode = it },
                    supportsCloudflared = supportsCloudflared,
                    jumpCandidates = jumpCandidates,
                    proxyHost = proxyHost,
                    onProxyHostChange = { proxyHost = it },
                    proxyPort = proxyPort,
                    onProxyPortChange = { proxyPort = it },
                    jumpProfileId = jumpProfileId,
                    onJumpProfileIdChange = { jumpProfileId = it },
                )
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
                        SshKeyPickerRow(
                            sshKeys = sshKeys,
                            selectedKey = selectedKey,
                            onSelectKey = { selectedKeyId = it },
                        )
                    }
                } else {
                    PasswordOutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = "New Password (leave blank to keep)",
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                OutlinedTextField(
                    value = startupCommand,
                    onValueChange = { startupCommand = it },
                    label = { Text("Startup Command (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (host.isNotBlank() && user.isNotBlank()) {
                        val transport = buildTransportConfig(
                            transportMode = transportMode,
                            host = host,
                            proxyHost = proxyHost,
                            proxyPort = proxyPort,
                            jumpProfileId = jumpProfileId,
                            jumpCandidates = jumpCandidates,
                        )
                        onSave(
                            name,
                            host,
                            port.toIntOrNull() ?: 22,
                            user,
                            password.ifEmpty { null },
                            if (useKeyAuth) selectedKey else null,
                            transport,
                            startupCommand.trim().ifEmpty { null },
                        )
                    }
                },
            ) { Text("Save") }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { confirmDelete = true }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}
