package com.baguse.sshworkspace

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.baguse.sshworkspace.core.designsystem.SshWorkspaceTheme
import com.baguse.sshworkspace.feature.sftp.SftpViewModel
import com.baguse.sshworkspace.feature.sftp.ui.SftpScreen
import com.baguse.sshworkspace.feature.workspace.WorkspaceViewModel
import com.baguse.sshworkspace.feature.workspace.ui.WorkspaceScreen
import com.baguse.sshworkspace.poc.UnknownHostPromptState
import kotlinx.coroutines.CompletableDeferred
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel

class MainActivity : ComponentActivity() {
    private val hostTrustBridge: HostTrustBridge by inject()
    private val workspaceViewModel: WorkspaceViewModel by viewModel()
    private val sftpViewModel: SftpViewModel by viewModel()

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        enableEdgeToEdge()
        setContent {
            SshWorkspaceTheme(darkTheme = true) {
                var hostPrompt by remember { mutableStateOf<UnknownHostPromptState?>(null) }
                var showFiles by remember { mutableStateOf(false) }

                DisposableEffect(Unit) {
                    hostTrustBridge.activeHandler.value = { host, port, algo, fp ->
                        val deferred = CompletableDeferred<Boolean>()
                        hostPrompt = UnknownHostPromptState(host, port, algo, fp, deferred)
                        deferred.await().also { hostPrompt = null }
                    }
                    onDispose {
                        hostTrustBridge.activeHandler.value = null
                    }
                }

                hostPrompt?.let { prompt ->
                    AlertDialog(
                        onDismissRequest = { prompt.decision.complete(false) },
                        title = { Text("Verify SSH Host Key") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("${prompt.hostname}:${prompt.port} (${prompt.algorithm})")
                                Text(
                                    text = prompt.fingerprint,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                                Text("Trust this host key for future connections?")
                            }
                        },
                        confirmButton = {
                            Button(onClick = { prompt.decision.complete(true) }) {
                                Text("Trust")
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { prompt.decision.complete(false) }) {
                                Text("Reject")
                            }
                        },
                    )
                }

                if (showFiles) {
                    SftpScreen(
                        viewModel = sftpViewModel,
                        onBackToWorkspace = { showFiles = false },
                    )
                } else {
                    WorkspaceScreen(
                        edition = BuildConfig.FLAVOR,
                        viewModel = workspaceViewModel,
                        onOpenFiles = { showFiles = true },
                    )
                }
            }
        }
    }
}
