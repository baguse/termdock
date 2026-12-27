package com.baguse.sshworkspace.ssh.implementation

import com.baguse.sshworkspace.core.common.AppDispatchers
import com.baguse.sshworkspace.ssh.api.RemoteFileEntry
import com.baguse.sshworkspace.ssh.api.SftpChannel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import net.schmizz.sshj.sftp.FileMode
import net.schmizz.sshj.sftp.OpenMode
import net.schmizz.sshj.sftp.SFTPClient
import java.io.InputStream
import java.io.OutputStream
import java.util.EnumSet

internal class SshjSftpChannel(
    private val sftp: SFTPClient,
    private val dispatchers: AppDispatchers,
) : SftpChannel {

    override suspend fun canonicalPath(path: String): String = withContext(dispatchers.io) {
        sftp.canonicalize(path)
    }

    override suspend fun listDirectory(path: String): List<RemoteFileEntry> = withContext(dispatchers.io) {
        sftp.ls(path)
            .filter { it.name != "." && it.name != ".." }
            .map { info ->
                RemoteFileEntry(
                    name = info.name,
                    path = info.path,
                    isDirectory = info.isDirectory,
                    sizeBytes = info.attributes.size,
                    permissions = info.attributes.mode.permissionsMask,
                    modifiedAtEpochSec = info.attributes.mtime,
                )
            }
            .sortedWith(compareByDescending<RemoteFileEntry> { it.isDirectory }.thenBy { it.name.lowercase() })
    }

    override suspend fun stat(path: String): RemoteFileEntry? = withContext(dispatchers.io) {
        runCatching {
            val attrs = sftp.stat(path)
            val name = path.substringAfterLast('/').ifEmpty { "/" }
            RemoteFileEntry(
                name = name,
                path = path,
                isDirectory = attrs.type == FileMode.Type.DIRECTORY,
                sizeBytes = attrs.size,
                permissions = attrs.mode.permissionsMask,
                modifiedAtEpochSec = attrs.mtime,
            )
        }.getOrNull()
    }

    override suspend fun createDirectory(path: String) {
        withContext(dispatchers.io) {
            sftp.mkdir(path)
        }
    }

    override suspend fun rename(oldPath: String, newPath: String) {
        withContext(dispatchers.io) {
            sftp.rename(oldPath, newPath)
        }
    }

    override suspend fun delete(path: String, isDirectory: Boolean) {
        withContext(dispatchers.io) {
            if (isDirectory) sftp.rmdir(path) else sftp.rm(path)
        }
    }

    override suspend fun chmod(path: String, permissions: Int) {
        withContext(dispatchers.io) {
            sftp.chmod(path, permissions)
        }
    }

    override suspend fun downloadFile(
        remotePath: String,
        localOut: OutputStream,
        onProgress: (bytesTransferred: Long, totalBytes: Long) -> Unit,
    ) {
        withContext(dispatchers.io) {
            val totalBytes = sftp.stat(remotePath).size
            sftp.open(remotePath, EnumSet.of(OpenMode.READ)).use { remoteFile ->
                remoteFile.RemoteFileInputStream().use { input ->
                    val buffer = ByteArray(TRANSFER_BUFFER_SIZE)
                    var transferred = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        localOut.write(buffer, 0, read)
                        transferred += read
                        onProgress(transferred, totalBytes)
                    }
                    localOut.flush()
                }
            }
        }
    }

    override suspend fun uploadFile(
        localIn: InputStream,
        remotePath: String,
        totalBytes: Long,
        onProgress: (bytesTransferred: Long, totalBytes: Long) -> Unit,
    ) {
        withContext(dispatchers.io) {
            val modes = EnumSet.of(OpenMode.WRITE, OpenMode.CREAT, OpenMode.TRUNC)
            sftp.open(remotePath, modes).use { remoteFile ->
                remoteFile.RemoteFileOutputStream().use { output ->
                    val buffer = ByteArray(TRANSFER_BUFFER_SIZE)
                    var transferred = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = localIn.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        transferred += read
                        onProgress(transferred, totalBytes)
                    }
                    output.flush()
                }
            }
        }
    }

    override suspend fun close() {
        withContext(dispatchers.io) {
            runCatching { sftp.close() }
        }
    }

    private companion object {
        const val TRANSFER_BUFFER_SIZE = 8192
    }
}
