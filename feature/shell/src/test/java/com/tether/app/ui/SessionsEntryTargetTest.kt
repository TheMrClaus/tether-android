package com.tether.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** ta-3qyc (dashboard.tsx:2190): a Sessions entry names the chat on screen, else the pending target, else none. */
class SessionsEntryTargetTest {
    @Test fun theEntryNamesTheShownChatThenThePendingTargetThenNothing() {
        assertNull("an unlisted pick is not shown", sessionsEntryTarget(null, "A") { false })
        assertEquals("A", sessionsEntryTarget("B", "A") { it == "A" })
        assertEquals("B", sessionsEntryTarget("B", "A") { true })
        assertEquals("B", sessionsEntryTarget("B", null) { false })
    }
}
