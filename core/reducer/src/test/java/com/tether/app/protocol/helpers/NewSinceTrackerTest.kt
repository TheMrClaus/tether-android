package com.tether.app.protocol.helpers

import com.tether.app.protocol.helpers.NewSinceDivider.HistoryLike
import com.tether.app.protocol.helpers.NewSinceDivider.LiveLike
import com.tether.app.protocol.helpers.NewSinceDivider.Mark
import com.tether.app.protocol.helpers.NewSinceDivider.OwnSeenReply
import com.tether.app.protocol.helpers.NewSinceDivider.RowAtOpen
import com.tether.app.protocol.helpers.NewSinceTracker.Entry
import com.tether.app.protocol.helpers.NewSinceTracker.Input
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** dashboard.tsx:495-512, 1455-1513, 2739: the lifecycle of the mark across open paths, reading, new turns and leaving. */
class NewSinceTrackerTest {
    private fun entry(id: String, unread: Boolean, seen: Long, last: Long, open: Boolean = false, updated: Long = last, server: Long? = null) =
        Entry(RowAtOpen(id, unread, seen, last), open, HistoryLike(id, updated, server))

    private fun input(
        open: String?, active: String? = open, opening: String? = null,
        entries: Map<String, Entry> = emptyMap(), marks: Map<String, Long> = emptyMap(),
        replies: Map<String, OwnSeenReply> = emptyMap(), live: LiveLike? = null,
        selected: String? = "s1", link: String? = "s1",
    ) = Input(open, active, opening, entries, marks, replies, live, selected, link)

    private val a = Mark("a", 150, 300.0)

    @Test fun openingANewRowCapturesTheMarkAsItStoodBeforeTheOpenWroteItsOwn() {
        val t = NewSinceTracker()
        t.update(input(open = null, entries = mapOf("a" to entry("a", true, 150, 300))))
        // The open: the row is now open and its seen stamp is already written (unread false, seen 999).
        t.update(input(open = "a", entries = mapOf("a" to entry("a", false, 999, 300, open = true))))
        assertEquals(a, t.markFor("a"))
    }

    @Test fun aRowThatDidNotShowNewCapturesNothing() {
        val t = NewSinceTracker()
        t.update(input(open = null, entries = mapOf("a" to entry("a", false, 400, 300))))
        t.update(input(open = "a", entries = mapOf("a" to entry("a", false, 999, 300, open = true))))
        assertNull(t.markFor("a"))
    }

    @Test fun theMarkIsFrozenWhileOpenAndOnlyForTheSessionOnScreen() {
        val t = NewSinceTracker()
        t.update(input(open = null, entries = mapOf("a" to entry("a", true, 150, 300))))
        t.update(input(open = "a", entries = mapOf("a" to entry("a", false, 999, 300, open = true))))
        // A new turn arrives (lastMessageAt moves) and the row stays open: the mark does not move.
        t.update(input(open = "a", entries = mapOf("a" to entry("a", false, 999, 500, open = true))))
        assertEquals(a, t.markFor("a"))
        assertNull("another session on screen does not draw it", t.markFor("b"))
    }

    @Test fun leavingForAnotherConversationDropsTheMarkAndComingBackDoesNotRestoreIt() {
        val t = NewSinceTracker()
        val rows = mapOf("a" to entry("a", true, 150, 300), "b" to entry("b", false, 100, 90))
        t.update(input(open = null, entries = rows))
        t.update(input(open = "a", entries = rows + ("a" to entry("a", false, 999, 300, open = true))))
        t.update(input(open = "b", entries = mapOf("a" to entry("a", false, 999, 300), "b" to entry("b", false, 100, 90, open = true))))
        assertNull(t.since)
        t.update(input(open = "a", entries = mapOf("a" to entry("a", false, 999, 300, open = true), "b" to entry("b", false, 100, 90))))
        assertNull("the row reads seen on the way back", t.markFor("a"))
    }

    @Test fun aGapWithNothingOpenKeepsTheDividerOfTheSameConversation() {
        val t = NewSinceTracker()
        t.update(input(open = null, entries = mapOf("a" to entry("a", true, 150, 300))))
        t.update(input(open = "a", entries = mapOf("a" to entry("a", false, 999, 300, open = true))))
        // A view switch: nothing on screen for a moment (the resume round trip), then the same conversation again.
        t.update(input(open = null, active = null, entries = mapOf("a" to entry("a", false, 999, 300))))
        t.update(input(open = "a", entries = mapOf("a" to entry("a", false, 999, 300, open = true))))
        assertEquals(a, t.markFor("a"))
    }

    @Test fun midResumeOfTheSameConversationDoesNotClearIt() {
        val t = NewSinceTracker()
        t.update(input(open = null, entries = mapOf("a" to entry("a", true, 150, 300))))
        t.update(input(open = "a", entries = mapOf("a" to entry("a", false, 999, 300, open = true))))
        // Another session is on screen while "a" is the one being opened.
        t.update(input(open = "a", active = "z", opening = "a", entries = mapOf("a" to entry("a", false, 999, 300, open = true))))
        assertEquals(a, t.since)
    }

    @Test fun aRowAlreadyFlaggedOpenBeforeTheOpenIsSeenKeepsItsEarlierPillState() {
        // The pending target flags the row open one emission before the selected session carries its history id.
        val t = NewSinceTracker()
        t.update(input(open = null, entries = mapOf("a" to entry("a", true, 150, 300))))
        t.update(input(open = null, entries = mapOf("a" to entry("a", false, 999, 300, open = true))))
        t.update(input(open = "a", entries = mapOf("a" to entry("a", false, 999, 300, open = true))))
        assertEquals(a, t.markFor("a"))
    }

    @Test fun anotherConversationOnScreenWhileThisOneIsTheOpenOneDropsTheMark() {
        val t = NewSinceTracker()
        t.update(input(open = null, entries = mapOf("a" to entry("a", true, 150, 300))))
        t.update(input(open = "a", entries = mapOf("a" to entry("a", false, 999, 300, open = true))))
        t.update(input(open = "a", active = "z", opening = null, entries = mapOf("a" to entry("a", false, 999, 300, open = true))))
        assertNull(t.since)
    }

    @Test fun aColdOpenResolvesWhenItsRowArrives() {
        val t = NewSinceTracker()
        val live = LiveLike(false, "ready", 300, 320)
        // The open: a live session is on screen, no row for it yet.
        t.update(input(open = "h1", marks = mapOf("h1" to 150L), live = live))
        assertNull(t.since)
        // The open's own seen write lands locally.
        t.update(input(open = "h1", marks = mapOf("h1" to 900L), live = live))
        assertNull(t.since)
        // The row arrives carrying the merged server mark (the open's own write coming back) and the server's answer to it.
        t.update(input(open = "h1", marks = mapOf("h1" to 900L), live = live, replies = mapOf("h1" to OwnSeenReply(900, 150)),
            entries = mapOf("h1" to entry("h1", false, 900, 300, open = true, updated = 310, server = 900))))
        assertEquals(Mark("h1", 150, 300.0), t.markFor("h1"))
    }

    /** dashboard.tsx:1467-1468: the cold link is one-shot; a later open with no row yet (discovery lag) derives nothing. */
    @Test fun aMidAppOpenWithNoRowYetIsNotAColdOpen() {
        val t = NewSinceTracker()
        val live = LiveLike(false, "ready", 300, 320)
        t.update(input(open = "h0", entries = mapOf("h0" to entry("h0", false, 999, 100, open = true))))
        t.update(input(open = "h1", marks = mapOf("h1" to 150L), live = live))
        t.update(input(open = "h1", marks = mapOf("h1" to 900L), live = live, replies = mapOf("h1" to OwnSeenReply(900, 150)),
            entries = mapOf("h1" to entry("h1", false, 900, 300, open = true, updated = 310, server = 900))))
        assertNull(t.markFor("h1"))
    }

    /** ta-nrgn (dashboard.tsx:1471-1475): only the linked session opens cold; a remembered or picked one does not. */
    @Test fun aFirstOpenWithNoRowThatNoLinkNamedIsNotCold() {
        val live = LiveLike(false, "ready", 300, 320)
        for (link in listOf(null, "other")) {
            val t = NewSinceTracker()
            t.update(input(open = "h1", marks = mapOf("h1" to 150L), live = live, link = link))
            t.update(input(open = "h1", marks = mapOf("h1" to 900L), live = live, link = link, replies = mapOf("h1" to OwnSeenReply(900, 150)),
                entries = mapOf("h1" to entry("h1", false, 900, 300, open = true, updated = 310, server = 900))))
            assertNull("link=$link", t.markFor("h1"))
        }
    }

    @Test fun aColdOpenSeenOnAnotherDeviceFirstGivesNoMark() {
        val t = NewSinceTracker()
        val live = LiveLike(false, "ready", 300, 320)
        t.update(input(open = "h1", marks = mapOf("h1" to 150L), live = live))
        t.update(input(open = "h1", marks = mapOf("h1" to 900L), live = live))
        t.update(input(open = "h1", marks = mapOf("h1" to 900L), live = live, replies = mapOf("h1" to OwnSeenReply(900, 305)),
            entries = mapOf("h1" to entry("h1", false, 900, 300, open = true, updated = 310, server = 900))))
        assertNull(t.markFor("h1"))
    }

    @Test fun anOperatorStartedTurnCountsBecauseTheRowsMessageStampMovedPastTheMark() {
        // He sent a message (turn started at 200) and left while it ran; the row shows New at 250 with lastMessageAt 200.
        val t = NewSinceTracker()
        t.update(input(open = null, entries = mapOf("a" to entry("a", true, 150, 200))))
        t.update(input(open = "a", entries = mapOf("a" to entry("a", false, 999, 200, open = true))))
        assertEquals(Mark("a", 150, 200.0), t.markFor("a"))
    }
}
