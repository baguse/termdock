package com.baguse.sshworkspace.domain.workspace

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class WorkspaceModelTest {

    private val json = Json { encodeDefaults = true }

    @Test
    fun splitSafeRatioClampsOutOfRangeValues() {
        val left = PaneNode.Terminal(paneId = "p1", serverProfileId = "s1")
        val right = PaneNode.Terminal(paneId = "p2", serverProfileId = "s2")

        val tooSmall = PaneNode.Split("sp1", SplitDirection.HORIZONTAL, 0.02f, left, right)
        val tooLarge = PaneNode.Split("sp2", SplitDirection.VERTICAL, 0.99f, left, right)
        val valid = PaneNode.Split("sp3", SplitDirection.HORIZONTAL, 0.6f, left, right)

        assertEquals(PaneNode.MIN_SPLIT_RATIO, tooSmall.safeRatio, 0.0001f)
        assertEquals(PaneNode.MAX_SPLIT_RATIO, tooLarge.safeRatio, 0.0001f)
        assertEquals(0.6f, valid.safeRatio, 0.0001f)
    }

    @Test
    fun nestedWorkspaceRoundTripsThroughJson() {
        val nested = PaneNode.Split(
            splitId = "root-split",
            direction = SplitDirection.HORIZONTAL,
            ratio = 0.5f,
            first = PaneNode.Terminal(paneId = "p1", serverProfileId = "api", title = "API"),
            second = PaneNode.Split(
                splitId = "right-split",
                direction = SplitDirection.VERTICAL,
                ratio = 0.4f,
                first = PaneNode.Terminal(paneId = "p2", serverProfileId = "db", title = "DB"),
                second = PaneNode.Terminal(paneId = "p3", serverProfileId = "worker", title = "Worker"),
            ),
        )
        val workspace = Workspace(
            id = "ws-prod",
            name = "Production",
            tabs = listOf(WorkspaceTab(id = "tab-1", name = "Main", rootPane = nested, focusedPaneId = "p1")),
            activeTabId = "tab-1",
            createdAt = 1_000L,
            updatedAt = 2_000L,
        )

        val encoded = json.encodeToString(workspace)
        val decoded = json.decodeFromString<Workspace>(encoded)
        assertEquals(workspace, decoded)
    }
}
