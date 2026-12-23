package com.tether.app.ui.settings

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.TetherTokens
import com.tether.app.ui.theme.mode
import com.tether.app.ui.theme.VisualStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** ta-4eho: the Settings switch against what Chrome computes and paints at v0.2.40 (globals.css:8662-8700, studio.css:859-875, liquid-glass.css:472). */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h844dp-xxxhdpi")
class SettingsSwitchLookTest(private val skin: TetherSkin, private val style: VisualStyle) {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var t: TetherTokens

    /** The switch with 10dp of panel around it; the reader takes dp from the track's own corner. */
    private fun paint(checked: Boolean): (Float, Float) -> Color {
        rule.setContent {
            TetherTheme(skin.mode, style) {
                t = LocalTetherTokens.current
                Box(Modifier.testTag("around").background(t.css.bgPanel).padding(10.dp)) { SettingsSwitchTrack(checked) }
            }
        }
        val map: PixelMap = rule.onNodeWithTag("around").captureToImage().toPixelMap()
        val d = rule.density.density
        return { x, y -> map[((x + 10f) * d).toInt(), ((y + 10f) * d).toInt()] }
    }

    @Test fun offIsAnEightCornerTrackWithASquareKnob() {
        val at = paint(false)
        assertEquals("the plain half", t.lineStrong, at(30f, 12f))
        // 2.9 in from the corner: inside an 8 corner, outside a pill's 12.
        assertEquals("the corner is 8, not a pill", t.lineStrong, at(37.1f, 2.9f))
        assertFalse("0.6 in is outside the 8 corner", near(t.lineStrong, at(39.4f, 0.6f), 0.02f))
        assertEquals("the knob rests left", Color.White, at(12f, 12f))
        assertEquals("the knob corner is 5.44, not round", Color.White, at(4.9f, 4.9f))
        assertFalse("the pressed half is shaded at its top", near(t.lineStrong, at(12f, 0.6f), 0.02f))
        assertEquals("no glow", t.css.bgPanel, at(20f, -3f))
    }

    @Test fun onPaintsTheRightHalfAccentAndGlowsInGlassOnly() {
        val at = paint(true)
        assertEquals("the left half", t.switchOn, at(6f, 12f))
        assertEquals("the left corner is 8", t.switchOn, at(2.9f, 2.9f))
        // Chrome's own pixel there: `--accent` under the pressed shadow (Playwright render of the v0.2.40 stylesheets at 8x).
        val chrome = when (skin to style) {
            TetherSkin.Studio to VisualStyle.LiquidGlass -> Color(0xFF016295)
            TetherSkin.Studio to VisualStyle.Classic -> Color(0xFF026296)
            TetherSkin.StudioDark to VisualStyle.LiquidGlass -> Color(0xFF4AAFD0)
            else -> Color(0xFF30A2D7)
        }
        assertTrue("the right half is the shaded accent: ${at(39f, 14f).hex()}", near(chrome, at(39f, 14f), 0.02f))
        assertEquals("the knob rests right", Color.White, at(28f, 12f))
        assertEquals("the knob corner is 5.44", Color.White, at(35.1f, 4.9f))
        val outside = at(20f, -3f)
        if (style == VisualStyle.Classic) assertEquals("classic has no glow", t.css.bgPanel, outside)
        else assertFalse("glass glows around the track: ${outside.hex()}", near(t.css.bgPanel, outside, 0.02f))
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} {1}")
        fun params(): List<Array<Any>> = listOf(TetherSkin.Studio, TetherSkin.StudioDark).flatMap { s ->
            listOf(VisualStyle.LiquidGlass, VisualStyle.Classic).map { arrayOf<Any>(s, it) }
        }
    }
}
