package com.baguse.sshworkspace.terminal.renderer

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import org.connectbot.terminal.Terminal

/**
 * Jetpack Compose terminal surface backed by [TermlibTerminalAdapter] (libvterm).
 */
@Composable
fun WorkspaceTerminalView(
    adapter: TermlibTerminalAdapter,
    modifier: Modifier = Modifier,
    keyboardEnabled: Boolean = true,
    showSoftKeyboard: Boolean = true,
    onTerminalTap: () -> Unit = {},
) {
    Terminal(
        terminalEmulator = adapter.termlib,
        modifier = modifier.fillMaxSize(),
        backgroundColor = Color(0xFF0D1117),
        foregroundColor = Color(0xFFE6EDF3),
        keyboardEnabled = keyboardEnabled,
        showSoftKeyboard = showSoftKeyboard,
        onTerminalTap = onTerminalTap,
    )
}
