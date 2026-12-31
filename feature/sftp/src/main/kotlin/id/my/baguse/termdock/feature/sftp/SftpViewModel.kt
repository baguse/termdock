package id.my.baguse.termdock.feature.sftp

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import id.my.baguse.termdock.core.common.AppDispatchers
import id.my.baguse.termdock.domain.connection.ServerRepository
import id.my.baguse.termdock.ssh.api.RemoteFileEntry
import id.my.baguse.termdock.ssh.api.SftpChannel
import id.my.baguse.termdock.ssh.api.SshSessionManager
import id.my.baguse.termdock.ssh.api.SshSessionSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class TransferDirection {
    UPLOAD,
    DOWNLOAD,
}

enum class TransferStatus {
    QUEUED,
    IN_PROGRESS,
    COMPLETED,
    FAILED,
    CANCELLED,
}

enum class SftpSortField(val label: String) {
    NAME("Name"),
    SIZE("Size"),
    MODIFIED("Date"),
}

data class SftpTransferItem(
    val id: String,
    val direction: TransferDirection,
    val fileName: String,
    val localPath: String,
    val remotePath: String,
    val bytesTransferred: Long = 0L,
    val totalBytes: Long = 0L,
    val status: TransferStatus = TransferStatus.QUEUED,
    val errorMessage: String? = null,
)

data class LocalFileItem(
    val file: File,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val modifiedAtEpochSec: Long = file.lastModified() / 1000L,
)

data class RemoteEditorState(
    val remotePath: String,
    val fileName: String,
    val content: String,
    val originalModifiedAtEpochSec: Long,
    val originalSizeBytes: Long,
    val isSaving: Boolean = false,
    val hasConflict: Boolean = false,
    val errorMessage: String? = null,
)

data class SftpUiState(
    val availableSessions: List<SshSessionSnapshot> = emptyList(),
    val sessionLabels: Map<String, String> = emptyMap(),
    val activeSessionId: String? = null,
    val isLoadingRemote: Boolean = false,
    val remotePath: String = ".",
    val remoteEntries: List<RemoteFileEntry> = emptyList(),
    val localPath: String = "",
    val localEntries: List<LocalFileItem> = emptyList(),
    val transfers: List<SftpTransferItem> = emptyList(),
    val editor: RemoteEditorState? = null,
    val filterQuery: String = "",
    val showHidden: Boolean = false,
    val sortField: SftpSortField = SftpSortField.NAME,
    val sortAscending: Boolean = true,
    val errorMessage: String? = null,
)

class SftpViewModel(
    context: Context,
    private val sessionManager: SshSessionManager,
    private val serverRepository: ServerRepository,
    private val dispatchers: AppDispatchers,
) : ViewModel() {

    private val initialLocalDir = File(context.filesDir, "sftp_workspace").apply { mkdirs() }
    private val _uiState = MutableStateFlow(SftpUiState(localPath = initialLocalDir.absolutePath))
    val uiState: StateFlow<SftpUiState> = _uiState.asStateFlow()

    private var sftpChannel: SftpChannel? = null
    private var attachJob: Job? = null
    private val transferJobs = ConcurrentHashMap<String, Job>()
    private val pendingUploads = mutableListOf<LocalFileItem>()
    @Volatile
    private var rawRemoteEntries: List<RemoteFileEntry> = emptyList()
    @Volatile
    private var rawLocalEntries: List<LocalFileItem> = emptyList()

    init {
        refreshLocalDirectory(initialLocalDir)
        viewModelScope.launch {
            serverRepository.observeServers().collect { servers ->
                val labels = servers.associate { it.id to it.name }
                _uiState.update { it.copy(sessionLabels = labels) }
            }
        }
        viewModelScope.launch {
            sessionManager.observeSessions().collect { sessions ->
                _uiState.update { it.copy(availableSessions = sessions) }
                val current = _uiState.value.activeSessionId
                val stillAlive = current != null && sessions.any { it.sessionId == current }
                if (!stillAlive && current != null) {
                    runCatching { sftpChannel?.close() }
                    sftpChannel = null
                    rawRemoteEntries = emptyList()
                    _uiState.update {
                        it.copy(
                            activeSessionId = null,
                            remoteEntries = emptyList(),
                            remotePath = ".",
                        )
                    }
                }
                if ((current == null || !stillAlive) && sessions.isNotEmpty()) {
                    attachSession(sessions.first().sessionId)
                }
            }
        }
    }

    fun attachSession(sessionId: String) {
        val session = sessionManager.getSession(sessionId) ?: return
        attachJob?.cancel()
        attachJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingRemote = true, errorMessage = null, activeSessionId = sessionId) }
            runCatching { sftpChannel?.close() }
            sftpChannel = null
            try {
                val channel = session.openSftp()
                sftpChannel = channel
                val home = channel.canonicalPath(".")
                loadRemoteDirectory(channel, home)
                if (pendingUploads.isNotEmpty()) {
                    val toUpload = pendingUploads.toList()
                    pendingUploads.clear()
                    toUpload.forEach { enqueueUpload(it) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isLoadingRemote = false, errorMessage = e.message ?: "Failed to open SFTP")
                }
            }
        }
    }

    fun setFilterQuery(query: String) {
        _uiState.update { it.copy(filterQuery = query) }
        recomputeVisibleEntries()
    }

    fun toggleShowHidden() {
        _uiState.update { it.copy(showHidden = !it.showHidden) }
        recomputeVisibleEntries()
    }

    fun setSortField(field: SftpSortField) {
        _uiState.update { state ->
            if (state.sortField == field) {
                state.copy(sortAscending = !state.sortAscending)
            } else {
                state.copy(sortField = field, sortAscending = true)
            }
        }
        recomputeVisibleEntries()
    }

    fun navigateLocal(dir: File) {
        val rootPath = initialLocalDir.canonicalPath
        val targetPath = runCatching { dir.canonicalPath }.getOrNull() ?: return
        if (targetPath != rootPath && !targetPath.startsWith("$rootPath${File.separator}")) return
        if (dir.isDirectory) refreshLocalDirectory(dir)
    }

    fun navigateLocalUp() {
        val rootPath = initialLocalDir.canonicalPath
        val current = File(_uiState.value.localPath)
        val currentPath = runCatching { current.canonicalPath }.getOrNull() ?: return
        if (currentPath == rootPath) return
        val parent = current.parentFile ?: return
        val parentPath = runCatching { parent.canonicalPath }.getOrNull() ?: return
        if (parentPath != rootPath && !parentPath.startsWith("$rootPath${File.separator}")) return
        if (parent.canRead()) refreshLocalDirectory(parent)
    }

    fun createLocalDirectory(name: String) {
        val clean = name.trim()
        if (clean.isEmpty() || clean == "." || clean == ".." || clean.contains('/') || clean.contains('\\')) {
            _uiState.update { it.copy(errorMessage = "Invalid folder name") }
            return
        }
        val currentDir = File(_uiState.value.localPath)
        val target = File(currentDir, clean)
        val rootPath = initialLocalDir.canonicalPath
        val targetPath = runCatching { target.canonicalPath }.getOrNull() ?: return
        if (!targetPath.startsWith("$rootPath${File.separator}")) return
        if (target.mkdirs() || target.isDirectory) {
            refreshLocalDirectory(currentDir)
        } else {
            _uiState.update { it.copy(errorMessage = "Failed to create local folder") }
        }
    }

    fun renameLocal(item: LocalFileItem, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty() || clean == "." || clean == ".." || clean.contains('/') || clean.contains('\\')) {
            _uiState.update { it.copy(errorMessage = "Invalid file name") }
            return
        }
        val parent = item.file.parentFile ?: return
        val target = File(parent, clean)
        if (item.file.renameTo(target)) {
            refreshLocalDirectory(parent)
        } else {
            _uiState.update { it.copy(errorMessage = "Failed to rename ${item.name}") }
        }
    }

    fun navigateRemote(path: String) {
        val channel = sftpChannel ?: return
        val trimmed = path.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch { loadRemoteDirectory(channel, trimmed) }
    }

    fun navigateRemoteHome() = navigateRemote(".")

    fun navigateRemoteUp() {
        val current = _uiState.value.remotePath.trimEnd('/').ifEmpty { "/" }
        if (current == "/" || current == ".") return
        val parent = current.substringBeforeLast('/').ifEmpty { "/" }
        navigateRemote(parent)
    }

    fun refreshRemote() {
        val channel = sftpChannel ?: return
        val path = _uiState.value.remotePath
        viewModelScope.launch { loadRemoteDirectory(channel, path) }
    }

    fun createRemoteDirectory(name: String) {
        val channel = sftpChannel ?: return
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val target = joinRemotePath(_uiState.value.remotePath, trimmed)
        viewModelScope.launch {
            runCatching {
                channel.createDirectory(target)
                loadRemoteDirectory(channel, _uiState.value.remotePath)
            }.onFailure { e ->
                _uiState.update { it.copy(errorMessage = e.message ?: "Failed to create directory") }
            }
        }
    }

    fun createRemoteFile(name: String) {
        val channel = sftpChannel ?: return
        val trimmed = name.trim()
        if (trimmed.isEmpty() || trimmed.contains('/')) return
        val target = joinRemotePath(_uiState.value.remotePath, trimmed)
        viewModelScope.launch {
            runCatching {
                channel.uploadFile(ByteArray(0).inputStream(), target, 0L)
                loadRemoteDirectory(channel, _uiState.value.remotePath)
                _uiState.update {
                    it.copy(
                        editor = RemoteEditorState(
                            remotePath = target,
                            fileName = trimmed,
                            content = "",
                            originalModifiedAtEpochSec = System.currentTimeMillis() / 1000L,
                            originalSizeBytes = 0L,
                        ),
                    )
                }
            }.onFailure { e ->
                _uiState.update { it.copy(errorMessage = e.message ?: "Failed to create file") }
            }
        }
    }

    fun renameRemote(entry: RemoteFileEntry, newName: String) {
        val channel = sftpChannel ?: return
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        val parent = entry.path.substringBeforeLast('/').ifEmpty { "/" }
        val newPath = joinRemotePath(parent, trimmed)
        viewModelScope.launch {
            runCatching {
                channel.rename(entry.path, newPath)
                loadRemoteDirectory(channel, _uiState.value.remotePath)
            }.onFailure { e ->
                _uiState.update { it.copy(errorMessage = e.message ?: "Failed to rename") }
            }
        }
    }

    fun deleteRemote(entry: RemoteFileEntry) {
        val channel = sftpChannel ?: return
        viewModelScope.launch {
            runCatching {
                channel.delete(entry.path, entry.isDirectory)
                loadRemoteDirectory(channel, _uiState.value.remotePath)
            }.onFailure { e ->
                _uiState.update { it.copy(errorMessage = e.message ?: "Failed to delete") }
            }
        }
    }

    fun batchDeleteRemote(entries: List<RemoteFileEntry>) {
        val channel = sftpChannel ?: return
        if (entries.isEmpty()) return
        viewModelScope.launch {
            entries.forEach { entry ->
                runCatching { channel.delete(entry.path, entry.isDirectory) }
                    .onFailure { e ->
                        _uiState.update { it.copy(errorMessage = e.message ?: "Failed to delete ${entry.name}") }
                    }
            }
            loadRemoteDirectory(channel, _uiState.value.remotePath)
        }
    }

    fun deleteLocal(item: LocalFileItem) {
        viewModelScope.launch(dispatchers.io) {
            runCatching { item.file.deleteRecursively() }
            refreshLocalDirectory(File(_uiState.value.localPath))
        }
    }

    fun batchDeleteLocal(items: List<LocalFileItem>) {
        if (items.isEmpty()) return
        viewModelScope.launch(dispatchers.io) {
            items.forEach { runCatching { it.file.deleteRecursively() } }
            refreshLocalDirectory(File(_uiState.value.localPath))
        }
    }

    fun chmodRemote(entry: RemoteFileEntry, octalText: String) {
        val channel = sftpChannel ?: return
        val perms = octalText.trim().toIntOrNull(radix = 8) ?: return
        viewModelScope.launch {
            runCatching {
                channel.chmod(entry.path, perms)
                loadRemoteDirectory(channel, _uiState.value.remotePath)
            }.onFailure { e ->
                _uiState.update { it.copy(errorMessage = e.message ?: "Failed to change permissions") }
            }
        }
    }

    fun enqueueDownload(entry: RemoteFileEntry) {
        if (entry.isDirectory) return
        val localDir = File(_uiState.value.localPath)
        val safeName = entry.name.trim()
        if (safeName.isEmpty() || safeName == "." || safeName == ".." || safeName.contains('/') || safeName.contains('\\')) {
            _uiState.update { it.copy(errorMessage = "Unsafe remote filename rejected: ${entry.name}") }
            return
        }
        val localTarget = resolveUniqueLocalFile(localDir, safeName)
        val dirCanonical = localDir.canonicalPath
        val targetCanonical = localTarget.canonicalPath
        if (!targetCanonical.startsWith("$dirCanonical${File.separator}")) {
            _uiState.update { it.copy(errorMessage = "Path traversal rejected: ${entry.name}") }
            return
        }
        val item = SftpTransferItem(
            id = UUID.randomUUID().toString(),
            direction = TransferDirection.DOWNLOAD,
            fileName = localTarget.name,
            localPath = localTarget.absolutePath,
            remotePath = entry.path,
            totalBytes = entry.sizeBytes,
        )
        _uiState.update { it.copy(transfers = listOf(item) + it.transfers) }
        executeTransfer(item)
    }

    fun batchDownload(entries: List<RemoteFileEntry>) {
        entries.filter { !it.isDirectory }.forEach { enqueueDownload(it) }
    }

    fun enqueueUpload(localItem: LocalFileItem) {
        if (localItem.isDirectory) return
        val remoteTarget = joinRemotePath(_uiState.value.remotePath, localItem.name)
        val item = SftpTransferItem(
            id = UUID.randomUUID().toString(),
            direction = TransferDirection.UPLOAD,
            fileName = localItem.name,
            localPath = localItem.file.absolutePath,
            remotePath = remoteTarget,
            totalBytes = localItem.sizeBytes,
        )
        _uiState.update { it.copy(transfers = listOf(item) + it.transfers) }
        executeTransfer(item)
    }

    fun batchUpload(items: List<LocalFileItem>) {
        items.filter { !it.isDirectory }.forEach { enqueueUpload(it) }
    }

    fun enqueueUploadUri(uri: Uri, contentResolver: ContentResolver) {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) {
            _uiState.update { it.copy(errorMessage = "Only content:// URIs are supported for uploads") }
            return
        }
        viewModelScope.launch {
            val localFile = runCatching {
                withContext(dispatchers.io) {
                    val rawName = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { cursor ->
                            if (cursor.moveToFirst()) cursor.getString(0) else null
                        }
                        ?: uri.lastPathSegment
                        ?: "shared_file_${System.currentTimeMillis()}"
                    val safeName = rawName.substringAfterLast('/').substringAfterLast('\\')
                        .ifBlank { "shared_file_${System.currentTimeMillis()}" }
                    val target = resolveUniqueLocalFile(initialLocalDir, safeName)
                    val rootPath = initialLocalDir.canonicalPath
                    check(target.canonicalPath.startsWith("$rootPath${File.separator}")) {
                        "Unsafe upload target path"
                    }
                    val stream = contentResolver.openInputStream(uri)
                        ?: error("Unable to open shared content")
                    stream.use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    }
                    target
                }
            }.getOrElse { err ->
                _uiState.update { it.copy(errorMessage = err.message ?: "Failed to read shared file") }
                return@launch
            }
            refreshLocalDirectory(initialLocalDir)
            val item = LocalFileItem(
                file = localFile,
                name = localFile.name,
                isDirectory = false,
                sizeBytes = localFile.length(),
            )
            if (sftpChannel == null) {
                pendingUploads.add(item)
                _uiState.update { it.copy(errorMessage = "Queued ${localFile.name} — will upload as soon as SFTP connects.") }
                return@launch
            }
            enqueueUpload(item)
        }
    }

    private fun resolveUniqueLocalFile(dir: File, fileName: String): File {
        val activeLocalTargets = _uiState.value.transfers
            .filter { it.status == TransferStatus.QUEUED || it.status == TransferStatus.IN_PROGRESS }
            .map { it.localPath }
            .toSet()
        fun isTaken(file: File): Boolean =
            file.exists() || File("${file.absolutePath}.part").exists() || file.absolutePath in activeLocalTargets

        var candidate = File(dir, fileName)
        if (!isTaken(candidate)) return candidate
        val base = fileName.substringBeforeLast('.', fileName)
        val ext = fileName.substringAfterLast('.', "")
        var index = 1
        while (isTaken(candidate)) {
            val nextName = if (ext.isNotEmpty() && base != fileName) {
                "$base ($index).$ext"
            } else {
                "$fileName ($index)"
            }
            candidate = File(dir, nextName)
            index++
        }
        return candidate
    }

    fun cancelTransfer(transferId: String) {
        transferJobs.remove(transferId)?.cancel()
        updateTransfer(transferId) { it.copy(status = TransferStatus.CANCELLED) }
    }

    fun retryTransfer(transferId: String) {
        val existing = _uiState.value.transfers.firstOrNull { it.id == transferId } ?: return
        val reset = existing.copy(
            bytesTransferred = 0L,
            status = TransferStatus.QUEUED,
            errorMessage = null,
        )
        updateTransfer(transferId) { reset }
        executeTransfer(reset)
    }

    fun clearCompletedTransfers() {
        _uiState.update { state ->
            state.copy(
                transfers = state.transfers.filter {
                    it.status == TransferStatus.IN_PROGRESS || it.status == TransferStatus.QUEUED
                },
            )
        }
    }

    fun reportError(message: String) {
        _uiState.update { it.copy(errorMessage = message) }
    }

    fun openRemoteEditor(entry: RemoteFileEntry) {
        if (entry.isDirectory) return
        if (entry.sizeBytes > MAX_EDITOR_FILE_BYTES) {
            _uiState.update {
                it.copy(errorMessage = "File too large for in-app editor (${entry.sizeBytes} B; max 1 MB). Download instead.")
            }
            return
        }
        val channel = sftpChannel ?: return
        viewModelScope.launch {
            runCatching {
                val out = ByteArrayOutputStream()
                channel.downloadFile(entry.path, out)
                val text = out.toByteArray().toString(Charsets.UTF_8)
                _uiState.update {
                    it.copy(
                        editor = RemoteEditorState(
                            remotePath = entry.path,
                            fileName = entry.name,
                            content = text,
                            originalModifiedAtEpochSec = entry.modifiedAtEpochSec,
                            originalSizeBytes = entry.sizeBytes,
                        ),
                    )
                }
            }.onFailure { e ->
                _uiState.update { it.copy(errorMessage = e.message ?: "Failed to open remote file") }
            }
        }
    }

    fun updateEditorContent(newContent: String) {
        _uiState.update { state ->
            state.copy(editor = state.editor?.copy(content = newContent, errorMessage = null))
        }
    }

    fun dismissEditor() {
        _uiState.update { it.copy(editor = null) }
    }

    fun saveRemoteEditor(forceOverwrite: Boolean = false) {
        val channel = sftpChannel ?: return
        val editor = _uiState.value.editor ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(editor = editor.copy(isSaving = true, errorMessage = null)) }
            try {
                if (!forceOverwrite) {
                    val latest = channel.stat(editor.remotePath)
                    if (latest != null &&
                        (latest.modifiedAtEpochSec != editor.originalModifiedAtEpochSec ||
                            latest.sizeBytes != editor.originalSizeBytes)
                    ) {
                        _uiState.update {
                            it.copy(editor = editor.copy(isSaving = false, hasConflict = true))
                        }
                        return@launch
                    }
                }
                val bytes = editor.content.toByteArray(Charsets.UTF_8)
                channel.uploadFile(bytes.inputStream(), editor.remotePath, bytes.size.toLong())
                _uiState.update { it.copy(editor = null) }
                loadRemoteDirectory(channel, _uiState.value.remotePath)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        editor = editor.copy(
                            isSaving = false,
                            errorMessage = e.message ?: "Failed to save remote file",
                        ),
                    )
                }
            }
        }
    }

    private fun executeTransfer(item: SftpTransferItem) {
        val channel = sftpChannel ?: run {
            updateTransfer(item.id) {
                it.copy(status = TransferStatus.FAILED, errorMessage = "No active SFTP session")
            }
            return
        }
        val job = viewModelScope.launch(dispatchers.io) {
            updateTransfer(item.id) { it.copy(status = TransferStatus.IN_PROGRESS) }
            var lastProgressEmitMs = 0L
            fun reportProgress(transferred: Long, total: Long) {
                val now = System.currentTimeMillis()
                if (now - lastProgressEmitMs >= 100L || (total > 0L && transferred >= total)) {
                    lastProgressEmitMs = now
                    updateTransfer(item.id) {
                        it.copy(bytesTransferred = transferred, totalBytes = total)
                    }
                }
            }
            try {
                when (item.direction) {
                    TransferDirection.DOWNLOAD -> {
                        val finalFile = File(item.localPath)
                        val partFile = File("${item.localPath}.part")
                        try {
                            partFile.outputStream().use { out ->
                                channel.downloadFile(item.remotePath, out, ::reportProgress)
                            }
                            if (!partFile.renameTo(finalFile)) {
                                partFile.copyTo(finalFile, overwrite = true)
                                partFile.delete()
                            }
                        } catch (t: Throwable) {
                            runCatching { partFile.delete() }
                            throw t
                        }
                        refreshLocalDirectory(File(_uiState.value.localPath))
                    }

                    TransferDirection.UPLOAD -> {
                        val file = File(item.localPath)
                        file.inputStream().use { input ->
                            channel.uploadFile(input, item.remotePath, file.length(), ::reportProgress)
                        }
                        loadRemoteDirectory(channel, _uiState.value.remotePath)
                    }
                }
                updateTransfer(item.id) { it.copy(status = TransferStatus.COMPLETED) }
            } catch (_: CancellationException) {
                updateTransfer(item.id) { it.copy(status = TransferStatus.CANCELLED) }
            } catch (e: Exception) {
                updateTransfer(item.id) {
                    it.copy(status = TransferStatus.FAILED, errorMessage = e.message ?: "Transfer failed")
                }
            } finally {
                transferJobs.remove(item.id)
            }
        }
        transferJobs[item.id] = job
    }

    private fun updateTransfer(id: String, transform: (SftpTransferItem) -> SftpTransferItem) {
        _uiState.update { state ->
            state.copy(
                transfers = state.transfers.map { if (it.id == id) transform(it) else it },
            )
        }
    }

    private suspend fun loadRemoteDirectory(channel: SftpChannel, path: String) {
        _uiState.update { it.copy(isLoadingRemote = true, errorMessage = null) }
        runCatching {
            val resolved = channel.canonicalPath(path)
            val entries = channel.listDirectory(resolved)
            rawRemoteEntries = entries
            _uiState.update { it.copy(isLoadingRemote = false, remotePath = resolved) }
            recomputeVisibleEntries()
        }.onFailure { e ->
            _uiState.update {
                it.copy(isLoadingRemote = false, errorMessage = e.message ?: "Failed to list directory")
            }
        }
    }

    private fun refreshLocalDirectory(dir: File) {
        viewModelScope.launch(dispatchers.io) {
            val entries = dir.listFiles()
                ?.map { file ->
                    LocalFileItem(
                        file = file,
                        name = file.name,
                        isDirectory = file.isDirectory,
                        sizeBytes = if (file.isDirectory) 0L else file.length(),
                        modifiedAtEpochSec = file.lastModified() / 1000L,
                    )
                }
                .orEmpty()
            rawLocalEntries = entries
            withContext(dispatchers.main) {
                _uiState.update { it.copy(localPath = dir.absolutePath) }
                recomputeVisibleEntries()
            }
        }
    }

    private fun recomputeVisibleEntries() {
        val state = _uiState.value
        val query = state.filterQuery.trim()
        val showHidden = state.showHidden
        val asc = state.sortAscending

        val remoteComparator = when (state.sortField) {
            SftpSortField.NAME -> compareBy<RemoteFileEntry> { it.name.lowercase() }
            SftpSortField.SIZE -> compareBy<RemoteFileEntry> { it.sizeBytes }.thenBy { it.name.lowercase() }
            SftpSortField.MODIFIED -> compareBy<RemoteFileEntry> { it.modifiedAtEpochSec }.thenBy { it.name.lowercase() }
        }.let { if (asc) it else it.reversed() }

        val localComparator = when (state.sortField) {
            SftpSortField.NAME -> compareBy<LocalFileItem> { it.name.lowercase() }
            SftpSortField.SIZE -> compareBy<LocalFileItem> { it.sizeBytes }.thenBy { it.name.lowercase() }
            SftpSortField.MODIFIED -> compareBy<LocalFileItem> { it.modifiedAtEpochSec }.thenBy { it.name.lowercase() }
        }.let { if (asc) it else it.reversed() }

        val filteredRemote = rawRemoteEntries
            .asSequence()
            .filter { showHidden || !it.name.startsWith(".") }
            .filter { query.isEmpty() || it.name.contains(query, ignoreCase = true) }
            .sortedWith(compareByDescending<RemoteFileEntry> { it.isDirectory }.then(remoteComparator))
            .toList()

        val filteredLocal = rawLocalEntries
            .asSequence()
            .filter { showHidden || !it.name.startsWith(".") }
            .filter { query.isEmpty() || it.name.contains(query, ignoreCase = true) }
            .sortedWith(compareByDescending<LocalFileItem> { it.isDirectory }.then(localComparator))
            .toList()

        _uiState.update { it.copy(remoteEntries = filteredRemote, localEntries = filteredLocal) }
    }

    private fun joinRemotePath(base: String, child: String): String =
        if (base == "/") "/$child" else "${base.trimEnd('/')}/$child"

    override fun onCleared() {
        super.onCleared()
        attachJob?.cancel()
        transferJobs.values.forEach { it.cancel() }
        val channel = sftpChannel
        sftpChannel = null
        if (channel != null) {
            val cleanupScope = CoroutineScope(kotlinx.coroutines.SupervisorJob() + dispatchers.io)
            cleanupScope.launch {
                try {
                    runCatching { channel.close() }
                } finally {
                    cleanupScope.coroutineContext[Job]?.cancel()
                }
            }
        }
    }

    private companion object {
        const val MAX_EDITOR_FILE_BYTES = 1_048_576L
    }
}
