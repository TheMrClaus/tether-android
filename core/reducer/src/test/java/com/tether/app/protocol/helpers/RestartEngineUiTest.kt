package com.tether.app.protocol.helpers

import com.tether.app.protocol.helpers.RestartEngineUi.Counts
import com.tether.app.protocol.helpers.RestartEngineUi.DryView
import com.tether.app.protocol.helpers.RestartEngineUi.Reply
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Port of tests/restart-engine-ui.test.mjs: every sentence, line, label and rule of lib/restart-engine-ui.ts. */
class RestartEngineUiTest {
    private fun ready(tasks: Int = 0, terminals: Int = 0, sub: Int = 0, turn: Boolean = false, reason: String? = null) =
        DryView.Ready(Reply(reason = reason, turnActive = turn, counts = Counts(sub, tasks, terminals), dryRun = true))

    @Test fun itemsListTasksTerminalsSubagentsAndDropZeros() {
        assertEquals("", RestartEngineUi.restartItems(Counts()))
        assertEquals("1 background task", RestartEngineUi.restartItems(Counts(0, 1, 0)))
        assertEquals("2 background tasks and 1 subagent", RestartEngineUi.restartItems(Counts(1, 2, 0)))
        assertEquals("2 background tasks, 1 background terminal and 3 subagents", RestartEngineUi.restartItems(Counts(3, 2, 1)))
        assertEquals("Engine restarted · 2 background tasks stopped", RestartEngineUi.noticeMessage(Counts(0, 2, 0)))
        assertEquals("warning", RestartEngineUi.noticeLevel(Counts(1, 0, 0)))
        assertEquals("info", RestartEngineUi.noticeLevel(Counts()))
    }

    @Test fun menuLineCoversEveryState() {
        assertEquals("Restarting…", RestartEngineUi.menuLine(ready(), pending = true))
        assertEquals("Checking what’s running…", RestartEngineUi.menuLine(null))
        assertEquals("Checking what’s running…", RestartEngineUi.menuLine(DryView.Checking))
        assertEquals("Couldn’t check what’s running.", RestartEngineUi.menuLine(DryView.Unknown))
        assertEquals("Not running. Your next message starts it.", RestartEngineUi.menuLine(ready(reason = "not running")))
        assertEquals("Starting or stopping. Try again in a moment.", RestartEngineUi.menuLine(ready(reason = "busy")))
        assertEquals("Stops 2 background tasks and 1 subagent.", RestartEngineUi.menuLine(ready(tasks = 2, sub = 1)))
        assertEquals("Stops the running turn and 2 background tasks.", RestartEngineUi.menuLine(ready(tasks = 2, turn = true, reason = "turn active")))
        assertEquals("A turn is running; restarting stops it.", RestartEngineUi.menuLine(ready(turn = true)))
        assertEquals("No turn or background work running.", RestartEngineUi.menuLine(ready()))
    }

    @Test fun panelSentenceBranches() {
        assertEquals("Checking what’s running…", RestartEngineUi.panelSentence(null, false, 0))
        val calm = "No turn or background work is running. Same session and history; your next message reopens the engine."
        assertEquals(calm, RestartEngineUi.panelSentence(ready(), false, 0))
        assertEquals(
            "Stops 2 background tasks and 1 subagent; they won’t report back. The agent is told at your next message. Same session and history; your next message reopens the engine.",
            RestartEngineUi.panelSentence(ready(tasks = 2, sub = 1), false, 0),
        )
        val busy = RestartEngineUi.panelSentence(ready(tasks = 1), true, 0)
        assertTrue(busy.startsWith("Stops the running turn first; it is not sent again. If it hasn’t stopped within 10 seconds, the engine closes anyway. Also stops 1 background task;"))
        assertTrue(RestartEngineUi.panelSentence(ready(), true, 0).let { "No turn or background work is running." !in it })
        assertTrue(RestartEngineUi.panelSentence(DryView.Unknown, false, 0).contains("Couldn’t check what’s running, so restarting may stop background work."))
        assertTrue(RestartEngineUi.panelSentence(ready(), false, 0, backgroundCommands = 2).contains("Your background commands keep running."))
        assertTrue(RestartEngineUi.panelSentence(ready(), false, 0, queuedRows = 1).contains("Your queued message goes after the restart."))
        assertTrue(RestartEngineUi.panelSentence(ready(), false, 0, queuedRows = 2).contains("Your queued messages go after the restart."))
        assertTrue(RestartEngineUi.panelSentence(ready(), false, 1).contains("1 spawned agent keeps running."))
        assertTrue(RestartEngineUi.panelSentence(ready(), false, 3).contains("3 spawned agents keep running."))
    }

    @Test fun forceLabelAndLosesRules() {
        assertFalse(RestartEngineUi.needsForce(ready(), false))
        assertTrue(RestartEngineUi.needsForce(ready(), true))
        assertTrue(RestartEngineUi.needsForce(ready(turn = true), false))
        assertEquals("Restart engine", RestartEngineUi.commitLabel(false))
        assertEquals("Stop turn and restart", RestartEngineUi.commitLabel(true))
        assertFalse(RestartEngineUi.loses(null, true))
        assertFalse(RestartEngineUi.loses(DryView.Checking, true))
        assertTrue(RestartEngineUi.loses(DryView.Unknown, false))
        assertFalse(RestartEngineUi.loses(ready(), false))
        assertTrue(RestartEngineUi.loses(ready(tasks = 1), false))
        assertTrue(RestartEngineUi.loses(ready(), true))
    }

    @Test fun rowFactsHonourEveryImpossibilityAndTheProtocolFloor() {
        assertTrue(RestartEngineUi.rowFacts(true, false, false, false))
        assertFalse(RestartEngineUi.rowFacts(false, false, false, false))
        assertFalse(RestartEngineUi.rowFacts(true, true, false, false))
        assertFalse(RestartEngineUi.rowFacts(true, false, true, false))
        assertFalse(RestartEngineUi.rowFacts(true, false, false, true))
        assertTrue(RestartEngineUi.rowFacts(true, false, false, false, 158))
        assertFalse(RestartEngineUi.rowFacts(true, false, false, false, 157))
    }

    @Test fun dryFromReplyAndTheFlashes() {
        assertEquals(DryView.Unknown, RestartEngineUi.dryFromReply(null))
        assertEquals(DryView.Unknown, RestartEngineUi.dryFromReply(Reply(reason = "failed")))
        assertEquals(DryView.Unknown, RestartEngineUi.dryFromReply(Reply(error = "x")))
        assertTrue(RestartEngineUi.dryFromReply(Reply(reason = "turn active", turnActive = true)) is DryView.Ready)
        assertNull(RestartEngineUi.replyFlash(Reply(restarted = true)))
        assertNull(RestartEngineUi.replyFlash(Reply(reason = "turn active")))
        assertEquals(RestartEngineUi.RESTART_NOT_RUNNING_FLASH, RestartEngineUi.replyFlash(Reply(reason = "not running")))
        assertEquals(RestartEngineUi.RESTART_BUSY_FLASH, RestartEngineUi.replyFlash(Reply(reason = "busy")))
        assertEquals("Restart engine failed: the engine did not close.", RestartEngineUi.replyFlash(Reply(reason = "failed")))
        assertEquals("Restart engine failed: a b", RestartEngineUi.replyFlash(Reply(reason = "failed", error = " a \n b ")))
        assertEquals("Restart engine failed: weird", RestartEngineUi.replyFlash(Reply(reason = "weird-new", error = "weird")))
    }
}
