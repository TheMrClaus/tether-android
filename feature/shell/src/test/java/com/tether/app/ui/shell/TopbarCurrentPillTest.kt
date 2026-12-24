package com.tether.app.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.VisualStyle
import com.tether.app.ui.theme.mode
import com.tether.app.ui.theme.tokensFor
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The tablet bar's current destination at 1024 (web v0.2.40): in Liquid Glass a filled pill without an underline
 * (liquid-glass.css:230-240), in Classic the underline without a fill (topbar.module.css:106-115); 8 of side padding and 13px
 * in both (:485-488, :470; metrics.json `topbarNavItem`).
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1024dp-h768dp-xhdpi")
class TopbarCurrentPillTest(private val skin: TetherSkin, private val style: VisualStyle) {
    @get:Rule val rule = createComposeRule()

    private fun far(a: Color, b: Color) = maxOf(abs(a.red - b.red), abs(a.green - b.green), abs(a.blue - b.blue))

    @Test fun theCurrentDestinationIsDrawnAsTheWebDrawsIt() {
        rule.setContent {
            TetherTheme(skin.mode, style) {
                Box(Modifier.width(1024.dp)) {
                    TetherTopbar(
                        actions = TopbarActions(onOpenDrawer = {}, onLogout = {}, onOpenSettings = {}, onNavigate = {}),
                        state = TopbarState(
                            current = TopBarDestination.Sessions, link = LinkReadout.Connected, wide = true,
                            workspaceLabel = "tether", drawerKey = false, viewportWidth = 1024,
                        ),
                        onToggleMenu = {},
                    )
                }
            }
        }
        rule.waitForIdle()
        val d = rule.density.density
        val tag = ShellTags.nav(TopBarDestination.Sessions)
        val current = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
        val other = rule.onNodeWithTag(ShellTags.nav(TopBarDestination.Overview)).fetchSemanticsNode().boundsInRoot
        val label = rule.onNode(hasText("Sessions") and (hasAnyAncestor(hasTestTag(tag)) or hasTestTag(tag)), useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        assertEquals("8 of padding on each side", 16f, (current.width - label.width) / d, 1f)
        val px = rule.onRoot().captureToImage().toPixelMap()
        fun at(x: Float, y: Float) = px[x.toInt(), y.toInt()]
        val fill = far(at(current.center.x, current.top + 6 * d), at(other.center.x, other.top + 6 * d))
        // 0.5dp above the item's bottom edge: where the underline is, and below the pill (it ends inside the bar's border).
        val foot = at(current.center.x, current.bottom - 0.5f * d)
        val violet = tokensFor(skin, style).violet
        if (style == VisualStyle.Classic) {
            assertTrue("no fill: $fill", fill < 0.02f)
            assertTrue("the underline is there: $foot", far(foot, violet) < 0.05f)
        } else {
            assertTrue("a filled pill: $fill", fill > 0.05f)
            // The underline is opaque `--accent`; without it this is the bar's own rim.
            assertTrue("no underline: $foot", far(foot, violet) > 0.1f)
            // Round ends: just inside the box's corner is still the bar.
            val corner = far(at(current.left + 2 * d, current.top + 4 * d), at(current.left - 2 * d, current.top + 4 * d))
            assertTrue("a pill, not a box: $corner", corner < 0.02f)
        }
    }

    @Test fun thePaddingAndTheTypeFollowTheWindow() {
        assertEquals(listOf(3.2.dp, 8.dp, 8.dp, 13.6.dp), listOf(900, 1024, 1279, 1280).map(::navLinkPadding))
        assertEquals(listOf(0.8125f, 0.8125f, 0.875f), listOf(1024, 1232, 1233).map(::navLinkFontRem))
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} {1}")
        fun looks(): List<Array<Any>> = TetherSkin.entries.flatMap { s -> VisualStyle.entries.map { arrayOf<Any>(s, it) } }
    }
}
