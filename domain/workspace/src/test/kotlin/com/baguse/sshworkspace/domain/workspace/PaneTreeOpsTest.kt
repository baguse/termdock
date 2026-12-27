package com.baguse.sshworkspace.domain.workspace

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PaneTreeOpsTest {

    private fun term(id: String) = PaneNode.Terminal(paneId = id, serverProfileId = null, title = id)

    @Test
    fun splitAndCloseNestedPanePreservesSibling() {
        val root = term("p1")
        val afterFirstSplit = PaneTreeOps.splitPane(
            root = root,
            targetPaneId = "p1",
            direction = SplitDirection.HORIZONTAL,
            newPane = term("p2"),
            splitId = "s1",
        )
        val afterSecondSplit = PaneTreeOps.splitPane(
            root = afterFirstSplit,
            targetPaneId = "p2",
            direction = SplitDirection.VERTICAL,
            newPane = term("p3"),
            splitId = "s2",
        )

        assertEquals(listOf("p1", "p2", "p3"), PaneTreeOps.collectPaneIds(afterSecondSplit))

        val afterCloseP2 = PaneTreeOps.closePane(afterSecondSplit, "p2")!!
        assertEquals(listOf("p1", "p3"), PaneTreeOps.collectPaneIds(afterCloseP2))

        val afterCloseP1 = PaneTreeOps.closePane(afterCloseP2, "p1")!!
        assertEquals(term("p3"), afterCloseP1)

        assertNull(PaneTreeOps.closePane(afterCloseP1, "p3"))
    }

    @Test
    fun updateSplitRatioClampsToValidBounds() {
        val split = PaneTreeOps.splitPane(
            root = term("p1"),
            targetPaneId = "p1",
            direction = SplitDirection.HORIZONTAL,
            newPane = term("p2"),
            splitId = "s1",
        )

        val updatedLow = PaneTreeOps.updateSplitRatio(split, "s1", 0.01f) as PaneNode.Split
        assertEquals(PaneNode.MIN_SPLIT_RATIO, updatedLow.ratio, 0.0001f)

        val updatedHigh = PaneTreeOps.updateSplitRatio(split, "s1", 0.99f) as PaneNode.Split
        assertEquals(PaneNode.MAX_SPLIT_RATIO, updatedHigh.ratio, 0.0001f)
    }
}
