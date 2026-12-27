package com.baguse.sshworkspace

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test

class WorkspaceUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun createsTabSplitsPaneOpensPaletteAndNavigatesHome() {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Tab 1").fetchSemanticsNodes().isNotEmpty()
        }

        // Create a new tab
        composeRule.onNodeWithText("+").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000) {
            composeRule.onAllNodesWithText("Tab 2").fetchSemanticsNodes().isNotEmpty()
        }

        // Split focused pane horizontally
        composeRule.onNodeWithText("Split H").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000) {
            composeRule.onAllNodesWithText("Connect Server").fetchSemanticsNodes().size >= 2
        }

        // Open Command Palette
        composeRule.onNodeWithText("Cmd").performClick()
        composeRule.onNodeWithText("Command Palette & Snippets").assertIsDisplayed()
        composeRule.onNodeWithText("Close").performClick()

        // Navigate to Home and back to Workspace
        composeRule.onNodeWithText("Home").performClick()
        composeRule.onNodeWithText("Workspaces").assertIsDisplayed()
        composeRule.onNodeWithText("Workspace").performClick()
        composeRule.onNodeWithText("Tab 2").assertIsDisplayed()
    }
}
