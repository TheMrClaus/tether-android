package com.tether.app.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.tokensFor
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The tablet workspace's floor, under a stage that paints nothing, is the web's `.workspace` canvas, `--ti-transcript` (studio.css:449). */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1024dp-h768dp-mdpi")
class ExpandedShellCanvasTest(private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun theWorkspaceFloorIsTheTranscriptCanvas() {
        val base = expandedSlots()
        val slots = PhoneShellSlots(
            drawer = base.drawer,
            chat = { Box(Modifier.fillMaxSize().testTag("bare-stage")) },
            inspector = base.inspector,
            gauge = base.gauge,
            dial = base.dial,
        )
        rule.setContent { ExpandedShellUnderTest(skin, PhoneShellState(), ExpandedFixtures.idle, slots = slots) }
        rule.waitForIdle()
        val image = rule.onNodeWithTag("bare-stage", useUnmergedTree = true).captureToImage()
        assertEquals(tokensFor(skin).css.tiTranscript.toArgb(), image.toPixelMap()[image.width / 2, image.height / 2].toArgb())
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun skins(): List<Array<Any>> = TetherSkin.entries.map { arrayOf<Any>(it) }
    }
}
