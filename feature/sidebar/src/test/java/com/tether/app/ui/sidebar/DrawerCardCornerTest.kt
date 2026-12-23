package com.tether.app.ui.sidebar

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.VisualStyle
import com.tether.app.ui.theme.tokensFor
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import com.tether.app.ui.sidebar.SidebarFixtures as F

/** ta-4eho: the drawer's session card has the web's `--r-md` corner, 8 (v0.2.40 studio.css:1894), in every look. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xhdpi")
class DrawerCardCornerTest(private val skin: TetherSkin, private val style: VisualStyle) {
    @get:Rule val rule = createComposeRule()

    @Test fun theCurrentCardIsEightRound() {
        rule.setContent { SidebarUnderTest(skin, F.state(listOf(F.live("c1", "Current one", ago = 0)), activeId = "c1", activeOnly = false), style = style) }
        rule.waitForIdle()
        val b = rule.onNodeWithTag(SidebarTags.CurrentCard).fetchSemanticsNode().boundsInRoot
        val px = rule.onRoot().captureToImage().toPixelMap()
        val accent = tokensFor(skin, style).violet
        fun far(i: Int): Float { // how far the pixel i on the corner's diagonal is from the card's accent hairline
            val c = px[b.left.toInt() + i, b.top.toInt() + i]
            return abs(c.red - accent.red) + abs(c.green - accent.green) + abs(c.blue - accent.blue)
        }
        // On the diagonal an 8dp corner's 1dp hairline is at 2.3-3.3dp (a 12dp one's at 3.5-4.5dp).
        val onLine = far(5)
        assertTrue("the hairline crosses the diagonal at 2.75dp: off by $onLine", onLine < 0.35f)
        assertTrue("and the corner is open at 1.25dp: off by ${far(2)}", far(2) > 0.35f)
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} {1}")
        fun looks(): List<Array<Any>> = TetherSkin.entries.flatMap { s -> VisualStyle.entries.map { arrayOf<Any>(s, it) } }
    }
}
