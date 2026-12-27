package id.my.baguse.termdock.terminal.renderer

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import org.connectbot.terminal.Terminal

/**
 * Jetpack Compose terminal surface backed by [TermlibTerminalAdapter] (libvterm).
 */
@Composable
fun WorkspaceTerminalView(
    adapter: TermlibTerminalAdapter,
    modifier: Modifier = Modifier,
    fontSizeSp: Float = 13f,
    darkTheme: Boolean = true,
    backgroundColor: Color = if (darkTheme) Color(0xFF0D1117) else Color(0xFFF6F8FA),
    foregroundColor: Color = if (darkTheme) Color(0xFFE6EDF3) else Color(0xFF1F2328),
    isConnected: Boolean = false,
    keyboardEnabled: Boolean = true,
    showSoftKeyboard: Boolean = true,
    onTerminalTap: () -> Unit = {},
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(isConnected) {
        if (isConnected) {
            runCatching { focusRequester.requestFocus() }
        }
    }
    key(fontSizeSp, backgroundColor, foregroundColor) {
        Terminal(
            terminalEmulator = adapter.termlib,
            modifier = modifier.fillMaxSize(),
            initialFontSize = fontSizeSp.sp,
            backgroundColor = backgroundColor,
            foregroundColor = foregroundColor,
            keyboardEnabled = keyboardEnabled,
            showSoftKeyboard = showSoftKeyboard,
            focusRequester = focusRequester,
            onTerminalTap = {
                runCatching { focusRequester.requestFocus() }
                onTerminalTap()
            },
        )
    }
}
