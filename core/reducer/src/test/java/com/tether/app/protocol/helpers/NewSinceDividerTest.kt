package com.tether.app.protocol.helpers

import com.tether.app.protocol.helpers.NewSinceDivider.ColdOpen
import com.tether.app.protocol.helpers.NewSinceDivider.HistoryLike
import com.tether.app.protocol.helpers.NewSinceDivider.LiveLike
import com.tether.app.protocol.helpers.NewSinceDivider.Mark
import com.tether.app.protocol.helpers.NewSinceDivider.OwnSeenReply
import com.tether.app.protocol.helpers.NewSinceDivider.RowAtOpen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Port of tests/new-since-divider.test.mjs (w105, w107, v182): one test per web rule. */
class NewSinceDividerTest {
    private fun starts(vararg at: Double): Pair<List<String>, (String) -> Double?> {
        val ids = at.indices.map { "t${it + 1}" }
        return ids to { id: String -> at.getOrNull(ids.indexOf(id)) }
    }

    private fun turnId(order: Pair<List<String>, (String) -> Double?>, trimmed: Int, since: Mark?) =
        NewSinceDivider.dividerTurnId(order.first, order.second, trimmed, since)

    private fun row(unread: Boolean? = true, id: String? = "h1", seen: Long = 150, last: Long? = 300) = RowAtOpen(id, unread, seen, last)

    @Test fun aNewRowAtOpenPutsTheDividerBeforeTheFirstTurnAfterTheMark() {
        val since = NewSinceDivider.markAtOpen(row())
        assertEquals(Mark("h1", 150, 300.0), since)
        assertEquals("t2", turnId(starts(100.0, 200.0, 300.0), 0, since))
    }

    @Test fun aRowThatDidNotShowNewCapturesNothing() {
        assertNull(NewSinceDivider.markAtOpen(row(unread = false)))
        assertNull(NewSinceDivider.markAtOpen(row(unread = null)))
        assertNull(NewSinceDivider.markAtOpen(row(id = null)))
        assertNull(NewSinceDivider.markAtOpen(row(id = "")))
        assertNull(NewSinceDivider.markAtOpen(null))
        assertNull(turnId(starts(100.0, 200.0, 300.0), 0, null))
    }

    @Test fun aRowWithNoMessageTimeHasNoCeiling() {
        assertEquals(Double.POSITIVE_INFINITY, NewSinceDivider.markAtOpen(row(last = null))!!.ceiling, 0.0)
    }

    @Test fun aTurnArrivingWhileOpenNeitherMovesNorCreatesTheDivider() {
        val since = NewSinceDivider.markAtOpen(row())
        assertEquals("t2", turnId(starts(100.0, 200.0, 300.0, 400.0), 0, since))
        val late = NewSinceDivider.markAtOpen(row(seen = 300, last = 300))
        assertNull(turnId(starts(100.0, 200.0, 300.0), 0, late))
        assertNull(turnId(starts(100.0, 200.0, 300.0, 400.0), 0, late))
    }

    @Test fun theFirstNewTurnStillAStubShowsNoDividerUntilLoaded() {
        val since = NewSinceDivider.markAtOpen(row())
        assertNull(turnId(starts(100.0, 200.0, 300.0), 2, since))
        assertEquals("t2", turnId(starts(100.0, 200.0, 300.0), 1, since))
    }

    @Test fun theFirstTurnOfTheConversationBeingNewShowsNoDivider() {
        assertNull(turnId(starts(100.0, 200.0, 300.0), 0, NewSinceDivider.markAtOpen(row(seen = 0))))
    }

    @Test fun anOperatorStartedTurnAfterTheMarkCounts() {
        assertEquals("t2", turnId(starts(100.0, 200.0), 0, NewSinceDivider.markAtOpen(row(last = 200))))
    }

    @Test fun aTurnWithNoStartTimeIsOld() {
        val order = listOf("t1", "t2", "t3") to { id: String -> if (id == "t1") 100.0 else if (id == "t3") 300.0 else null }
        assertEquals("t3", NewSinceDivider.dividerTurnId(order.first, order.second, 0, Mark("h1", 150, 300.0)))
        assertNull(NewSinceDivider.dividerTurnId(emptyList(), { null }, 0, Mark("h1", 150, 300.0)))
    }

    @Test fun theCapturePointFiresOnAChangeOfConversationOnly() {
        var last: String? = null
        val opens = ArrayList<String>()
        for (onScreen in listOf(null, "a", "a", null, "a", "b", null, "b", "a", "")) {
            if (!NewSinceDivider.opened(last, onScreen)) continue
            last = onScreen
            opens += onScreen!!
        }
        assertEquals(listOf("a", "b", "a"), opens)
    }

    // ---- w107 / v182: the cold open ----
    private val coldLive = LiveLike(handedOff = false, status = "ready", lastMessageAt = 300, updatedAt = 320)
    private val coldHistory = HistoryLike("h1", 310, 150)

    @Test fun theColdSnapshotWaitsForItsOwnRowIgnoresOthersAndFreezesTheCeiling() {
        val cold = NewSinceDivider.coldOpen("h1", mapOf("h1" to 150L), coldLive)
        val waiting = NewSinceDivider.coldOpenStep(cold, 150, null, null)
        assertSame(cold, waiting.cold)
        assertFalse(waiting.resolved)
        assertFalse(NewSinceDivider.coldOpenStep(cold, 150, HistoryLike("h2", 999, null), null).resolved)
        val noted = NewSinceDivider.coldOpenStep(cold, 900, null, null).cold!!
        assertEquals(900L, noted.ownMark)
        assertEquals("only the first own write is kept", 900L, NewSinceDivider.coldOpenStep(noted, 950, null, null).cold!!.ownMark)
        val done = NewSinceDivider.coldOpenStep(noted, 950, HistoryLike("h1", 310, 950), null)
        assertNull(done.cold)
        assertTrue(done.resolved)
        assertEquals(Mark("h1", 150, 300.0), done.mark)
        assertEquals("a later turn never takes it", "t2", turnId(starts(100.0, 200.0, 300.0, 400.0), 0, done.mark))
        assertEquals(0L, NewSinceDivider.coldOpen("h9", emptyMap(), null).preMark)
    }

    @Test fun theServersPriorMarkCountsOnlyWhenItAnswersTheOpensOwnWrite() {
        val noted: ColdOpen = NewSinceDivider.coldOpenStep(NewSinceDivider.coldOpen("h1", mapOf("h1" to 150L), coldLive), 900, null, null).cold!!
        val echo = HistoryLike("h1", 310, 900)
        assertNull("another device's 305 covers the last turn", NewSinceDivider.coldOpenStep(noted, 900, echo, OwnSeenReply(900, 305)).mark)
        assertEquals(Mark("h1", 150, 300.0), NewSinceDivider.coldOpenStep(noted, 900, echo, OwnSeenReply(899, 305)).mark)
        assertEquals(Mark("h1", 150, 300.0), NewSinceDivider.coldOpenStep(noted, 900, echo, null).mark)
        assertEquals(Mark("h1", 250, 300.0), NewSinceDivider.coldOpenStep(noted, 900, echo, OwnSeenReply(900, 250)).mark)
    }

    @Test fun aColdOpenThatWasNotNewAtOpenGivesNoMark() {
        // Seen here after the last turn started.
        assertNull(NewSinceDivider.coldOpenResolve(NewSinceDivider.coldOpen("h1", mapOf("h1" to 300L), coldLive), coldHistory, null))
        // Another device marked it seen first (server mark before this tab's own write).
        val noted = NewSinceDivider.coldOpenNote(NewSinceDivider.coldOpen("h1", mapOf("h1" to 150L), coldLive), 1000)
        assertNull(NewSinceDivider.coldOpenResolve(noted, HistoryLike("h1", 310, 305), null))
        // Still running at open.
        assertNull(NewSinceDivider.coldOpenResolve(NewSinceDivider.coldOpen("h1", mapOf("h1" to 150L), coldLive.copy(status = "active")), coldHistory, null))
        // The warm order: history first, nothing written yet.
        assertEquals(Mark("h1", 150, 300.0), NewSinceDivider.coldOpenResolve(NewSinceDivider.coldOpen("h1", mapOf("h1" to 150L), coldLive), coldHistory, null))
    }

    // ---- handover-unread.ts historyRowFlags (the pill the divider agrees with) ----
    @Test fun thePillComparesAgainstTheLastMessageNotUpdatedAt() {
        fun unread(lastMessageAt: Long?) = NewSinceDivider.historyRowUnread(false, false, "ready", true, 200, lastMessageAt, 900, 900)
        assertFalse("a bump of updatedAt alone (subagent, usage) is not New", unread(150))
        assertTrue(unread(300))
        assertTrue("no message stamp: updatedAt", unread(null))
    }

    @Test fun thePillIsOffForAnOpenHandedOffOrRunningRow() {
        fun unread(handedOff: Boolean = false, open: Boolean = false, status: String? = "ready") =
            NewSinceDivider.historyRowUnread(handedOff, open, status, true, 100, 300, 300, 300)
        assertTrue(unread())
        assertFalse(unread(handedOff = true))
        assertFalse(unread(open = true))
        assertFalse(unread(status = "active"))
        assertFalse(unread(status = "waiting"))
        assertTrue(unread(status = "exited"))
        assertTrue("no live row: history updatedAt", NewSinceDivider.historyRowUnread(false, false, null, false, 100, null, null, 300))
    }
}
