package id.my.baguse.termdock.feature.sftp.ui

import android.content.ClipData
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.my.baguse.termdock.feature.sftp.LocalFileItem
import id.my.baguse.termdock.feature.sftp.RemoteEditorState
import id.my.baguse.termdock.feature.sftp.SftpSortField
import id.my.baguse.termdock.feature.sftp.SftpTransferItem
import id.my.baguse.termdock.feature.sftp.SftpViewModel
import id.my.baguse.termdock.feature.sftp.TransferDirection
import id.my.baguse.termdock.feature.sftp.TransferStatus
import id.my.baguse.termdock.ssh.api.RemoteFileEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun SftpScreen(
    viewModel: SftpViewModel,
    onBackToWorkspace: () -> Unit,
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()

    val uploadPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.enqueueUploadUri(uri, context.contentResolver)
        }
    }

    var exportLocalTarget by remember { mutableStateOf<File?>(null) }
    val exportLocalLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*"),
    ) { uri ->
        val src = exportLocalTarget
        exportLocalTarget = null
        if (uri != null && src != null && src.exists()) {
            scope.launch(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        src.inputStream().use { input -> input.copyTo(out) }
                    } ?: error("Unable to open destination file")
                }.onFailure { e ->
                    viewModel.reportError("Export failed: ${e.message}")
                }
            }
        }
    }

    var showMkdirDialog by remember { mutableStateOf(false) }
    var showNewFileDialog by remember { mutableStateOf(false) }
    var showGoToPathDialog by remember { mutableStateOf(false) }
    var showFilterBar by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<RemoteFileEntry?>(null) }
    var chmodTarget by remember { mutableStateOf<RemoteFileEntry?>(null) }
    var deleteRemoteTarget by remember { mutableStateOf<RemoteFileEntry?>(null) }
    var deleteBatchRemoteTargets by remember { mutableStateOf<List<RemoteFileEntry>>(emptyList()) }
    var deleteLocalTarget by remember { mutableStateOf<LocalFileItem?>(null) }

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

    if (showNewFileDialog) {
        SingleInputDialog(
            title = "Create Remote File",
            label = "File name (e.g. .env, notes.txt)",
            initialValue = "",
            onConfirm = {
                viewModel.createRemoteFile(it)
                showNewFileDialog = false
            },
            onDismiss = { showNewFileDialog = false },
        )
    }

    if (showGoToPathDialog) {
        SingleInputDialog(
            title = "Go to Remote Path",
            label = "Remote path (e.g. /var/log or ~)",
            initialValue = state.remotePath,
            onConfirm = {
                viewModel.navigateRemote(it)
                showGoToPathDialog = false
            },
            onDismiss = { showGoToPathDialog = false },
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

    deleteRemoteTarget?.let { target ->
        ConfirmDeleteDialog(
            title = "Delete Remote ${if (target.isDirectory) "Directory" else "File"}?",
            message = "Permanently delete ${target.path}?",
            onConfirm = {
                viewModel.deleteRemote(target)
                deleteRemoteTarget = null
            },
            onDismiss = { deleteRemoteTarget = null },
        )
    }

    if (deleteBatchRemoteTargets.isNotEmpty()) {
        ConfirmDeleteDialog(
            title = "Delete ${deleteBatchRemoteTargets.size} Remote Item(s)?",
            message = "This will permanently delete the selected files/directories on the server.",
            onConfirm = {
                viewModel.batchDeleteRemote(deleteBatchRemoteTargets)
                deleteBatchRemoteTargets = emptyList()
            },
            onDismiss = { deleteBatchRemoteTargets = emptyList() },
        )
    }

    deleteLocalTarget?.let { target ->
        ConfirmDeleteDialog(
            title = "Delete Local File?",
            message = "Delete ${target.name} from local workspace?",
            onConfirm = {
                viewModel.deleteLocal(target)
                deleteLocalTarget = null
            },
            onDismiss = { deleteLocalTarget = null },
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
                    text = "SFTP",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (state.activeSessionId != null) {
                        SmallActionChip("Upload") { uploadPicker.launch(arrayOf("*/*")) }
                        SmallActionChip("+ File") { showNewFileDialog = true }
                        SmallActionChip("Mkdir") { showMkdirDialog = true }
                        SmallActionChip("Filter", active = showFilterBar) { showFilterBar = !showFilterBar }
                        SmallActionChip("Refresh", onClick = viewModel::refreshRemote)
                    }
                    SmallActionChip("Workspace", onClick = onBackToWorkspace)
                }
            }

            if (state.availableSessions.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    state.availableSessions.forEach { session ->
                        val label = state.sessionLabels[session.profileId] ?: "Session ${session.sessionId.take(4)}"
                        SmallActionChip(
                            label = label,
                            active = session.sessionId == state.activeSessionId,
                        ) { viewModel.attachSession(session.sessionId) }
                    }
                }
            }

            if (showFilterBar) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    OutlinedTextField(
                        value = state.filterQuery,
                        onValueChange = viewModel::setFilterQuery,
                        label = { Text("Filter files by name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SftpSortField.entries.forEach { field ->
                            val selected = state.sortField == field
                            val arrow = if (selected) (if (state.sortAscending) " ↑" else " ↓") else ""
                            SmallActionChip("${field.label}$arrow", active = selected) {
                                viewModel.setSortField(field)
                            }
                        }
                        SmallActionChip("Hidden (.)", active = state.showHidden) {
                            viewModel.toggleShowHidden()
                        }
                    }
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
                val copyPath: (String) -> Unit = { path ->
                    scope.launch {
                        clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Remote Path", path)))
                    }
                }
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
                                onBatchUpload = viewModel::batchUpload,
                                onExport = {
                                    exportLocalTarget = it.file
                                    exportLocalLauncher.launch(it.name)
                                },
                                onDelete = { deleteLocalTarget = it },
                                onBatchDelete = viewModel::batchDeleteLocal,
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
                                onHome = viewModel::navigateRemoteHome,
                                onPathClick = { showGoToPathDialog = true },
                                onOpenDir = { viewModel.navigateRemote(it.path) },
                                onDownload = viewModel::enqueueDownload,
                                onBatchDownload = viewModel::batchDownload,
                                onEdit = viewModel::openRemoteEditor,
                                onCopyPath = copyPath,
                                onRename = { renameTarget = it },
                                onChmod = { chmodTarget = it },
                                onDelete = { deleteRemoteTarget = it },
                                onBatchDelete = { deleteBatchRemoteTargets = it },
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
                                    onHome = viewModel::navigateRemoteHome,
                                    onPathClick = { showGoToPathDialog = true },
                                    onOpenDir = { viewModel.navigateRemote(it.path) },
                                    onDownload = viewModel::enqueueDownload,
                                    onBatchDownload = viewModel::batchDownload,
                                    onEdit = viewModel::openRemoteEditor,
                                    onCopyPath = copyPath,
                                    onRename = { renameTarget = it },
                                    onChmod = { chmodTarget = it },
                                    onDelete = { deleteRemoteTarget = it },
                                    onBatchDelete = { deleteBatchRemoteTargets = it },
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                LocalPane(
                                    path = state.localPath,
                                    entries = state.localEntries,
                                    onUp = viewModel::navigateLocalUp,
                                    onOpenDir = { viewModel.navigateLocal(it.file) },
                                    onUpload = viewModel::enqueueUpload,
                                    onBatchUpload = viewModel::batchUpload,
                                    onExport = {
                                        exportLocalTarget = it.file
                                        exportLocalLauncher.launch(it.name)
                                    },
                                    onDelete = { deleteLocalTarget = it },
                                    onBatchDelete = viewModel::batchDeleteLocal,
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
                    onClearDone = viewModel::clearCompletedTransfers,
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
    onBatchUpload: (List<LocalFileItem>) -> Unit,
    onExport: (LocalFileItem) -> Unit,
    onDelete: (LocalFileItem) -> Unit,
    onBatchDelete: (List<LocalFileItem>) -> Unit,
    modifier: Modifier = Modifier,
) {
    var actionTarget by remember { mutableStateOf<LocalFileItem?>(null) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedPaths by remember { mutableStateOf(setOf<String>()) }

    actionTarget?.let { item ->
        AlertDialog(
            onDismissRequest = { actionTarget = null },
            title = { Text(item.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (item.isDirectory) "Directory" else formatBytes(item.sizeBytes),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    if (!item.isDirectory) {
                        Button(
                            onClick = {
                                onUpload(item)
                                actionTarget = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Upload →") }
                        Button(
                            onClick = {
                                onExport(item)
                                actionTarget = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Save to Device") }
                    }
                    Button(
                        onClick = {
                            onDelete(item)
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
        PaneHeader(
            title = "Local: $path",
            onUp = onUp,
            selectionMode = selectionMode,
            onToggleSelection = {
                selectionMode = !selectionMode
                if (!selectionMode) selectedPaths = emptySet()
            },
        )
        if (selectionMode && selectedPaths.isNotEmpty()) {
            val selectedItems = entries.filter { it.file.absolutePath in selectedPaths }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${selectedItems.size} selected",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.weight(1f),
                )
                SmallActionChip("Upload") {
                    onBatchUpload(selectedItems)
                    selectionMode = false
                    selectedPaths = emptySet()
                }
                SmallActionChip("Delete") {
                    onBatchDelete(selectedItems)
                    selectionMode = false
                    selectedPaths = emptySet()
                }
            }
        }
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(entries, key = { it.file.absolutePath }) { item ->
                val isSelected = item.file.absolutePath in selectedPaths
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (selectionMode) {
                                selectedPaths = if (isSelected) {
                                    selectedPaths - item.file.absolutePath
                                } else {
                                    selectedPaths + item.file.absolutePath
                                }
                            } else if (item.isDirectory) {
                                onOpenDir(item)
                            } else {
                                actionTarget = item
                            }
                        }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (selectionMode) {
                        Icon(
                            imageVector = if (isSelected) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    } else {
                        Icon(
                            imageVector = if (item.isDirectory) Icons.Rounded.Folder else Icons.Rounded.Description,
                            contentDescription = null,
                            tint = if (item.isDirectory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.name,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!item.isDirectory) {
                            Text(
                                text = formatBytes(item.sizeBytes),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (!selectionMode && !item.isDirectory) {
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
    onHome: () -> Unit,
    onPathClick: () -> Unit,
    onOpenDir: (RemoteFileEntry) -> Unit,
    onDownload: (RemoteFileEntry) -> Unit,
    onBatchDownload: (List<RemoteFileEntry>) -> Unit,
    onEdit: (RemoteFileEntry) -> Unit,
    onCopyPath: (String) -> Unit,
    onRename: (RemoteFileEntry) -> Unit,
    onChmod: (RemoteFileEntry) -> Unit,
    onDelete: (RemoteFileEntry) -> Unit,
    onBatchDelete: (List<RemoteFileEntry>) -> Unit,
    modifier: Modifier = Modifier,
) {
    var actionTarget by remember { mutableStateOf<RemoteFileEntry?>(null) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedPaths by remember { mutableStateOf(setOf<String>()) }

    actionTarget?.let { entry ->
        AlertDialog(
            onDismissRequest = { actionTarget = null },
            title = { Text(entry.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Mode: ${Integer.toOctalString(entry.permissions and 0b111111111)} • ${formatBytes(entry.sizeBytes)}",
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
                            onCopyPath(entry.path)
                            actionTarget = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Copy Path") }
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
        PaneHeader(
            title = "Remote: $path",
            onUp = onUp,
            onHome = onHome,
            onTitleClick = onPathClick,
            selectionMode = selectionMode,
            onToggleSelection = {
                selectionMode = !selectionMode
                if (!selectionMode) selectedPaths = emptySet()
            },
        )
        if (selectionMode && selectedPaths.isNotEmpty()) {
            val selectedItems = entries.filter { it.path in selectedPaths }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${selectedItems.size} selected",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.weight(1f),
                )
                SmallActionChip("Download") {
                    onBatchDownload(selectedItems)
                    selectionMode = false
                    selectedPaths = emptySet()
                }
                SmallActionChip("Delete") {
                    onBatchDelete(selectedItems)
                    selectionMode = false
                    selectedPaths = emptySet()
                }
            }
        }
        if (isLoading) {
            CircularProgressIndicator(modifier = Modifier.padding(16.dp))
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(entries, key = { it.path }) { entry ->
                    val isSelected = entry.path in selectedPaths
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (selectionMode) {
                                    selectedPaths = if (isSelected) selectedPaths - entry.path else selectedPaths + entry.path
                                } else if (entry.isDirectory) {
                                    onOpenDir(entry)
                                } else {
                                    actionTarget = entry
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (selectionMode) {
                            Icon(
                                imageVector = if (isSelected) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        } else {
                            Icon(
                                imageVector = if (entry.isDirectory) Icons.Rounded.Folder else Icons.Rounded.Description,
                                contentDescription = null,
                                tint = if (entry.isDirectory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.name,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val perm = Integer.toOctalString(entry.permissions and 0b111111111)
                            val meta = if (entry.isDirectory) perm else "${formatBytes(entry.sizeBytes)} · $perm"
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (!selectionMode) {
                            SmallActionChip("•••") { actionTarget = entry }
                        }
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
    onHome: (() -> Unit)? = null,
    onTitleClick: (() -> Unit)? = null,
    selectionMode: Boolean = false,
    onToggleSelection: () -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .let { if (onTitleClick != null) it.clickable(onClick = onTitleClick) else it },
        )
        SmallActionChip("Select", active = selectionMode, onClick = onToggleSelection)
        if (onHome != null) {
            SmallActionChip("~", onClick = onHome)
        }
        SmallActionChip("..", onClick = onUp)
    }
}

@Composable
private fun TransferQueueBar(
    transfers: List<SftpTransferItem>,
    onCancel: (String) -> Unit,
    onRetry: (String) -> Unit,
    onClearDone: () -> Unit,
) {
    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 170.dp)
            .background(MaterialTheme.colorScheme.surface)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Transfer Queue (${transfers.size})", style = MaterialTheme.typography.labelMedium)
            if (transfers.any { it.status == TransferStatus.COMPLETED || it.status == TransferStatus.CANCELLED }) {
                SmallActionChip("Clear Done", onClick = onClearDone)
            }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(transfers, key = { it.id }) { item ->
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val arrow = if (item.direction == TransferDirection.UPLOAD) "↑" else "↓"
                        val progressLabel = if (item.totalBytes > 0L) {
                            "${formatBytes(item.bytesTransferred)} / ${formatBytes(item.totalBytes)}"
                        } else {
                            item.status.name
                        }
                        Text(
                            text = "$arrow ${item.fileName} ($progressLabel)",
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
                    item.errorMessage?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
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
private fun ConfirmDeleteDialog(
    title: String,
    message: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = {
            Button(onClick = onConfirm) { Text("Delete") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun SmallActionChip(
    label: String,
    active: Boolean = false,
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
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format("%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format("%.1f MB", mb)
    return String.format("%.1f GB", mb / 1024.0)
}
