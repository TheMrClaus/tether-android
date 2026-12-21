package com.tether.app.ui

import com.tether.app.protocol.ServerMessage.StopSessionProgramsResult
import com.tether.app.protocol.StopProgram
import com.tether.app.protocol.StopProgramId
import com.tether.app.protocol.helpers.StopProgramsUi
import com.tether.app.protocol.helpers.StopProgramsUi.Turn
import com.tether.app.protocol.helpers.StopProgramsUi.View
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W122 DMN-4A (tether tests/stop-programs-ui.test.mjs c1-c5 at bk/w122-int): opening sends ONE dry run; only the danger key commits, with
 * exactly the counted identities; a timeout is the error / no-reply state and never re-sends; "turn active" goes back to the list and
 * waits for another press.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StopProgramsControllerTest {
    private data class Frame(val sessionId: String, val dryRun: Boolean, val force: Boolean, val expect: List<StopProgramId>?)

    /** The client half as RealTetherClient does it: one frame, then the reply or null at the timeout (nothing re-sent). */
    private class Client : StubClient() {
        val frames = mutableListOf<Frame>()
        var open: CompletableDeferred<StopSessionProgramsResult>? = null
        override suspend fun stopSessionPrograms(sessionId: String, dryRun: Boolean, force: Boolean, expect: List<StopProgramId>?, timeoutMs: Long): StopSessionProgramsResult? {
            frames += Frame(sessionId, dryRun, force, expect)
            val waiter = CompletableDeferred<StopSessionProgramsResult>()
            open = waiter
            return withTimeoutOrNull(timeoutMs) { waiter.await() }.also { if (open === waiter) open = null }
        }
        fun answer(reply: StopSessionProgramsResult) { open!!.complete(reply) }
    }

    private fun program(pid: Long) = StopProgram(pid, "st$pid", null, "node worker-$pid.mjs")

    private fun dry(vararg pids: Long, turnActive: Boolean = false, more: List<StopProgramId>? = null, total: Int = pids.size + (more?.size ?: 0)) =
        StopSessionProgramsResult("s1", dryRun = true, turnActive = turnActive, engineWarm = false, total = total, programs = pids.map(::program), truncated = more != null, moreIds = more)

    private fun TestScope.make(): Pair<StopProgramsController, Client> {
        val client = Client()
        val c = StopProgramsController(client, this)
        c.clock = { 0L }
        return c to client
    }

    @Test fun openingSendsOneDryRunAndNothingStopsWithoutTheSecondPress() = runTest {
        val (c, client) = make()
        c.open("s1", "Fix login", restartAvailable = false)
        runCurrent()
        assertEquals(listOf(Frame("s1", true, false, null)), client.frames)
        client.answer(dry(11, 12))
        runCurrent()
        assertTrue(c.view.value is View.Listed)
        advanceTimeBy(StopProgramsUi.STOP_PROGRAMS_COMMIT_TIMEOUT_MS * 2)
        runCurrent()
        assertEquals("only the dry run went out: a commit needs the danger key", 1, client.frames.size)
        assertTrue(client.frames.none { !it.dryRun })
    }

    @Test fun theDangerKeySendsExactlyTheShownIdentitiesPlusMoreIdsAndForceOnlyWithATurn() = runTest {
        val (c, client) = make()
        c.open("s1", "Fix login", restartAvailable = false)
        runCurrent()
        client.answer(dry(11, more = listOf(StopProgramId(99, "st99"))))
        runCurrent()
        assertTrue(c.commit())
        runCurrent()
        assertEquals(Frame("s1", false, false, listOf(StopProgramId(11, "st11"), StopProgramId(99, "st99"))), client.frames.last())
        assertTrue(c.view.value is View.Stopping)
        assertFalse("closing is refused while stopping", c.close())
        client.answer(StopSessionProgramsResult("s1", dryRun = false, turnActive = false, engineWarm = false, total = 2, programs = emptyList(), truncated = false, stopped = 2))
        runCurrent()
        assertEquals(View.Done(2, false, 0), c.view.value)

        c.open("s1", "Fix login", restartAvailable = false)
        runCurrent()
        client.answer(dry(11, turnActive = true))
        runCurrent()
        assertTrue(c.commit())
        runCurrent()
        assertTrue(client.frames.last().force)
    }

    @Test fun aDryRunWithNoReplyIsTheErrorStateAndIsNeverSentAgain() = runTest {
        val (c, client) = make()
        c.open("s1", "Fix login", restartAvailable = false)
        runCurrent()
        advanceTimeBy(StopProgramsUi.STOP_PROGRAMS_DRY_TIMEOUT_MS + 1)
        runCurrent()
        assertEquals(View.Error(StopProgramsUi.ERROR_BODY), c.view.value)
        advanceTimeBy(60_000)
        runCurrent()
        assertEquals(1, client.frames.size)
    }

    @Test fun aCommitWithNoReplyIsTheNoReplyStateAndIsNeverSentAgain() = runTest {
        val (c, client) = make()
        c.open("s1", "Fix login", restartAvailable = false)
        runCurrent()
        client.answer(dry(11))
        runCurrent()
        c.commit()
        runCurrent()
        advanceTimeBy(StopProgramsUi.STOP_PROGRAMS_COMMIT_TIMEOUT_MS + 1)
        runCurrent()
        assertEquals(View.NoReply, c.view.value)
        advanceTimeBy(120_000)
        runCurrent()
        assertEquals("one dry run and one commit, no re-send", 2, client.frames.size)
        assertEquals(1, client.frames.count { !it.dryRun })
    }

    @Test fun aTurnThatStartedGoesBackToTheListAndOnlyAnotherPressStops() = runTest {
        val (c, client) = make()
        c.open("s1", "Fix login", restartAvailable = false)
        runCurrent()
        client.answer(dry(11))
        runCurrent()
        c.commit()
        runCurrent()
        client.answer(StopSessionProgramsResult("s1", dryRun = false, reason = "turn active", turnActive = true, engineWarm = false, total = 1, programs = listOf(program(11)), truncated = false))
        runCurrent()
        val back = c.view.value as View.Listed
        assertEquals(Turn.Started, back.turn)
        advanceTimeBy(60_000)
        runCurrent()
        assertEquals(2, client.frames.size)
        c.commit()
        runCurrent()
        assertEquals(3, client.frames.size)
        assertTrue(client.frames.last().force)
    }

    @Test fun aReplyForAnOlderOpenIsDropped() = runTest {
        val (c, client) = make()
        c.open("s1", "Fix login", restartAvailable = false)
        runCurrent()
        val first = client.open!!
        c.close()
        c.open("s1", "Fix login", restartAvailable = false)
        runCurrent()
        first.complete(dry(11))
        runCurrent()
        assertEquals(View.Checking, c.view.value)
    }
}
