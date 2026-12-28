package id.my.baguse.termdock.terminal.renderer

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
import org.connectbot.terminal.TerminalEmulatorFactory
import org.connectbot.terminal.VTermKey
import org.connectbot.terminal.TerminalEmulator as TermlibEmulator
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CodingErrorAction

/**
 * Wraps ConnectBot's libvterm-backed [TermlibEmulator] behind our [TerminalEmulator] abstraction.
 */
class TermlibTerminalAdapter(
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

    internal val termlib: TermlibEmulator = TerminalEmulatorFactory.create(
        initialRows = initialDimensions.rows,
        initialCols = initialDimensions.columns,
        onKeyboardInput = { bytes ->
            val emitted = _outgoingBytes.tryEmit(bytes)
            if (android.util.Log.isLoggable("TermdockIO", android.util.Log.DEBUG)) {
                android.util.Log.d("TermdockIO", "onKeyboardInput len=${bytes.size} emitted=$emitted")
            }
        },
        onResize = { newDims ->
            _resizedDimensions.value = TerminalDimensions(
                columns = newDims.columns.coerceAtLeast(1),
                rows = newDims.rows.coerceAtLeast(1),
            )
        },
    )

    override val dimensions: TerminalDimensions
        get() = TerminalDimensions(
            columns = termlib.dimensions.columns.coerceAtLeast(1),
            rows = termlib.dimensions.rows.coerceAtLeast(1),
        )

    override fun writeOutput(bytes: ByteArray, length: Int) {
        if (length <= 0) return
        termlib.writeInput(bytes, 0, length)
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
        val modMask = modifiers.toVTermMask()
        text.codePoints().forEach { codePoint ->
            termlib.dispatchCharacter(modMask, codePoint)
        }
    }

    override fun sendKey(key: TerminalKey, modifiers: TerminalModifiers) {
        termlib.dispatchKey(modifiers.toVTermMask(), key.toVTermKey())
    }

    override fun resize(dimensions: TerminalDimensions) {
        termlib.resize(dimensions.rows, dimensions.columns)
    }

    override fun close() {
        termlib.close()
    }

    private fun TerminalModifiers.toVTermMask(): Int {
        var mask = 0
        if (shift) mask = mask or MOD_SHIFT
        if (alt) mask = mask or MOD_ALT
        if (ctrl) mask = mask or MOD_CTRL
        return mask
    }

    private fun TerminalKey.toVTermKey(): Int = when (this) {
        TerminalKey.ESCAPE -> VTermKey.ESCAPE
        TerminalKey.TAB -> VTermKey.TAB
        TerminalKey.ENTER -> VTermKey.ENTER
        TerminalKey.BACKSPACE -> VTermKey.BACKSPACE
        TerminalKey.DELETE -> VTermKey.DEL
        TerminalKey.ARROW_UP -> VTermKey.UP
        TerminalKey.ARROW_DOWN -> VTermKey.DOWN
        TerminalKey.ARROW_LEFT -> VTermKey.LEFT
        TerminalKey.ARROW_RIGHT -> VTermKey.RIGHT
        TerminalKey.HOME -> VTermKey.HOME
        TerminalKey.END -> VTermKey.END
        TerminalKey.PAGE_UP -> VTermKey.PAGEUP
        TerminalKey.PAGE_DOWN -> VTermKey.PAGEDOWN
    }

    private companion object {
        const val MOD_SHIFT = 1
        const val MOD_ALT = 2
        const val MOD_CTRL = 4
        const val MAX_SEARCH_BUFFER_CHARS = 65_536
        val urlRegex = Regex("""https?://[^\s<>"'`]+""")
    }
}
