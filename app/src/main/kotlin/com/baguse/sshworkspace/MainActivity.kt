package com.baguse.sshworkspace

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.baguse.sshworkspace.core.designsystem.SshWorkspaceTheme
import com.baguse.sshworkspace.domain.connection.ConnectorRegistry
import org.koin.android.ext.android.inject

class MainActivity : ComponentActivity() {
    private val connectorRegistry: ConnectorRegistry by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SshWorkspaceTheme {
                WorkspaceBootstrapScreen(
                    edition = BuildConfig.FLAVOR,
                    connectors = connectorRegistry.availableConnectors().map { it.displayName },
                )
            }
        }
    }
}

@Composable
private fun WorkspaceBootstrapScreen(
    edition: String,
    connectors: List<String>,
) {
    Scaffold { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "SSH Workspace ($edition)",
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                text = "Available Connectors: ${connectors.joinToString()}",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}
