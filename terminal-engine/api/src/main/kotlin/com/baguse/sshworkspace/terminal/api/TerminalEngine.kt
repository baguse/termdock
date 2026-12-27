package com.baguse.sshworkspace.terminal.api

import kotlinx.coroutines.flow.Flow

data class TerminalDimensions(
    val columns: Int,
    val rows: Int,
) {
    init {
        require(columns > 0) { "columns must be positive, got $columns" }
        require(rows > 0) { "rows must be positive, got $rows" }
    }
}

enum class TerminalKey {
    ESCAPE,
    TAB,
    ENTER,
    BACKSPACE,
    DELETE,
    ARROW_UP,
    ARROW_DOWN,
    ARROW_LEFT,
    ARROW_RIGHT,
    HOME,
    END,
    PAGE_UP,
    PAGE_DOWN,
}

data class TerminalModifiers(
    val ctrl: Boolean = false,
    val alt: Boolean = false,
    val shift: Boolean = false,
)

/**
 * Abstraction over the underlying terminal emulation engine (e.g., libvterm / termlib).
 */
interface TerminalEmulator {
    val dimensions: TerminalDimensions
    val outgoingBytes: Flow<ByteArray>

    fun writeOutput(bytes: ByteArray, length: Int = bytes.size)
    fun sendText(text: String, modifiers: TerminalModifiers = TerminalModifiers())
    fun sendKey(key: TerminalKey, modifiers: TerminalModifiers = TerminalModifiers())
    fun resize(dimensions: TerminalDimensions)
    fun close()
}
