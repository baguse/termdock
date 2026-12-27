package com.baguse.sshworkspace.feature.workspace

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.result.contract.ActivityResultContracts

data class TermuxEnvironmentStatus(
    val isTermuxInstalled: Boolean,
    val hasDocumentsProvider: Boolean,
)

object TermuxDetector {
    private const val TERMUX_PACKAGE = "com.termux"
    private const val TERMUX_DOCUMENTS_AUTHORITY = "com.termux.documents"
    private const val TERMUX_SSH_DIR_DOC_ID = "/data/data/com.termux/files/home/.ssh"

    fun detect(context: Context): TermuxEnvironmentStatus {
        val pm = context.packageManager
        val installed = runCatching {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(TERMUX_PACKAGE, 0)
            true
        }.getOrDefault(false)

        val hasProvider = runCatching {
            @Suppress("DEPRECATION")
            pm.resolveContentProvider(TERMUX_DOCUMENTS_AUTHORITY, 0) != null
        }.getOrDefault(false)

        return TermuxEnvironmentStatus(
            isTermuxInstalled = installed,
            hasDocumentsProvider = hasProvider,
        )
    }

    fun buildTermuxSshInitialUri(): Uri =
        DocumentsContract.buildDocumentUri(TERMUX_DOCUMENTS_AUTHORITY, TERMUX_SSH_DIR_DOC_ID)
}

/**
 * SAF document picker that hints the system file picker to open Termux's `~/.ssh` folder when available.
 */
class OpenSshDocumentContract(
    private val initialUri: Uri?,
) : ActivityResultContracts.OpenDocument() {

    override fun createIntent(context: Context, input: Array<String>): Intent {
        return super.createIntent(context, input).apply {
            if (initialUri != null) {
                putExtra(DocumentsContract.EXTRA_INITIAL_URI, initialUri)
            }
        }
    }
}
