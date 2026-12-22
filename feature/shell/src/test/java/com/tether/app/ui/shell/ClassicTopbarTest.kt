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
            assertEquals(48.dp to 16.dp, topbarHeight(true, classic) to topbarInset(true, classic))
            assertEquals(44.dp to 24.dp, topbarHeight(true, glass) to topbarInset(true, glass))
            for (t in listOf(classic, glass)) assertEquals(54.dp to 10.dp, topbarHeight(false, t) to topbarInset(false, t))
        }
    }
}
