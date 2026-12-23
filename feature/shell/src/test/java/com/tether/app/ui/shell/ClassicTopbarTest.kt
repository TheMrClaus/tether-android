package com.tether.app.ui.shell

import androidx.compose.ui.unit.dp
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.VisualStyle
import com.tether.app.ui.theme.tokensFor
import org.junit.Assert.assertEquals
import org.junit.Test

/** ta-hcps W9, W10: the bar's geometry per style (v0.2.40 topbar.module.css:14-15, :526-528). */
class ClassicTopbarTest {
    @Test
    fun theBarsHeightAndInsetFollowTheStyle() {
        for (skin in TetherSkin.entries) {
            val classic = tokensFor(skin, VisualStyle.Classic)
            val glass = tokensFor(skin)
            assertEquals(48.dp to 16.dp, topbarHeight(true) to topbarInset(true, classic))
            // Liquid Glass: the same 1rem inside the pill's 1px border (the web's brand starts at 17).
            assertEquals(48.dp to 17.dp, topbarHeight(true) to topbarInset(true, glass))
            for (t in listOf(classic, glass)) assertEquals(54.dp to 10.dp, topbarHeight(false) to topbarInset(false, t))
        }
    }
}
