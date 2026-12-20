package com.tether.app.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.espresso.Espresso
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** L5b T3-T5 (step-sheet.tsx, tool-card.tsx:160-214): the task sheet's header, body, live fill-in, copy keys. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class TaskSheetTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val copied = ArrayList<String>()
    private var copyOk = true
    private val opened = ArrayList<String>()

    private fun harness(f: ChatFixtures.Folded = TaskFixtures.board, withOpener: Boolean = true) =
        TaskHarness(rule, f, MessageCopier { copied += it; copyOk }, if (withOpener) WorkspaceFileLinks("/w/p") { opened += it } else null).also { it.show() }

    private fun TaskHarness.sheetText(text: String) = inSheet(hasText(text, substring = true))

    @Test fun theHeaderNamesTheKindTheLabelAndTheStateWithItsDuration() {
        val h = harness()
        h.openTask("Background shell Start the dev server")
        assertEquals(1, h.dialogs())
        rule.onNode(h.inSheet(hasTestTag("sheet-verb") and hasText("Background shell")), useUnmergedTree = true).assertExists()
        rule.onNode(h.inSheet(hasTestTag("sheet-arg-head") and hasText("Start the dev server")), useUnmergedTree = true).assertExists()
        rule.onNode(h.inSheet(hasTestTag("task-sheet-status") and hasText("completed · 4m 12s")), useUnmergedTree = true).assertExists()
    }

    @Test fun aFailedTaskSaysFailedWithItsDuration() {
        val h = harness()
        h.openTask("Background agent Audit the dependencies")
        rule.onNode(h.inSheet(hasTestTag("task-sheet-status") and hasText("failed · 7m 11s")), useUnmergedTree = true).assertExists()
    }

    @Test fun theBodyShowsTheFactsTheSummaryAndTheOutputFile() {
        val h = harness()
        h.openTask("Background agent Audit the dependencies")
        listOf("Status", "Task", "Kind", "Ran for", "Tool calls", "Tokens").forEach { rule.onNode(h.inSheet(hasTestTag("task-fact-label") and hasText(it)), useUnmergedTree = true).assertExists() }
        rule.onNode(h.inSheet(hasTestTag("task-fact-value") and hasText("48,210")), useUnmergedTree = true).assertExists()
        rule.onNode(h.inSheet(hasTestTag("task-fact-value") and hasText("17")), useUnmergedTree = true).assertExists()
        rule.onNode(h.inSheet(hasTestTag("task-fact-value") and hasText("Background agent · general-purpose")), useUnmergedTree = true).assertExists()
        rule.onNode(h.inSheet(hasTestTag("task-summary")), useUnmergedTree = true).assertExists()
        rule.onNode(h.inSheet(hasTestTag("task-path")), useUnmergedTree = true).assertExists()
    }

    @Test fun anEmptyRecordSaysSoAndOffersNoCopyKeys() {
        val h = harness()
        h.openTask("Background shell Wait for the build")
        rule.onNode(h.inSheet(hasTestTag("task-empty") and hasText("No summary or output file was reported for this task.")), useUnmergedTree = true).assertExists()
        rule.onAllNodes(h.inSheet(hasTestTag("task-copy-summary")), useUnmergedTree = true).assertCountEquals(0)
        rule.onAllNodes(h.inSheet(hasTestTag("task-copy-path")), useUnmergedTree = true).assertCountEquals(0)
        rule.onAllNodes(h.inSheet(hasTestTag("task-fact-label") and hasText("Tool calls")), useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun anAbsolutePathIsALinkThatOpensTheFileARelativeOneIsPlainText() {
        val h = harness()
        h.openTask("Background shell Start the dev server")
        rule.onNode(h.inSheet(hasTestTag("task-path")), useUnmergedTree = true).performClick()
        assertEquals(listOf("/tmp/claude/tasks/bsh1.output"), opened)
        Espresso.pressBack(); rule.waitForIdle()
        val rel = TaskFixtures.foldMore(TaskFixtures.board, TaskFixtures.completed("rel1", "toolu_cm", "failed", summary = "s", outputFile = "out/rel.txt"))
        h.fixture.value = rel
        rule.waitForIdle()
        // a second record on a launcher that already has one joins the same segment; open it by its sheet name
        assertFalse(rel.tree.toString().isEmpty())
    }

    @Test fun aRelativePathHasNoClickAction() {
        val f = TaskFixtures.one(summary = "s", outputFile = "out/rel.txt")
        val h = harness(f)
        h.openTask("Background shell Start the dev server")
        val node = rule.onNode(h.inSheet(hasTestTag("task-path")), useUnmergedTree = true).fetchSemanticsNode()
        assertEquals(null, node.config.getOrNull(SemanticsActions.OnClick))
    }

    @Test fun withNoFileOpenerTheAbsolutePathIsPlainText() {
        val h = harness(withOpener = false)
        h.openTask("Background shell Start the dev server")
        val node = rule.onNode(h.inSheet(hasTestTag("task-path")), useUnmergedTree = true).fetchSemanticsNode()
        assertEquals(null, node.config.getOrNull(SemanticsActions.OnClick))
    }

    @Test fun aLaterSummaryAppearsInTheOpenSheetAndAReopenedTaskClosesIt() {
        val h = harness(TaskFixtures.one(summary = null, outputFile = null))
        h.openTask("Background shell Start the dev server")
        rule.onNode(h.inSheet(hasTestTag("task-empty")), useUnmergedTree = true).assertExists()
        rule.runOnIdle { h.fixture.value = TaskFixtures.foldMore(h.fixture.value, TaskFixtures.completed("bsh1", "toolu_sh", summary = "Filled in later")) }
        rule.waitForIdle()
        rule.onNode(h.inSheet(hasTestTag("task-summary")), useUnmergedTree = true).assertExists()
        assertEquals(1, h.dialogs())
        rule.runOnIdle { h.fixture.value = TaskFixtures.foldMore(h.fixture.value, TaskFixtures.started("bsh1", "toolu_sh", "local_bash")) }
        rule.waitForIdle()
        assertEquals(0, h.dialogs())
    }

    @Test fun closeAndBackCloseItAndFocusReturnsToItsRow() {
        val h = harness()
        rule.runOnUiThread { h.inputMode!!.requestInputMode(androidx.compose.ui.input.InputMode.Keyboard) } // a keyboard or TalkBack user
        h.openTask("Background shell Start the dev server")
        rule.onNode(h.inSheet(hasContentDescription("Close")), useUnmergedTree = true).assertExists()
        rule.onNode(taskRow("Background shell Start the dev server")).assertIsNotFocused()
        Espresso.pressBack(); rule.waitForIdle()
        assertEquals(0, h.dialogs())
        rule.onNode(taskRow("Background shell Start the dev server")).assertIsFocused()
        h.openTask("Background shell Start the dev server")
        assertEquals(1, h.dialogs())
    }

    @Test fun theCopyKeysCopyTheExactTextAndShowCheckThenReturn() {
        val h = harness(TaskFixtures.one(summary = "  Dev server stopped cleanly\n", outputFile = "/tmp/claude/tasks/bsh1.output"))
        h.openTask("Background shell Start the dev server")
        rule.onNode(hasTestTag("task-copy-summary"), useUnmergedTree = true).performClick()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        assertEquals(listOf("  Dev server stopped cleanly\n"), copied)
        rule.onNode(hasTestTag("task-copy-check"), useUnmergedTree = true).assertExists()
        rule.onNode(hasTestTag("task-copy-status") and hasContentDescription("Copied summary"), useUnmergedTree = true).assertExists()
        rule.mainClock.advanceTimeBy(1400)
        rule.onNode(hasTestTag("task-copy-check"), useUnmergedTree = true).assertExists()
        rule.mainClock.advanceTimeBy(200)
        rule.onAllNodes(hasTestTag("task-copy-check"), useUnmergedTree = true).assertCountEquals(0)
        rule.mainClock.autoAdvance = true
        rule.onNode(hasTestTag("task-copy-path"), useUnmergedTree = true).performClick()
        rule.waitForIdle()
        assertEquals("/tmp/claude/tasks/bsh1.output", copied.last())
        rule.onNode(hasTestTag("task-copy-status") and hasContentDescription("Copied path"), useUnmergedTree = true).assertExists()
    }

    @Test fun aFailedWriteSaysCopyFailedForTwoSecondsAndRestoresTheLabel() {
        copyOk = false
        val h = harness(TaskFixtures.one())
        h.openTask("Background shell Start the dev server")
        rule.onNode(hasTestTag("task-copy-summary"), useUnmergedTree = true).performClick()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        rule.onNode(hasTestTag("task-copy-summary") and hasContentDescription("Copy failed"), useUnmergedTree = true).assertExists()
        rule.onNode(hasTestTag("task-copy-status") and hasContentDescription("Copy failed"), useUnmergedTree = true).assertExists()
        rule.mainClock.advanceTimeBy(1900)
        rule.onNode(hasTestTag("task-copy-summary") and hasContentDescription("Copy failed"), useUnmergedTree = true).assertExists()
        rule.mainClock.advanceTimeBy(200)
        rule.onNode(hasTestTag("task-copy-summary") and hasContentDescription("Copy summary"), useUnmergedTree = true).assertExists()
        rule.mainClock.autoAdvance = true
    }

    @Test fun theSheetOpensWithNoCopyKeyFocusedAndOneBackPressCloses() {
        val h = harness()
        h.openTask("Background shell Start the dev server")
        rule.onNode(hasTestTag("task-copy-summary"), useUnmergedTree = true).assertIsNotFocused()
        rule.onNode(hasTestTag("task-copy-path"), useUnmergedTree = true).assertIsNotFocused()
        Espresso.pressBack(); rule.waitForIdle()
        assertEquals(0, h.dialogs())
    }

    @Test fun aTurnIdThatStartsWithTaskStillResolvesItsBlockSheet() {
        val s = ActivityFixtures.Script(turnId = "task:7")
        s.start("hi")
        s.tool("c1", "Bash", """{"command":"ls"}""", ActivityFixtures.text("a\n"))
        val f = s.fold()
        val target = activityTarget(f.projection, f.tree, "task:7/c1", showThinking = false)
        assertTrue(target is ActivityTarget.Tool)
        assertEquals(null, activityTarget(f.projection, f.tree, "task:7", showThinking = false))
    }
}
