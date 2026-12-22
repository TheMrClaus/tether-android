package com.tether.app.ui.theme

import androidx.compose.ui.graphics.Color
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * ta-hcps: the classic sets ("Liquid Glass" off) carry the web's values. The literal tables are
 * transcribed from tether v0.2.40 app/tokens.css:151-225 (and app/liquid-glass.css:48-56 for
 * contact / tint), independently of the export script and the generator.
 */
class ClassicTokensTest {

    private fun hex(rgb: Long) = Color(0xFF000000L or rgb)

    private val light: Map<String, Long> = mapOf(
        "--bg-canvas" to 0xeef1f5, "--bg-panel" to 0xffffff, "--bg-rail" to 0xe7ebf2, "--bg-raised" to 0xf6f8fb,
        "--bg-subtle" to 0xe7ebf2, "--bg-code" to 0xeef1f5,
        "--syntax-bg" to 0xf6f8fb, "--syntax-ink" to 0x0f172a, "--syntax-punct" to 0x273449, "--syntax-keyword" to 0x0369a1,
        "--syntax-string" to 0x047857, "--syntax-type" to 0xa85008, "--syntax-number" to 0xbe123c,
        "--syntax-comment" to 0x5d6d84, "--syntax-gutter" to 0x617189,
        "--border" to 0xd8dfe9, "--border-strong" to 0xbcc6d6, "--border-control" to 0x7a889e,
        "--ink-strong" to 0x0f172a, "--ink" to 0x273449, "--ink-muted" to 0x4f5f77, "--ink-faint" to 0x8896ab,
        "--accent" to 0x0369a1, "--accent-hover" to 0x075985, "--accent-soft" to 0xe0f2fe, "--accent-border" to 0x7dd3fc,
        "--accent-ink" to 0xffffff,
        "--run" to 0x047857, "--run-bg" to 0xe8f8f1, "--run-border" to 0x34d399,
        "--danger" to 0xbe123c, "--danger-bg" to 0xfff1f4, "--danger-border" to 0xfb7185,
        // Not redeclared by classic light: inherited from :root (tokens.css:68-70).
        "--wait" to 0x9a4d06, "--wait-bg" to 0xfef7e5, "--wait-border" to 0xfbbf24,
    )

    private val dark: Map<String, Long> = mapOf(
        "--bg-canvas" to 0x0a0c10, "--bg-panel" to 0x11141b, "--bg-rail" to 0x0d1016, "--bg-raised" to 0x171c26,
        "--bg-subtle" to 0x1c222e, "--bg-code" to 0x0d1016,
        "--syntax-bg" to 0x0d1016, "--syntax-ink" to 0xe2e8f0, "--syntax-punct" to 0xcfd7e5, "--syntax-keyword" to 0x38bdf8,
        "--syntax-string" to 0x34d399, "--syntax-type" to 0xfbbf24, "--syntax-number" to 0xf472b6,
        "--syntax-comment" to 0x8492a8, "--syntax-gutter" to 0x75829a,
        "--border" to 0x232a38, "--border-strong" to 0x353f54, "--border-control" to 0x626e83,
        "--ink-strong" to 0xf3f6fb, "--ink" to 0xcfd7e5, "--ink-muted" to 0x8f9bb0, "--ink-faint" to 0x4f5b72,
        "--accent" to 0x38bdf8, "--accent-hover" to 0x7dd3fc, "--accent-soft" to 0x102a3c, "--accent-border" to 0x075985,
        "--accent-ink" to 0x06131c,
        "--wait" to 0xfbbf24, "--wait-bg" to 0x29200e, "--wait-border" to 0x664c16,
        "--run" to 0x34d399, "--run-bg" to 0x0e261f, "--run-border" to 0x1b5443,
        "--danger" to 0xfb7185, "--danger-bg" to 0x2d141b, "--danger-border" to 0x6b2435,
    )

    private fun check(set: SkinTokens, web: Map<String, Long>, contact: Color, tint: Color) {
        val values = set.byCssName()
        for ((name, rgb) in web) assertEquals(name, hex(rgb), values[name])
        assertEquals("--contact", contact, set.contact)
        assertEquals("--tint-rgb", tint, set.tintRgb)
    }

    @Test
    fun classicLightIsTheWebsValues() =
        check(GeneratedTokens.StudioClassic, light, contact = hex(0x0f172a), tint = hex(0x0f172a))

    @Test
    fun classicDarkIsTheWebsValues() =
        check(GeneratedTokens.StudioDarkClassic, dark, contact = hex(0x0a0c10), tint = hex(0xf3f6fb))

    @Test
    fun theClassicExportNamesItsTagAndTheBarsFollowItsPanelAndRail() {
        val root = Json.parseToJsonElement(TokenCorpus.classicFile.readText()).jsonObject
        assertEquals("v0.2.40", root.getValue("tag").jsonPrimitive.content)
        assertEquals("v0.2.40", ClassicTokenSource.TETHER_TAG)
        for ((skin, set) in listOf("studio" to GeneratedTokens.StudioClassic, "studio-dark" to GeneratedTokens.StudioDarkClassic)) {
            val chrome = root.getValue("skins").jsonObject.getValue(skin).jsonObject.getValue("chrome").jsonObject
            fun color(key: String) = hex(chrome.getValue(key).jsonPrimitive.content.removePrefix("#").toLong(16))
            // CLASSIC_THEME_COLORS / CLASSIC_RAIL_THEME_COLORS (lib/theme-mode.ts).
            assertEquals("$skin bar", color("themeColor"), set.graphite)
            assertEquals("$skin rail", color("railThemeColor"), set.bgRail)
        }
    }

    @Test
    fun classicSetsHaveTheSameTokenNamesAsTheGlassSets() {
        assertEquals(GeneratedTokens.Studio.byCssName().keys, GeneratedTokens.StudioClassic.byCssName().keys)
        assertEquals(GeneratedTokens.StudioDark.byCssName().keys, GeneratedTokens.StudioDarkClassic.byCssName().keys)
    }
}
