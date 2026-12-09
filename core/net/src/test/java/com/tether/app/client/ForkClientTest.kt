package com.tether.app.client

import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.WebSocket
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W110 (v183 Fork from here), over a real socket: `session-fork` goes out with the web's keys only to a server at 183+, one at a
 * time; the `created` echoing it ends it; a refusal echoing it becomes the fork's own "Could not fork: …" (never a toast); a
 * dropped link fails it (use-tether.ts f9ac19b4 :1245, :1778-1785, :1862-1869, :2556-2565).
 */
class ForkClientTest {
    private val opened = mutableListOf<ConnectionHarness>()
    private lateinit var h: ConnectionHarness
    private val toasts = LinkedBlockingQueue<String>()
    private val jobs = mutableListOf<Job>()

    @After fun tearDown() {
        jobs.forEach { it.cancel() }
        opened.forEach { it.close() }
    }

    private fun connected(protocol: Int): Pair<RealTetherClient, WebSocket> {
        h = ConnectionHarness().also(opened::add)
        val client = h.newClient()
        client.forkRequestIds = { "fork-1" }
        jobs += h.scope.launch(start = CoroutineStart.UNDISPATCHED) { client.serverErrors.collect { toasts.put(it.text) } }
        h.enqueueConnect()
        client.start()
        val ws = h.nextSocket()
        h.handshake(ws, readyWithSessions("s1").replace("\"protocolVersion\":${com.tether.app.protocol.PROTOCOL_VERSION}", "\"protocolVersion\":$protocol"))
        return client to ws
    }

    @Test fun aForkSendsTheSessionForkFrameAndIsPending() {
        val (client, _) = connected(183)
        assertEquals("fork-1", client.forkSession("s1", "t2"))
        val frame = h.framesUntilBarrier().single { it.type() == "session-fork" }
        assertEquals(setOf("type", "sessionId", "throughTurnId", "requestId"), frame.keys)
        assertEquals("t2", frame["throughTurnId"]!!.jsonPrimitive.content)
        assertEquals("fork-1", frame["requestId"]!!.jsonPrimitive.content)
        assertEquals(ForkRequest("s1", "t2", "fork-1"), client.forkState.value.pending)
        // One fork at a time (use-tether.ts :2557).
        assertNull(client.forkSession("s1", "t1"))
    }

    @Test fun aServerBelow183NeverSeesTheFrame() {
        val (client, _) = connected(182)
        assertNull(client.forkSession("s1", "t2"))
        assertTrue(h.framesUntilBarrier().none { it.type() == "session-fork" })
        assertNull(client.forkState.value.pending)
    }

    @Test fun theCreatedAnswerEndsTheFork() {
        val (client, ws) = connected(183)
        client.forkSession("s1", "t2")
        assertNotNull(client.forkState.value.pending)
        ws.send("""{"type":"created","requestId":"fork-1","session":{"id":"s2","provider":"claude","name":"n (fork)","cwd":"/w","status":"ready","startedAt":1,"updatedAt":1,"endedAt":null,"exitCode":null,"pinned":false,"runtimeArchived":false,"mode":"headless"}}""")
        h.await(client.forkState) { it.pending == null }
        assertNull(client.forkState.value.refusal)
    }

    @Test fun aRefusalIsTheForksOwnSentenceAndNoToast() {
        val (client, ws) = connected(183)
        client.forkSession("s1", "t1")
        ws.send("""{"type":"error","code":"fork_turn_unavailable","message":"fork_turn_unavailable: nope","requestId":"fork-1"}""")
        val state = h.await(client.forkState) { it.refusal != null }
        assertNull(state.pending)
        assertEquals("s1", state.refusal!!.sessionId)
        assertEquals("t1", state.refusal!!.turnId)
        assertEquals("Could not fork: on an older chat only the latest turn can be forked, while the session is idle.", state.refusal!!.text)
        // A later unrelated error still toasts, so the fork's refusal was not a toast.
        ws.send("""{"type":"error","message":"something else"}""")
        val first = toasts.poll(5, TimeUnit.SECONDS)
        assertTrue("the first toast is the unrelated error, not the fork's refusal: $first", first!!.contains("something else"))
    }

    @Test fun aRefusedNativeForkReadsFailed() {
        val (client, ws) = connected(183)
        client.forkSession("s1", "t2")
        ws.send("""{"type":"error","code":"fork_failed","message":"the engine said no","requestId":"fork-1"}""")
        val state = h.await(client.forkState) { it.refusal != null }
        assertEquals("Could not fork: the engine refused to make this fork. Use the message's Fork key to retry it, or start a new session.", state.refusal!!.text)
    }

    @Test fun aDroppedLinkFailsTheForkInFlight() {
        val (client, ws) = connected(183)
        client.forkSession("s1", "t2")
        ws.close(1001, null)
        val state = h.await(client.forkState) { it.refusal != null }
        assertNull(state.pending)
        assertNotNull(state.refusal)
        assertEquals(FORK_LINK_DROPPED_TEXT, state.refusal!!.text)
    }
}
