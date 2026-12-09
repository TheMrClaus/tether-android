package com.tether.app.protocol

import com.tether.app.protocol.model.ForkOrigin
import com.tether.app.protocol.model.ProviderInfo
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * w114-A3 (tether v183 W110 Fork from here, lib/protocol.ts f9ac19b4 :1226-1233): the `session-fork` frame, the row's `forkedFrom`
 * / `forkFailed` / `sideChat`, and `ProviderCapabilities.fork`. A malformed fork field never drops the row.
 */
class ProtocolV183ForkWireTest {
    private fun session(extra: String, id: String = "s1") =
        """{"id":"$id","provider":"claude","name":"n","cwd":"/w","status":"idle","startedAt":1,"updatedAt":2$extra}"""

    private fun ready(vararg sessions: String) = ServerMessage.parse(
        """{"type":"ready","protocolVersion":183,"nativeProtocolFloor":129,"sessions":[${sessions.joinToString(",")}],"providers":[],"workspaceRoot":"/w"}""",
    ) as ServerMessage.Ready

    @Test fun theSessionForkFrameCarriesTheWebsKeys() {
        val frame = ClientMessage.SessionFork("s1", "t2", "r1").toJsonObject()
        assertEquals(setOf("type", "sessionId", "throughTurnId", "requestId"), frame.keys)
        assertEquals("session-fork", (frame["type"] as JsonPrimitive).content)
        assertEquals(ClientMessage.SessionFork("s1", "t2", "r1"), ClientMessage.decode(frame).getOrThrow())
        assertTrue("session-fork" in ClientMessage.TYPES)
    }

    @Test fun theRowsForkFieldsDecodeTolerantly() {
        val r = ready(
            session(""","forkedFrom":{"sessionId":"src","name":"release-notes","throughTurnId":"t2","at":1765112340000},"forkFailed":{"reason":"no"},"sideChat":{"of":"src","kept":true}"""),
            session(""","forkedFrom":{"sessionId":"src","throughTurnId":"t2"},"forkFailed":"x","sideChat":[]""", id = "s2"),
            session("", id = "s3"),
        )
        assertEquals(ForkOrigin("src", "release-notes", "t2", 1765112340000), r.sessions[0].forkOrigin)
        assertEquals("no", r.sessions[0].forkFailedReason)
        assertEquals(true, r.sessions[0].sideChatKept)
        assertNull("no `at`: no origin", r.sessions[1].forkOrigin)
        assertNull(r.sessions[1].forkFailedReason)
        assertNull(r.sessions[1].sideChatKept)
        assertNull(r.sessions[2].forkOrigin)
    }

    @Test fun theForkCapabilityDefaultsToFalse() {
        val with = TetherJson.decodeFromString(ProviderInfo.serializer(), """{"id":"claude","label":"Claude","glyph":"c","available":true,"capabilities":{"fork":true}}""")
        val without = TetherJson.decodeFromString(ProviderInfo.serializer(), """{"id":"claude","label":"Claude","glyph":"c","available":true,"capabilities":{}}""")
        assertTrue(with.capabilities!!.fork)
        assertFalse(without.capabilities!!.fork)
    }
}
