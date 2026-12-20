package com.tether.app.ui.chat

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.tether.app.protocol.helpers.StopProgramsUi.View
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * W122 DMN-4A (stop-programs-dialog.tsx): the danger key commits only from the list (press 2; "checking" and "stopping" keep it inert),
 * nothing closes the confirm while stopping, and each state has the web's keys.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class StopProgramsSheetBehaviourTest {
    @get:Rule val rule = createComposeRule()
    private var commits = 0
    private var checks = 0
    private var closes = 0
    private var view by mutableStateOf<View>(View.Checking)

    private fun show(initial: View) {
        view = initial
        rule.setContent {
            ComposerHost(TetherSkin.Studio) {
                StopProgramsSheet(
                    view = view, name = StopProgramsFixtures.NAME, restartAvailable = true, identity = "s1" to 1, now = StopProgramsFixtures.NOW,
                    onCommit = { commits++ }, onCheck = { checks++ }, onClose = { closes++ },
                )
            }
        }
        rule.waitForIdle()
    }

    private fun key(name: String) = rule.onNodeWithTag(StopProgramsTags.key(name), useUnmergedTree = true)
    private fun keys(): List<String> = listOf("cancel", "commit", "done", "recheck", "close", "retry")
        .filter { rule.onAllNodesWithTag(StopProgramsTags.key(it), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }

    @Test fun theDangerKeyIsInertWhileCheckingAndStoppingAndCommitsOnceFromTheList() {
        show(View.Checking)
        key("commit").assertIsNotEnabled().performClick()
        rule.waitForIdle()
        assertEquals(0, commits)
        view = StopProgramsFixtures.view(StopProgramsShot.Stopping)
        rule.waitForIdle()
        key("commit").assertIsNotEnabled().performClick()
        rule.waitForIdle()
        assertEquals(0, commits)
        view = StopProgramsFixtures.view(StopProgramsShot.List)
        rule.waitForIdle()
        key("commit").assertIsEnabled().performClick()
        rule.waitForIdle()
        assertEquals(1, commits)
        assertEquals(0, checks)
    }

    @Test fun nothingClosesTheConfirmWhileStopping() {
        show(StopProgramsFixtures.view(StopProgramsShot.Stopping))
        key("cancel").assertIsNotEnabled()
        rule.onNodeWithContentDescription("Close", useUnmergedTree = true).performClick()
        rule.waitForIdle()
        assertEquals(0, closes)
        view = StopProgramsFixtures.view(StopProgramsShot.List)
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Close", useUnmergedTree = true).performClick()
        rule.waitForIdle()
        assertEquals(1, closes)
    }

    @Test fun eachStateHasTheWebsKeysAndCheckAgainOnlyReRunsTheDryRun() {
        val table = mapOf(
            StopProgramsShot.Checking to listOf("cancel", "commit"),
            StopProgramsShot.List to listOf("cancel", "commit"),
            StopProgramsShot.Empty to listOf("done"),
            StopProgramsShot.Done to listOf("done"),
            StopProgramsShot.Partial to listOf("done", "recheck"),
            StopProgramsShot.NoReply to listOf("recheck", "close"),
            StopProgramsShot.Busy to listOf("recheck", "close"),
            StopProgramsShot.StopFailed to listOf("recheck", "close"),
            StopProgramsShot.Error to listOf("close", "retry"),
            StopProgramsShot.Refused to listOf("close"),
        )
        show(View.Checking)
        for ((shot, expected) in table) {
            view = StopProgramsFixtures.view(shot)
            rule.waitForIdle()
            assertEquals(shot.id, expected.sorted(), keys().sorted())
        }
        view = StopProgramsFixtures.view(StopProgramsShot.Busy)
        rule.waitForIdle()
        key("recheck").performClick()
        rule.waitForIdle()
        assertEquals(1, checks)
        assertEquals(0, commits)
    }
}
