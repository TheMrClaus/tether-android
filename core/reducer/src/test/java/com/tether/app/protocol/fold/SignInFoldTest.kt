package com.tether.app.protocol.fold

import com.tether.app.protocol.model.LegacyProjectionAdapter
import com.tether.app.protocol.model.SignInTarget
import com.tether.app.protocol.reduce.ev
import com.tether.app.protocol.reduce.evNullTurn
import com.tether.app.protocol.reduce.foldTree
import com.tether.app.protocol.reduce.freshTree
import com.tether.app.protocol.tree.JsNull
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsStr
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** W149 (tth-ls5d): `signIn` on error / turn_end, `accountAuth.signIn`, `turn.errorSignIn` and `account_auth_cleared` (events.ts). */
class SignInFoldTest {
    private val target = SignInTarget("codex", "codex-host-default", "sign_in")

    private fun JsonObjectBuilder.signIn(account: String = "codex-host-default") = putJsonObject("signIn") {
        put("provider", "codex")
        put("accountId", account)
        put("method", "sign_in")
    }

    private fun turn(state: JsObj): JsObj = ((state["turnsById"] as JsObj)["t1"] as JsObj)
    private fun typed(state: JsObj) = checkNotNull(LegacyProjectionAdapter.adaptOnce(state))
    private fun started() = foldTree(freshTree(), ev("turn_started", "t1", seq = 1, ts = 1))

    /** The owner's real Codex shape: an `error` with no cause and no signIn, then the turn_end that carries neither a message. */
    @Test fun aStampOnTheErrorEventIsKeptOnTheSessionAndTheTurn() {
        val state = foldTree(started(), ev("error", "t1") { put("message", "revoked"); put("cause", "auth_expired"); signIn() })
        assertEquals(target, typed(state).accountAuth?.signIn)
        assertEquals("t1", typed(state).accountAuth?.turnId)
        assertEquals(target, typed(state).turnsById.getValue("t1").errorSignIn)
        // The first stamp wins, and the turn's end changes neither.
        val ended = foldTree(state, ev("turn_end", "t1") { put("outcome", "error"); put("cause", "auth_expired"); signIn("other") })
        assertEquals(target, typed(ended).accountAuth?.signIn)
        assertEquals(target, typed(ended).turnsById.getValue("t1").errorSignIn)
    }

    @Test fun aPlainErrorThenAStampedTurnEndCarriesBoth() {
        val state = foldTree(
            started(),
            ev("error", "t1") { put("message", "revoked") },
            ev("turn_end", "t1") { put("outcome", "error"); put("cause", "auth_expired"); signIn() },
        )
        assertEquals("expired", typed(state).accountAuth?.status)
        assertEquals(target, typed(state).accountAuth?.signIn)
        assertEquals("auth_expired", typed(state).turnsById.getValue("t1").errorCause)
        assertEquals(target, typed(state).turnsById.getValue("t1").errorSignIn)
    }

    @Test fun aTurnlessErrorLatchesItAndAClearEndsIt() {
        val state = foldTree(freshTree(), evNullTurn("error") { put("message", "signed out"); put("cause", "auth_expired"); signIn() })
        assertEquals(target, typed(state).accountAuth?.signIn)
        assertNull(typed(state).accountAuth?.turnId)
        val cleared = foldTree(state, evNullTurn("account_auth_cleared"))
        assertEquals(JsNull, cleared["accountAuth"])
        assertNull(typed(cleared).accountAuth)
        // Nothing to clear: the state is left as it is.
        assertSame(cleared, foldTree(cleared, evNullTurn("account_auth_cleared")))
    }

    /** An older server stamps neither: the projection has no new key. */
    @Test fun anOlderServersEventsAddNoKey() {
        val state = foldTree(
            started(),
            ev("error", "t1") { put("message", "signed out"); put("cause", "auth_expired") },
            ev("turn_end", "t1") { put("outcome", "error"); put("cause", "auth_expired") },
        )
        assertFalse((state["accountAuth"] as JsObj).has("signIn"))
        assertFalse(turn(state).has("errorSignIn"))
        assertEquals(JsStr("expired"), (state["accountAuth"] as JsObj)["status"])
        assertNull(typed(state).turnsById.getValue("t1").errorSignIn)
    }
}
