package com.tether.app.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Test

/** The English of the auto-continue sentence, one template cut at the clock. */
class MergedSentencesTest {
    @Test fun theEnglishHalvesAreUnchanged() {
        assertEquals(
            "Schedule auto-continue to ask the agent to resume actual work at " to " — two minutes after the reset.",
            resumeSentenceAroundClock(),
        )
    }
}
