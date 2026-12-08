package com.tether.app.protocol.fold

import com.tether.app.protocol.reduce.ev
import com.tether.app.protocol.reduce.evNullTurn
import com.tether.app.protocol.reduce.foldTree
import com.tether.app.protocol.reduce.freshTree
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsStr
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * w114-A (tether v183 V1, tth-tzaz; engines/events.ts queued_message_delivered at f9ac19b4): a steered peer row's
 * `from` { sessionId, name } folds into its user_message block, so a mid-turn peer message is never shown as the
 * operator's. The operator's own steered row has no `from` and gets none.
 */
class ProtocolV183PeerFoldTest {
    private fun delivered(queueId: String, from: Pair<String, String>?) =
        ev("queued_message_delivered", "t1") {
            put("queueId", queueId)
            put("text", "Peer note")
            put("via", "steer")
            if (from != null) put("from", buildJsonObject { put("sessionId", from.first); put("name", from.second) })
        }

    private fun block(state: JsObj, id: String): JsObj =
        (((state["turnsById"] as JsObj)["t1"] as JsObj)["blocksById"] as JsObj)[id] as JsObj

    @Test fun aSteeredPeerRowKeepsItsSender() {
        val state = foldTree(
            freshTree(),
            ev("turn_started", "t1", seq = 1, ts = 1),
            evNullTurn("queued_message_added") { put("queueId", "q1"); put("text", "Peer note") },
            delivered("q1", "sess-sender-01" to "vsender"),
        )
        val from = block(state, "user:t1:q1")["from"] as JsObj
        assertEquals("sess-sender-01", (from["sessionId"] as JsStr).value)
        assertEquals("vsender", (from["name"] as JsStr).value)
    }

    @Test fun theOperatorsOwnSteeredRowHasNoSender() {
        val state = foldTree(freshTree(), ev("turn_started", "t1", seq = 1, ts = 1), delivered("q2", null))
        assertNull(block(state, "user:t1:q2")["from"])
    }

    @Test fun anEmptySenderIdDropsTheWholeFrom() {
        val state = foldTree(freshTree(), ev("turn_started", "t1", seq = 1, ts = 1), delivered("q3", "" to "x"))
        assertNull(block(state, "user:t1:q3")["from"])
    }
}
