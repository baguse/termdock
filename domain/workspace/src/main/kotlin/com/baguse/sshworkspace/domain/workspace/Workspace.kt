package com.baguse.sshworkspace.domain.workspace

import kotlinx.serialization.Serializable

@Serializable
data class Workspace(
    val id: String,
    val name: String,
    val tabs: List<WorkspaceTab>,
    val activeTabId: String? = null,
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val createdAt: Long,
    val updatedAt: Long,
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

@Serializable
data class WorkspaceTab(
    val id: String,
    val name: String,
    val rootPane: PaneNode,
    val focusedPaneId: String? = null,
)

@Serializable
sealed interface PaneNode {
    @Serializable
    data class Terminal(
        val paneId: String,
        val serverProfileId: String?,
        val sessionId: String? = null,
        val title: String = "Terminal",
        val startupCommand: String? = null,
    ) : PaneNode

    @Serializable
    data class Split(
        val splitId: String,
        val direction: SplitDirection,
        val ratio: Float,
        val first: PaneNode,
        val second: PaneNode,
    ) : PaneNode {
        val safeRatio: Float
            get() = ratio.coerceIn(MIN_SPLIT_RATIO, MAX_SPLIT_RATIO)
    }

    companion object {
        const val MIN_SPLIT_RATIO = 0.15f
        const val MAX_SPLIT_RATIO = 0.85f
        const val DEFAULT_SPLIT_RATIO = 0.5f
    }
}

@Serializable
enum class SplitDirection {
    HORIZONTAL,
    VERTICAL,
}
