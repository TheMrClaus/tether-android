package com.tether.app.client

import com.tether.app.protocol.MessageContext
import com.tether.app.protocol.reduce.freshTree
import com.tether.app.protocol.tree.JsCodec
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.WebSocket
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W110 (v183 Reply), over a real socket: a reply's `context` rides `send` (idle) and `queue-add` (a turn running) with the web's
 * wire keys, and a server below 183 never sees the key (lib/protocol.ts f9ac19b4 :1236-1237).
 */
class MessageContextClientTest {
    private val opened = mutableListOf<ConnectionHarness>()
    private lateinit var h: ConnectionHarness

    @After fun tearDown() = opened.forEach { it.close() }

    private val reply = MessageContext("reply", "Here are three drafts:", sourceSessionId = "s1", sourceTurnId = "t0", sourceBlockId = "msg-1")

    private fun connected(protocol: Int, running: Boolean): Pair<RealTetherClient, WebSocket> {
        h = ConnectionHarness().also(opened::add)
        val client = h.newClient()
        h.enqueueConnect()
        client.start()
        val ws = h.nextSocket()
        h.handshake(ws, readyWithSessions("s1").replace("\"protocolVersion\":${com.tether.app.protocol.PROTOCOL_VERSION}", "\"protocolVersion\":$protocol"))
        client.attach("s1")
        h.expectFrame("attach")
        ws.send(snapshotFrame("s1", 5, JsCodec.toJson(freshTree()).toString()))
        h.await(client.liveSessions) { "s1" in it }
        if (running) {
            ws.send(turnStartedEvent("s1", TURN, 6))
            h.await(client.projectionTrees) { ConsentGuard.activeTurnId(it["s1"]) == TURN }
        }
        return client to ws
    }

    private fun framesOf(type: String): List<JsonObject> = h.framesUntilBarrier().filter { it.type() == type }

    @Test fun anIdleReplyCarriesItsContextOnTheSend() {
        val (client, _) = connected(183, running = false)
        client.sendWithContext("s1", "Shorter, please.", reply)
        val frame = framesOf("send").single()
        val context = frame["context"]!!.jsonObject
        assertEquals(setOf("kind", "text", "sourceSessionId", "sourceTurnId", "sourceBlockId"), context.keys)
        assertEquals("reply", context["kind"]!!.jsonPrimitive.content)
        assertEquals("Here are three drafts:", context["text"]!!.jsonPrimitive.content)
        assertEquals("msg-1", context["sourceBlockId"]!!.jsonPrimitive.content)
    }

    @Test fun aQueuedReplyCarriesItsContextOnTheQueueAdd() {
        val (client, _) = connected(183, running = true)
        client.queueAddWithContext("s1", "Also this.", reply)
        val frame = framesOf("queue-add").single()
        assertEquals("t0", frame["context"]!!.jsonObject["sourceTurnId"]!!.jsonPrimitive.content)
    }

    @Test fun aServerBelow183NeverSeesAContext() {
        val (client, _) = connected(182, running = false)
        client.sendWithContext("s1", "Shorter, please.", reply)
        val frame = framesOf("send").single()
        assertEquals("Shorter, please.", frame["text"]!!.jsonPrimitive.content)
        assertNull(frame["context"])
    }

    private val picture = com.tether.app.protocol.Attachment("pic.png", "image/png", "iVBORw0KGgo=")

    @Test fun aReplyWithAttachmentsCarriesItsContextOnTheSend() {
        val (client, _) = connected(183, running = false)
        assertEquals(AttachmentSendResult.Sent, client.sendAttachments("s1", "Look at this.", listOf(picture), null, client.consentOrigin.value, context = reply))
        val frame = framesOf("send").single()
        assertEquals("msg-1", frame["context"]!!.jsonObject["sourceBlockId"]!!.jsonPrimitive.content)
        assertTrue(frame.containsKey("attachments"))
    }

    @Test fun aServerBelow183NeverSeesAContextOnAnAttachmentSend() {
        val (client, _) = connected(182, running = false)
        assertEquals(AttachmentSendResult.Sent, client.sendAttachments("s1", "Look at this.", listOf(picture), null, client.consentOrigin.value, context = reply))
        assertNull(framesOf("send").single()["context"])
    }

    @Test fun theGateFollowsTheConnectedServersProtocol() {
        assertFalse(messageContextSupported(null))
        assertFalse(messageContextSupported(182))
        assertTrue(messageContextSupported(183))
        assertTrue(messageContextSupported(190))
        assertFalse(forkSupported(175))
        assertTrue(forkSupported(183))
    }

    private companion object { const val TURN = "turn-a" }
}
