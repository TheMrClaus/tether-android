package com.tether.app.protocol.helpers

import com.tether.app.protocol.tree.JsArr
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.js
import java.time.ZoneOffset
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

/** Pins the English of the plural and whole-sentence reset grant texts. */
class ClaudeResetGrantsPluralTest {
    private val counts = listOf(0, 1, 2, 1500)

    private fun grant(left: Int) = JsObj.of("id" to js("g"), "resetsLeft" to js(left), "paused" to js(false))

    private fun summary(left: Int) = JsObj.of("grants" to JsArr.of(grant(left)))

    @Test
    fun status() {
        assertEquals(
            listOf("Already used", "1 reset left", "2 resets left", "1500 resets left"),
            counts.map { ClaudeResetGrantsView.resetGrant(grant(it), summary(it), 0.0).status },
        )
    }

    @Test
    fun pausedStatus() {
        val paused = counts.drop(1).map {
            val grant = JsObj.of("resetsLeft" to js(it), "paused" to js(true))
            ClaudeResetGrantsView.resetGrant(grant, summary(it), 0.0).status
        }
        assertEquals(listOf("1 reset left · paused", "2 resets left · paused", "1500 resets left · paused"), paused)
    }

    @Test
    fun headline() {
        assertEquals(
            listOf("All resets used", "1 reset left", "2 resets left", "1500 resets left"),
            counts.map { ClaudeResetGrantsView.resetGrantsHeadline(summary(it), 0.0) },
        )
        val ending = JsObj.of("grants" to JsArr.of(JsObj.of("resetsLeft" to js(2), "endsAt" to js(3_600_000.0 * 6))))
        assertEquals("2 resets left · expires in 6 h", ClaudeResetGrantsView.resetGrantsHeadline(ending, 0.0))
    }

    @Test
    fun outcomeCopy() {
        fun text(vararg entries: Pair<String, com.tether.app.protocol.tree.JsValue?>) =
            (ClaudeResetGrantsView.claimOutcomeCopy(JsObj.of(*entries), 0.0, Locale.US, ZoneOffset.UTC)["text"] as com.tether.app.protocol.tree.JsStr).value

        assertEquals(
            listOf(0, 1, 2, 1500).map { "Already used — nothing changed just now. $it ${if (it == 1) "reset" else "resets"} left." },
            counts.map { text("outcome" to js("already_used"), "resetsLeft" to js(it)) },
        )
        assertEquals("Reset applied.", text("outcome" to js("reset")))
        assertEquals("Not applied — not eligible.", text("outcome" to js("ineligible")))
        assertEquals("Not applied — not eligible — this grant is paused.", text("outcome" to js("ineligible"), "reason" to js("paused")))
        assertEquals(
            "Not applied — limit resets are unavailable right now — resets are cooling down.",
            text("outcome" to js("unavailable"), "reason" to js("cooldown")),
        )
    }
}
