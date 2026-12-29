package com.tether.app.protocol

import com.tether.app.protocol.i18n.I18n
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.model.OverviewCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** v199: `silentSince` on a session row and an overview card, and the notice's words. */
class SilentTurnWireTest {
    private fun row(extra: String): AgentSession = TetherJson.decodeFromString(
        AgentSession.serializer(),
        """{"id":"s","provider":"claude","name":"n","cwd":"/w","status":"ready","startedAt":1,"updatedAt":2$extra}""",
    )

    private fun card(extra: String): OverviewCard = TetherJson.decodeFromString(OverviewCard.serializer(), """{"sessionId":"s"$extra}""")

    @Test fun presentAbsentAndNull() {
        assertEquals(1_790_000_000_000L, row(""","silentSince":1790000000000""").silentSince)
        assertNull(row("").silentSince)
        assertNull(row(""","silentSince":null""").silentSince)
        assertEquals(7L, card(""","silentSince":7""").silentSince)
        assertNull(card("").silentSince)
        assertNull(card(""","silentSince":null""").silentSince)
    }

    private val minute = 60_000L
    private fun at(minutes: Long) = silentNoticeText(0, minutes * minute)

    @Test fun thirtyMinutesThenWholeHours() {
        assertEquals("No output for 30 minutes", at(30))
        assertEquals("No output for 30 minutes", at(59))
        assertEquals("No output for 1 hour", at(60))
        assertEquals("No output for 1 hour", at(119))
        assertEquals("No output for 2 hours", at(120))
        assertEquals("a device clock behind the server's", "No output for 30 minutes", at(-90))
    }

    @Test fun inPortuguese() = I18n.use(I18n.PT_BR) {
        assertEquals("Sem saída há 30 minutos", at(30))
        assertEquals("Sem saída há 1 hora", at(60))
        assertEquals("Sem saída há 3 horas", at(200))
    }
}
