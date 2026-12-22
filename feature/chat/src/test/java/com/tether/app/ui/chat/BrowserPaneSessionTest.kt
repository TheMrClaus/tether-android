package com.tether.app.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test

/** ta-v8fe: the channel held above the shell switch belongs to one session (BrowserDock.kt, use-browser.ts :176-217). */
class BrowserPaneSessionTest {
    @Test
    fun anotherSessionGetsItsOwnChannelAndTheFirstIsClosedOnce() {
        val opener = PaneOpener()
        val session = BrowserPaneSession()
        val first = session.channelFor(opener, "s1")
        first.connect()

        val second = session.channelFor(opener, "s2")

        assertNotSame(first, second)
        assertEquals(1, opener.sockets.single().closeCount)
        assertSame(second, session.channelFor(opener, "s2"))
        assertEquals(1, opener.sockets.single().closeCount)
    }
}
