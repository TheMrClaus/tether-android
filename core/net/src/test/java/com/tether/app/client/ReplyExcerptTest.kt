package com.tether.app.client

import com.tether.app.protocol.MessageContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** W110: the port of components/reply-excerpt.ts (f9ac19b4): the chip's one-line excerpt and the wire-bounded context text. */
class ReplyExcerptTest {
    @Test fun theChipExcerptDropsLineMarkersAndRuleLines() {
        val text = "Here are three drafts:\n\n- Reply to any agent message\n---\n1. Fork a session\n> quoted"
        assertEquals("Here are three drafts: Reply to any agent message Fork a session quoted", ReplyExcerpt.chip(text))
    }

    @Test fun anInlineDashRunIsText() {
        assertEquals("we did it --- finally", ReplyExcerpt.chip("we did it --- finally"))
    }

    @Test fun theChipExcerptIsAbout80Characters() {
        val chip = ReplyExcerpt.chip("word ".repeat(40))
        assertTrue(chip.endsWith("…"))
        assertTrue(chip.length <= 80)
    }

    @Test fun theContextTextStaysWithinTheWireBound() {
        val long = "a".repeat(MessageContext.TEXT_UNITS - 1) + "😀" + "tail"
        val bounded = ReplyExcerpt.contextText(long)
        assertEquals(MessageContext.TEXT_UNITS, bounded.length)
        assertTrue(bounded.endsWith("…"))
        assertEquals("short", ReplyExcerpt.contextText("short"))
    }
}
