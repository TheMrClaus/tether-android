package com.tether.app.client

import com.tether.app.protocol.reduce.freshTree
import com.tether.app.protocol.tree.JsCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.WebSocket
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W122 DMN-4A (lib/stop-programs-ui.ts `createStopProgramsRequester`) over a real socket: below v193 nothing is sent; from v193 ONE
 * `stop-session-programs` frame, settled only by the reply that echoes its requestId; with no reply in time the call is null, nothing is
 * re-sent and a late reply is dropped.
 */
class StopProgramsClientTest {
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

    private fun nextStopFrame(): JsonObject {
        while (true) {
            val f = h.frame()
            if (f.type() == "stop-session-programs") return f
        }
    }

    private fun stopFramesUntilBarrier() = h.framesUntilBarrier().filter { it.type() == "stop-session-programs" }

    private fun reply(requestId: String) =
        """{"type":"stop_session_programs_result","sessionId":"s1","requestId":"$requestId","dryRun":true,"turnActive":false,"engineWarm":true,"total":1,"programs":[{"pid":48213,"startTime":"123456","command":"npm run dev"}],"truncated":false}"""

    @Test fun protocol192SendsNoFrameAndReturnsNull() = runBlocking {
        val (client, _) = connected(192)
        assertNull(client.stopSessionPrograms("s1", dryRun = true, timeoutMs = 2_000))
        assertTrue(stopFramesUntilBarrier().isEmpty())
    }

    @Test fun oneFrameIsSentAndOnlyTheReplyEchoingItsRequestIdSettlesIt() = runBlocking {
        val (client, ws) = connected(193)
        client.stopProgramsRequestIds = { "sp-1" }
        val call = async(Dispatchers.IO) { client.stopSessionPrograms("s1", dryRun = true, timeoutMs = 20_000) }
        val frame = nextStopFrame()
        assertEquals("sp-1", frame["requestId"]!!.jsonPrimitive.content)
        assertEquals(setOf("type", "sessionId", "requestId", "dryRun"), frame.keys)
        ws.send(reply("someone-else"))
        h.serverBarrier(ws)
        assertTrue(call.isActive)
        ws.send(reply("sp-1"))
        val result = call.await()!!
        assertEquals("sp-1", result.requestId)
        assertEquals(listOf(48213L), result.programs.map { it.pid })
        assertTrue(stopFramesUntilBarrier().isEmpty())
    }

    @Test fun noReplyInTimeIsNullNothingIsSentAgainAndALateReplyIsDropped() = runBlocking {
        val (client, ws) = connected(193)
        client.stopProgramsRequestIds = { "sp-2" }
        val call = async(Dispatchers.IO) { client.stopSessionPrograms("s1", force = true, timeoutMs = 300) }
        nextStopFrame()
        assertNull(call.await())
        ws.send(reply("sp-2"))
        h.serverBarrier(ws)
        assertTrue(stopFramesUntilBarrier().isEmpty())
    }
}
