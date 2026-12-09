package com.tether.app.protocol.fold

import com.tether.app.protocol.reduce.ev
import com.tether.app.protocol.reduce.foldTree
import com.tether.app.protocol.reduce.freshTree
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsStr
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * w114-A2 (tether v183 W110 Reply; engines/events.ts f9ac19b4 :1417, :3255, :4136): `user_message_accepted.context` and
 * `queued_message_delivered.context` { kind, excerpt, sourceTurnId?, sourceBlockId? } fold into the user_message block's
 * `context` (the "Replying to" stub). An unknown kind or a missing excerpt drops the whole context.
 */
class ProtocolV183ContextFoldTest {
    private fun context(kind: String = "reply", excerpt: String? = "Here are three drafts") = buildJsonObject {
        put("kind", kind)
        if (excerpt != null) put("excerpt", excerpt)
        put("sourceTurnId", "t0")
        put("sourceBlockId", "msg-1")
    }

    private fun accepted(context: JsonObject?) = ev("user_message_accepted", "t1") {
        put("text", "Shorter, please.")
        if (context != null) put("context", context)
    }

    private fun block(state: JsObj, id: String): JsObj =
        (((state["turnsById"] as JsObj)["t1"] as JsObj)["blocksById"] as JsObj)[id] as JsObj

    @Test fun anAcceptedReplyKeepsItsContext() {
        val state = foldTree(freshTree(), ev("turn_started", "t1", seq = 1, ts = 1), accepted(context()))
        val ctx = block(state, "user:t1")["context"] as JsObj
        assertEquals("reply", (ctx["kind"] as JsStr).value)
        assertEquals("Here are three drafts", (ctx["excerpt"] as JsStr).value)
        assertEquals("t0", (ctx["sourceTurnId"] as JsStr).value)
        assertEquals("msg-1", (ctx["sourceBlockId"] as JsStr).value)
    }

    @Test fun aSteeredReplyKeepsItsContext() {
        val state = foldTree(
            freshTree(),
            ev("turn_started", "t1", seq = 1, ts = 1),
            ev("queued_message_delivered", "t1") {
                put("queueId", "q1")
                put("text", "Also this")
                put("via", "steer")
                put("context", context())
            },
        )
        val ctx = block(state, "user:t1:q1")["context"] as JsObj
        assertEquals("Here are three drafts", (ctx["excerpt"] as JsStr).value)
    }

    @Test fun anUnknownKindOrNoExcerptDropsTheContext() {
        val unknown = foldTree(freshTree(), ev("turn_started", "t1", seq = 1, ts = 1), accepted(context(kind = "quote")))
        assertNull(block(unknown, "user:t1")["context"])
        val bare = foldTree(freshTree(), ev("turn_started", "t1", seq = 1, ts = 1), accepted(context(excerpt = null)))
        assertNull(block(bare, "user:t1")["context"])
    }

    @Test fun theExcerptIsBoundedTo200Characters() {
        val state = foldTree(freshTree(), ev("turn_started", "t1", seq = 1, ts = 1), accepted(context(excerpt = "x".repeat(500))))
        assertEquals(200, ((block(state, "user:t1")["context"] as JsObj)["excerpt"] as JsStr).value.length)
    }

    @Test fun aPlainMessageHasNoContext() {
        val state = foldTree(freshTree(), ev("turn_started", "t1", seq = 1, ts = 1), accepted(null))
        assertNull(block(state, "user:t1")["context"])
    }
}
