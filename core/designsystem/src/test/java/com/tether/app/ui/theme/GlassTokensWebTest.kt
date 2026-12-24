package com.tether.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

/** ta-nq4m: the Liquid Glass set at tether v0.2.40, spelled out where the older export differed (tokens.css, studio.css:155, :260). */
class GlassTokensWebTest {
    private val light = tokensFor(TetherSkin.Studio).css
    private val dark = tokensFor(TetherSkin.StudioDark).css

    @Test fun theColoursAreTheWebs() {
        assertEquals(Color(0xFF0369A1), light.syntaxKeyword)
        assertEquals(Color(13, 17, 23), light.contact)
        assertEquals(Color(0xFF8F98AA), dark.syntaxComment)
        assertEquals(Color(0xFF29200E), dark.waitBg)
        assertEquals(Color(0xFF664C16), dark.waitBorder)
    }

    @Test fun theHandWrittenGlassPaletteHasTheSameWaitColours() {
        for ((css, palette) in listOf(light to LiquidGlassPalettes.Light, dark to LiquidGlassPalettes.Dark)) {
            assertEquals(css.waitBg to css.waitBorder, palette.waitSoft to palette.waitBorder)
        }
    }

    /** `--glass-meniscus` is exported as the CSS string; the palette's foot colour is its last stop. */
    @Test fun theMeniscusFootIsTheWebs() {
        for ((css, palette) in listOf(light to LiquidGlassPalettes.Light, dark to LiquidGlassPalettes.Dark)) {
            val (r, g, b, a) = Regex("""rgba\((\d+), (\d+), (\d+), ([\d.]+)\) 100%""").find(css.glassMeniscus)!!.destructured
            assertEquals(Color(r.toInt(), g.toInt(), b.toInt(), Math.round(a.toFloat() * 255f)), palette.glassCausticBottom)
        }
    }

    @Test fun theRadiiAreTheWebsInBothStyles() {
        for (skin in TetherSkin.entries) for (style in VisualStyle.entries) {
            val css = tokensFor(skin, style).css
            assertEquals("$skin $style", listOf(4.dp, 6.dp, 8.dp, 10.dp, 12.dp), listOf(css.rXs, css.rSm, css.rMd, css.rLg, css.rDialog))
        }
    }
}
