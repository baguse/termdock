package id.my.baguse.termdock.integrations.localshell

import android.os.ParcelFileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream

internal object LocalPtyNative {
    init {
        System.loadLibrary("local_pty")
    }

    external fun spawnShell(homeDir: String, cols: Int, rows: Int): IntArray?
    external fun resizePty(masterFd: Int, cols: Int, rows: Int)
    external fun closePty(masterFd: Int, pid: Int)
}

/**
 * Interactive local Android `/system/bin/sh` session backed by a JNI `forkpty` pseudo-terminal.
 */
class LocalPtySession private constructor(
    private val masterFd: Int,
    private val pid: Int,
    private val pfd: ParcelFileDescriptor,
) {
    val stdout: InputStream = FileInputStream(pfd.fileDescriptor)
    val stdin: OutputStream = FileOutputStream(pfd.fileDescriptor)

    @Volatile
    private var closed = false

    fun resize(columns: Int, rows: Int) {
        if (!closed) {
            LocalPtyNative.resizePty(masterFd, columns, rows)
        }
    }

    fun close() {
        if (closed) return
        closed = true
        runCatching { stdout.close() }
        runCatching { stdin.close() }
        runCatching { pfd.detachFd() }
        LocalPtyNative.closePty(masterFd, pid)
    }

    companion object {
        fun start(homeDir: String, columns: Int, rows: Int): LocalPtySession {
            val pair = LocalPtyNative.spawnShell(homeDir, columns, rows)
                ?: error("Failed to fork local PTY shell")
            val masterFd = pair[0]
            val pid = pair[1]
            val pfd = ParcelFileDescriptor.adoptFd(masterFd)
            return LocalPtySession(masterFd, pid, pfd)
        }
    }
}
