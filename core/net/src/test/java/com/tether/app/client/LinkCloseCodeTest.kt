package com.tether.app.client

import java.util.concurrent.TimeUnit
import com.tether.app.protocol.helpers.PendingInput as Web
import com.tether.app.protocol.reduce.freshTree
import com.tether.app.protocol.tree.JsCodec
import okhttp3.WebSocket
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The app ends a link it chose to give up with a close frame that names the cause (the server logs
 * the code on `ws.disconnect`), not with a bare cancel that the server logs as 1006. One code per
 * cause; the server here records the code of the close frame it reads ([ConnectionHarness.serverCloses],
 * -1 for a connection that just failed).
 */
class LinkCloseCodeTest {
    private val h = ConnectionHarness()

    @After
    fun tearDown() = h.close()

    private fun connected(): WebSocket {
        h.enqueueConnect()
        h.newClient()
        h.client.start()
        val ws = h.nextSocket()
        h.handshake(ws)
        return ws
    }

    private fun ready(): String =
        """{"type":"ready","protocolVersion":${com.tether.app.protocol.PROTOCOL_VERSION},"nativeProtocolFloor":129,"sessions":[""" +
            """{"id":"s1","provider":"claude","name":"n","cwd":"/w","status":"active","startedAt":1,"updatedAt":1,"endedAt":null,""" +
            """"exitCode":null,"pinned":false,"runtimeArchived":false,"mode":"headless"}""" +
            """],"providers":[{"id":"claude","label":"claude","glyph":"c","available":true,"capabilities":{}}],"workspaceRoot":null}"""

    private fun serverSaw(): Int? = h.serverCloses.poll(10, TimeUnit.SECONDS)

    @Test
    fun aProbeThatIsNotAnsweredClosesWithTheProbeTimeoutCode() {
        connected()
        h.now.addAndGet(ConnectionTimings.PING_TIMEOUT_MS)
        h.client.reconnectIfIdle()
        h.expectFrame("ping")
        h.enqueueConnect()
        h.scheduler.await { it == ConnectionTimings.PING_TIMEOUT_MS }.fire()
        assertEquals(LinkClose.ProbeTimeout.code, serverSaw())
        assertEquals(4010, LinkClose.ProbeTimeout.code)
    }

    @Test
    fun aResumePingThatIsNotAnsweredClosesWithTheResumePingTimeoutCode() {
        connected()
        h.client.setAppForeground(false)
        h.now.addAndGet(ConnectionTimings.BACKGROUND_REPLACE_AFTER_MS)
        h.client.setAppForeground(true)
        h.expectFrame("ping")
        val deadline = h.scheduler.await { it == ConnectionTimings.RESUME_PING_TIMEOUT_MS }
        h.now.addAndGet(ConnectionTimings.RESUME_PING_TIMEOUT_MS)
        h.enqueueConnect()
        deadline.fire()
        assertEquals(LinkClose.ResumePingTimeout.code, serverSaw())
        assertEquals(4015, LinkClose.ResumePingTimeout.code)
    }

    @Test
    fun theHalfOpenSweepClosesWithTheHalfOpenCode() {
        val client = h.newClient(sweepIntervalMs = 50)
        h.enqueueConnect()
        client.start()
        val ws = h.nextSocket()
        h.handshake(ws, ready())
        client.attach("s1")
        h.expectFrame("attach")
        ws.send(snapshotFrame("s1", 5, JsCodec.toJson(freshTree()).toString()))
        h.await(client.liveSessions) { "s1" in it }
        client.send("s1", "into the void")
        h.expectFrame("send")
        h.enqueueConnect()
        // In flight past the watchdog window with no frame back: the sweep gives the link up.
        h.now.addAndGet(Web.UNACKED_CLOSE_MS.toLong() + 1)
        assertEquals(LinkClose.HalfOpen.code, serverSaw())
        assertEquals(4011, LinkClose.HalfOpen.code)
    }

    @Test
    fun aStaleResumeReplacesTheOldSocketWithTheReplaceResumeCode() {
        connected()
        h.client.setAppForeground(false)
        h.now.addAndGet(ConnectionTimings.BACKGROUND_WIRE_FRESH_MS)
        h.enqueueConnect()
        h.client.setAppForeground(true)
        h.handshake(h.nextSocket())
        assertEquals(LinkClose.ReplaceResume.code, serverSaw())
        assertEquals(4012, LinkClose.ReplaceResume.code)
    }

    @Test
    fun aNetworkChangeReplacesTheOldSocketWithTheReplaceNetworkCode() {
        connected()
        h.enqueueConnect()
        h.client.onDefaultNetworkChanged()
        h.handshake(h.nextSocket())
        assertEquals(LinkClose.ReplaceNetwork.code, serverSaw())
        assertEquals(4013, LinkClose.ReplaceNetwork.code)
    }

    @Test
    fun theReplacedSocketsLateEndTriggersNoSecondReconnect() {
        connected()
        h.enqueueConnect()
        h.client.onDefaultNetworkChanged()
        h.handshake(h.nextSocket())
        // The old socket's close reaches the server and its echo comes back: its late callback must
        // find it retired. Exactly one new link was made, and nothing was scheduled to retry.
        assertNotNull(serverSaw())
        Thread.sleep(300)
        assertEquals("one probe + one upgrade for the first link, one of each for the replacement", 4, h.server.requestCount)
        assertEquals(ConnectionState.Connected, h.client.connection.value)
        assertTrue("no reconnect timer", h.scheduler.history().none { isReconnectDelay(it.delayMs) && it.delayMs != 0L })
    }

    @Test
    fun theReconnectDoesNotWaitForTheCloseGrace() {
        connected()
        h.enqueueConnect()
        val t0 = System.nanoTime()
        h.client.onDefaultNetworkChanged()
        h.handshake(h.nextSocket())
        val took = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0)
        assertTrue("the new link is up before the grace ends: $took ms", took < TetherWebSocket.CLOSE_NOW_GRACE_MS)
    }

    @Test
    fun stopClosesTheSocketCleanlyWith1000() {
        connected()
        h.client.stop()
        assertEquals(1000, serverSaw())
    }

    /** Holds every task until [release]: the abandoned upgrade is not cancelled by the retire step, so it still opens. */
    private class Hold : kotlinx.coroutines.CoroutineDispatcher() {
        private val held = java.util.concurrent.ConcurrentLinkedQueue<Runnable>()
        override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: Runnable) {
            held.add(block)
        }
        fun release() {
            while (true) Thread(held.poll() ?: break).start()
        }
    }

    @Test
    fun anUpgradeThatOpensAfterItsLinkWasGivenUpIsClosedWithTheSupersededCode() {
        val hold = Hold()
        h.ioDispatcher = hold
        h.server.enqueue(
            okhttp3.mockwebserver.MockResponse().setResponseCode(200).setBody("""{"authenticated":true}"""),
        )
        h.server.enqueue(h.upgradeResponse().setHeadersDelay(1_500, TimeUnit.MILLISECONDS))
        h.newClient()
        h.client.start()
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
        while (h.server.requestCount < 2 && System.nanoTime() < deadline) Thread.sleep(10)
        assertEquals("the probe and the (slow) upgrade reached the server", 2, h.server.requestCount)
        // The network changes while the upgrade is in flight: that attempt is retired (its cancel is held
        // back, so the upgrade still completes) and a new one starts.
        h.enqueueConnect()
        h.client.onDefaultNetworkChanged()
        try {
            assertEquals(LinkClose.Superseded.code, serverSaw())
            assertEquals(4014, LinkClose.Superseded.code)
        } finally {
            hold.release()
        }
    }
}
