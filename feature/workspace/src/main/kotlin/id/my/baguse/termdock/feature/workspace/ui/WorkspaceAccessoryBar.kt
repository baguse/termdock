package id.my.baguse.termdock.feature.workspace.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import id.my.baguse.termdock.domain.workspace.CommandSnippet
import id.my.baguse.termdock.terminal.api.TerminalKey

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TerminalAccessoryBar(
    ctrlActive: Boolean,
    altActive: Boolean,
    extraKeysPreset: String,
    hapticKeyFeedback: Boolean,
    snippets: List<CommandSnippet>,
    onToggleCtrl: () -> Unit,
    onToggleAlt: () -> Unit,
    onKey: (TerminalKey) -> Unit,
    onCtrlC: () -> Unit,
    onText: (String) -> Unit,
    onCopyOutput: () -> Unit,
    onPaste: () -> Unit,
    onRunSnippet: (CommandSnippet) -> Unit,
    onInsertSnippet: (CommandSnippet) -> Unit,
) {
    var showSnippets by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val performHaptic = {
        if (hapticKeyFeedback) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    Column(modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
        if (showSnippets && snippets.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                snippets.forEach { snippet ->
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.combinedClickable(
                            onClick = { performHaptic(); onRunSnippet(snippet) },
                            onLongClick = { performHaptic(); onInsertSnippet(snippet) },
                        ),
                    ) {
                        Text(
                            text = snippet.name,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            AccessoryChip("ESC", false) { performHaptic(); onKey(TerminalKey.ESCAPE) }
            AccessoryChip("CTRL", ctrlActive) { performHaptic(); onToggleCtrl() }
            if (extraKeysPreset != "MINIMAL") {
                AccessoryChip("ALT", altActive) { performHaptic(); onToggleAlt() }
            }
            AccessoryChip("TAB", false) { performHaptic(); onKey(TerminalKey.TAB) }
            AccessoryChip("^C", false) { performHaptic(); onCtrlC() }
            AccessoryChip("↑", false) { performHaptic(); onKey(TerminalKey.ARROW_UP) }
            AccessoryChip("↓", false) { performHaptic(); onKey(TerminalKey.ARROW_DOWN) }
            AccessoryChip("←", false) { performHaptic(); onKey(TerminalKey.ARROW_LEFT) }
            AccessoryChip("→", false) { performHaptic(); onKey(TerminalKey.ARROW_RIGHT) }
            AccessoryChip("COPY", false) { performHaptic(); onCopyOutput() }
            AccessoryChip("PASTE", false) { performHaptic(); onPaste() }
            if (snippets.isNotEmpty()) {
                AccessoryChip("SNIPPETS", showSnippets) { performHaptic(); showSnippets = !showSnippets }
            }
            when (extraKeysPreset) {
                "CODING" -> {
                    listOf("~", "/", "-", "|", "{", "}", "[", "]", "(", ")", "=", "$").forEach { sym ->
                        AccessoryChip(sym, false) { performHaptic(); onText(sym) }
                    }
                }
                "SYSADMIN" -> {
                    listOf("|", "&&", ">", "~", "/", "-").forEach { sym ->
                        AccessoryChip(sym, false) { performHaptic(); onText(sym) }
                    }
                }
                "DEFAULT" -> {
                    listOf("/", "-", "|").forEach { sym ->
                        AccessoryChip(sym, false) { performHaptic(); onText(sym) }
                    }
                }
            }
            if (extraKeysPreset != "MINIMAL") {
                AccessoryChip("HOME", false) { performHaptic(); onKey(TerminalKey.HOME) }
                AccessoryChip("END", false) { performHaptic(); onKey(TerminalKey.END) }
                AccessoryChip("PGUP", false) { performHaptic(); onKey(TerminalKey.PAGE_UP) }
                AccessoryChip("PGDN", false) { performHaptic(); onKey(TerminalKey.PAGE_DOWN) }
            }
        }
    }
}

@Composable
internal fun AccessoryChip(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val bg by animateColorAsState(
        targetValue = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        label = "chipBg",
    )
    val fg by animateColorAsState(
        targetValue = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        label = "chipFg",
    )
    Surface(
        color = bg,
        shape = RoundedCornerShape(6.dp),
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            color = fg,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}
