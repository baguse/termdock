package id.my.baguse.termdock.feature.workspace.ui

import android.content.Intent
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import id.my.baguse.termdock.domain.workspace.PaneNode
import id.my.baguse.termdock.domain.workspace.SplitDirection
import id.my.baguse.termdock.feature.workspace.PaneConnectionState
import id.my.baguse.termdock.feature.workspace.WorkspaceSessionCoordinator
import id.my.baguse.termdock.terminal.renderer.WorkspaceTerminalView

@Composable
fun PaneTreeView(
    node: PaneNode,
    focusedPaneId: String?,
    paneStates: Map<String, PaneConnectionState>,
    coordinator: WorkspaceSessionCoordinator,
    canClosePane: Boolean,
    fontSizeSp: Float = 13f,
    darkTheme: Boolean = true,
    terminalBgColor: Color = if (darkTheme) Color(0xFF0D1117) else Color(0xFFF6F8FA),
    terminalFgColor: Color = if (darkTheme) Color(0xFFE6EDF3) else Color(0xFF1F2328),
    onFontSizeChange: (Float) -> Unit = {},
    onFocusPane: (String) -> Unit,
    onResizeSplit: (splitId: String, newRatio: Float) -> Unit,
    onConnectClick: (String) -> Unit,
    onCancelConnectClick: (String) -> Unit = {},
    onDisconnectClick: (String) -> Unit,
    onClosePaneClick: (String) -> Unit,
    onViewLogsClick: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    when (node) {
        is PaneNode.Terminal -> {
            val isFocused = node.paneId == focusedPaneId
            val state = paneStates[node.paneId] ?: PaneConnectionState.Disconnected
            val stableFocus = remember(node.paneId, onFocusPane) { { onFocusPane(node.paneId) } }
            val stableConnect = remember(node.paneId, onConnectClick) { { onConnectClick(node.paneId) } }
            val stableCancel = remember(node.paneId, onCancelConnectClick) { { onCancelConnectClick(node.paneId) } }
            val stableDisconnect = remember(node.paneId, onDisconnectClick) { { onDisconnectClick(node.paneId) } }
            val stableClose = remember(node.paneId, onClosePaneClick) { { onClosePaneClick(node.paneId) } }
            TerminalPaneCard(
                pane = node,
                isFocused = isFocused,
                connectionState = state,
                coordinator = coordinator,
                canClose = canClosePane,
                fontSizeSp = fontSizeSp,
                darkTheme = darkTheme,
                terminalBgColor = terminalBgColor,
                terminalFgColor = terminalFgColor,
                onFontSizeChange = onFontSizeChange,
                onFocus = stableFocus,
                onConnectClick = stableConnect,
                onCancelConnectClick = stableCancel,
                onDisconnectClick = stableDisconnect,
                onCloseClick = stableClose,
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
                terminalBgColor = terminalBgColor,
                terminalFgColor = terminalFgColor,
                onFontSizeChange = onFontSizeChange,
                onFocusPane = onFocusPane,
                onResizeSplit = onResizeSplit,
                onConnectClick = onConnectClick,
                onCancelConnectClick = onCancelConnectClick,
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
    terminalBgColor: Color = if (darkTheme) Color(0xFF0D1117) else Color(0xFFF6F8FA),
    terminalFgColor: Color = if (darkTheme) Color(0xFFE6EDF3) else Color(0xFF1F2328),
    onFontSizeChange: (Float) -> Unit = {},
    onFocusPane: (String) -> Unit,
    onResizeSplit: (splitId: String, newRatio: Float) -> Unit,
    onConnectClick: (String) -> Unit,
    onCancelConnectClick: (String) -> Unit = {},
    onDisconnectClick: (String) -> Unit,
    onClosePaneClick: (String) -> Unit,
    onViewLogsClick: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val persistedRatio = split.safeRatio
    var committedRatio by remember(split.splitId) { mutableFloatStateOf(persistedRatio) }
    LaunchedEffect(persistedRatio) {
        committedRatio = persistedRatio
    }
    val dragRatio = remember(split.splitId) { mutableFloatStateOf(committedRatio) }
    var isDragging by remember(split.splitId) { mutableStateOf(false) }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val totalSizePx = with(density) {
            if (split.direction == SplitDirection.HORIZONTAL) maxWidth.toPx() else maxHeight.toPx()
        }.coerceAtLeast(1f)
        val minPanePx = with(density) { 160.dp.toPx() }
        val minRatio = if (totalSizePx > minPanePx * 2f) {
            maxOf(PaneNode.MIN_SPLIT_RATIO, minPanePx / totalSizePx)
        } else {
            PaneNode.MIN_SPLIT_RATIO
        }
        val maxRatio = (1f - minRatio).coerceAtMost(PaneNode.MAX_SPLIT_RATIO)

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
                    terminalBgColor = terminalBgColor,
                    terminalFgColor = terminalFgColor,
                    onFontSizeChange = onFontSizeChange,
                    onFocusPane = onFocusPane,
                    onResizeSplit = onResizeSplit,
                    onConnectClick = onConnectClick,
                    onCancelConnectClick = onCancelConnectClick,
                    onDisconnectClick = onDisconnectClick,
                    onClosePaneClick = onClosePaneClick,
                    onViewLogsClick = onViewLogsClick,
                    modifier = Modifier
                        .weight(committedRatio)
                        .fillMaxHeight(),
                )
                SplitResizeHandle(
                    isHorizontalSplit = true,
                    totalSizePx = totalSizePx,
                    onDragStart = {
                        dragRatio.floatValue = committedRatio
                        isDragging = true
                    },
                    onDragDelta = { deltaPx ->
                        dragRatio.floatValue = (dragRatio.floatValue + deltaPx / totalSizePx)
                            .coerceIn(minRatio, maxRatio)
                    },
                    onDragFinished = {
                        val target = dragRatio.floatValue
                        isDragging = false
                        committedRatio = target
                        onResizeSplit(split.splitId, target)
                    },
                    onDragCancelled = {
                        isDragging = false
                        dragRatio.floatValue = committedRatio
                    },
                    onDoubleTapReset = {
                        isDragging = false
                        dragRatio.floatValue = 0.5f
                        committedRatio = 0.5f
                        onResizeSplit(split.splitId, 0.5f)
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
                    terminalBgColor = terminalBgColor,
                    terminalFgColor = terminalFgColor,
                    onFontSizeChange = onFontSizeChange,
                    onFocusPane = onFocusPane,
                    onResizeSplit = onResizeSplit,
                    onConnectClick = onConnectClick,
                    onCancelConnectClick = onCancelConnectClick,
                    onDisconnectClick = onDisconnectClick,
                    onClosePaneClick = onClosePaneClick,
                    onViewLogsClick = onViewLogsClick,
                    modifier = Modifier
                        .weight(1f - committedRatio)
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
                    terminalBgColor = terminalBgColor,
                    terminalFgColor = terminalFgColor,
                    onFontSizeChange = onFontSizeChange,
                    onFocusPane = onFocusPane,
                    onResizeSplit = onResizeSplit,
                    onConnectClick = onConnectClick,
                    onCancelConnectClick = onCancelConnectClick,
                    onDisconnectClick = onDisconnectClick,
                    onClosePaneClick = onClosePaneClick,
                    onViewLogsClick = onViewLogsClick,
                    modifier = Modifier
                        .weight(committedRatio)
                        .fillMaxWidth(),
                )
                SplitResizeHandle(
                    isHorizontalSplit = false,
                    totalSizePx = totalSizePx,
                    onDragStart = {
                        dragRatio.floatValue = committedRatio
                        isDragging = true
                    },
                    onDragDelta = { deltaPx ->
                        dragRatio.floatValue = (dragRatio.floatValue + deltaPx / totalSizePx)
                            .coerceIn(minRatio, maxRatio)
                    },
                    onDragFinished = {
                        val target = dragRatio.floatValue
                        isDragging = false
                        committedRatio = target
                        onResizeSplit(split.splitId, target)
                    },
                    onDragCancelled = {
                        isDragging = false
                        dragRatio.floatValue = committedRatio
                    },
                    onDoubleTapReset = {
                        isDragging = false
                        dragRatio.floatValue = 0.5f
                        committedRatio = 0.5f
                        onResizeSplit(split.splitId, 0.5f)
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
                    terminalBgColor = terminalBgColor,
                    terminalFgColor = terminalFgColor,
                    onFontSizeChange = onFontSizeChange,
                    onFocusPane = onFocusPane,
                    onResizeSplit = onResizeSplit,
                    onConnectClick = onConnectClick,
                    onCancelConnectClick = onCancelConnectClick,
                    onDisconnectClick = onDisconnectClick,
                    onClosePaneClick = onClosePaneClick,
                    onViewLogsClick = onViewLogsClick,
                    modifier = Modifier
                        .weight(1f - committedRatio)
                        .fillMaxWidth(),
                )
            }
        }

        if (isDragging) {
            if (split.direction == SplitDirection.HORIZONTAL) {
                Box(
                    modifier = Modifier
                        .offset { IntOffset(x = (dragRatio.floatValue * totalSizePx).roundToInt() - 2, y = 0) }
                        .width(4.dp)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.primary),
                )
            } else {
                Box(
                    modifier = Modifier
                        .offset { IntOffset(x = 0, y = (dragRatio.floatValue * totalSizePx).roundToInt() - 2) }
                        .height(4.dp)
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.primary),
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
    terminalBgColor: Color,
    terminalFgColor: Color,
    onFontSizeChange: (Float) -> Unit = {},
    onFocus: () -> Unit,
    onConnectClick: () -> Unit,
    onCancelConnectClick: () -> Unit,
    onDisconnectClick: () -> Unit,
    onCloseClick: () -> Unit,
    onViewLogsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val borderColor by animateColorAsState(
        targetValue = if (isFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        label = "paneBorder",
    )
    val adapter = remember(pane.paneId) { coordinator.getOrCreateTerminal(pane.paneId) }
    val meta by remember(pane.paneId, coordinator) {
        coordinator.paneMeta
            .map { it[pane.paneId] }
            .distinctUntilChanged()
    }.collectAsState(initial = null)
    val stableOnFocus = remember(pane.paneId, onFocus) { { onFocus() } }

    Column(
        modifier = modifier
            .fillMaxSize()
            .border(width = if (isFocused) 1.5.dp else 1.dp, color = borderColor),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .clickable(onClick = onFocus)
                .padding(horizontal = 10.dp, vertical = 6.dp),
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
                Icon(
                    imageVector = Icons.Rounded.Terminal,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
                val currentMeta = meta
                Text(
                    text = currentMeta?.terminalTitle?.takeIf { it.isNotBlank() } ?: pane.title,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (connectionState is PaneConnectionState.Connected && currentMeta != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(4.dp),
                    ) {
                        val badge = if (currentMeta.connectLatencyMs != null) {
                            "${currentMeta.transportLabel} · ${currentMeta.connectLatencyMs}ms"
                        } else {
                            currentMeta.transportLabel
                        }
                        Text(
                            text = badge,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                    }
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (connectionState is PaneConnectionState.Connected) {
                    Icon(
                        imageVector = Icons.Rounded.LinkOff,
                        contentDescription = "Disconnect",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(18.dp)
                            .clickable(onClick = onDisconnectClick),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Link,
                        contentDescription = "Connect",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .size(18.dp)
                            .clickable(onClick = onConnectClick),
                    )
                }
                if (canClose) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close pane",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(18.dp)
                            .clickable(onClick = onCloseClick),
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
                backgroundColor = terminalBgColor,
                foregroundColor = terminalFgColor,
                isConnected = connectionState is PaneConnectionState.Connected,
                onFontSizeChange = onFontSizeChange,
                onTerminalTap = stableOnFocus,
            )

            if (connectionState !is PaneConnectionState.Connected) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background.copy(alpha = 0.88f))
                        .clickable(
                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication = null,
                            onClick = onFocus,
                        )
                        .padding(16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            when (connectionState) {
                                is PaneConnectionState.Connecting -> {
                                    val context = LocalContext.current
                                    var slowConnect by remember(pane.paneId) { mutableStateOf(false) }
                                    var termuxLaunchIntent by remember(context) { mutableStateOf<Intent?>(null) }
                                    LaunchedEffect(context) {
                                        termuxLaunchIntent = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                            context.packageManager.getLaunchIntentForPackage("com.termux")
                                        }
                                    }
                                    LaunchedEffect(connectionState, pane.paneId) {
                                        slowConnect = false
                                        delay(3_000)
                                        slowConnect = true
                                    }
                                    val looksLikeTermux = remember(pane.title) {
                                        pane.title.contains("termux", ignoreCase = true) ||
                                            pane.title.contains("127.0.0.1") ||
                                            pane.title.contains("localhost") ||
                                            pane.title.contains(":8022")
                                    }
                                    CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                                    Text(
                                        text = "Connecting to ${pane.title}...",
                                        style = MaterialTheme.typography.bodyMedium,
                                        textAlign = TextAlign.Center,
                                    )
                                    if (slowConnect && looksLikeTermux && termuxLaunchIntent != null) {
                                        Text(
                                            text = "Termux may be frozen in the background by Android. Open Termux or enable Termux Wake Lock to resume sshd.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center,
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        val launchIntent = termuxLaunchIntent
                                        if (slowConnect && looksLikeTermux && launchIntent != null) {
                                            Button(
                                                onClick = {
                                                    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                    runCatching { context.startActivity(launchIntent) }
                                                },
                                            ) {
                                                Text("Open Termux")
                                            }
                                        }
                                        OutlinedButton(onClick = onCancelConnectClick) {
                                            Text("Cancel")
                                        }
                                    }
                                }

                                is PaneConnectionState.Failed -> {
                                    Icon(
                                        imageVector = Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(28.dp),
                                    )
                                    Text(
                                        text = connectionState.message,
                                        color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.bodyMedium,
                                        textAlign = TextAlign.Center,
                                    )
                                    Button(onClick = onConnectClick) {
                                        Text("Retry / Select Server")
                                    }
                                    OutlinedButton(onClick = onViewLogsClick) {
                                        Text("View Connection Log")
                                    }
                                }

                                is PaneConnectionState.Disconnected -> {
                                    Icon(
                                        imageVector = Icons.Rounded.Terminal,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(28.dp),
                                    )
                                    Text(
                                        text = "Ready to connect",
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Button(onClick = onConnectClick) {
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
    }
}

@Composable
private fun SplitResizeHandle(
    isHorizontalSplit: Boolean,
    totalSizePx: Float,
    onDragStart: () -> Unit,
    onDragDelta: (Float) -> Unit,
    onDragFinished: () -> Unit,
    onDragCancelled: () -> Unit,
    onDoubleTapReset: () -> Unit,
) {
    var dragging by remember { mutableStateOf(false) }
    var lastTapUptimeMs by remember { mutableStateOf(0L) }
    val pillColor = if (dragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
    val trackColor = if (dragging) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)

    Box(
        modifier = (if (isHorizontalSplit) {
            Modifier.width(18.dp).fillMaxHeight()
        } else {
            Modifier.height(18.dp).fillMaxWidth()
        })
            .background(trackColor)
            .pointerInput(isHorizontalSplit, totalSizePx) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    dragging = true
                    onDragStart()
                    var moved = false
                    val completed = drag(down.id) { change ->
                        val delta = change.positionChange()
                        val axisDelta = if (isHorizontalSplit) delta.x else delta.y
                        if (axisDelta != 0f) {
                            moved = true
                            onDragDelta(axisDelta)
                        }
                        change.consume()
                    }
                    dragging = false
                    if (completed) {
                        if (!moved) {
                            val now = down.uptimeMillis
                            if (now - lastTapUptimeMs in 1..300L) {
                                lastTapUptimeMs = 0L
                                onDoubleTapReset()
                                return@awaitEachGesture
                            }
                            lastTapUptimeMs = now
                            onDragCancelled()
                        } else {
                            onDragFinished()
                        }
                    } else {
                        onDragCancelled()
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = (if (isHorizontalSplit) {
                Modifier.width(4.dp).height(40.dp)
            } else {
                Modifier.width(40.dp).height(4.dp)
            })
                .clip(RoundedCornerShape(2.dp))
                .background(pillColor),
        )
    }
}

@Composable
private fun statusColor(state: PaneConnectionState): Color = when (state) {
    is PaneConnectionState.Connected -> MaterialTheme.colorScheme.secondary
    is PaneConnectionState.Connecting -> MaterialTheme.colorScheme.primary
    is PaneConnectionState.Failed -> MaterialTheme.colorScheme.error
    is PaneConnectionState.Disconnected -> MaterialTheme.colorScheme.onSurfaceVariant
}
