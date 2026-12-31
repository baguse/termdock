package id.my.baguse.termdock.terminal.renderer

import android.util.Log
import com.termux.terminal.SshTerminalSessionBridge
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import id.my.baguse.termdock.terminal.api.TerminalDimensions
import id.my.baguse.termdock.terminal.api.TerminalEmulator
import id.my.baguse.termdock.terminal.api.TerminalKey
import id.my.baguse.termdock.terminal.api.TerminalModifiers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CodingErrorAction

/**
 * Wraps Termux's [TerminalSession] / [com.termux.terminal.TerminalEmulator] behind our [TerminalEmulator] abstraction.
 */
class TermuxTerminalAdapter(
    initialDimensions: TerminalDimensions = TerminalDimensions(columns = 80, rows = 24),
) : TerminalEmulator {

    private val _outgoingBytes = MutableSharedFlow<ByteArray>(
        extraBufferCapacity = 256,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    override val outgoingBytes: Flow<ByteArray> = _outgoingBytes.asSharedFlow()

    private val _resizedDimensions = MutableStateFlow(initialDimensions)
    val resizedDimensions: StateFlow<TerminalDimensions> = _resizedDimensions.asStateFlow()

    private val recentTextLock = Any()
    private val recentTextBuffer = StringBuilder()
    private val utf8Decoder = Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPLACE)
        .onUnmappableCharacter(CodingErrorAction.REPLACE)
    private var pendingUtf8Tail = ByteArray(0)
    private val ansiRegex = Regex("""\u001B\[[0-9;?]*[ -/]*[@-~]""")

    @Volatile
    internal var onTextChangedCallback: (() -> Unit)? = null

    @Volatile
    internal var onCopyToClipboardCallback: ((String) -> Unit)? = null

    @Volatile
    internal var onPasteFromClipboardCallback: (() -> Unit)? = null

    @Volatile
    internal var onBellCallback: (() -> Unit)? = null

    @Volatile
    internal var onTitleChangedCallback: ((String) -> Unit)? = null

    private val sessionClient = object : TerminalSessionClient {
        override fun onTextChanged(changedSession: TerminalSession) {
            onTextChangedCallback?.invoke()
            notifyDimensionsFromEmulator()
        }

        override fun onTitleChanged(changedSession: TerminalSession) {
            val title = changedSession.title?.trim()
            if (!title.isNullOrEmpty()) {
                onTitleChangedCallback?.invoke(title)
            }
        }
        override fun onSessionFinished(finishedSession: TerminalSession) = Unit
        override fun onCopyTextToClipboard(session: TerminalSession, text: String?) {
            if (!text.isNullOrEmpty()) onCopyToClipboardCallback?.invoke(text)
        }

        override fun onPasteTextFromClipboard(session: TerminalSession?) {
            onPasteFromClipboardCallback?.invoke()
        }

        override fun onBell(session: TerminalSession) {
            onBellCallback?.invoke()
        }
        override fun onColorsChanged(session: TerminalSession) = Unit
        override fun onTerminalCursorStateChange(state: Boolean) = Unit
        override fun getTerminalCursorStyle(): Int = com.termux.terminal.TerminalEmulator.DEFAULT_TERMINAL_CURSOR_STYLE
        override fun logError(tag: String?, message: String?) {
            if (message != null) Log.e(tag ?: "TermuxTerm", message)
        }

        override fun logWarn(tag: String?, message: String?) {
            if (message != null) Log.w(tag ?: "TermuxTerm", message)
        }

        override fun logInfo(tag: String?, message: String?) = Unit
        override fun logDebug(tag: String?, message: String?) = Unit
        override fun logVerbose(tag: String?, message: String?) = Unit
        override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) {
            Log.e(tag ?: "TermuxTerm", message.orEmpty(), e)
        }

        override fun logStackTrace(tag: String?, e: Exception?) {
            Log.e(tag ?: "TermuxTerm", "Error", e)
        }
    }

    internal val bridge: SshTerminalSessionBridge = SshTerminalSessionBridge(
        initialDimensions.columns,
        initialDimensions.rows,
        sessionClient,
    ) { bytes ->
        val emitted = _outgoingBytes.tryEmit(bytes)
        if (Log.isLoggable("TermdockIO", Log.DEBUG)) {
            Log.d("TermdockIO", "onKeyboardInput len=${bytes.size} emitted=$emitted")
        }
    }

    internal val session: TerminalSession
        get() = bridge.session

    override val dimensions: TerminalDimensions
        get() = TerminalDimensions(
            columns = bridge.columns,
            rows = bridge.rows,
        )

    internal fun notifyDimensionsFromEmulator() {
        val cols = bridge.columns
        val rows = bridge.rows
        val current = _resizedDimensions.value
        if (current.columns != cols || current.rows != rows) {
            _resizedDimensions.value = TerminalDimensions(columns = cols, rows = rows)
        }
    }

    internal fun applyColors(bgArgb: Int, fgArgb: Int) {
        bridge.applyColors(bgArgb, fgArgb)
    }

    override fun writeOutput(bytes: ByteArray, length: Int) {
        if (length <= 0) return
        bridge.appendOutput(bytes, length)
        synchronized(recentTextLock) {
            val combined = if (pendingUtf8Tail.isEmpty()) {
                ByteBuffer.wrap(bytes, 0, length)
            } else {
                ByteBuffer.allocate(pendingUtf8Tail.size + length).apply {
                    put(pendingUtf8Tail)
                    put(bytes, 0, length)
                    flip()
                }
            }
            val out = CharBuffer.allocate(combined.remaining() + 1)
            utf8Decoder.decode(combined, out, false)
            out.flip()
            if (out.hasRemaining()) {
                recentTextBuffer.append(out)
            }
            pendingUtf8Tail = if (combined.hasRemaining()) {
                ByteArray(combined.remaining()).also { combined.get(it) }
            } else {
                ByteArray(0)
            }
            if (recentTextBuffer.length > MAX_SEARCH_BUFFER_CHARS) {
                recentTextBuffer.delete(0, recentTextBuffer.length - MAX_SEARCH_BUFFER_CHARS)
            }
        }
    }

    fun getRecentPlainText(): String {
        val snapshot = synchronized(recentTextLock) { recentTextBuffer.toString() }
        return ansiRegex.replace(snapshot, "")
    }

    fun extractUrls(): List<String> =
        urlRegex.findAll(getRecentPlainText())
            .map { it.value.trimEnd('.', ',', ')', ']', ';', '"', '\'') }
            .distinct()
            .toList()

    fun searchOutput(query: String, caseSensitive: Boolean = false): List<String> {
        if (query.isEmpty()) return emptyList()
        return getRecentPlainText().lineSequence()
            .filter { it.contains(query, ignoreCase = !caseSensitive) }
            .toList()
    }

    override fun sendText(text: String, modifiers: TerminalModifiers) {
        if (text.isEmpty()) return
        if (modifiers.ctrl && text.length == 1) {
            val code = text[0].uppercaseChar().code
            if (code in 0x40..0x5F) {
                _outgoingBytes.tryEmit(byteArrayOf((code - 0x40).toByte()))
                return
            }
        }
        val bytes = text.toByteArray(Charsets.UTF_8)
        if (modifiers.alt) {
            _outgoingBytes.tryEmit(byteArrayOf(0x1B) + bytes)
        } else {
            _outgoingBytes.tryEmit(bytes)
        }
    }

    override fun sendKey(key: TerminalKey, modifiers: TerminalModifiers) {
        val xtermMod = when {
            modifiers.ctrl && modifiers.alt -> ";7"
            modifiers.ctrl -> ";5"
            modifiers.alt -> ";3"
            else -> ""
        }
        val seq: ByteArray = when (key) {
            TerminalKey.ESCAPE -> byteArrayOf(0x1B)
            TerminalKey.TAB -> byteArrayOf(0x09)
            TerminalKey.ENTER -> byteArrayOf(0x0D)
            TerminalKey.BACKSPACE -> if (modifiers.ctrl) byteArrayOf(0x08) else byteArrayOf(0x7F)
            TerminalKey.DELETE -> "\u001B[3$xtermMod~".toByteArray()
            TerminalKey.ARROW_UP -> if (xtermMod.isEmpty()) "\u001B[A".toByteArray() else "\u001B[1${xtermMod}A".toByteArray()
            TerminalKey.ARROW_DOWN -> if (xtermMod.isEmpty()) "\u001B[B".toByteArray() else "\u001B[1${xtermMod}B".toByteArray()
            TerminalKey.ARROW_RIGHT -> if (xtermMod.isEmpty()) "\u001B[C".toByteArray() else "\u001B[1${xtermMod}C".toByteArray()
            TerminalKey.ARROW_LEFT -> if (xtermMod.isEmpty()) "\u001B[D".toByteArray() else "\u001B[1${xtermMod}D".toByteArray()
            TerminalKey.HOME -> if (xtermMod.isEmpty()) "\u001B[H".toByteArray() else "\u001B[1${xtermMod}H".toByteArray()
            TerminalKey.END -> if (xtermMod.isEmpty()) "\u001B[F".toByteArray() else "\u001B[1${xtermMod}F".toByteArray()
            TerminalKey.PAGE_UP -> "\u001B[5$xtermMod~".toByteArray()
            TerminalKey.PAGE_DOWN -> "\u001B[6$xtermMod~".toByteArray()
        }
        val altAlreadyEncoded = xtermMod.isNotEmpty() && key !in setOf(
            TerminalKey.ESCAPE,
            TerminalKey.TAB,
            TerminalKey.ENTER,
            TerminalKey.BACKSPACE,
        )
        if (modifiers.alt && key != TerminalKey.ESCAPE && !altAlreadyEncoded) {
            _outgoingBytes.tryEmit(byteArrayOf(0x1B) + seq)
        } else {
            _outgoingBytes.tryEmit(seq)
        }
    }

    override fun resize(dimensions: TerminalDimensions) {
        bridge.resize(dimensions.columns, dimensions.rows)
    }

    override fun close() {
        onTextChangedCallback = null
        onCopyToClipboardCallback = null
        onPasteFromClipboardCallback = null
        onBellCallback = null
        onTitleChangedCallback = null
        bridge.close()
    }

    private companion object {
        const val MAX_SEARCH_BUFFER_CHARS = 65_536
        val urlRegex = Regex("""https?://[^\s<>"'`]+""")
    }
}
