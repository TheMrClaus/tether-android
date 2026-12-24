package com.tether.app.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.graphics.asAndroidBitmap
import com.tether.app.ui.theme.LocalReducedMotion
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * FLAT-BAR (owner 12-19): on the phone the top bar is one straight bar (no corner rounding, no
 * side inset); the expanded shell keeps its pill. Read off the pixels over a magenta floor: a
 * corner pixel the bar does not cover stays exactly magenta.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h800dp-mdpi")
class FlatBarGeometryTest {
    @get:Rule val rule = createComposeRule()

    private var edge: List<Pair<Int, Int>> = emptyList()
    private val floor = Color.Magenta.toArgb()

    /** Pixels (left-edge column 1, top row 1), (right edge column), and the middle of the bar's left edge. */
    private fun corners(wide: Boolean, skin: TetherSkin): List<Int> {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            TetherTheme(choiceFor(skin)) {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    Box(Modifier.fillMaxSize().background(Color.Magenta)) {
                        TetherTopbar(
                            actions = TopbarActions(onOpenDrawer = {}, onLogout = {}, onOpenSettings = {}, onNavigate = {}),
                            state = TopbarState(current = TopBarDestination.Overview, link = LinkReadout.Connected, wide = wide),
                            onToggleMenu = {},
                        )
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(600)
        rule.waitForIdle()
        val b = rule.onRoot().captureToImage().asAndroidBitmap()
        val h = (if (wide) WideTopbarHeight else TopbarHeight).value.toInt() // mdpi: 1dp = 1px
        edge = listOf(b.getPixel(0, h / 2) to b.getPixel(8, h / 2), b.getPixel(b.width - 1, h / 2) to b.getPixel(b.width - 9, h / 2))
        return listOf(b.getPixel(1, 1), b.getPixel(b.width - 2, 1), b.getPixel(1, h / 2), b.getPixel(b.width - 2, h - 2))
    }

    @Test fun phoneBarIsStraightAndFullWidthLight() = phone(TetherSkin.Studio)
    @Test fun phoneBarIsStraightAndFullWidthDark() = phone(TetherSkin.StudioDark)

    private fun phone(skin: TetherSkin) {
        corners(wide = false, skin = skin).forEach { assertNotEquals("phone bar covers every corner and edge", floor, it) }
        edge.forEach { (outer, inner) -> assertEquals("no outline or glint line down the screen edge", inner, outer) }
    }

    /** ta-1ra3: the web's touch tablet bar is a pill as wide as the window (rect 0,0 1024x48, radius 9999, no margin). The magenta floor has no green. */
    @Test fun tabletBarIsAPillFromEdgeToEdge() {
        val c = corners(wide = true, skin = TetherSkin.Studio).map { android.graphics.Color.green(it) }
        for (i in listOf(0, 1, 3)) assertTrue("the pill's corner shows the floor (green ${c[i]})", c[i] < 60)
        assertTrue("no side inset: the pill covers the window's edge (green ${c[2]})", c[2] > 120)
    }
}
