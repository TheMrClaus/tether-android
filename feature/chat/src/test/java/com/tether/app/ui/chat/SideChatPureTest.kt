package com.tether.app.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId

/** R10 (chat-view.tsx :4538-4554): the prefix line's words and which turns it stands for. */
class SideChatPureTest {
    private val utc = ZoneId.of("UTC")

    @Test
    fun theLabelNamesTheTimeAndTheTurnCount() {
        val at = java.time.ZonedDateTime.of(2026, 12, 7, 10, 5, 0, 0, utc).toInstant().toEpochMilli()
        assertEquals("Conversation up to 10:05 · 1 turn", sidePrefixLabel(at, 1, utc))
        assertEquals("Conversation up to 10:05 · 3 turns", sidePrefixLabel(at, 3, utc))
        assertEquals("Conversation up to 2 turns", sidePrefixLabel(null, 2, utc))
    }

    @Test
    fun theCopiedTurnsRunUpToAndIncludingTheThroughTurn() {
        assertEquals(listOf("a", "b"), sideCopiedTurns(listOf("a", "b", "c"), "b"))
        assertEquals(emptyList<String>(), sideCopiedTurns(listOf("a", "b"), "x"))
        assertEquals(emptyList<String>(), sideCopiedTurns(listOf("a", "b"), null))
    }
}
