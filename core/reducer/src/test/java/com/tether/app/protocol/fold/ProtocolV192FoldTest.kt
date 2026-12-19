package com.tether.app.protocol.fold

import com.tether.app.protocol.model.LegacyProjectionAdapter
import com.tether.app.protocol.AgentEvent
import com.tether.app.protocol.reduce.ev
import com.tether.app.protocol.reduce.evNullTurn
import com.tether.app.protocol.reduce.foldTree
import com.tether.app.protocol.reduce.freshTree
import com.tether.app.protocol.tree.JsArr
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsStr
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AND-122 OCB-A (tether v192, W122 OCB-C, engines/events.ts:4153-4231 at 134f24ae): a steer OpenCode accepts while its approval
 * or question form is parked is `queued_message_deferred`, a session-level `pendingSteers` entry (never a queue row), and the
 * bubble lands in the turn that RUNS it (`queued_message_delivered`), never in the turn that was cancelled. The server corpus
 * cases `queued-message-deferred-then-delivered` / `-not-run` pin the same rows canonically (ReducerConformanceTest).
 */
class ProtocolV192FoldTest {
    private fun queued(queueId: String, text: String) = arrayOf(
        evNullTurn("queued_message_added") { put("queueId", queueId); put("text", text) },
        evNullTurn("queued_message_removed") { put("queueId", queueId); put("reason", "flushed") },
    )

    private fun deferred(queueId: String, text: String, extra: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit = {}) =
        evNullTurn("queued_message_deferred") { put("queueId", queueId); put("text", text); extra() }

    private fun delivered(turnId: String, queueId: String, text: String) =
        ev("queued_message_delivered", turnId) { put("queueId", queueId); put("text", text); put("via", "steer") }

    private fun pending(state: JsObj): List<String> =
        (state["pendingSteers"] as? JsArr)?.map { ((it as JsObj)["queueId"] as JsStr).value } ?: emptyList()

    private fun block(state: JsObj, turnId: String, blockId: String): JsObj? =
        (((state["turnsById"] as JsObj)[turnId] as JsObj)["blocksById"] as JsObj)[blockId] as? JsObj

    /** The reject path: T1 parks the form, the steer is deferred, T1 is cancelled, OpenCode runs it in T2. */
    private val rejectThenContinue: Array<AgentEvent> = arrayOf(
        ev("turn_started", "t1", seq = 1, ts = 1),
        ev("user_message_accepted", "t1") { put("text", "go") },
        ev("approval_request", "t1") { put("requestId", "r1"); put("toolId", "tool-1"); put("name", "bash") },
        *queued("q1", "also this"),
        deferred("q1", "also this"),
        ev("approval_resolved", "t1") { put("requestId", "r1"); put("decision", "deny") },
        ev("turn_end", "t1") { put("outcome", "cancelled") },
        ev("turn_started", "t2", seq = 2, ts = 2) { put("continuation", true) },
        delivered("t2", "q1", "also this"),
    )

    @Test fun aDeferredSteerIsAPendingEntryNotAQueueRow() {
        val state = foldTree(freshTree(), *rejectThenContinue.copyOfRange(0, 6))
        assertEquals(listOf("q1"), pending(state))
        assertTrue((state["queuedMessages"] as JsArr).isEmpty())
        val entry = (state["pendingSteers"] as JsArr)[0] as JsObj
        assertEquals(setOf("queueId", "text"), entry.keys)
        assertEquals("also this", (entry["text"] as JsStr).value)
    }

    @Test fun theBubbleLandsInTheTurnThatRunsItNotInTheCancelledOne() {
        val state = foldTree(freshTree(), *rejectThenContinue)
        assertNull(block(state, "t1", "user:t1:q1"))
        val bubble = assertNotNullBlock(block(state, "t2", "user:t2:q1"))
        assertEquals("also this", (bubble["text"] as JsStr).value)
        // The delivery settles the pending entry; the key goes when the list empties.
        assertFalse(state.has("pendingSteers"))
    }

    @Test fun theDuplicateDeferralIsANoOp() {
        val once = foldTree(freshTree(), *queued("q1", "a"), deferred("q1", "a"))
        assertSame(once, foldTree(once, deferred("q1", "duplicate")))
    }

    /** R2 (verify F1): the compaction re-emits the delivery ahead of the deferral; a steer whose bubble exists is not pending. */
    @Test fun aDeferralAfterItsDeliveredBubbleIsANoOp() {
        val state = foldTree(freshTree(), ev("turn_started", "t1", seq = 1, ts = 1), delivered("t1", "q1", "a"), deferred("q1", "a"))
        assertFalse(state.has("pendingSteers"))
        assertNotNull(block(state, "t1", "user:t1:q1"))
    }

    @Test fun notRunRemovesOnlyThePendingEntry() {
        val before = foldTree(freshTree(), *queued("q1", "a"), *queued("q2", "b"), deferred("q1", "a"), deferred("q2", "b"))
        val removedBefore = before["removedQueueIds"]
        val after = foldTree(before, evNullTurn("queued_message_removed") { put("queueId", "q1"); put("reason", "not_run") })
        assertEquals(listOf("q2"), pending(after))
        assertEquals(removedBefore, after["removedQueueIds"])
        assertSame(after, foldTree(after, evNullTurn("queued_message_removed") { put("queueId", "nope"); put("reason", "not_run") }))
    }

    @Test fun aDeliveryIntoAClosedTurnTakesNoBubbleButSettlesTheEntry() {
        val state = foldTree(
            freshTree(), ev("turn_started", "t1", seq = 1, ts = 1), ev("turn_end", "t1") { put("outcome", "ok") },
            deferred("q1", "late"), delivered("t1", "q1", "late"),
        )
        assertNull(block(state, "t1", "user:t1:q1"))
        assertFalse(state.has("pendingSteers"))
    }

    @Test fun theListKeepsTheNewestFifty() {
        val events = (0 until Limits.MAX_PENDING_STEERS + 3).map { deferred("q$it", "m$it") }.toTypedArray()
        val ids = pending(foldTree(freshTree(), *events))
        assertEquals(50, ids.size)
        assertEquals("q3", ids.first())
        assertEquals("q52", ids.last())
    }

    @Test fun displayFieldsAreKeptAndTheSentEngineTextIsIgnored() {
        val state = foldTree(
            freshTree(),
            deferred("q1", "reply text") {
                put("engineText", "framed text sent upstream")
                putJsonObject("context") { put("kind", "reply"); put("excerpt", "the line it answers") }
                putJsonObject("from") { put("sessionId", "sess-peer-01"); put("name", "peer") }
                putJsonArray("attachments") { add(buildJsonObject { put("name", "a.png"); put("mediaType", "image/png"); put("size", 10) }) }
            },
        )
        val entry = (state["pendingSteers"] as JsArr)[0] as JsObj
        assertEquals(setOf("queueId", "text", "context", "from", "attachments"), entry.keys)
        val typed = checkNotNull(LegacyProjectionAdapter.adaptOnce(state))
        val steer = typed.pendingSteers.single()
        assertEquals("reply text", steer.text)
        assertEquals("the line it answers", steer.context?.excerpt)
        assertEquals("peer", steer.from?.name)
        assertEquals("a.png", steer.attachments?.single()?.name)
    }

    private fun assertNotNullBlock(value: JsObj?): JsObj = checkNotNull(value) { "no delivered bubble" }
}
