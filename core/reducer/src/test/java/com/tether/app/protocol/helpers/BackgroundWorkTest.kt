package com.tether.app.protocol.helpers

import com.tether.app.protocol.BackgroundStopTarget
import com.tether.app.protocol.fold.stoppableBackgroundTaskCount
import com.tether.app.protocol.fold.stoppableBackgroundTaskIds
import com.tether.app.protocol.tree.JsCodec
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.obj
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Port of tests/background-work-rows.test.mjs + background-band.test.mjs (labels, glyphs, words, order, wound words, the codex gate, the fold). */
class BackgroundWorkTest {
    private fun tree(json: String): JsObj = JsCodec.parse(json).obj!!

    private val twoTasks = tree(
        """{"turnOrder":["u1"],"turnsById":{"u1":{"blocksById":{"tool1":{"kind":"tool","input":{"command":"npm run dev\nsecond line"}},"tool2":{"kind":"tool","input":{"description":"  Review   the diff "}}}}},
        "backgroundTasks":[
          {"taskId":"abcdefghijkl","taskType":"local_bash","status":"running","toolUseId":"tool1","startedAt":5},
          {"taskId":"zzzzzzzzzzzz","taskType":"local_agent","status":"running","toolUseId":"tool2"},
          {"taskId":"nonenonenone","status":"running","subagentType":"explorer"}],
        "backgroundTerminals":2,
        "spawnedRuns":[{"runId":"r1","status":"running","origin":"spawned","title":"Spawned helper"},{"runId":"r2","status":"done","origin":"spawned"}]}""",
    )

    @Test fun claudeTasksGetNounGlyphLabelAndWordsInProjectionOrder() {
        val rows = BackgroundWork.rows(twoTasks, "claude", persistentSessions = true)
        assertEquals(listOf("task:abcdefghijkl", "task:zzzzzzzzzzzz", "task:nonenonenone", "run:r1"), rows.map { it.key })
        val shell = rows[0]
        assertEquals("Background shell", shell.noun)
        assertEquals(BackgroundWorkGlyph.Terminal, shell.glyph)
        assertEquals("npm run dev", shell.label)
        assertTrue(shell.labelIsCode)
        assertEquals("Stop background shell: npm run dev", shell.stopName)
        // AI-A1b: one whole sentence per kind, none built from the drawn noun.
        assertEquals(
            listOf("Stop background agent: task a", "Stop background task: task b"),
            BackgroundWork.rows(
                tree("""{"turnOrder":[],"turnsById":{},"backgroundTasks":[{"taskId":"a","taskType":"subagent","status":"running"},{"taskId":"b","taskType":"other","status":"running"}]}"""),
                "claude",
                persistentSessions = true,
            ).map { it.stopName },
        )
        assertEquals("Stops this task. Claude is told it stopped and may reply right away.", shell.nextWords)
        assertEquals("running|idle", shell.record)
        assertEquals("tool1", shell.launcherToolId)
        assertEquals(5.0, shell.startedAt!!, 0.0)
        assertEquals("Review the diff", rows[1].label)
        assertEquals(BackgroundWorkGlyph.Bot, rows[1].glyph)
        assertEquals("explorer", rows[2].label)
        assertEquals(BackgroundWorkGlyph.Activity, rows[2].glyph)
        assertEquals("Stop spawned agent: Spawned helper", rows[3].stopName)
    }

    @Test fun aLongLabelIsBoundedAt80WithAnEllipsis() {
        val t = tree("""{"turnOrder":["u"],"turnsById":{"u":{"blocksById":{"x":{"kind":"tool","input":{"description":"${"a".repeat(100)}"}}}}},"backgroundTasks":[{"taskId":"t","taskType":"local_bash","status":"running","toolUseId":"x"}]}""")
        val row = BackgroundWork.rows(t, "claude", persistentSessions = true).single()
        assertEquals("a".repeat(80) + "…", row.label)
        assertEquals("a".repeat(100), row.fullLabel)
    }

    @Test fun woundWordsShortenOnAHandedOffSourceOrAHandoverUnderway() {
        val rows = BackgroundWork.rows(twoTasks, "claude", persistentSessions = true, handedOffTo = "s2")
        assertEquals("Stops this task.", rows[0].nextWords)
        assertEquals("agents keep the long form", "Stops this task. Claude is told it stopped and may reply right away.", rows[1].nextWords)
        assertEquals("Stops this spawned agent.", rows[3].nextWords)
        assertEquals("Stops this task.", BackgroundWork.rows(twoTasks, "claude", persistentSessions = true, handoverStage = "asked")[0].nextWords)
    }

    @Test fun taskRowsNeedPersistentClaudeOrOpencode() {
        assertTrue(BackgroundWork.rows(twoTasks, "claude", persistentSessions = false).none { it.key.startsWith("task:") })
        assertTrue(BackgroundWork.rows(twoTasks, "opencode").any { it.key.startsWith("task:") })
        assertEquals("Stops this task. The agent is told it stopped and may reply right away.", BackgroundWork.rows(twoTasks, "opencode")[0].nextWords)
    }

    @Test fun theCodexTerminalsRowNeedsTheV2Generation() {
        val v2 = BackgroundWork.rows(twoTasks, "codex", engineGeneration = "codex-app-server-v2")
        assertEquals(listOf("terminals", "run:r1"), v2.map { it.key })
        assertEquals("Stop all 2 background terminals", v2[0].stopName)
        assertEquals("Stops every background terminal, like /stop in Codex. The agent is told with your next message.", v2[0].nextWords)
        assertTrue("no generation, no row", BackgroundWork.rows(twoTasks, "codex", engineGeneration = "codex-app-server").none { it.key == "terminals" })
        val one = tree("""{"backgroundTerminals":1}""")
        assertEquals("Stop the background terminal", BackgroundWork.rows(one, "codex", engineGeneration = "codex-app-server-v2").single().stopName)
    }

    @Test fun theStopIdsAndTheStopCountAreOneRule() {
        assertEquals(listOf("abcdefghijkl", "zzzzzzzzzzzz", "nonenonenone"), stoppableBackgroundTaskIds(twoTasks))
        assertEquals(3, stoppableBackgroundTaskCount(twoTasks))
        val level = tree("""{"backgroundTasks":[{"taskId":"a","status":"running","live":true},{"taskId":"b","status":"done","live":true},{"taskId":"c","status":"running"}]}""")
        assertEquals(listOf("a"), stoppableBackgroundTaskIds(level))
        assertEquals(stoppableBackgroundTaskIds(level).size, stoppableBackgroundTaskCount(level))
    }

    private val row = BackgroundWork.rows(twoTasks, "claude", persistentSessions = true)
    private val shell = row[0]

    @Test fun replyFoldsFailedHiddenBusyAndLeavesStoppedAlone() {
        val tapped = BackgroundWork.tap(emptyMap(), shell)
        assertEquals(BgStopState.Phase.Stopping, tapped[shell.key]!!.phase)
        val failed = BackgroundWork.reply(tapped, row, shell.key, "failed", "boom")
        assertEquals(BgStopState(BgStopState.Phase.Failed, "running|idle", "boom"), failed[shell.key])
        assertEquals(BgStopState.Phase.Hidden, BackgroundWork.reply(tapped, row, shell.key, "not_running")[shell.key]!!.phase)
        assertTrue(BackgroundWork.reply(tapped, row, shell.key, "busy").isEmpty())
        assertSame(tapped, BackgroundWork.reply(tapped, row, shell.key, "stopped"))
        assertSame(tapped, BackgroundWork.reply(tapped, row, shell.key, "who-knows"))
        assertSame("a row that is not listed changes nothing", tapped, BackgroundWork.reply(tapped, row, "task:gone", "failed"))
    }

    @Test fun pruneDropsAGoneRowAndAHiddenWhoseRecordChanged() {
        val hidden = BackgroundWork.reply(BackgroundWork.tap(emptyMap(), shell), row, shell.key, "not_running")
        assertTrue(BackgroundWork.prune(hidden, row.drop(1)).isEmpty())
        assertTrue(BackgroundWork.prune(hidden, listOf(shell.copy(record = "running|live"))).isEmpty())
        assertEquals(1, BackgroundWork.prune(hidden, row).size)
        assertTrue(BackgroundWork.visible(row, hidden).none { it.key == shell.key })
    }

    @Test fun chipWordsLongAndCompactWithAndWithoutFailures() {
        val states = mapOf(shell.key to BgStopState(BgStopState.Phase.Failed, shell.record, "x"))
        assertEquals("4 running in background", BackgroundWork.chipWords(row, emptyMap()).long)
        assertEquals("4 in background", BackgroundWork.chipWords(row, emptyMap()).compact)
        val f = BackgroundWork.chipWords(row, states)
        assertEquals("4 running · 1 could not be stopped", f.long)
        assertEquals("4 in background · 1 not stopped", f.compact)
    }

    @Test fun runsOrderRunningFirstKeepingLaunchOrder() {
        assertEquals(listOf("b", "d", "a", "c"), BackgroundWork.orderBandRuns(listOf("a", "b", "c", "d")) { it in setOf("b", "d") })
    }

    @Test fun rowsMatchTheirRunByLauncherToolIdOrSpawnId() {
        val runs = listOf(
            BackgroundWork.RunRef("run-1", "tool2", true),
            BackgroundWork.RunRef("spawn::r1", null, false),
            BackgroundWork.RunRef("run-x", "tool1", false),
        )
        val (by, unmatched) = BackgroundWork.matchRows(runs, row)
        assertEquals(setOf("run-1", "spawn::r1"), by.keys)
        assertEquals(listOf("task:abcdefghijkl", "task:nonenonenone"), unmatched.map { it.key })
    }

    // ---- A1: the tab-local fold ----

    private val scopeA = BackgroundWork.scopeKey("s1", 0, "g1")
    private fun reply(status: String, n: Int, error: String? = null) = BackgroundWork.StopReplyIn(status, error, n)

    @Test fun aFoldedReplyIsNotFoldedAgainAndAPressIsNotResentWhileStopping() {
        var m = BackgroundWork.StopModel()
        var sent = 0
        m = BackgroundWork.press(m, scopeA, shell) { sent++; true }
        m = BackgroundWork.press(m, scopeA, shell) { sent++; true }
        assertEquals("a Stopping row never re-sends", 1, sent)
        val byKey = mapOf("s1|${shell.key}" to reply("failed", 1, "boom"))
        m = BackgroundWork.fold(m, scopeA, "s1", 0, byKey, row)
        assertEquals(BgStopState.Phase.Failed, m.states[shell.key]!!.phase)
        m = BackgroundWork.press(m, scopeA, shell) { sent++; true }
        assertEquals("a failed row can be pressed again", 2, sent)
        m = BackgroundWork.fold(m, scopeA, "s1", 0, byKey, row)
        assertEquals("the same reply is not folded twice", BgStopState.Phase.Stopping, m.states[shell.key]!!.phase)
    }

    @Test fun aNotSentPressChangesNothing() {
        val m = BackgroundWork.press(BackgroundWork.StopModel(), scopeA, shell) { false }
        assertTrue(m.states.isEmpty())
    }

    @Test fun switchingSessionDropsTheStatesAndAReplyThatArrivedMeanwhileFoldsOnReturnOntoEmpty() {
        var m = BackgroundWork.press(BackgroundWork.StopModel(), scopeA, shell) { true }
        val byKey = mapOf("s1|${shell.key}" to reply("failed", 1, "boom"))
        // the failed reply arrives while s2 is open: s1's rows are not folded then
        val scopeB = BackgroundWork.scopeKey("s2", 0, "g1")
        m = BackgroundWork.fold(m, scopeB, "s2", 0, byKey, emptyList())
        assertTrue("s1's Stopping is gone with the switch", m.states.isEmpty())
        // back on s1: the held reply folds onto an empty state, using the row's current record
        m = BackgroundWork.fold(m, scopeA, "s1", 0, byKey, row)
        assertEquals(BgStopState.Phase.Failed, m.states[shell.key]!!.phase)
        // away and back again: the already-folded reply never replays
        m = BackgroundWork.fold(m, scopeB, "s2", 0, byKey, emptyList())
        m = BackgroundWork.fold(m, scopeA, "s1", 0, byKey, row)
        assertTrue("no stale could-not-be-stopped after a second return", m.states.isEmpty())
    }

    @Test fun aNewSocketEpochOrEngineGenerationStartsOver() {
        var m = BackgroundWork.press(BackgroundWork.StopModel(), scopeA, shell) { true }
        m = BackgroundWork.fold(m, BackgroundWork.scopeKey("s1", 1, "g1"), "s1", 1, emptyMap(), row)
        assertTrue(m.states.isEmpty())
        m = BackgroundWork.press(m, BackgroundWork.scopeKey("s1", 1, "g1"), shell) { true }
        m = BackgroundWork.fold(m, BackgroundWork.scopeKey("s1", 1, "g2"), "s1", 1, emptyMap(), row)
        assertTrue(m.states.isEmpty())
    }

    @Test fun targetsEncodeTheWireShape() {
        assertEquals("""{"kind":"task","taskId":"t"}""", BackgroundStopTarget.Task("t").toJson().toString())
        assertEquals("""{"kind":"terminals"}""", BackgroundStopTarget.Terminals.toJson().toString())
        assertEquals("""{"kind":"run","runId":"r"}""", BackgroundStopTarget.Run("r").toJson().toString())
        assertNull(BackgroundWork.stopBackgroundFrameSupported(156).takeIf { it })
    }
}
