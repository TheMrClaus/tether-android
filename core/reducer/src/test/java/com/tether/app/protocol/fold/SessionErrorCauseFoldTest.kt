package com.tether.app.protocol.fold

import com.tether.app.protocol.reduce.evNullTurn
import com.tether.app.protocol.reduce.foldTree
import com.tether.app.protocol.reduce.freshTree
import com.tether.app.protocol.tree.JsArr
import com.tether.app.protocol.tree.JsObj
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * ta-mpkx: a session error keeps its `cause` only when it is truthy (engines/events.ts:1177 at v0.2.40
 * `...(event.cause ? { cause: event.cause } : {})`); a falsy non-null one ("", 0, false) adds no key.
 */
class SessionErrorCauseFoldTest {
    private fun entryFor(cause: JsonPrimitive): JsObj {
        val state = foldTree(freshTree(), evNullTurn("error") { put("message", "boom"); put("cause", cause) })
        return (state["sessionErrors"] as JsArr).single() as JsObj
    }

    @Test fun aFalsyNonNullCauseAddsNoKey() {
        for (cause in listOf(JsonPrimitive(""), JsonPrimitive(0), JsonPrimitive(false))) {
            assertEquals("cause $cause", false, entryFor(cause).has("cause"))
        }
        // The control: a real cause is kept.
        assertEquals(true, entryFor(JsonPrimitive("auth_expired")).has("cause"))
    }
}
