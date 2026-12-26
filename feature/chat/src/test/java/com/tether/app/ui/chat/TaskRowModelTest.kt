package com.tether.app.ui.chat

import com.tether.app.protocol.helpers.BackgroundWorkGlyph
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.arr
import com.tether.app.protocol.tree.obj
import com.tether.app.protocol.tree.str
import com.tether.app.protocol.reduce.ev
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** L5b D1-D5 (step-row-model.ts:383-470, step-sheet.tsx:129-135, tool-card.tsx:174-187): the pure model of the task row and sheet. */
class TaskRowModelTest {
    private val board = TaskFixtures.board
    private val state: JsObj get() = board.tree

    private fun task(id: String): JsObj = state["backgroundTasks"].arr!!.map { it.obj!! }.first { it["taskId"].str == id }

    @Test fun onlyAnEndedRecordIsTerminal() {
        listOf("completed", "failed", "stopped", "killed").forEach { s -> assertTrue(s, isTerminalTask(JsObj.of("status" to com.tether.app.protocol.tree.JsStr(s)))) }
        assertFalse(isTerminalTask(JsObj.of("status" to com.tether.app.protocol.tree.JsStr("running"))))
        assertFalse(isTerminalTask(JsObj.of()))
    }

    @Test fun aRowSaysItsKindArgumentDurationAndState() {
        val sh = taskRowView(task("bsh1"), state, residue = false)
        assertEquals("Background shell", sh.verb)
        assertEquals(BackgroundWorkGlyph.Terminal, sh.glyph)
        assertEquals("Start the dev server", sh.arg)
        assertTrue(sh.prose)
        assertEquals("4m 12s", sh.meta)
        assertEquals("completed", sh.status)
        assertEquals(TaskStateGlyph.Check, sh.stateGlyph)
        assertEquals("Background shell Start the dev server 4m 12s, completed", sh.description)
        val ag = taskRowView(task("bag1"), state, residue = false)
        assertEquals("Background agent", ag.verb)
        assertEquals(TaskStateGlyph.AlertTriangle, ag.stateGlyph)
        assertEquals(TaskStateGlyph.CircleStop, taskRowView(task("bst1"), state, false).stateGlyph)
        assertEquals(TaskStateGlyph.OctagonX, taskRowView(task("bkl1"), state, false).stateGlyph)
        assertEquals("1:01:01", taskRowView(task("bkl1"), state, false).meta)
    }

    @Test fun eachTerminalStatusHasItsOwnStateGlyph() {
        mapOf("bsh1" to TaskStateGlyph.Check, "bag1" to TaskStateGlyph.AlertTriangle, "bst1" to TaskStateGlyph.CircleStop, "bkl1" to TaskStateGlyph.OctagonX)
            .forEach { (id, glyph) -> assertEquals(id, glyph, taskRowView(task(id), state, false).stateGlyph) }
    }

    @Test fun aCommandOnlyLauncherGivesACodeArgument() {
        val cm = taskRowView(task("bcm1"), state, residue = false)
        assertEquals("tail -f /var/log/app.log", cm.arg)
        assertFalse(cm.prose)
        assertEquals("45s", cm.meta)
    }

    @Test fun aResidueRowLeadsWithTheFirstSummaryLine() {
        val r = taskRowView(task("res1"), state, residue = true)
        assertEquals("Background task", r.verb)
        assertEquals(BackgroundWorkGlyph.Activity, r.glyph)
        assertEquals("Reviewed the diff …", r.arg)
        assertTrue(r.prose)
        assertEquals("", r.meta)
    }

    @Test fun aResidueWithAnOutputFileAndNoSummaryFallsBackToTheLabel() {
        val tree = TaskFixtures.foldMore(board, TaskFixtures.completed("abcd1234ef", null, "killed", outputFile = "/tmp/x.output")).tree
        val t = tree["backgroundTasks"].arr!!.map { it.obj!! }.first { it["taskId"].str == "abcd1234ef" }
        val r = taskRowView(t, tree, residue = true)
        assertEquals("task abcd1234", r.arg)
        assertFalse(r.prose)
    }

    @Test fun theArgumentIsCappedAt240() {
        val long = "x".repeat(400)
        val tree = TaskFixtures.foldMore(board, TaskFixtures.completed("res2", null, summary = long)).tree
        val t = tree["backgroundTasks"].arr!!.map { it.obj!! }.first { it["taskId"].str == "res2" }
        assertEquals(240, taskRowView(t, tree, residue = true).arg.length)
    }

    @Test fun rowsAnchorAfterTheirLauncherInProjectionOrderAndResidueNeedsSomethingToShow() {
        val a = anchorTaskRows(state)
        assertEquals(listOf("bsh1"), a.afterBlock["toolu_sh"]!!.map { it["taskId"].str })
        assertEquals(listOf("bag1"), a.afterBlock["toolu_ag"]!!.map { it["taskId"].str })
        assertEquals(setOf("toolu_sh", "toolu_ag", "toolu_cm", "toolu_st", "toolu_kl"), a.afterBlock.keys)
        // the id-less killed task with no summary and no output file shows nothing at all
        assertEquals(listOf("res1"), a.residue.map { it["taskId"].str })
    }

    @Test fun aTaskLaunchedInsideASubAgentThreadAnchorsOnTheTopLevelBlockThatOwnsIt() {
        val s = ActivityFixtures.Script()
        s.start("Survey")
        s.events += TaskFixtures.launcher("toolu_a", "Agent", { put("description", "Survey"); put("prompt", "p") })
        s.events += ev("subagent_message", "t1", ts = ActivityFixtures.T) {
                        put("parentToolUseId", "toolu_a")
            putJsonArray("items") {
                addJsonObject { put("key", "inner-1"); put("kind", "tool"); put("name", "Bash"); putJsonObject("input") { put("command", "make") } }
            }
        }
        s.events += TaskFixtures.completed("tin", "inner-1", summary = "built")
        val a = anchorTaskRows(s.fold().tree)
        assertEquals(listOf("tin"), a.afterBlock["toolu_a"]?.map { it["taskId"].str })
    }

    @Test fun aLauncherThatIsNotLoadedGivesNoRowAndARunningTaskGivesNone() {
        val tree = TaskFixtures.foldMore(
            board,
            TaskFixtures.completed("gone1", "toolu_missing", summary = "x"),
            TaskFixtures.started("run1", "toolu_sh", "local_bash"),
        ).tree
        val a = anchorTaskRows(tree)
        assertTrue(a.afterBlock.values.flatten().none { it["taskId"].str == "gone1" || it["taskId"].str == "run1" })
        assertEquals(listOf("bsh1"), TaskFixtures.foldMore(board).let { anchorTaskRows(it.tree).afterBlock["toolu_sh"] }!!.map { it["taskId"].str })
    }

    @Test fun aReopenedRecordHasNoRowAndNoTerminalTask() {
        val tree = TaskFixtures.foldMore(board, TaskFixtures.started("bsh1", "toolu_sh", "local_bash")).tree
        assertNull(terminalTask(tree, "bsh1"))
        assertTrue(anchorTaskRows(tree).afterBlock["toolu_sh"].isNullOrEmpty())
        assertEquals("bsh1", terminalTask(state, "bsh1")!!["taskId"].str)
    }

    @Test fun theCopyActionsAreSummaryThenPathAndNeverTrimmed() {
        assertEquals(listOf("Copy summary" to "Dev server stopped cleanly", "Copy path" to "/tmp/claude/tasks/bsh1.output"), taskCopyActions(task("bsh1")).map { it.label to it.text })
        assertEquals(listOf("summary", "path"), taskCopyActions(task("bsh1")).map { it.noun })
        assertEquals(listOf("Copied summary", "Copied path"), taskCopyActions(task("bsh1")).map { it.done })
        assertTrue(taskCopyActions(task("bkl1")).isEmpty())
        assertEquals(listOf("Copy summary"), taskCopyActions(task("res1")).map { it.label })
        val padded = TaskFixtures.foldMore(board, TaskFixtures.completed("pad", null, summary = "  keep me \n")).tree["backgroundTasks"].arr!!.map { it.obj!! }.first { it["taskId"].str == "pad" }
        assertEquals("  keep me \n", taskCopyActions(padded).single().text)
    }

    @Test fun theFactsComeInOrderAndOnlyWhenTheyExist() {
        val failed = taskFacts(task("bag1"), state).map { it.label to it.value }
        assertEquals(
            listOf("Status" to "failed", "Task" to "bag1", "Kind" to "Background agent · general-purpose", "Ran for" to "7m 11s", "Tool calls" to "17", "Tokens" to "48,210"),
            failed,
        )
        val killed = taskFacts(task("bkl1"), state).map { it.label }
        assertEquals(listOf("Status", "Task", "Kind", "Ran for"), killed)
        val noDuration = TaskFixtures.foldMore(board, TaskFixtures.completed("nd", "toolu_sh")).tree["backgroundTasks"].arr!!.map { it.obj!! }.first { it["taskId"].str == "nd" }
        assertEquals(listOf("Status", "Task", "Kind"), taskFacts(noDuration, state).map { it.label })
        assertEquals("1,234,567.891", groupedNumber(1234567.891))
    }
}
