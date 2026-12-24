package com.tether.app.ui.overview

import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.VisualStyle
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** ta-1rzk: the Overview shows the web's `.workspace` canvas, `--ti-transcript` (v0.2.40 studio.css:449), read from the drawn pixels. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-mdpi")
class OverviewCanvasTest(private val skin: TetherSkin, private val style: VisualStyle) {
    @get:Rule val rule = createComposeRule()

    @Test fun theOverviewSitsOnTheTranscriptCanvas() {
        rule.mainClock.autoAdvance = false
        rule.setContent { OverviewUnderTest(skin, OverviewFixtures.populated, style = style) }
        rule.mainClock.advanceTimeBy(600)
        rule.waitForIdle()
        val want = when {
            !skin.isDark -> "FFFFFFFF"
            style == VisualStyle.Classic -> "FF0A0C10"
            else -> "FF07080B"
        }
        assertEquals(want, "%08X".format(rule.onNodeWithTag(OverviewTags.Root).captureToImage().asAndroidBitmap().getPixel(2, 400)))
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} {1}")
        fun looks(): List<Array<Any>> = TetherSkin.entries.flatMap { s -> VisualStyle.entries.map { arrayOf<Any>(s, it) } }
    }
}
