package com.tether.app.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** L5b T2 (step-row.tsx:84-128): the finished-task row's words, glyph, name, tap and open state. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class TaskRowBehaviourTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun harness(f: ChatFixtures.Folded = TaskFixtures.board) = TaskHarness(rule, f).also { it.show() }

    private fun reach(prefix: String) { rule.onNodeWithTag("chat-transcript").performScrollToNode(taskRow(prefix)) }

    private fun inRow(prefix: String, tag: String) = hasTestTag(tag) and hasAnyAncestor(taskRow(prefix))

    @Test fun everyStateShowsItsGlyphAndItsWordAndTheNameEndsWithTheStatus() {
        harness()
        listOf(
            "Background shell Start the dev server 4m 12s, completed" to "completed",
            "Background agent Audit the dependencies 7m 11s, failed" to "failed",
            "Background agent Survey the tests 1m 2s, stopped" to "stopped",
            "Background shell Wait for the build 1:01:01, killed" to "killed",
        ).forEach { (name, status) ->
            reach(name)
            rule.onNode(taskRow(name)).assertExists()
            rule.onNode(inRow(name, "task-state-$status"), useUnmergedTree = true).assertExists()
            rule.onNode(inRow(name, "task-row-status") and hasText(status), useUnmergedTree = true).assertExists()
        }
        // no meta, no gap in the name
        reach("Background shell tail -f /var/log/app.log 45s, completed")
        rule.onNode(taskRow("Background shell tail -f /var/log/app.log 45s, completed")).assertExists()
    }

    @Test fun aResidueRowIsABackgroundTaskLedByItsSummaryLine() {
        harness()
        reach("Background task Reviewed the diff …, completed")
        rule.onNode(taskRow("Background task Reviewed the diff …, completed")).assertExists()
    }

    @Test fun aTapOpensTheTaskSheetAndItsRowReadsExpanded() {
        val h = harness()
        val name = "Background shell Start the dev server"
        reach(name)
        assertEquals("Collapsed", rule.onNode(taskRow(name)).fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
        h.openTask(name)
        assertEquals(1, h.dialogs())
        assertEquals("Expanded", rule.onNode(taskRow(name)).fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
    }

    @Test fun aFailedWordIsNotTheColourOfACompletedWord() {
        harness()
        fun ink(name: String): androidx.compose.ui.graphics.Color {
            reach(name)
            val node = rule.onNode(inRow(name, "task-row-status"), useUnmergedTree = true).fetchSemanticsNode()
            val results = ArrayList<androidx.compose.ui.text.TextLayoutResult>()
            node.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
            return results.first().layoutInput.style.color
        }
        assertNotEquals(ink("Background shell Start the dev server"), ink("Background agent Audit the dependencies"))
    }

    @Test fun aRunningTaskHasNoRowAndAReopenedOneLosesIt() {
        val h = harness(TaskFixtures.one())
        rule.onAllNodes(hasTestTag("task-row")).assertCountEquals(1)
        rule.runOnIdle { h.fixture.value = TaskFixtures.foldMore(h.fixture.value, TaskFixtures.started("bsh1", "toolu_sh", "local_bash")) }
        rule.waitForIdle()
        rule.onAllNodes(hasTestTag("task-row")).assertCountEquals(0)
    }
}
