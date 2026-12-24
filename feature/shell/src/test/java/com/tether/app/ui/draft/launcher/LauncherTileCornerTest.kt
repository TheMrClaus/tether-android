package com.tether.app.ui.draft.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.VisualStyle
import com.tether.app.ui.theme.mode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** ta-1ra3: the launcher's tiles and account cards have the web's `--r-md` corner, 8 (launcher.css:19, :37), in every look. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xhdpi")
class LauncherTileCornerTest(private val skin: TetherSkin, private val style: VisualStyle) {
    @get:Rule val rule = createComposeRule()

    /** On the corner's diagonal an 8dp corner leaves 1.25dp uncovered and is already covered at 2.75dp (a 12dp one is not). */
    private fun assertCorner(tag: String) {
        val b = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
        val px = rule.onRoot().captureToImage().toPixelMap()
        fun at(i: Int) = px[b.left.toInt() + i, b.top.toInt() + i]
        assertEquals("$tag: rounder than 6", Color.Magenta, at(2))
        assertNotEquals("$tag: not as round as 12", Color.Magenta, at(5))
    }

    @Test fun theTilesAndTheCardsAreEightRound() {
        rule.setContent {
            TetherTheme(skin.mode, style) {
                Column(Modifier.background(Color.Magenta).padding(12.dp).width(380.dp)) {
                    Box { HarnessStrip(stripTiles, "claude", {}) }
                    AccountCards(AccountCardsFixtures.two(), "claude", {})
                }
            }
        }
        rule.waitForIdle()
        assertCorner(harnessTileTag("claude"))
        assertCorner(AccountCardsTags.card("claude"))
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} {1}")
        fun looks(): List<Array<Any>> = TetherSkin.entries.flatMap { s -> VisualStyle.entries.map { arrayOf<Any>(s, it) } }
    }
}
