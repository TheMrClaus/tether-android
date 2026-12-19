package com.tether.app.protocol.conformance

import com.tether.app.protocol.fold.initialSessionState
import com.tether.app.protocol.fold.offerRateLimitResume
import com.tether.app.protocol.tree.JsNull
import com.tether.app.protocol.tree.JsNum
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsStr
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * L6b-1 open item 4: events.ts:2157 `...(limitType ? { limitType } : {})` OMITS the key when the type is
 * absent or falsy. A JS-undefined value is a Kotlin `null` in [JsObj.of] (skipped) — never a `JsNull` entry,
 * which the canonical encoding would write as `"limitType":null` and the corpus would show as an extra key.
 */
class RateLimitResumeLimitTypeTest {
    private val state = initialSessionState(JsObj.of("tetherSessionId" to JsStr("s1"), "provider" to JsStr("claude"), "cwd" to JsStr("/w")))

    private fun offer(limitType: com.tether.app.protocol.tree.JsValue?) =
        offerRateLimitResume(state, JsNum(2000.0), limitType, JsNum(1000.0))!!

    @Test
    fun anAbsentLimitTypeOmitsTheKey() {
        val offered = offer(null)
        assertFalse(offered.has("limitType"))
        assertEquals("""{"resetsAt":2000,"resumeAt":122000,"status":"awaiting_choice"}""", com.tether.app.protocol.tree.JsCodec.canonical(offered))
    }

    @Test
    fun aJsNullOrEmptyLimitTypeOmitsTheKeyToo() {
        assertFalse(offer(JsNull).has("limitType"))
        assertFalse(offer(JsStr("")).has("limitType"))
    }

    @Test
    fun aResetOfAnyDistanceIsOffered() {
        // L6b-3 class I (events.ts:2151, REDUCER_VERSION 8): no 5h horizon cap; a past or equal reset still offers nothing.
        val far = offerRateLimitResume(state, JsNum(1000.0 + 18_000_001), null, JsNum(1000.0))!!
        assertEquals("awaiting_choice", (far["status"] as JsStr).value)
        assertEquals(1000.0 + 18_000_001 + 120_000, (far["resumeAt"] as JsNum).value, 0.0)
        assertEquals(null, offerRateLimitResume(state, JsNum(1000.0), null, JsNum(1000.0)))
    }

    @Test
    fun aLimitTypeIsKept() {
        assertTrue(offer(JsStr("session")).has("limitType"))
    }
}
