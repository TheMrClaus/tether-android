package com.tether.app.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

class LiquidGlassTest {

    private fun contrastRatio(a: Color, b: Color): Double {
        val l1 = a.luminance().toDouble()
        val l2 = b.luminance().toDouble()
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    @Test
    fun lightAndDarkPalettesMeetWcagAaForPrimaryInkAndPlatinumCta() {
        for (palette in listOf(LiquidGlassPalettes.Dark, LiquidGlassPalettes.Light)) {
            assertTrue(
                "primary ink on panel must pass WCAG AA (>= 4.5:1)",
                contrastRatio(palette.inkStrong, palette.panel) >= 4.5,
            )
            assertTrue(
                "body ink on ground must pass WCAG AA (>= 4.5:1)",
                contrastRatio(palette.ink, palette.ground) >= 4.5,
            )
            assertTrue(
                "platinum CTA ink on bg must pass WCAG AA (>= 4.5:1)",
                contrastRatio(palette.ctaPlatinumInk, palette.ctaPlatinumBg) >= 4.5,
            )
            assertTrue(
                "wait CTA ink on wait bg must pass WCAG AA (>= 4.5:1)",
                contrastRatio(palette.onWait, palette.wait) >= 4.5,
            )
        }
    }

    @Test
    fun paletteResolvesLightDarkAndFollowSystemModes() {
        assertTrue(LiquidGlassPalettes.forMode(ThemeMode.Dark, systemDark = false).isDark)
        assertFalse(LiquidGlassPalettes.forMode(ThemeMode.Light, systemDark = true).isDark)
        assertTrue(LiquidGlassPalettes.forMode(ThemeMode.System, systemDark = true).isDark)
        assertFalse(LiquidGlassPalettes.forMode(ThemeMode.System, systemDark = false).isDark)
    }

    @Test
    fun lensRegistryDeduplicatesSmallJitterAndRemovesEmptyRects() {
        val registry = LiquidGlassLensRegistry()
        val key = Any()
        registry.update(key, Rect(10f, 20f, 210f, 72f), 26f)
        assertEquals(1, registry.version)
        assertEquals(1, registry.snapshot().size)

        // Sub-0.5px jitter does not bump version or trigger backdrop invalidation.
        registry.update(key, Rect(10.2f, 20.1f, 210.2f, 72.1f), 26.2f)
        assertEquals(1, registry.version)

        // Meaningful movement bumps version once.
        registry.update(key, Rect(10f, 30f, 210f, 82f), 26f)
        assertEquals(2, registry.version)

        // Empty rect removes lens.
        registry.update(key, Rect.Zero, 0f)
        assertEquals(3, registry.version)
        assertTrue(registry.snapshot().isEmpty())
    }

    @Test
    fun inlineSoftenClampsToSafeSinglePassRange() {
        assertEquals(0f, computeInlineSoftenPx(4f, singlePassSoften = false), 0.0001f)
        assertEquals(0f, computeInlineSoftenPx(0.2f, singlePassSoften = true), 0.0001f)
        assertEquals(0.65f, computeInlineSoftenPx(1.0f, singlePassSoften = true), 0.0001f)
        assertEquals(2.6f, computeInlineSoftenPx(20f, singlePassSoften = true), 0.0001f)
    }

    @Test
    fun cornerRadiusCacheAvoidsRepeatedOutlineAllocations() {
        val cache = CornerRadiusCache()
        val shape = RoundedCornerShape(18.dp)
        val density = Density(2f)
        val r1 = cache.resolve(shape, 300f, 100f, density)
        val r2 = cache.resolve(shape, 300f, 100f, density)
        assertEquals(36f, r1, 0.01f)
        assertEquals(r1, r2, 0.01f)
        assertEquals(1, cache.outlineComputations)
        assertEquals(50f, cache.resolve(CircleShape, 100f, 120f, density), 0.01f)
    }

    @Test
    fun liquidLightStateClampsAndReadOnlyDefaultIsImmutable() {
        val state = LiquidLightState()
        state.focusAt(5f, -3f)
        assertEquals(0.90f, state.targetX, 0.001f)
        assertEquals(0.10f, state.targetY, 0.001f)

        val readOnly = staticDefaultLiquidLight()
        readOnly.focusAt(0.8f, 0.8f)
        assertEquals(LiquidLightState.DEFAULT_X, readOnly.x, 0.001f)
        assertEquals(LiquidLightState.DEFAULT_Y, readOnly.y, 0.001f)
    }
}
