package id.my.baguse.termdock.feature.home.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import id.my.baguse.termdock.domain.connection.ServerGroup
import id.my.baguse.termdock.domain.connection.SshConnectionProfile
import id.my.baguse.termdock.domain.connection.TransportConfig
import id.my.baguse.termdock.domain.workspace.Workspace
import id.my.baguse.termdock.feature.home.HomeViewModel
import id.my.baguse.termdock.feature.home.MultiExecResult
import id.my.baguse.termdock.feature.home.MultiExecStatus
import id.my.baguse.termdock.feature.home.ServerFilter

@Composable
fun HomeScreen(
    edition: String,
    viewModel: HomeViewModel,
    onOpenWorkspace: (workspaceId: String) -> Unit,
    onConnectServer: (SshConnectionProfile) -> Unit,
    onOpenFiles: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val state by viewModel.uiState.collectAsState()
    var showNewWorkspace by remember { mutableStateOf(false) }
    var showNewGroup by remember { mutableStateOf(false) }
    var showMultiExec by remember { mutableStateOf(false) }
    var groupAssignTarget by remember { mutableStateOf<SshConnectionProfile?>(null) }
    var editServerTarget by remember { mutableStateOf<SshConnectionProfile?>(null) }
    var deleteConfirmTitle by remember { mutableStateOf<String?>(null) }
    var deleteConfirmMessage by remember { mutableStateOf<String?>(null) }
    var deleteConfirmAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    if (deleteConfirmTitle != null && deleteConfirmAction != null) {
        AlertDialog(
            onDismissRequest = { deleteConfirmTitle = null; deleteConfirmAction = null },
            title = { Text(deleteConfirmTitle.orEmpty()) },
            text = { Text(deleteConfirmMessage.orEmpty(), style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                Button(
                    onClick = {
                        deleteConfirmAction?.invoke()
                        deleteConfirmTitle = null
                        deleteConfirmAction = null
                    },
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmTitle = null; deleteConfirmAction = null }) {
                    Text("Cancel")
                }
            },
        )
    }

    if (showNewWorkspace) {
        SingleNameDialog(
            title = "New Workspace",
            label = "Workspace name",
            onConfirm = {
                viewModel.createWorkspace(it)
                showNewWorkspace = false
            },
            onDismiss = { showNewWorkspace = false },
        )
    }

    if (showNewGroup) {
        SingleNameDialog(
            title = "New Server Group",
            label = "Group name",
            onConfirm = {
                viewModel.createGroup(it)
                showNewGroup = false
            },
            onDismiss = { showNewGroup = false },
        )
    }

    groupAssignTarget?.let { server ->
        AssignGroupDialog(
            server = server,
            groups = state.groups,
            onAssign = { groupId ->
                viewModel.assignGroup(server, groupId)
                groupAssignTarget = null
            },
            onDismiss = { groupAssignTarget = null },
        )
    }

    if (showMultiExec) {
        MultiExecDialog(
            servers = state.allServers,
            groups = state.groups,
            results = state.multiExecResults,
            isRunning = state.isMultiExecRunning,
            onRun = viewModel::runMultiServerCommand,
            onCancel = viewModel::cancelMultiExec,
            onDismiss = { showMultiExec = false },
        )
    }

    editServerTarget?.let { target ->
        EditServerBasicDialog(
            server = target,
            onSave = { name, host, port, user ->
                viewModel.updateServer(target, name, host, port, user)
                editServerTarget = null
            },
            onDismiss = { editServerTarget = null },
        )
    }

    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Terminal,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "Termdock ($edition)",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    state.workspaces.firstOrNull()?.let { ws ->
                        HomeChip("Workspace") { onOpenWorkspace(ws.id) }
                    }
                    HomeChip("Multi-Exec") { showMultiExec = true }
                    HomeChip("Files", onOpenFiles)
                    HomeChip("Settings", onOpenSettings)
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Workspaces", style = MaterialTheme.typography.titleMedium)
                        HomeChip("+ Workspace") { showNewWorkspace = true }
                    }
                }

                items(state.workspaces, key = { "ws-${it.id}" }) { ws ->
                    WorkspaceRow(
                        workspace = ws,
                        canDelete = state.workspaces.size > 1,
                        onOpen = { onOpenWorkspace(ws.id) },
                        onDelete = {
                            deleteConfirmTitle = "Delete Workspace?"
                            deleteConfirmMessage = "Delete workspace \"${ws.name}\" and its tab layout?"
                            deleteConfirmAction = { viewModel.deleteWorkspace(ws.id) }
                        },
                    )
                }

                item {
                    val activeGroup = (state.filter as? ServerFilter.Group)?.let { f ->
                        state.groups.firstOrNull { it.id == f.groupId }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Servers", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (activeGroup != null) {
                                HomeChip("Delete Group") {
                                    deleteConfirmTitle = "Delete Group?"
                                    deleteConfirmMessage = "Remove group \"${activeGroup.name}\"? Servers in it will be ungrouped."
                                    deleteConfirmAction = {
                                        viewModel.setFilter(ServerFilter.All)
                                        viewModel.deleteGroup(activeGroup.id)
                                    }
                                }
                            }
                            HomeChip("+ Group") { showNewGroup = true }
                        }
                    }
                }

                item {
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = viewModel::setSearchQuery,
                        label = { Text("Search servers, hosts, tags...") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                item {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilterChip(
                            label = "All",
                            selected = state.filter is ServerFilter.All,
                            onClick = { viewModel.setFilter(ServerFilter.All) },
                        )
                        FilterChip(
                            label = "Favorites",
                            selected = state.filter is ServerFilter.Favorites,
                            onClick = { viewModel.setFilter(ServerFilter.Favorites) },
                        )
                        state.groups.forEach { group ->
                            FilterChip(
                                label = group.name,
                                selected = (state.filter as? ServerFilter.Group)?.groupId == group.id,
                                onClick = { viewModel.setFilter(ServerFilter.Group(group.id)) },
                            )
                        }
                    }
                }

                if (state.filteredServers.isEmpty()) {
                    item {
                        Text(
                            text = "No matching servers. Open a Workspace pane to add or import servers.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 12.dp),
                        )
                    }
                } else {
                    items(state.filteredServers, key = { "srv-${it.id}" }) { server ->
                        val groupName = state.groups.firstOrNull { it.id == server.groupId }?.name
                        ServerRow(
                            server = server,
                            groupName = groupName,
                            onConnect = { onConnectServer(server) },
                            onEdit = { editServerTarget = server },
                            onToggleFavorite = { viewModel.toggleFavorite(server) },
                            onAssignGroup = { groupAssignTarget = server },
                            onDelete = {
                                deleteConfirmTitle = "Delete Server?"
                                deleteConfirmMessage = "Delete \"${server.name}\" (${server.username}@${server.hostname}:${server.port}) and its stored password?"
                                deleteConfirmAction = { viewModel.deleteServer(server.id) }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkspaceRow(
    workspace: Workspace,
    canDelete: Boolean,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(workspace.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "${workspace.tabs.size} tab(s)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HomeChip("Open", onOpen)
                if (canDelete) {
                    IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = "Delete workspace",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ServerRow(
    server: SshConnectionProfile,
    groupName: String?,
    onConnect: () -> Unit,
    onEdit: () -> Unit,
    onToggleFavorite: () -> Unit,
    onAssignGroup: () -> Unit,
    onDelete: () -> Unit,
) {
    val transportLabel = when (server.transport) {
        is TransportConfig.Cloudflared -> "Cloudflare"
        is TransportConfig.Socks5 -> "SOCKS5"
        is TransportConfig.HttpConnect -> "HTTP"
        is TransportConfig.JumpHost -> "Jump"
        is TransportConfig.Direct -> "Direct"
    }
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onConnect),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(server.name, style = MaterialTheme.typography.titleMedium)
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(4.dp),
                    ) {
                        Text(
                            text = transportLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                Text(
                    text = "${server.username}@${server.hostname}:${server.port}" +
                        (groupName?.let { " • $it" } ?: ""),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onToggleFavorite, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = if (server.isFavorite) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                        contentDescription = "Favorite",
                        tint = if (server.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(onClick = onEdit, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Edit server",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(onClick = onAssignGroup, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Folder,
                        contentDescription = "Assign group",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = "Delete server",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun AssignGroupDialog(
    server: SshConnectionProfile,
    groups: List<ServerGroup>,
    onAssign: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Assign Group: ${server.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onAssign(null) },
                ) {
                    Text("No Group", modifier = Modifier.padding(10.dp))
                }
                groups.forEach { group ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onAssign(group.id) },
                    ) {
                        Text(group.name, modifier = Modifier.padding(10.dp))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

@Composable
private fun SingleNameDialog(
    title: String,
    label: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf("") }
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
            Button(onClick = { onConfirm(text) }) { Text("Create") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun FilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    id.my.baguse.termdock.core.designsystem.TermdockChip(
        label = label,
        active = selected,
        onClick = onClick,
    )
}

@Composable
private fun MultiExecDialog(
    servers: List<SshConnectionProfile>,
    groups: List<ServerGroup>,
    results: List<MultiExecResult>,
    isRunning: Boolean,
    onRun: (Set<String>, String) -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedIds by remember { mutableStateOf(emptySet<String>()) }
    var command by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Multi-Server Execution") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Select target servers:", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    HomeChip("All") { selectedIds = servers.map { it.id }.toSet() }
                    HomeChip("Clear") { selectedIds = emptySet() }
                    groups.forEach { group ->
                        val groupServerIds = servers.filter { it.groupId == group.id }.map { it.id }.toSet()
                        if (groupServerIds.isNotEmpty()) {
                            HomeChip("+ ${group.name}") { selectedIds = selectedIds + groupServerIds }
                        }
                    }
                }
                servers.forEach { server ->
                    val selected = server.id in selectedIds
                    FilterChip(
                        label = "${if (selected) "[✓] " else ""}${server.name} (${server.hostname})",
                        selected = selected,
                        onClick = {
                            selectedIds = if (selected) selectedIds - server.id else selectedIds + server.id
                        },
                    )
                }
                OutlinedTextField(
                    value = command,
                    onValueChange = { command = it },
                    label = { Text("Command to execute") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (results.isNotEmpty()) {
                    Text("Results", style = MaterialTheme.typography.titleMedium)
                    results.forEach { res ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(8.dp)) {
                                val badge = when (res.status) {
                                    MultiExecStatus.RUNNING -> "Running..."
                                    MultiExecStatus.SUCCESS -> "Success"
                                    MultiExecStatus.FAILED -> "Failed"
                                }
                                Text("${res.serverName}: $badge", style = MaterialTheme.typography.labelMedium)
                                if (res.output.isNotBlank()) {
                                    Text(
                                        text = res.output,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (isRunning) {
                Button(onClick = onCancel) { Text("Cancel Run") }
            } else {
                Button(
                    onClick = { onRun(selectedIds, command) },
                    enabled = selectedIds.isNotEmpty() && command.isNotBlank(),
                ) { Text("Run on Selected") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

@Composable
private fun EditServerBasicDialog(
    server: SshConnectionProfile,
    onSave: (name: String, host: String, port: Int, user: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember(server.id) { mutableStateOf(server.name) }
    var host by remember(server.id) { mutableStateOf(server.hostname) }
    var port by remember(server.id) { mutableStateOf(server.port.toString()) }
    var user by remember(server.id) { mutableStateOf(server.username) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Server") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        label = { Text("Host") },
                        singleLine = true,
                        modifier = Modifier.weight(3f),
                    )
                    OutlinedTextField(
                        value = port,
                        onValueChange = { port = it.filter(Char::isDigit) },
                        label = { Text("Port") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(
                    value = user,
                    onValueChange = { user = it },
                    label = { Text("Username") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (host.isNotBlank() && user.isNotBlank()) {
                        onSave(name, host, port.toIntOrNull() ?: 22, user)
                    }
                },
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun HomeChip(
    label: String,
    onClick: () -> Unit,
) {
    id.my.baguse.termdock.core.designsystem.TermdockChip(
        label = label,
        active = false,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 6.dp),
        onClick = onClick,
    )
}
