package id.my.baguse.termdock.terminal.renderer

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Typeface
import android.os.Build
import android.os.PersistableBundle
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import com.termux.terminal.TerminalSession
import com.termux.view.TerminalView
import com.termux.view.TerminalViewClient

/**
 * Jetpack Compose terminal surface backed by Termux's [TerminalView].
 */
@Composable
fun WorkspaceTerminalView(
    adapter: TermuxTerminalAdapter,
    modifier: Modifier = Modifier,
    fontSizeSp: Float = 13f,
    darkTheme: Boolean = true,
    backgroundColor: Color = if (darkTheme) Color(0xFF0D1117) else Color(0xFFF6F8FA),
    foregroundColor: Color = if (darkTheme) Color(0xFFE6EDF3) else Color(0xFF1F2328),
    isConnected: Boolean = false,
    keyboardEnabled: Boolean = true,
    showSoftKeyboard: Boolean = true,
    onFontSizeChange: ((Float) -> Unit)? = null,
    onTerminalTap: () -> Unit = {},
) {
    val bgArgb = backgroundColor.toArgb()
    val fgArgb = foregroundColor.toArgb()
    val latestOnTap by rememberUpdatedState(onTerminalTap)
    val latestOnFontSizeChange by rememberUpdatedState(onFontSizeChange)
    val latestFontSizeSp by rememberUpdatedState(fontSizeSp)
    val latestKeyboardEnabled by rememberUpdatedState(keyboardEnabled)
    val latestShowSoftKeyboard by rememberUpdatedState(showSoftKeyboard)
    val latestAdapter by rememberUpdatedState(adapter)
    val latestBgArgb by rememberUpdatedState(bgArgb)
    val latestFgArgb by rememberUpdatedState(fgArgb)
    var pinchScale by remember { mutableFloatStateOf(1f) }
    var terminalViewRef by remember { mutableStateOf<TerminalView?>(null) }
    var lastBgArgb by remember { mutableStateOf<Int?>(null) }
    var lastFgArgb by remember { mutableStateOf<Int?>(null) }
    var lastTextSizePx by remember { mutableStateOf<Int?>(null) }

    DisposableEffect(adapter, terminalViewRef) {
        val view = terminalViewRef
        adapter.onTextChangedCallback = {
            view?.let { tv ->
                val prevTopRow = tv.topRow
                val emu = tv.mEmulator
                val scrollDelta = emu?.scrollCounter ?: 0
                tv.onScreenUpdated()
                if (prevTopRow < 0 && emu != null && !tv.isSelectingText) {
                    val maxTranscript = emu.screen?.activeTranscriptRows ?: 0
                    val restored = (prevTopRow - scrollDelta).coerceIn(-maxTranscript, 0)
                    if (restored != tv.topRow) {
                        tv.topRow = restored
                        tv.invalidate()
                    }
                }
            }
        }
        adapter.onCopyToClipboardCallback = { text ->
            val clip = ClipData.newPlainText("Termdock", text).apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    description.extras = PersistableBundle().apply {
                        putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                    }
                }
            }
            view?.context?.getSystemService(ClipboardManager::class.java)
                ?.setPrimaryClip(clip)
        }
        adapter.onPasteFromClipboardCallback = {
            val primaryClip = view?.context?.getSystemService(ClipboardManager::class.java)?.primaryClip
            val clip = if (primaryClip != null && primaryClip.itemCount > 0) {
                primaryClip.getItemAt(0).coerceToText(view.context)?.toString()
            } else {
                null
            }
            if (!clip.isNullOrEmpty()) {
                adapter.sendText(clip)
            }
        }
        adapter.onBellCallback = {
            view?.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }
        onDispose {
            adapter.onTextChangedCallback = null
            adapter.onCopyToClipboardCallback = null
            adapter.onPasteFromClipboardCallback = null
            adapter.onBellCallback = null
        }
    }

    LaunchedEffect(isConnected, terminalViewRef) {
        if (isConnected) {
            terminalViewRef?.requestFocus()
        }
    }

    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { ctx ->
            val view = TerminalView(ctx, null).apply {
                isFocusable = true
                isFocusableInTouchMode = true
                setBackgroundColor(bgArgb)
                // setTextSize must be called before setTypeface (or anything touching mRenderer),
                // because TerminalView leaves mRenderer null until setTextSize initializes it
                // with Typeface.MONOSPACE.
                val px = spToPx(ctx, (fontSizeSp * pinchScale).coerceIn(8f, 32f))
                setTextSize(px)
                setTypeface(Typeface.MONOSPACE)
                setTerminalViewClient(
                    object : TerminalViewClient {
                        override fun onScale(scale: Float): Float {
                            val cb = latestOnFontSizeChange
                            if (cb != null) {
                                val nextSp = (latestFontSizeSp * scale).coerceIn(10f, 22f)
                                cb(nextSp)
                                val newPx = spToPx(ctx, nextSp)
                                lastTextSizePx = newPx
                                setTextSize(newPx)
                            } else {
                                pinchScale = (pinchScale * scale).coerceIn(0.6f, 2.5f)
                                val newPx = spToPx(ctx, (fontSizeSp * pinchScale).coerceIn(8f, 32f))
                                lastTextSizePx = newPx
                                setTextSize(newPx)
                            }
                            return 1f
                        }

                        override fun onSingleTapUp(e: MotionEvent?) {
                            latestOnTap()
                            if (latestKeyboardEnabled) {
                                requestFocus()
                                if (latestShowSoftKeyboard) {
                                    ctx.getSystemService(InputMethodManager::class.java)
                                        ?.showSoftInput(this@apply, 0)
                                }
                            }
                        }

                        override fun shouldBackButtonBeMappedToEscape(): Boolean = false
                        override fun shouldEnforceCharBasedInput(): Boolean = true
                        override fun shouldUseCtrlSpaceWorkaround(): Boolean = false
                        override fun isTerminalViewSelected(): Boolean = true
                        override fun copyModeChanged(copyMode: Boolean) = Unit
                        override fun onKeyDown(keyCode: Int, e: KeyEvent?, session: TerminalSession?): Boolean = false
                        override fun onKeyUp(keyCode: Int, e: KeyEvent?): Boolean = false
                        override fun onLongPress(event: MotionEvent?): Boolean = false
                        override fun readControlKey(): Boolean = false
                        override fun readAltKey(): Boolean = false
                        override fun readShiftKey(): Boolean = false
                        override fun readFnKey(): Boolean = false
                        override fun onCodePoint(codePoint: Int, ctrlDown: Boolean, session: TerminalSession?): Boolean = false
                        override fun onEmulatorSet() {
                            latestAdapter.applyColors(latestBgArgb, latestFgArgb)
                            latestAdapter.notifyDimensionsFromEmulator()
                        }

                        override fun logError(tag: String?, message: String?) = Unit
                        override fun logWarn(tag: String?, message: String?) = Unit
                        override fun logInfo(tag: String?, message: String?) = Unit
                        override fun logDebug(tag: String?, message: String?) = Unit
                        override fun logVerbose(tag: String?, message: String?) = Unit
                        override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) = Unit
                        override fun logStackTrace(tag: String?, e: Exception?) = Unit
                    },
                )
                addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                    latestAdapter.notifyDimensionsFromEmulator()
                }
                attachSession(adapter.session)
                lastBgArgb = bgArgb
                lastFgArgb = fgArgb
                lastTextSizePx = px
            }
            terminalViewRef = view
            view
        },
        update = { view ->
            val sessionChanged = view.currentSession !== adapter.session
            if (sessionChanged) {
                view.attachSession(adapter.session)
            }
            val bgChanged = lastBgArgb != bgArgb
            val fgChanged = lastFgArgb != fgArgb
            if (bgChanged) {
                view.setBackgroundColor(bgArgb)
                lastBgArgb = bgArgb
            }
            if (sessionChanged || bgChanged || fgChanged) {
                adapter.applyColors(bgArgb, fgArgb)
                lastFgArgb = fgArgb
            }
            val desiredTextSizePx = spToPx(view.context, (fontSizeSp * pinchScale).coerceIn(8f, 32f))
            if (lastTextSizePx != desiredTextSizePx) {
                view.setTextSize(desiredTextSizePx)
                lastTextSizePx = desiredTextSizePx
            }
            if (sessionChanged) {
                view.onScreenUpdated()
            }
        },
    )
}

private fun spToPx(context: Context, sp: Float): Int =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, context.resources.displayMetrics)
        .toInt()
        .coerceAtLeast(12)
