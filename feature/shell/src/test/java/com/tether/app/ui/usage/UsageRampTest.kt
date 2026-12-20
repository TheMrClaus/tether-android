package com.tether.app.ui.usage

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

/** ta-8zot: the heatmap ramp is `color-mix(in srgb, accent N%, bg-panel)` (usage-dashboard.module.css:30-36), not fixed blues. */
class UsageRampTest {
    private val panel = Color(0xFFFFFFFF)
    private val accent = Color(0xFF000000)

    @Test fun theRampIsTheAccentMixedOverThePanelInFiveSteps() {
        val r = VizPalette.ramp(accent, panel)
        assertEquals(5, r.size)
        assertEquals(Color(0xFFCCCCCC), r[0]) // 20% accent over white
        assertEquals(Color(0xFF333333), r[3]) // 80%
        assertEquals(accent, r[4])
    }

    @Test fun anotherAccentGivesAnotherRamp() {
        val other = VizPalette.ramp(Color(0xFFFF0000), panel)
        assertEquals(Color(0xFFFF0000), other[4])
        assertEquals(1f, other[0].red, 0.01f)
        assertEquals(0.8f, other[0].green, 0.01f)
    }
}
