package com.tether.app.ui

import com.tether.app.client.RestartReplies
import com.tether.app.client.RestartReply
import com.tether.app.protocol.helpers.RestartEngineUi
import com.tether.app.protocol.helpers.RestartEngineUi.DryView
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** R7 (use-restart-dry-run.ts) + R9 (chat-view.tsx:3264-3301): the dry view, the commit, its outcome and its timers. */
@OptIn(ExperimentalCoroutinesApi::class)
class RestartEngineControllerTest {
    private class Client(var sends: Boolean = true) : StubClient() {
        val frames = mutableListOf<Triple<String, Boolean, Boolean>>()
        val replies = kotlinx.coroutines.flow.MutableStateFlow(RestartReplies())
        override val restartEngineReplies: kotlinx.coroutines.flow.StateFlow<RestartReplies> get() = replies
        override fun restartEngine(sessionId: String, force: Boolean, dryRun: Boolean): Boolean {
            if (sends) frames += Triple(sessionId, force, dryRun)
            return sends
        }
    }

    private fun reply(n: Int, dry: Boolean, reason: String? = null, turnActive: Boolean = false, error: String? = null, tasks: Int = 0, restarted: Boolean = false) =
        RestartReplies(1, mapOf("s1" to RestartReply(RestartEngineUi.Reply(restarted = restarted, reason = reason, turnActive = turnActive, error = error, counts = RestartEngineUi.Counts(killedBackgroundTasks = tasks), dryRun = dry), n)))

    private fun TestScope.make(client: Client = Client()): Pair<RestartEngineController, Client> {
        val c = RestartEngineController(client, this)
        c.setSession("s1")
        return c to client
    }

    @Test fun checkingSettlesOnANewerDryReplyOnly() = runTest {
        val (c, client) = make()
        c.onReplies(reply(1, dry = true)) // an old reply, before the check
        c.check()
        assertEquals(DryView.Checking, c.dry("s1"))
        assertEquals(1, client.frames.size)
        c.onReplies(reply(1, dry = true)) // n <= baseline
        assertEquals(DryView.Checking, c.dry("s1"))
        c.onReplies(reply(2, dry = false)) // a non-dry reply never settles
        assertEquals(DryView.Checking, c.dry("s1"))
        c.onReplies(reply(3, dry = true, tasks = 2))
        assertTrue(c.dry("s1") is DryView.Ready)
    }

    @Test fun checkingBecomesUnknownAfterFiveSeconds() = runTest {
        val (c, _) = make()
        c.check()
        advanceTimeBy(4_999); runCurrent()
        assertEquals(DryView.Checking, c.dry("s1"))
        advanceTimeBy(2); runCurrent()
        assertEquals(DryView.Unknown, c.dry("s1"))
    }

    @Test fun aKeepCheckLeavesAReadyViewAndAFrameNotSentIsUnknown() = runTest {
        val (c, client) = make()
        c.check()
        c.onReplies(reply(1, dry = true))
        val ready = c.dry("s1")
        assertTrue(ready is DryView.Ready)
        c.check(keep = true)
        assertEquals(ready, c.dry("s1"))
        c.check()
        assertEquals(DryView.Checking, c.dry("s1"))
        client.sends = false
        c.check()
        assertEquals(DryView.Unknown, c.dry("s1"))
    }

    @Test fun switchingSessionDropsTheViewAndThePendingCommit() = runTest {
        val (c, _) = make()
        c.check()
        assertTrue(c.commit(false))
        c.setSession("s2")
        assertNull(c.dry("s1"))
        assertNull(c.pending.value)
    }

    @Test fun aStaleReplyStoredBeforeASwitchBackNeverSettlesTheNewCheck() = runTest {
        // use-restart-dry-run.ts:21-28: the baseline is the open session's stored reply count, not 0 after a switch.
        val (c, client) = make()
        c.check()
        val old = reply(1, dry = true, tasks = 2)
        client.replies.value = old
        c.onReplies(old)
        assertTrue(c.dry("s1") is DryView.Ready)
        c.setSession("s2")
        c.setSession("s1")
        c.check()
        assertEquals(DryView.Checking, c.dry("s1"))
        c.onReplies(old) // the same map again (another session's late reply re-emits it)
        assertEquals("the old reply must not settle the new check", DryView.Checking, c.dry("s1"))
        c.onReplies(reply(2, dry = true))
        assertTrue(c.dry("s1") is DryView.Ready)
    }

    @Test fun aTurnActiveReplyRefusesAndOtherRepliesFlash() = runTest {
        val (c, client) = make()
        val seen = mutableListOf<RestartEngineController.Outcome>()
        backgroundScope.launch { c.outcomes.collect { seen += it } }
        runCurrent()
        assertTrue(c.commit(false))
        assertEquals(Triple("s1", false, false), client.frames.last())
        c.onReplies(reply(1, dry = false, reason = "turn active", turnActive = true))
        runCurrent()
        assertEquals(listOf<RestartEngineController.Outcome>(RestartEngineController.Outcome.Refused), seen)
        assertNull(c.pending.value)
        assertTrue(c.commit(true))
        c.onReplies(reply(2, dry = false, restarted = true))
        runCurrent()
        assertEquals(1, seen.size) // restarted: no flash
        assertTrue(c.commit(false))
        c.onReplies(reply(3, dry = false, reason = "not running"))
        runCurrent()
        assertEquals(RestartEngineController.Outcome.Flash(RestartEngineUi.RESTART_NOT_RUNNING_FLASH), seen.last())
        assertTrue(c.commit(false))
        c.onReplies(reply(4, dry = false, reason = "failed", error = "  boom \n now "))
        runCurrent()
        assertEquals(RestartEngineController.Outcome.Flash("Restart engine failed: boom now"), seen.last())
    }

    @Test fun aCommitIsNotEndedByAReplyThatIsNotNewerThanItsBaseline() = runTest {
        val (c, _) = make()
        c.onReplies(reply(1, dry = false, restarted = true))
        assertTrue(c.commit(false))
        c.onReplies(reply(1, dry = false, restarted = true))
        runCurrent()
        assertFalse("a stale reply leaves the live row", c.pending.value == null)
        c.onReplies(reply(2, dry = false, restarted = true))
        assertNull(c.pending.value)
    }

    @Test fun noReplyEndsTheLiveRowAfterThirtySecondsWithAFlash() = runTest {
        val (c, _) = make()
        val seen = mutableListOf<RestartEngineController.Outcome>()
        backgroundScope.launch { c.outcomes.collect { seen += it } }
        runCurrent()
        c.commit(true)
        advanceTimeBy(29_999); runCurrent()
        assertTrue(c.pending.value != null)
        advanceTimeBy(2); runCurrent()
        assertNull(c.pending.value)
        assertEquals(listOf<RestartEngineController.Outcome>(RestartEngineController.Outcome.Flash(RestartEngineUi.RESTART_NO_REPLY_FLASH)), seen)
    }

    @Test fun aNoticeEndsTheLiveRowQuietlyAndAnUnsentCommitFlashesUnsupported() = runTest {
        val (c, client) = make()
        val seen = mutableListOf<RestartEngineController.Outcome>()
        backgroundScope.launch { c.outcomes.collect { seen += it } }
        runCurrent()
        c.onNoticeCount("s1", 0)
        c.commit(false)
        c.onNoticeCount("s1", 1)
        assertNull(c.pending.value)
        advanceTimeBy(60_000); runCurrent()
        assertTrue(seen.isEmpty())
        client.sends = false
        assertFalse(c.commit(false))
        runCurrent()
        assertEquals(listOf<RestartEngineController.Outcome>(RestartEngineController.Outcome.Flash(RestartEngineUi.RESTART_UNSUPPORTED_FLASH)), seen)
        assertNull(c.pending.value)
    }

    @Test fun openPanelBumpsTheNonce() = runTest {
        val (c, _) = make()
        assertEquals(0, c.request.value)
        c.openPanel()
        assertEquals(1, c.request.value)
    }
}
