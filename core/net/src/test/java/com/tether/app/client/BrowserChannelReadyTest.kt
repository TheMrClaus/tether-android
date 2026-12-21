package com.tether.app.client

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** use-browser.ts :143/:216-217 + browser-pane-input.ts nextBrowserReady: the browser is `ready` from its first `state` frame. */
class BrowserChannelReadyTest {
    private val opener = FakeBrowserOpener()

    private fun opened(): Pair<BrowserChannel, FakeBrowserSocket> {
        val channel = BrowserChannel(opener, "s1")
        channel.connect()
        opener.last.serverOpens()
        return channel to opener.last
    }

    @Test
    fun connectedIsNotReadyUntilTheFirstStateFrame() {
        val (channel, socket) = opened()
        assertTrue(channel.ui.value.connected)
        assertFalse(channel.ui.value.ready)
        socket.serverSends("""{"t":"frame","data":"AAAA"}""")
        socket.serverSends("""{"t":"profile"}""")
        assertFalse(channel.ui.value.ready)
        socket.serverSends("""{"t":"state","url":"about:blank"}""")
        assertTrue(channel.ui.value.ready)
        socket.serverSends("""{"t":"navigated","url":"http://a/"}""")
        assertTrue(channel.ui.value.ready)
    }

    @Test
    fun closedAndTheNotOpenErrorTurnItOffButOtherErrorsDoNot() {
        val (channel, socket) = opened()
        socket.serverSends("""{"t":"state"}""")
        socket.serverSends("""{"t":"error","message":"boom"}""")
        assertTrue(channel.ui.value.ready)
        socket.serverSends("""{"t":"error","message":"no such browser session"}""")
        assertFalse(channel.ui.value.ready)
        socket.serverSends("""{"t":"state"}""")
        socket.serverSends("""{"t":"closed"}""")
        assertFalse(channel.ui.value.ready)
    }

    @Test
    fun readyResetsWhenTheSocketClosesFailsOrIsDisposedAndOnAReconnect() {
        val (channel, socket) = opened()
        socket.serverSends("""{"t":"state"}""")
        socket.listener.onClosed()
        assertFalse(channel.ui.value.connected)
        assertFalse(channel.ui.value.ready)

        val (c2, s2) = opened()
        s2.serverSends("""{"t":"state"}""")
        assertTrue(c2.ui.value.ready)
        s2.listener.onFailure()
        assertFalse(c2.ui.value.ready)

        val (c3, s3) = opened()
        s3.serverSends("""{"t":"state"}""")
        c3.dispose()
        assertFalse(c3.ui.value.ready)

        // A socket that opens again on a channel that kept its ready value starts not ready (use-browser.ts :172 readyRef = false).
        val (c4, s4) = opened()
        s4.serverSends("""{"t":"state"}""")
        s4.listener.onOpen(s4)
        assertFalse(c4.ui.value.ready)
    }
}
