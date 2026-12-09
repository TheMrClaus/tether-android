package com.tether.app.protocol.fold

import com.tether.app.protocol.reduce.ev
import com.tether.app.protocol.reduce.foldTree
import com.tether.app.protocol.reduce.freshTree
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsStr
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * w114-A3 (tether v183 W110 Fork from here; engines/events.ts f9ac19b4 :1426, :3747, :3907): `turn_end.forkAnchor` and
 * `cancelled.forkAnchor` fold into the turn's `forkAnchor` (a non-empty string bounded like an id); absent or malformed = no key.
 */
class ProtocolV183ForkAnchorFoldTest {
    private fun turn(state: JsObj, id: String = "t1"): JsObj = ((state["turnsById"] as JsObj)[id] as JsObj)

    @Test fun anEndedTurnKeepsItsForkAnchor() {
        val state = foldTree(freshTree(), ev("turn_started", "t1", seq = 1, ts = 1), ev("turn_end", "t1", seq = 2, ts = 2) {
            put("outcome", "ok")
            put("forkAnchor", "uuid-7")
        })
        assertEquals("uuid-7", (turn(state)["forkAnchor"] as JsStr).value)
    }

    @Test fun anInterruptedTurnKeepsItsForkAnchor() {
        val state = foldTree(freshTree(), ev("turn_started", "t1", seq = 1, ts = 1), ev("cancelled", "t1", seq = 2, ts = 2) {
            put("cause", "interrupted")
            put("forkAnchor", "uuid-8")
        })
        assertEquals("uuid-8", (turn(state)["forkAnchor"] as JsStr).value)
    }

    @Test fun anAbsentOrEmptyAnchorAddsNoKey() {
        val plain = foldTree(freshTree(), ev("turn_started", "t1", seq = 1, ts = 1), ev("turn_end", "t1", seq = 2, ts = 2) { put("outcome", "ok") })
        assertFalse("forkAnchor" in turn(plain).keys)
        val empty = foldTree(freshTree(), ev("turn_started", "t1", seq = 1, ts = 1), ev("turn_end", "t1", seq = 2, ts = 2) {
            put("outcome", "ok")
            put("forkAnchor", "")
        })
        assertFalse("forkAnchor" in turn(empty).keys)
    }
}
