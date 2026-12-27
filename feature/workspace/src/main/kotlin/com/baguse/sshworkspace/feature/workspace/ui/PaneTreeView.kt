package com.baguse.sshworkspace.feature.workspace.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.baguse.sshworkspace.domain.workspace.PaneNode
import com.baguse.sshworkspace.domain.workspace.SplitDirection
import com.baguse.sshworkspace.feature.workspace.PaneConnectionState
import com.baguse.sshworkspace.feature.workspace.WorkspaceSessionCoordinator
import com.baguse.sshworkspace.terminal.renderer.WorkspaceTerminalView

@Composable
fun PaneTreeView(
    node: PaneNode,
    focusedPaneId: String?,
    paneStates: Map<String, PaneConnectionState>,
    coordinator: WorkspaceSessionCoordinator,
    canClosePane: Boolean,
    fontSizeSp: Float = 13f,
    darkTheme: Boolean = true,
    onFocusPane: (String) -> Unit,
    onResizeSplit: (splitId: String, newRatio: Float) -> Unit,
    onConnectClick: (String) -> Unit,
    onDisconnectClick: (String) -> Unit,
    onClosePaneClick: (String) -> Unit,
    onViewLogsClick: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    when (node) {
        is PaneNode.Terminal -> {
            val isFocused = node.paneId == focusedPaneId
            val state = paneStates[node.paneId] ?: PaneConnectionState.Disconnected
            TerminalPaneCard(
                pane = node,
                isFocused = isFocused,
                connectionState = state,
                coordinator = coordinator,
                canClose = canClosePane,
                fontSizeSp = fontSizeSp,
                darkTheme = darkTheme,
                onFocus = { onFocusPane(node.paneId) },
                onConnectClick = { onConnectClick(node.paneId) },
                onDisconnectClick = { onDisconnectClick(node.paneId) },
                onCloseClick = { onClosePaneClick(node.paneId) },
                onViewLogsClick = onViewLogsClick,
                modifier = modifier,
            )
        }

        is PaneNode.Split -> {
            SplitPaneContainer(
                split = node,
                focusedPaneId = focusedPaneId,
                paneStates = paneStates,
                coordinator = coordinator,
                canClosePane = canClosePane,
                fontSizeSp = fontSizeSp,
                darkTheme = darkTheme,
                onFocusPane = onFocusPane,
                onResizeSplit = onResizeSplit,
                onConnectClick = onConnectClick,
                onDisconnectClick = onDisconnectClick,
                onClosePaneClick = onClosePaneClick,
                onViewLogsClick = onViewLogsClick,
                modifier = modifier,
            )
        }
    }
}

@Composable
private fun SplitPaneContainer(
    split: PaneNode.Split,
    focusedPaneId: String?,
    paneStates: Map<String, PaneConnectionState>,
    coordinator: WorkspaceSessionCoordinator,
    canClosePane: Boolean,
    fontSizeSp: Float = 13f,
    darkTheme: Boolean = true,
    onFocusPane: (String) -> Unit,
    onResizeSplit: (splitId: String, newRatio: Float) -> Unit,
    onConnectClick: (String) -> Unit,
    onDisconnectClick: (String) -> Unit,
    onClosePaneClick: (String) -> Unit,
    onViewLogsClick: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    var liveRatio by remember(split.splitId, split.ratio) { mutableFloatStateOf(split.safeRatio) }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val totalSizePx = with(density) {
            if (split.direction == SplitDirection.HORIZONTAL) maxWidth.toPx() else maxHeight.toPx()
        }.coerceAtLeast(1f)

        if (split.direction == SplitDirection.HORIZONTAL) {
            Row(modifier = Modifier.fillMaxSize()) {
                PaneTreeView(
                    node = split.first,
                    focusedPaneId = focusedPaneId,
                    paneStates = paneStates,
                    coordinator = coordinator,
                    canClosePane = canClosePane,
                    fontSizeSp = fontSizeSp,
                    darkTheme = darkTheme,
                    onFocusPane = onFocusPane,
                    onResizeSplit = onResizeSplit,
                    onConnectClick = onConnectClick,
                    onDisconnectClick = onDisconnectClick,
                    onClosePaneClick = onClosePaneClick,
                    onViewLogsClick = onViewLogsClick,
                    modifier = Modifier
                        .weight(liveRatio)
                        .fillMaxHeight(),
                )
                Box(
                    modifier = Modifier
                        .width(6.dp)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.outline)
                        .pointerInput(split.splitId, totalSizePx) {
                            detectDragGestures(
                                onDragEnd = { onResizeSplit(split.splitId, liveRatio) },
                                onDragCancel = { onResizeSplit(split.splitId, liveRatio) },
                            ) { change, dragAmount ->
                                change.consume()
                                liveRatio = (liveRatio + dragAmount.x / totalSizePx)
                                    .coerceIn(PaneNode.MIN_SPLIT_RATIO, PaneNode.MAX_SPLIT_RATIO)
                            }
                        },
                )
                PaneTreeView(
                    node = split.second,
                    focusedPaneId = focusedPaneId,
                    paneStates = paneStates,
                    coordinator = coordinator,
                    canClosePane = canClosePane,
                    fontSizeSp = fontSizeSp,
                    darkTheme = darkTheme,
                    onFocusPane = onFocusPane,
                    onResizeSplit = onResizeSplit,
                    onConnectClick = onConnectClick,
                    onDisconnectClick = onDisconnectClick,
                    onClosePaneClick = onClosePaneClick,
                    onViewLogsClick = onViewLogsClick,
                    modifier = Modifier
                        .weight(1f - liveRatio)
                        .fillMaxHeight(),
                )
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                PaneTreeView(
                    node = split.first,
                    focusedPaneId = focusedPaneId,
                    paneStates = paneStates,
                    coordinator = coordinator,
                    canClosePane = canClosePane,
                    fontSizeSp = fontSizeSp,
                    darkTheme = darkTheme,
                    onFocusPane = onFocusPane,
                    onResizeSplit = onResizeSplit,
                    onConnectClick = onConnectClick,
                    onDisconnectClick = onDisconnectClick,
                    onClosePaneClick = onClosePaneClick,
                    onViewLogsClick = onViewLogsClick,
                    modifier = Modifier
                        .weight(liveRatio)
                        .fillMaxWidth(),
                )
                Box(
                    modifier = Modifier
                        .height(6.dp)
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.outline)
                        .pointerInput(split.splitId, totalSizePx) {
                            detectDragGestures(
                                onDragEnd = { onResizeSplit(split.splitId, liveRatio) },
                                onDragCancel = { onResizeSplit(split.splitId, liveRatio) },
                            ) { change, dragAmount ->
                                change.consume()
                                liveRatio = (liveRatio + dragAmount.y / totalSizePx)
                                    .coerceIn(PaneNode.MIN_SPLIT_RATIO, PaneNode.MAX_SPLIT_RATIO)
                            }
                        },
                )
                PaneTreeView(
                    node = split.second,
                    focusedPaneId = focusedPaneId,
                    paneStates = paneStates,
                    coordinator = coordinator,
                    canClosePane = canClosePane,
                    fontSizeSp = fontSizeSp,
                    darkTheme = darkTheme,
                    onFocusPane = onFocusPane,
                    onResizeSplit = onResizeSplit,
                    onConnectClick = onConnectClick,
                    onDisconnectClick = onDisconnectClick,
                    onClosePaneClick = onClosePaneClick,
                    onViewLogsClick = onViewLogsClick,
                    modifier = Modifier
                        .weight(1f - liveRatio)
                        .fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun TerminalPaneCard(
    pane: PaneNode.Terminal,
    isFocused: Boolean,
    connectionState: PaneConnectionState,
    coordinator: WorkspaceSessionCoordinator,
    canClose: Boolean,
    fontSizeSp: Float,
    darkTheme: Boolean,
    onFocus: () -> Unit,
    onConnectClick: () -> Unit,
    onDisconnectClick: () -> Unit,
    onCloseClick: () -> Unit,
    onViewLogsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val borderColor = if (isFocused) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outline
    }
    val adapter = remember(pane.paneId) { coordinator.getOrCreateTerminal(pane.paneId) }
    val stableOnFocus = remember(pane.paneId, onFocus) { { onFocus() } }

    Column(
        modifier = modifier
            .fillMaxSize()
            .border(width = if (isFocused) 1.5.dp else 1.dp, color = borderColor)
            .clickable(onClick = onFocus),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f),
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(statusColor(connectionState)),
                )
                Text(
                    text = pane.title,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (connectionState is PaneConnectionState.Connected) {
                    Text(
                        text = "Disc",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.clickable(onClick = onDisconnectClick),
                    )
                } else {
                    Text(
                        text = "Conn",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable(onClick = onConnectClick),
                    )
                }
                if (canClose) {
                    Text(
                        text = "×",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.clickable(onClick = onCloseClick),
                    )
                }
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            WorkspaceTerminalView(
                adapter = adapter,
                modifier = Modifier.fillMaxSize(),
                fontSizeSp = fontSizeSp,
                darkTheme = darkTheme,
                onTerminalTap = stableOnFocus,
            )

            if (connectionState !is PaneConnectionState.Connected) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xCC0D1117))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    when (connectionState) {
                        is PaneConnectionState.Connecting -> {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp))
                            Text(
                                text = "Connecting...",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }

                        is PaneConnectionState.Failed -> {
                            Text(
                                text = connectionState.message,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(bottom = 8.dp),
                            )
                            Button(onClick = onConnectClick) {
                                Text("Retry / Select Server")
                            }
                            OutlinedButton(
                                onClick = onViewLogsClick,
                                modifier = Modifier.padding(top = 6.dp),
                            ) {
                                Text("View Connection Log")
                            }
                        }

                        is PaneConnectionState.Disconnected -> {
                            OutlinedButton(onClick = onConnectClick) {
                                Text("Connect Server")
                            }
                        }

                        is PaneConnectionState.Connected -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun statusColor(state: PaneConnectionState): Color = when (state) {
    is PaneConnectionState.Connected -> MaterialTheme.colorScheme.secondary
    is PaneConnectionState.Connecting -> MaterialTheme.colorScheme.primary
    is PaneConnectionState.Failed -> MaterialTheme.colorScheme.error
    is PaneConnectionState.Disconnected -> MaterialTheme.colorScheme.onSurfaceVariant
}
