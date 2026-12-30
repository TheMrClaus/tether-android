package com.tether.app.client

import com.tether.app.protocol.reduce.composerCommandList
import com.tether.app.ui.prefs.DraftStore
import com.tether.app.ui.prefs.InMemoryDraftStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.WebSocket
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** W129: a `slash_*` refusal takes its pending record out and hands the text back; `unavailableReason` rides the controls reply. */
class SlashRefusalTest {

    private val h = ConnectionHarness()

    @After
    fun tearDown() = h.close()

    private fun connected(drafts: DraftStore? = null, ready: String? = null): WebSocket {
        val client = h.newClient(refusedDrafts = drafts)
        h.enqueueConnect()
        client.start()
        val ws = h.nextSocket()
        if (ready == null) h.handshake(ws) else h.handshake(ws, ready)
        client.attach("s1")
        h.expectFrame("attach")
        ws.send(snapshotFrame("s1", 1))
        h.await(client.projections) { it.containsKey("s1") }
        return ws
    }

    private fun refusal(field: String, key: String) =
        """{"type":"error","message":"This command only works in the harness's own terminal screen.","code":"slash_terminal_only","params":{"name":"panel"},"sessionId":"s1","$field":"$key"}"""

    private fun nextRefused(): RefusedCommand = runBlocking { withTimeout(5_000) { h.client.refusedCommands.first() } }

    @Test
    fun aRefusedSendAndQueueAddHandTheirTextBackAndAreNotRedelivered() {
        val ws = connected()
        h.client.send("s1", "/panel")
        val sent = h.expectFrame("send")["idempotencyKey"]!!.jsonPrimitive.content
        ws.send(refusal("idempotencyKey", sent))
        val first = nextRefused()
        assertEquals(listOf("s1", "/panel", "slash_terminal_only", "panel"), listOf(first.sessionId, first.text, first.code, first.name))
        h.client.queueAdd("s1", "/panel now")
        val queued = h.expectFrame("queue-add")["queueId"]!!.jsonPrimitive.content
        ws.send(refusal("queueId", queued))
        assertEquals("/panel now", nextRefused().text)
        h.serverBarrier(ws)
        assertTrue(h.client.pendingSends.value.isEmpty())
        assertTrue(h.client.failedSends.value.isEmpty())
    }

    @Test
    fun aFirstSendCarriesTheKeyItsCreateNamedAndARefusalPutsItsTextInThatChatsBox() {
        val drafts = InMemoryDraftStore()
        val origin = serverOrigin(h.server.url("/").toString())!!
        // The new chat is listed, as it is once its create was answered.
        val ws = connected(drafts, readyWithSessions("s1"))
        assertTrue(h.client.sendFirst("s1", "/panel", origin, h.client.linkEpoch.value, "first-key-1"))
        assertEquals("first-key-1", h.expectFrame("send")["idempotencyKey"]!!.jsonPrimitive.content)
        ws.send(refusal("idempotencyKey", "first-key-1"))
        assertEquals("/panel", nextRefused().text)
        assertEquals("/panel", runBlocking { drafts.read(origin, "s1") })
    }

    @Test
    fun aRefusedCreateCarriesItsReasonAndIsToastedInTheAppsWords() {
        val ws = connected()
        val error = runBlocking {
            val next = async(start = CoroutineStart.UNDISPATCHED) { withTimeout(5_000) { h.client.createErrorReplies.first() } }
            val shown = async(start = CoroutineStart.UNDISPATCHED) { withTimeout(5_000) { h.client.serverErrors.first() } }
            ws.send("""{"type":"error","message":"server words","code":"slash_use_control","params":{"name":"permissions","control":"other"},"requestId":"r1"}""")
            next.await() to shown.await()
        }
        assertEquals(listOf("slash_use_control", "permissions", "other"), listOf(error.first.code, error.first.commandName, error.first.control))
        assertEquals("Use Tether's own control for /permissions.", error.second.text)
    }

    @Test
    fun theTextIsInTheStoredDraftWithNobodyCollecting() {
        val drafts = InMemoryDraftStore()
        val origin = { serverOrigin(h.server.url("/").toString())!! }
        val ws = connected(drafts)
        runBlocking { drafts.write(origin(), "s1", "next idea") }
        h.client.send("s1", "/panel")
        ws.send(refusal("idempotencyKey", h.expectFrame("send")["idempotencyKey"]!!.jsonPrimitive.content))
        h.await(h.client.pendingSends) { it.isEmpty() }
        assertEquals("next idea\n/panel", runBlocking { drafts.read(origin(), "s1") })
    }

    @Test
    fun theRecordStaysUntilTheDraftIsStored() {
        val gate = CompletableDeferred<Unit>()
        val inner = InMemoryDraftStore()
        val drafts = object : DraftStore by inner {
            override suspend fun appendRefused(origin: String, sessionId: String, key: String, text: String): Boolean {
                gate.await()
                return inner.appendRefused(origin, sessionId, key, text)
            }
        }
        val ws = connected(drafts)
        h.client.send("s1", "/panel")
        ws.send(refusal("idempotencyKey", h.expectFrame("send")["idempotencyKey"]!!.jsonPrimitive.content))
        h.serverBarrier(ws)
        // Process death here: the record is still the store's.
        assertEquals(listOf("/panel"), h.client.pendingSends.value.map { it.text })
        gate.complete(Unit)
        assertEquals("/panel", nextRefused().text)
        assertTrue(h.client.pendingSends.value.isEmpty())
    }

    @Test
    fun theControlsReplyCarriesTheReason() {
        val ws = connected()
        ws.send("""{"type":"session-controls","sessionId":"s1","models":[],"commands":[{"name":"panel","supported":false,"unavailableReason":"slash_terminal_only"}]}""")
        val controls = h.await(h.client.sessionControls) { it.containsKey("s1") }.getValue("s1")
        assertEquals("slash_terminal_only", composerCommandList(null, controls.commands).first { it.name == "panel" }.unavailableReason)
    }
}
