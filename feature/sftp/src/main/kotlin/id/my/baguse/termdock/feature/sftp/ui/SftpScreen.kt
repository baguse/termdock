package id.my.baguse.termdock.feature.sftp.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.my.baguse.termdock.feature.sftp.LocalFileItem
import id.my.baguse.termdock.feature.sftp.RemoteEditorState
import id.my.baguse.termdock.feature.sftp.SftpTransferItem
import id.my.baguse.termdock.feature.sftp.SftpViewModel
import id.my.baguse.termdock.feature.sftp.TransferDirection
import id.my.baguse.termdock.feature.sftp.TransferStatus
import id.my.baguse.termdock.ssh.api.RemoteFileEntry

@Composable
fun SftpScreen(
    viewModel: SftpViewModel,
    onBackToWorkspace: () -> Unit,
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val uploadPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.enqueueUploadUri(uri, context.contentResolver)
        }
    }
    var showMkdirDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<RemoteFileEntry?>(null) }
    var chmodTarget by remember { mutableStateOf<RemoteFileEntry?>(null) }

    if (showMkdirDialog) {
        SingleInputDialog(
            title = "Create Remote Directory",
            label = "Directory name",
            initialValue = "",
            onConfirm = {
                viewModel.createRemoteDirectory(it)
                showMkdirDialog = false
            },
            onDismiss = { showMkdirDialog = false },
        )
    }

    renameTarget?.let { target ->
        SingleInputDialog(
            title = "Rename ${target.name}",
            label = "New name",
            initialValue = target.name,
            onConfirm = {
                viewModel.renameRemote(target, it)
                renameTarget = null
            },
            onDismiss = { renameTarget = null },
        )
    }

    chmodTarget?.let { target ->
        SingleInputDialog(
            title = "Chmod ${target.name}",
            label = "Octal permissions (e.g. 644, 755)",
            initialValue = Integer.toOctalString(target.permissions and 0b111111111),
            onConfirm = {
                viewModel.chmodRemote(target, it)
                chmodTarget = null
            },
            onDismiss = { chmodTarget = null },
        )
    }

    state.editor?.let { editor ->
        RemoteFileEditorDialog(
            editor = editor,
            onContentChange = viewModel::updateEditorContent,
            onSave = { force -> viewModel.saveRemoteEditor(forceOverwrite = force) },
            onDismiss = viewModel::dismissEditor,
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
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "SFTP Dual-Pane",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (state.activeSessionId != null) {
                        SmallActionChip("Upload") { uploadPicker.launch(arrayOf("*/*")) }
                        SmallActionChip("Mkdir") { showMkdirDialog = true }
                        SmallActionChip("Refresh", viewModel::refreshRemote)
                    }
                    SmallActionChip("Workspace", onBackToWorkspace)
                }
            }

            state.errorMessage?.let { err ->
                Text(
                    text = err,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }

            if (state.availableSessions.isEmpty()) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "Connect an SSH session in Workspace first to browse SFTP.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = onBackToWorkspace,
                        modifier = Modifier.padding(top = 12.dp),
                    ) {
                        Text("Go to Workspace")
                    }
                }
            } else {
                var activeMobilePane by remember { mutableStateOf("remote") }
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    if (maxWidth >= 600.dp) {
                        Row(modifier = Modifier.fillMaxSize()) {
                            LocalPane(
                                path = state.localPath,
                                entries = state.localEntries,
                                onUp = viewModel::navigateLocalUp,
                                onOpenDir = { viewModel.navigateLocal(it.file) },
                                onUpload = viewModel::enqueueUpload,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .border(1.dp, MaterialTheme.colorScheme.outline),
                            )

                            RemotePane(
                                path = state.remotePath,
                                entries = state.remoteEntries,
                                isLoading = state.isLoadingRemote,
                                onUp = viewModel::navigateRemoteUp,
                                onOpenDir = { viewModel.navigateRemote(it.path) },
                                onDownload = viewModel::enqueueDownload,
                                onEdit = viewModel::openRemoteEditor,
                                onRename = { renameTarget = it },
                                onChmod = { chmodTarget = it },
                                onDelete = viewModel::deleteRemote,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .border(1.dp, MaterialTheme.colorScheme.outline),
                            )
                        }
                    } else {
                        Column(modifier = Modifier.fillMaxSize()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surface)
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Surface(
                                    color = if (activeMobilePane == "remote") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { activeMobilePane = "remote" },
                                ) {
                                    Text(
                                        text = "Remote",
                                        color = if (activeMobilePane == "remote") MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.padding(vertical = 8.dp, horizontal = 12.dp),
                                    )
                                }
                                Surface(
                                    color = if (activeMobilePane == "local") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { activeMobilePane = "local" },
                                ) {
                                    Text(
                                        text = "Local",
                                        color = if (activeMobilePane == "local") MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.padding(vertical = 8.dp, horizontal = 12.dp),
                                    )
                                }
                            }
                            if (activeMobilePane == "remote") {
                                RemotePane(
                                    path = state.remotePath,
                                    entries = state.remoteEntries,
                                    isLoading = state.isLoadingRemote,
                                    onUp = viewModel::navigateRemoteUp,
                                    onOpenDir = { viewModel.navigateRemote(it.path) },
                                    onDownload = viewModel::enqueueDownload,
                                    onEdit = viewModel::openRemoteEditor,
                                    onRename = { renameTarget = it },
                                    onChmod = { chmodTarget = it },
                                    onDelete = viewModel::deleteRemote,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                LocalPane(
                                    path = state.localPath,
                                    entries = state.localEntries,
                                    onUp = viewModel::navigateLocalUp,
                                    onOpenDir = { viewModel.navigateLocal(it.file) },
                                    onUpload = viewModel::enqueueUpload,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                }
            }

            if (state.transfers.isNotEmpty()) {
                TransferQueueBar(
                    transfers = state.transfers,
                    onCancel = viewModel::cancelTransfer,
                    onRetry = viewModel::retryTransfer,
                )
            }
        }
    }
}

@Composable
private fun LocalPane(
    path: String,
    entries: List<LocalFileItem>,
    onUp: () -> Unit,
    onOpenDir: (LocalFileItem) -> Unit,
    onUpload: (LocalFileItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        PaneHeader(title = "Local: $path", onUp = onUp)
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(entries, key = { it.file.absolutePath }) { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (item.isDirectory) onOpenDir(item)
                        }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (item.isDirectory) "${item.name}/" else item.name,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (!item.isDirectory) {
                        SmallActionChip("Up →") { onUpload(item) }
                    }
                }
            }
        }
    }
}

@Composable
private fun RemotePane(
    path: String,
    entries: List<RemoteFileEntry>,
    isLoading: Boolean,
    onUp: () -> Unit,
    onOpenDir: (RemoteFileEntry) -> Unit,
    onDownload: (RemoteFileEntry) -> Unit,
    onEdit: (RemoteFileEntry) -> Unit,
    onRename: (RemoteFileEntry) -> Unit,
    onChmod: (RemoteFileEntry) -> Unit,
    onDelete: (RemoteFileEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    var actionTarget by remember { mutableStateOf<RemoteFileEntry?>(null) }

    actionTarget?.let { entry ->
        AlertDialog(
            onDismissRequest = { actionTarget = null },
            title = { Text(entry.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Mode: ${Integer.toOctalString(entry.permissions and 0b111111111)} • ${entry.sizeBytes} B",
                        style = MaterialTheme.typography.labelMedium,
                    )
                    if (!entry.isDirectory) {
                        Button(
                            onClick = {
                                onDownload(entry)
                                actionTarget = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("← Download") }
                        Button(
                            onClick = {
                                onEdit(entry)
                                actionTarget = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Edit Text File") }
                    }
                    Button(
                        onClick = {
                            onRename(entry)
                            actionTarget = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Rename") }
                    Button(
                        onClick = {
                            onChmod(entry)
                            actionTarget = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Permissions (chmod)") }
                    Button(
                        onClick = {
                            onDelete(entry)
                            actionTarget = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Delete") }
                }
            },
            confirmButton = {
                TextButton(onClick = { actionTarget = null }) { Text("Close") }
            },
        )
    }

    Column(modifier = modifier) {
        PaneHeader(title = "Remote: $path", onUp = onUp)
        if (isLoading) {
            CircularProgressIndicator(modifier = Modifier.padding(16.dp))
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(entries, key = { it.path }) { entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (entry.isDirectory) onOpenDir(entry) else actionTarget = entry
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (entry.isDirectory) "${entry.name}/" else entry.name,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        SmallActionChip("•••") { actionTarget = entry }
                    }
                }
            }
        }
    }
}

@Composable
private fun PaneHeader(
    title: String,
    onUp: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        SmallActionChip("..", onUp)
    }
}

@Composable
private fun TransferQueueBar(
    transfers: List<SftpTransferItem>,
    onCancel: (String) -> Unit,
    onRetry: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 150.dp)
            .background(MaterialTheme.colorScheme.surface)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Transfer Queue", style = MaterialTheme.typography.labelMedium)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(transfers, key = { it.id }) { item ->
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val arrow = if (item.direction == TransferDirection.UPLOAD) "↑" else "↓"
                        Text(
                            text = "$arrow ${item.fileName} (${item.status})",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        when (item.status) {
                            TransferStatus.IN_PROGRESS, TransferStatus.QUEUED ->
                                SmallActionChip("Cancel") { onCancel(item.id) }
                            TransferStatus.FAILED, TransferStatus.CANCELLED ->
                                SmallActionChip("Retry") { onRetry(item.id) }
                            TransferStatus.COMPLETED -> Unit
                        }
                    }
                    if (item.totalBytes > 0L && item.status == TransferStatus.IN_PROGRESS) {
                        LinearProgressIndicator(
                            progress = { (item.bytesTransferred.toFloat() / item.totalBytes.toFloat()).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RemoteFileEditorDialog(
    editor: RemoteEditorState,
    onContentChange: (String) -> Unit,
    onSave: (forceOverwrite: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit: ${editor.fileName}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (editor.hasConflict) {
                    Text(
                        text = "Conflict: remote file was modified since opening. Overwrite anyway?",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                editor.errorMessage?.let { err ->
                    Text(err, color = MaterialTheme.colorScheme.error)
                }
                OutlinedTextField(
                    value = editor.content,
                    onValueChange = onContentChange,
                    minLines = 6,
                    maxLines = 12,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(editor.hasConflict) },
                enabled = !editor.isSaving,
            ) {
                Text(if (editor.hasConflict) "Force Overwrite" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun SingleInputDialog(
    title: String,
    label: String,
    initialValue: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(onClick = { onConfirm(text) }) { Text("Confirm") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun SmallActionChip(
    label: String,
    onClick: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}
