package com.tether.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.VisualStyle
import com.tether.app.ui.theme.tokensFor
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/** The drawn pixels of the node [tag]. */
internal fun ComposeContentTestRule.pixels(tag: String): PixelMap = onNodeWithTag(tag, useUnmergedTree = true).captureToImage().toPixelMap()

/** The largest channel difference of two drawn colours, in 8-bit steps. */
internal fun steps(a: Color, b: Color): Int =
    listOf(a.red - b.red, a.green - b.green, a.blue - b.blue).maxOf { Math.round(abs(it) * 255f) }

/** The composer's well alone, on the canvas it sits on. */
internal fun ComposeContentTestRule.hostWell(skin: TetherSkin, style: VisualStyle, phone: Boolean = true, focused: Boolean = false, command: Boolean = false) {
    setContent {
        TetherTheme(choiceFor(skin), style) {
            val t = LocalTetherTokens.current
            Box(Modifier.background(chatWellColor(t)).padding(40.dp)) {
                Box(Modifier.width(300.dp)) {
                    ComposerWell(ComposerMetrics(phone = phone, touchKeys = true), inputFocused = focused, command = command) {
                        Box(Modifier.height(100.dp).testTag("inside"))
                    }
                }
            }
        }
    }
    waitForIdle()
}

/** liquid-glass.css:326, :350-353: the glass well's edge is one even 1px line, `--glass-control-border`, and `--accent` while focused. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xhdpi")
class ComposerWellBorderTest(private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    private fun check(line: Color, focused: Boolean) {
        rule.hostWell(skin, VisualStyle.LiquidGlass, focused = focused)
        val px = rule.pixels(CHAT_COMPOSER_WELL_TAG)
        val mid = px.height / 2
        // 6dp inside the edge: the well's own fill, which the line is drawn over.
        val expected = line.compositeOver(px[12, mid])
        for ((side, x) in listOf("left" to 0, "right" to px.width - 1)) {
            assertTrue("$side edge ${px[x, mid]} is not $expected", steps(px[x, mid], expected) <= 3)
        }
        assertTrue("the top edge is the same line", steps(px[px.width / 4, 0], px[px.width * 3 / 4, 0]) <= 3)
    }

    @Test fun atRestItIsTheControlBorder() = check(tokensFor(skin).css.glassControlBorder, focused = false)

    @Test fun focusedItIsTheAccent() = check(tokensFor(skin).css.accent, focused = true)

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun skins(): List<Array<Any>> = TetherSkin.entries.map { arrayOf<Any>(it) }
    }
}
