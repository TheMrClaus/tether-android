package com.tether.app.ui.settings

import com.tether.app.client.EngineCard
import com.tether.app.client.ServerSetting
import org.junit.Assert.assertEquals
import org.junit.Test

/** The English of the plural and merged sentences of the server surfaces, byte for byte. */
class ServerSentencesTest {
    private val counts = listOf(0, 1, 2, 1500)

    @Test fun rootCounts() {
        assertEquals(
            listOf("Unrestricted — the picker can open any readable folder", "1 allowed folder", "2 allowed folders", "1500 allowed folders"),
            counts.map { AdvancedRows.allowedRoots.description(it) },
        )
        assertEquals(
            listOf(
                "None — spawned children stay inside their session folder (and codex's image cache)",
                "1 extra root a spawned child may name",
                "2 extra roots a spawned child may name",
                "1500 extra roots a spawned child may name",
            ),
            counts.map { AdvancedRows.spawnExtraWritableRoots.description(it) },
        )
    }

    @Test fun engineFieldLabels() {
        val card = EngineCard.Claude
        assertEquals("Claude Code home", EngineRows.fieldLabel(card, card.home!!))
        assertEquals("Claude Code launch command", EngineRows.fieldLabel(card, card.launch!!))
        assertEquals("Claude Code command", EngineRows.fieldLabel(card, card.command))
        assertEquals("Claude wrapper log", EngineRows.fieldLabel(card, ServerSetting.ClaudeWrapperLogPath))
    }
}
