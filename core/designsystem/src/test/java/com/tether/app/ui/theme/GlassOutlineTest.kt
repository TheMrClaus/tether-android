package com.tether.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/** liquid-glass.css:80, :424: a glass surface (the top bar, a dialog) is outlined by one even `--glass-border`; it never fades to white at one end. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xhdpi")
class GlassOutlineTest(private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    private fun check(line: Color, selected: Boolean) {
        rule.setContent {
            TetherTheme(skin.mode, VisualStyle.LiquidGlass) {
                Box(Modifier.background(tokensFor(skin).css.bgCanvas).padding(20.dp)) {
                    Box(Modifier.size(300.dp, 48.dp).testTag("bar").liquidGlassSurface(LiquidGlassShapes.pill, elevated = true, accentTint = selected, borderWidth = 1.dp))
                }
            }
        }
        rule.waitForIdle()
        val px = rule.onNodeWithTag("bar").captureToImage().toPixelMap()
        val mid = px.height / 2
        val expected = line.compositeOver(px[px.width / 2, mid])
        for ((side, x) in listOf("left" to 0, "right" to px.width - 1)) {
            val c = px[x, mid]
            val off = listOf(c.red - expected.red, c.green - expected.green, c.blue - expected.blue).maxOf { abs(it) } * 255f
            assertTrue("$side end $c is not $expected", off <= 8f)
        }
    }

    @Test fun theOutlineIsTheGlassBorderAtBothEnds() = check(tokensFor(skin).css.glassBorder, selected = false)

    @Test fun aSelectedOneIsTheActiveBorder() = check(tokensFor(skin).css.glassActiveBorder, selected = true)

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun skins(): List<Array<Any>> = TetherSkin.entries.map { arrayOf<Any>(it) }
    }
}
