package com.baguse.sshworkspace.domain.workspace

import java.util.UUID

/**
 * Pure tree manipulation helpers for recursive [PaneNode] split layouts.
 */
object PaneTreeOps {

    fun splitPane(
        root: PaneNode,
        targetPaneId: String,
        direction: SplitDirection,
        newPane: PaneNode.Terminal,
        ratio: Float = PaneNode.DEFAULT_SPLIT_RATIO,
        splitId: String = UUID.randomUUID().toString(),
    ): PaneNode = when (root) {
        is PaneNode.Terminal -> {
            if (root.paneId == targetPaneId) {
                PaneNode.Split(
                    splitId = splitId,
                    direction = direction,
                    ratio = ratio.coerceIn(PaneNode.MIN_SPLIT_RATIO, PaneNode.MAX_SPLIT_RATIO),
                    first = root,
                    second = newPane,
                )
            } else {
                root
            }
        }

        is PaneNode.Split -> root.copy(
            first = splitPane(root.first, targetPaneId, direction, newPane, ratio, splitId),
            second = splitPane(root.second, targetPaneId, direction, newPane, ratio, splitId),
        )
    }

    /**
     * Removes [targetPaneId] from the tree and collapses its parent split to the surviving sibling.
     * Returns `null` if [targetPaneId] was the only pane in the tree.
     */
    fun closePane(root: PaneNode, targetPaneId: String): PaneNode? = when (root) {
        is PaneNode.Terminal -> if (root.paneId == targetPaneId) null else root
        is PaneNode.Split -> {
            val newFirst = closePane(root.first, targetPaneId)
            val newSecond = closePane(root.second, targetPaneId)
            when {
                newFirst == null -> newSecond
                newSecond == null -> newFirst
                else -> root.copy(first = newFirst, second = newSecond)
            }
        }
    }

    fun updateSplitRatio(
        root: PaneNode,
        splitId: String,
        newRatio: Float,
    ): PaneNode = when (root) {
        is PaneNode.Terminal -> root
        is PaneNode.Split -> {
            val clamped = newRatio.coerceIn(PaneNode.MIN_SPLIT_RATIO, PaneNode.MAX_SPLIT_RATIO)
            if (root.splitId == splitId) {
                root.copy(ratio = clamped)
            } else {
                root.copy(
                    first = updateSplitRatio(root.first, splitId, clamped),
                    second = updateSplitRatio(root.second, splitId, clamped),
                )
            }
        }
    }

    fun updatePaneServer(
        root: PaneNode,
        paneId: String,
        serverProfileId: String?,
        title: String,
    ): PaneNode = when (root) {
        is PaneNode.Terminal -> {
            if (root.paneId == paneId) {
                root.copy(serverProfileId = serverProfileId, title = title)
            } else {
                root
            }
        }

        is PaneNode.Split -> root.copy(
            first = updatePaneServer(root.first, paneId, serverProfileId, title),
            second = updatePaneServer(root.second, paneId, serverProfileId, title),
        )
    }

    fun collectPaneIds(root: PaneNode): List<String> = when (root) {
        is PaneNode.Terminal -> listOf(root.paneId)
        is PaneNode.Split -> collectPaneIds(root.first) + collectPaneIds(root.second)
    }

    fun findPane(root: PaneNode, paneId: String): PaneNode.Terminal? = when (root) {
        is PaneNode.Terminal -> if (root.paneId == paneId) root else null
        is PaneNode.Split -> findPane(root.first, paneId) ?: findPane(root.second, paneId)
    }
}
