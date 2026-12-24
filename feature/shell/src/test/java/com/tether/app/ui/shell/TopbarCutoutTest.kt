package com.tether.app.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.tether.app.ui.theme.LocalReducedMotion
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.VisualStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A landscape phone draws the 48dp bar under its side camera: the bar's content pads by the larger of its own padding and the cutout
 * (topbar.module.css:15 `max(1rem, env(safe-area-inset-left))`, the same on the right), and its fill still reaches both edges.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w915dp-h412dp-mdpi") // mdpi: 1dp = 1px
class TopbarCutoutTest(private val style: VisualStyle) {
    @get:Rule val rule = createComposeRule()

    private val own = if (style == VisualStyle.Classic) 16f else 17f

    private fun show(left: Int = 0, right: Int = 0) {
        var view: android.view.View? = null
        rule.setContent {
            view = LocalView.current
            TetherTheme(choiceFor(TetherSkin.Studio), style) {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    Box(Modifier.fillMaxSize().background(Color.Magenta).testTag("window")) {
                        TetherTopbar(
                            actions = TopbarActions(onOpenDrawer = {}, onLogout = {}, onOpenSettings = {}, onNavigate = {}),
                            state = TopbarState(current = TopBarDestination.Overview, link = LinkReadout.Connected, wide = true, viewportWidth = 915),
                            onToggleMenu = {},
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
        val type = WindowInsetsCompat.Type.displayCutout()
        val cutout = Insets.of(left, 0, right, 0)
        val insets = WindowInsetsCompat.Builder().setInsets(type, cutout).setInsetsIgnoringVisibility(type, cutout).setVisible(type, true).build()
        rule.runOnUiThread { ViewCompat.dispatchApplyWindowInsets(view!!, insets) }
        rule.waitForIdle()
    }

    private fun startGap() = rule.onNodeWithTag(ShellTags.Brand).getBoundsInRoot().left.value
    private fun endGap() = rule.onRoot().getBoundsInRoot().right.value - rule.onNodeWithTag(ShellTags.ToolsMenuKey).getBoundsInRoot().right.value

    @Test fun withoutACutoutThePaddingIsTheWebs() {
        show()
        assertEquals(own, startGap(), 0.6f)
        assertEquals(own, endGap(), 0.6f)
    }

    @Test fun aCutoutOnTheLeftIsCleared() {
        show(left = 32)
        assertTrue("brand at ${startGap()}", startGap() >= 32f)
        assertEquals("the other side keeps its padding", own, endGap(), 0.6f)
    }

    @Test fun aCutoutOnTheRightIsCleared() {
        show(right = 32)
        assertTrue("tools key ${endGap()} from the edge", endGap() >= 32f)
        assertEquals("the other side keeps its padding", own, startGap(), 0.6f)
    }

    @Test fun theFillStillReachesBothEdges() {
        show(left = 32, right = 32)
        val px = rule.onNodeWithTag("window").captureToImage().toPixelMap()
        for (x in listOf(1, px.width - 2)) assertTrue("the bar covers x=$x: ${px[x, 24]}", px[x, 24].green > 0.47f)
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun styles(): List<Array<Any>> = VisualStyle.entries.map { arrayOf<Any>(it) }
    }
}
