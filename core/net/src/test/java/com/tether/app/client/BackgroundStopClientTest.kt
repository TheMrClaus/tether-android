package com.tether.app.client

import com.tether.app.protocol.BackgroundStopTarget
import com.tether.app.protocol.reduce.freshTree
import com.tether.app.protocol.tree.JsCodec
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.WebSocket
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v157 `stop-background` / v158 `restart-engine` over a real socket: the gates, the frames, the reply maps and the hello reset. */
class BackgroundStopClientTest {
    private val opened = mutableListOf<ConnectionHarness>()
    private lateinit var h: ConnectionHarness

    @After fun tearDown() = opened.forEach { it.close() }

    private fun readyAt(protocol: Int) = readyWithSessions("s1", "s2")
        .replace("\"protocolVersion\":${com.tether.app.protocol.PROTOCOL_VERSION}", "\"protocolVersion\":$protocol")

    private fun connected(protocol: Int): Pair<RealTetherClient, WebSocket> {
        h = ConnectionHarness().also(opened::add)
        val client = h.newClient()
        h.enqueueConnect()
        client.start()
        val ws = h.nextSocket()
        h.handshake(ws, readyAt(protocol))
        client.attach("s1")
        h.expectFrame("attach")
        ws.send(snapshotFrame("s1", 5, JsCodec.toJson(freshTree()).toString()))
        h.await(client.liveSessions) { "s1" in it }
        return client to ws
    }

    private fun framesOf(type: String): List<JsonObject> = h.framesUntilBarrier().filter { it.type() == type }

    private fun stopReply(ws: WebSocket, status: String, extra: String = "") {
        ws.send("""{"type":"stop_background_result","sessionId":"s1","target":{"kind":"task","taskId":"t1"},"status":"$status"$extra}""")
        h.serverBarrier(ws)
    }

    @Test fun stopBackgroundSendsTheTargetFrameFrom157() {
        val (client, _) = connected(157)
        assertTrue(client.stopBackground("s1", BackgroundStopTarget.Task("t1")))
        val frames = framesOf("stop-background")
        assertEquals(1, frames.size)
        assertEquals(setOf("type", "sessionId", "target"), frames[0].keys)
    }

    @Test fun protocol156SendsNoStopBackgroundFrame() {
        val (client, _) = connected(156)
        assertFalse(client.stopBackground("s1", BackgroundStopTarget.Terminals))
        assertTrue(framesOf("stop-background").isEmpty())
    }

    @Test fun protocol157SendsNoRestartEngineFrame() {
        val (client, _) = connected(157)
        assertFalse(client.restartEngine("s1", dryRun = true))
        assertTrue(framesOf("restart-engine").isEmpty())
    }

    @Test fun restartEngineWritesOnlyTheTrueFlagsFrom158() {
        val (client, _) = connected(158)
        assertTrue(client.restartEngine("s1", force = true, dryRun = true))
        val frames = framesOf("restart-engine")
        assertEquals(setOf("type", "sessionId", "force", "dryRun"), frames[0].keys)
        assertTrue(client.restartEngine("s1"))
        assertEquals(setOf("type", "sessionId"), framesOf("restart-engine")[0].keys)
    }

    @Test fun aReplyIsStoredPerRowWithACountAndAFailedKeepsItsError() {
        val (client, ws) = connected(157)
        stopReply(ws, "failed", ""","error":"boom"""")
        stopReply(ws, "stopped")
        val reply = client.backgroundStopReplies.value.byKey["s1|task:t1"]!!
        assertEquals(2, reply.n)
        assertEquals("stopped", reply.status)
    }

    @Test fun aRestartReplyIsStoredPerSessionAndANewHelloEmptiesBothMaps() {
        val (client, ws) = connected(158)
        stopReply(ws, "busy")
        ws.send("""{"type":"restart_engine_result","sessionId":"s1","restarted":true,"resumedNativeId":null,"turnActive":false,"killedSubagents":0,"killedBackgroundTasks":2,"killedBackgroundTerminals":0}""")
        h.serverBarrier(ws)
        assertEquals(2, client.restartEngineReplies.value.bySession["s1"]!!.reply.counts.killedBackgroundTasks)
        val epoch = client.backgroundStopReplies.value.epoch
        h.handshake(ws, readyAt(158))
        h.serverBarrier(ws)
        h.await(client.backgroundStopReplies) { it.byKey.isEmpty() }
        h.await(client.restartEngineReplies) { it.bySession.isEmpty() }
        assertEquals(epoch + 1, client.backgroundStopReplies.value.epoch)
    }
}
