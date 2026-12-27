package com.baguse.sshworkspace.terminal.renderer

import com.baguse.sshworkspace.terminal.api.TerminalDimensions
import com.baguse.sshworkspace.terminal.api.TerminalEmulator
import com.baguse.sshworkspace.terminal.api.TerminalKey
import com.baguse.sshworkspace.terminal.api.TerminalModifiers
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

    internal val termlib: TermlibEmulator = TerminalEmulatorFactory.create(
        initialRows = initialDimensions.rows,
        initialCols = initialDimensions.columns,
        onKeyboardInput = { bytes ->
            _outgoingBytes.tryEmit(bytes)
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
    }
}
