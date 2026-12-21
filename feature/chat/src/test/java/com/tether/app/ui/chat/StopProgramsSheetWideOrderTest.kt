package com.tether.app.ui.chat

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import com.tether.app.protocol.helpers.StopProgramsUi.View
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The wide layout lays the keys in a row in the web's footer order (stop-programs-dialog.tsx:187-220), not the phone's column-reverse. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1024dp-h800dp-420dpi")
class StopProgramsSheetWideOrderTest {
    @get:Rule val rule = createComposeRule()
    private var view by mutableStateOf<View>(View.Checking)

    private fun leftToRight(): List<String> = listOf("cancel", "commit", "done", "recheck", "close", "retry")
        .filter { rule.onAllNodesWithTag(StopProgramsTags.key(it), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        .map { it to rule.onNodeWithTag(StopProgramsTags.key(it), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.left }
        .sortedBy { it.second }.map { it.first }

    @Test fun eachStateShowsTheKeysInTheWebsRowOrder() {
        rule.setContent {
            ComposerHost(TetherSkin.Studio) {
                StopProgramsSheet(
                    view = view, name = StopProgramsFixtures.NAME, restartAvailable = true, identity = "s1" to 1, now = StopProgramsFixtures.NOW,
                    onCommit = {}, onCheck = {}, onClose = {},
                )
            }
        }
        val table = mapOf(
            StopProgramsShot.Checking to listOf("cancel", "commit"),
            StopProgramsShot.List to listOf("cancel", "commit"),
            StopProgramsShot.Stopping to listOf("cancel", "commit"),
            StopProgramsShot.Empty to listOf("done"),
            StopProgramsShot.Done to listOf("done"),
            StopProgramsShot.Partial to listOf("recheck", "done"),
            StopProgramsShot.NoReply to listOf("recheck", "close"),
            StopProgramsShot.Busy to listOf("close", "recheck"),
            StopProgramsShot.StopFailed to listOf("close", "recheck"),
            StopProgramsShot.Error to listOf("close", "retry"),
            StopProgramsShot.Refused to listOf("close"),
        )
        for ((shot, expected) in table) {
            view = StopProgramsFixtures.view(shot)
            rule.waitForIdle()
            assertEquals(shot.id, expected, leftToRight())
        }
    }
}
