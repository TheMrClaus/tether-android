package com.tether.app.protocol.office

import com.tether.app.protocol.office.WebVectors.a
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test

/** The web's own formatters (overview-format.ts), run over an edge grid by tools/office-record/gen-durations.mjs, replayed against OfficeDurations. */
class OfficeDurationsTest {
    private fun run(v: WebVectors.Vector): JsonElement {
        val ms = a(v, 0)!!.jsonPrimitive.double
        return JsonPrimitive(if (v.fn == "format.formatDuration") OfficeDurations.formatDuration(ms) else OfficeDurations.describeDuration(ms))
    }

    @Test fun formatDuration() { WebVectors.replay("format.formatDuration", ::run) }
    @Test fun describeDuration() { WebVectors.replay("format.describeDuration", ::run) }
}
