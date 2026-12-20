package com.tether.app.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onNodeWithTag
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** ACTROW-b S1 (step-sheet.tsx:252-258): the activity sheet's copy keys sit above the card, the kind's primary then "Copy output". */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class StepCopyRowTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val copied = ArrayList<String>()

    private fun show(fixture: ChatFixtures.Folded) {
        rule.setContent {
            ChatHost(TetherSkin.StudioDark) {
                CompositionLocalProvider(LocalMessageCopier provides MessageCopier { copied += it; true }, LocalToolMediaLoader provides ToolFixtures.FakeLoader()) {
                    ChatTranscript(
                        projection = fixture.projection, tree = fixture.tree, showThinking = true, onFetchTurns = { _, _ -> },
                        zone = ChatFixtures.zone, showTimeline = false, groupToggles = allGroupsOpen(fixture),
                    )
                }
            }
        }
        rule.waitForIdle()
    }

    private fun key(noun: String) = hasTestTag("step-copy-$noun") and hasAnyAncestor(isDialog())

    @Test fun theShellSheetShowsCopyCommandThenCopyOutputAndATapCopiesTheExactCommand() {
        show(ActivityFixtures.finishedShell)
        rule.openRow("Ran git -C")
        rule.onNode(key("command"), useUnmergedTree = true).assertExists()
        rule.onNode(key("output"), useUnmergedTree = true).assertExists()
        val command = rule.onNode(key("command"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val output = rule.onNode(key("output"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("Copy command comes before Copy output", command.left < output.left || command.top < output.top)
        rule.onNode(key("command"), useUnmergedTree = true).performClick()
        rule.waitForIdle()
        assertEquals(listOf(ActivityFixtures.LONG_COMMAND), copied)
    }

    @Test fun aThinkingSheetHasCopyTextAndNeverCopyOutput() {
        show(ActivityFixtures.finishedShell)
        rule.onNodeWithTag("chat-transcript").performScrollToNode(thinkingRow)
        rule.onNode(thinkingRow).performClick()
        rule.waitForIdle()
        rule.onAllNodesWithTag("step-copy-text", useUnmergedTree = true).assertCountEquals(1)
        rule.onAllNodesWithTag("step-copy-output", useUnmergedTree = true).assertCountEquals(0)
        rule.onNode(key("text"), useUnmergedTree = true).performClick()
        rule.waitForIdle()
        assertEquals(listOf("Two commits matter here."), copied)
    }
}
