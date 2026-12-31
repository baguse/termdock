package id.my.baguse.termdock.feature.sftp.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import id.my.baguse.termdock.feature.sftp.RemoteEditorState

@Composable
internal fun RemoteFileEditorDialog(
    editor: RemoteEditorState,
    onContentChange: (String) -> Unit,
    onSave: (forceOverwrite: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val initialContent = remember(editor.remotePath) { editor.content }
    val isDirty = editor.content != initialContent
    var confirmDiscard by remember { mutableStateOf(false) }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard Unsaved Changes?") },
            text = { Text("You have unsaved edits in ${editor.fileName}.") },
            confirmButton = {
                Button(onClick = { confirmDiscard = false; onDismiss() }) { Text("Discard") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) { Text("Keep Editing") }
            },
        )
    }

    AlertDialog(
        onDismissRequest = {
            if (isDirty) confirmDiscard = true else onDismiss()
        },
        title = { Text(if (isDirty) "Edit: ${editor.fileName} *" else "Edit: ${editor.fileName}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (editor.hasConflict) {
                    Text(
                        text = "Conflict: remote file was modified since opening. Overwrite anyway?",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                editor.errorMessage?.let { err ->
                    Text(err, color = MaterialTheme.colorScheme.error)
                }
                OutlinedTextField(
                    value = editor.content,
                    onValueChange = onContentChange,
                    textStyle = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    ),
                    minLines = 8,
                    maxLines = 14,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(editor.hasConflict) },
                enabled = !editor.isSaving,
            ) {
                Text(if (editor.hasConflict) "Force Overwrite" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = { if (isDirty) confirmDiscard = true else onDismiss() }) {
                Text("Cancel")
            }
        },
    )
}

@Composable
internal fun SingleInputDialog(
    title: String,
    label: String,
    initialValue: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(onClick = { onConfirm(text) }) { Text("Confirm") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
internal fun ConfirmDeleteDialog(
    title: String,
    message: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = {
            Button(onClick = onConfirm) { Text("Delete") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
internal fun SmallActionChip(
    label: String,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    id.my.baguse.termdock.core.designsystem.TermdockChip(
        label = label,
        active = active,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        onClick = onClick,
    )
}

internal fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format("%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format("%.1f MB", mb)
    return String.format("%.1f GB", mb / 1024.0)
}
