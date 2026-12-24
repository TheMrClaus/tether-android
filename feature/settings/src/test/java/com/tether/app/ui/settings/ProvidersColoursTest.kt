package com.tether.app.ui.settings

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTokens
import com.tether.app.ui.theme.VisualStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Providers page's status colours against the web's own token values (app/tokens.css at a5258c3b), in its four skins. */
class ProvidersColoursTest {
    private class Web(val skin: TetherSkin, val style: VisualStyle, run: Long, runBg: Long, wait: Long, waitBg: Long, accent: Long, accentInk: Long) {
        val run = Color(run)
        val runBg = Color(runBg)
        val wait = Color(wait)
        val waitBg = Color(waitBg)
        val accent = Color(accent)
        val accentInk = Color(accentInk)
        val tokens = TetherTokens(skin, style)
        val name = "${style.id} ${skin.id}"
    }

    private val light = TetherSkin.entries.first { it != TetherSkin.StudioDark }
    private val skins = listOf(
        Web(light, VisualStyle.LiquidGlass, 0xFF047857, 0xFFE6F9F0, 0xFF9A4D06, 0xFFFEF7E5, 0xFF0369A1, 0xFFFFFFFF),
        Web(TetherSkin.StudioDark, VisualStyle.LiquidGlass, 0xFF46ED91, 0xFF0C291D, 0xFFFBBF24, 0xFF29200E, 0xFF56CCF2, 0xFF06131A),
        Web(light, VisualStyle.Classic, 0xFF047857, 0xFFE8F8F1, 0xFF9A4D06, 0xFFFEF7E5, 0xFF0369A1, 0xFFFFFFFF),
        Web(TetherSkin.StudioDark, VisualStyle.Classic, 0xFF34D399, 0xFF0E261F, 0xFFFBBF24, 0xFF29200E, 0xFF38BDF8, 0xFF06131C),
    )

    @Test fun theBadgesAreTheWebsRunAndWait() = skins.forEach { w ->
        assertEquals(w.name, ToneColours(w.run.copy(alpha = 0.11f), w.run.copy(alpha = 0.28f), w.run), badgeColours(BadgeTone.Ok, w.tokens))
        assertEquals(w.name, ToneColours(w.runBg, w.run.copy(alpha = 0.40f), w.run), badgeColours(BadgeTone.OkStrong, w.tokens))
        assertEquals(w.name, ToneColours(w.wait.copy(alpha = 0.15f), w.wait.copy(alpha = 0.38f), w.wait), badgeColours(BadgeTone.Warn, w.tokens))
    }

    @Test fun theKeysAreTheWebsWaitAndAccentInk() = skins.forEach { w ->
        assertEquals(w.name, ToneColours(w.wait.copy(alpha = 0.14f), w.wait.copy(alpha = 0.45f), w.wait), keyColours(KeyTone.Warn, false, w.tokens))
        assertEquals(w.name, ToneColours(w.waitBg, w.wait.copy(alpha = 0.45f), w.wait), keyColours(KeyTone.Warn, true, w.tokens))
        assertEquals(w.name, ToneColours(w.accent, w.accent, w.accentInk), keyColours(KeyTone.Primary, false, w.tokens))
    }

    @Test fun theirTextIsReadable() = skins.forEach { w ->
        val badges = listOf(BadgeTone.Ok, BadgeTone.OkStrong, BadgeTone.Warn).associate { "badge $it" to badgeColours(it, w.tokens) }
        val keys = listOf(KeyTone.Primary, KeyTone.Warn).flatMap { k -> listOf(false, true).map { "key $k lit=$it" to keyColours(k, it, w.tokens) } }
        (badges + keys).forEach { (what, c) ->
            val ratio = contrast(c.text, c.wash.compositeOver(w.tokens.graphite))
            assertTrue("${w.name} $what: $ratio", ratio >= 4.5f)
        }
    }

    private fun contrast(a: Color, b: Color): Float {
        val x = a.luminance()
        val y = b.luminance()
        return (maxOf(x, y) + 0.05f) / (minOf(x, y) + 0.05f)
    }
}
