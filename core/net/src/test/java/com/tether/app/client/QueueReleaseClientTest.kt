package com.tether.app.client

import com.tether.app.protocol.reduce.freshTree
import com.tether.app.protocol.tree.JsCodec
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.WebSocket
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * tth-w641, over a real socket: "Send again" with unchanged text on a held row sends `queue-edit` with `release:true` and no
 * `text` where the text form cannot serve (a row a reopen held, a message of only files, a text over the frame's cap).
 * A changed text, and a held row an older server can also hold, keep the text form.
 */
class QueueReleaseClientTest {
    private val opened = mutableListOf<ConnectionHarness>()
    private lateinit var h: ConnectionHarness

    @After fun tearDown() = opened.forEach { it.close() }

    /** A client whose chat `s1` has one held row `q1` of [text], held for [reason]. */
    private fun held(text: String, reason: String): RealTetherClient {
        h = ConnectionHarness().also(opened::add)
        val client = h.newClient()
        h.enqueueConnect()
        client.start()
        val ws: WebSocket = h.nextSocket()
        h.handshake(ws, readyWithSessions("s1"))
        client.attach("s1")
        h.expectFrame("attach")
        ws.send(snapshotFrame("s1", 5, JsCodec.toJson(freshTree()).toString()))
        h.await(client.liveSessions) { "s1" in it }
        ws.send(eventFrame("s1", 6, "queued_message_added", null, ""","queueId":"q1","text":"$text""""))
        ws.send(eventFrame("s1", 7, "queued_message_updated", null, ""","queueId":"q1","text":"$text","held":true,"heldReason":"$reason""""))
        h.await(client.projections) { it["s1"]?.queuedMessages?.singleOrNull()?.held == true }
        return client
    }

    private fun sent(): JsonObject = h.framesUntilBarrier().single { it.type() == "queue-edit" }

    private fun assertRelease(frame: JsonObject) {
        assertEquals(setOf("type", "sessionId", "queueId", "release"), frame.keys)
        assertEquals(true, frame["release"]!!.jsonPrimitive.boolean)
    }

    private fun assertText(frame: JsonObject, text: String) {
        assertEquals(setOf("type", "sessionId", "queueId", "text"), frame.keys)
        assertEquals(text, frame["text"]!!.jsonPrimitive.content)
    }

    @Test fun aMessageOfOnlyFilesIsReleased() {
        held("", "open_failed").queueEdit("s1", "q1", "")
        assertRelease(sent())
    }

    @Test fun anUnchangedTextOnARowAReopenHeldIsReleased() {
        held("Run it.", "reopened").queueEdit("s1", "q1", "Run it.")
        assertRelease(sent())
    }

    @Test fun anUnchangedTextOverTheFrameCapIsReleased() {
        val long = "a".repeat(64 * 1024 + 1)
        held(long, "open_failed").queueEdit("s1", "q1", long)
        assertRelease(sent())
    }

    @Test fun aChangedTextGoesAsText() {
        held("Run it.", "reopened").queueEdit("s1", "q1", "Run it twice.")
        assertText(sent(), "Run it twice.")
    }

    @Test fun aHoldAnOlderServerAlsoWritesKeepsTheTextForm() {
        held("Run it.", "open_failed").queueEdit("s1", "q1", "Run it.")
        assertText(sent(), "Run it.")
    }
}
