package com.tether.app.ui.chat

import androidx.compose.ui.test.junit4.createComposeRule
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.VisualStyle
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The composer well's corner: `--r-md` 8, and 22 in Liquid Glass below 48rem (liquid-glass.css:327, :355-358), in command mode too.
 * Read from the well's top pixel row: 11dp in, a corner of 8 draws the edge and one of 16 does not yet; 14dp in, one of 16 does and one of 22 does not.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xhdpi")
class ComposerWellCornerTest(private val skin: TetherSkin, private val style: VisualStyle, private val command: Boolean) {
    @get:Rule val rule = createComposeRule()

    private fun edgeAt(phone: Boolean, dp: Int): Boolean {
        rule.hostWell(skin, style, phone = phone, command = command)
        val px = rule.pixels(CHAT_COMPOSER_WELL_TAG)
        return steps(px[dp * 2, 0], px[px.width / 2, 0]) < steps(px[dp * 2, 0], px[0, 0])
    }

    @Test fun onATabletItIsEight() = assertEquals(true, edgeAt(phone = false, dp = 11))

    @Test fun onAPhoneItIsTwentyTwoInGlass() = assertEquals(style == VisualStyle.Classic, edgeAt(phone = true, dp = 14))

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} {1} command={2}")
        fun looks(): List<Array<Any>> = TetherSkin.entries.flatMap { s ->
            VisualStyle.entries.flatMap { v -> listOf(false, true).map { arrayOf<Any>(s, v, it) } }
        }
    }
}
