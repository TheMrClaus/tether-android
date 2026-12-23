package com.tether.app.ui.settings

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.TetherTokens
import com.tether.app.ui.theme.mode
import com.tether.app.ui.theme.VisualStyle
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** ta-u8et: `.pairing-code` (globals.css:9026-9039, 9157). */
abstract class PairingCodeLookBase(private val width: Float, private val size: Float, private val gap: Float) {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun twoBlocksOfFourAtTheWebsSizeWithNoBox() {
        check(VisualStyle.LiquidGlass)
    }

    @Test fun theSameInClassic() = check(VisualStyle.Classic)

    private fun check(style: VisualStyle) {
        var t: TetherTokens? = null
        rule.setContent {
            TetherTheme(TetherSkin.Studio.mode, style) {
                t = LocalTetherTokens.current
                CompositionLocalProvider(LocalSettingsRowsStack provides (width <= 560f)) {
                    Box(Modifier.background(t!!.css.bgPanel)) { PairingCode("HHHHHHHH") }
                }
            }
        }
        val node = rule.onNodeWithTag(DevicesTags.CodeShown)
        val d = rule.density.density
        val box = node.fetchSemanticsNode().size
        // JetBrains Mono advances 0.6em; the 0.2em tracking follows every letter.
        val block = 4 * (0.6f + 0.2f) * size
        assertEquals("two blocks and one gap", 2 * block + gap, box.width / d, 1.5f)
        assertEquals("one line of 1.1", 1.1f * size, box.height / d, 1f)
        val map = node.captureToImage().toPixelMap()
        assertEquals("no box of its own", t!!.css.bgPanel, map[0, 0])
        // An H sits in the middle of its 0.6em cell: the tracking is after the letter, so the code starts flush, as on the web.
        val inked = (0 until (0.8f * size * d).toInt()).filter { x -> (0 until map.height).any { y -> map[x, y] != t!!.css.bgPanel } }
        assertEquals("the first letter is centred in its own cell", 0.6f * size, (inked.first() + inked.last() + 1) / d, 1f)
        val mid = ((block + gap / 2f) * d).toInt()
        for (y in 0 until map.height) assertEquals("the gap is empty at $y", t!!.css.bgPanel, map[mid, y])
    }
}

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(qualifiers = "w390dp-h844dp-xxhdpi") class PairingCode390LookTest : PairingCodeLookBase(390f, 27.3f, 12f)
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(qualifiers = "w800dp-h1000dp-xhdpi") class PairingCode800LookTest : PairingCodeLookBase(800f, 32f, 16f)

class PairingCodeSizeTest {
    @Test fun theSizeIsTheWebsClamp() {
        assertEquals(24f, pairingCodeSize(320f), 0.001f)
        assertEquals(27.3f, pairingCodeSize(390f), 0.001f)
        assertEquals(28.84f, pairingCodeSize(412f), 0.001f)
        assertEquals(32f, pairingCodeSize(800f), 0.001f)
    }
}
