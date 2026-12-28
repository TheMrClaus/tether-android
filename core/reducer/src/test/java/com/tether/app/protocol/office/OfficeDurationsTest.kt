package com.tether.app.protocol.office

import org.junit.Assert.assertEquals
import com.tether.app.protocol.i18n.I18n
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

    @Test
    fun compactDurationsTakeThePortugueseUnits() {
        I18n.use("pt-BR") {
            assertEquals("2 h 14 min", OfficeDurations.formatDuration((2 * 60 + 14) * 60_000.0))
            assertEquals("26 d", OfficeDurations.formatDuration(26 * 86_400_000.0))
        }
        assertEquals("2h 14m", OfficeDurations.formatDuration((2 * 60 + 14) * 60_000.0))
    }

    @Test
    fun spokenDurationsArePortuguese() {
        val cases = listOf(
            60_000.0 to "1 minuto", 2 * 60_000.0 to "2 minutos", 3_600_000.0 to "1 hora", 2 * 3_600_000.0 to "2 horas",
            61 * 60_000.0 to "1 hora e 1 minuto", (2 * 60 + 14) * 60_000.0 to "2 horas e 14 minutos", 86_400_000.0 to "1 dia", 26 * 86_400_000.0 to "26 dias",
        )
        I18n.use("pt-BR") { for ((ms, spoken) in cases) assertEquals(spoken, OfficeDurations.describeDuration(ms)) }
        assertEquals("2 hours 14 minutes", OfficeDurations.describeDuration((2 * 60 + 14) * 60_000.0))
    }
}
