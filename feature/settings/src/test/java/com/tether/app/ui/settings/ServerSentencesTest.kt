package com.tether.app.ui.settings

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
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

    @Test fun claudeCliWarning() {
        val text = AnnotatedString.Builder().apply { appendCliWarning(SpanStyle()) }.toAnnotatedString().text
        assertEquals(
            "Which Claude CLI this app runs. Auto uses the newest version you have installed on this host (so Tether tracks your own CLI); it falls back to the SDK-bundled CLI when none is installed. Pick a specific version or Bundled only if you need to — a CLI that doesn't match the built-in SDK can make turns fail, or silently disable the approval prompts. If anything misbehaves, switch back to Auto.",
            text,
        )
    }
}
