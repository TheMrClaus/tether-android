package com.tether.app.ui.scheduled

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.mode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** W9-TA (R5): the "Waiting for limit reset" pill is the system waiting on its own, so neutral: `--bg-subtle` wash (the web's `.schedule-status.is-waiting`), not violet. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class ScheduledWaitingPillToneTest {
    @get:Rule val rule = createComposeRule()

    private fun pillWash(skin: TetherSkin): Int {
        rule.setContent {
            TetherTheme(skin.mode) {
                Box(Modifier.testTag("host").padding(8.dp)) { StatusPill("waiting", "waiting") }
            }
        }
        rule.waitForIdle()
        val px = rule.onNodeWithTag("host").captureToImage().toPixelMap()
        val d = rule.density.density
        // Inside the pill's left padding (8dp host padding + 3dp), mid-height: wash only, off the glyphs and the corner radius.
        val c = px[Math.round(11 * d), px.height / 2]
        return (Math.round(c.red * 255) shl 16) or (Math.round(c.green * 255) shl 8) or Math.round(c.blue * 255)
    }

    @Test fun lightWashIsBgSubtle() = assertEquals(0xE7EBF2, pillWash(TetherSkin.Studio))

    @Test fun darkWashIsBgSubtle() = assertEquals(0x1C222E, pillWash(TetherSkin.StudioDark))
}
