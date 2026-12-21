package com.tether.app.ui.shell

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.ui.chat.BrowserPaneTags
import com.tether.app.ui.theme.TetherSkin
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** `browser-fullscreen`: the pane's Full screen on a wide window (module.css :57-66): the whole window, over the top bar; docked (1280) and overlay (1024). */
@RunWith(RobolectricTestRunner::class)
class BrowserFullscreenScreenshotTest {
    @get:Rule val rule = createComposeRule()

    private fun snap(size: String, phoneShell: Boolean = false) {
        rule.mainClock.autoAdvance = false
        val harness = DockHarness().also { it.open = true }
        rule.setContent {
            if (phoneShell) ShellUnderTest(TetherSkin.StudioDark, PhoneShellState(), ShellFixtures.idle, slots = dockSlots(harness))
            else ExpandedShellUnderTest(TetherSkin.StudioDark, PhoneShellState(), ExpandedFixtures.idle, slots = dockSlots(harness))
        }
        rule.mainClock.advanceTimeBy(600L)
        rule.waitForIdle()
        rule.onNodeWithTag(BrowserPaneTags.Fullscreen).performClick()
        rule.mainClock.advanceTimeBy(600L)
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(
            "src/test/screenshots/browser-fullscreen/${TetherSkin.StudioDark.id}-$size.png",
            roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)),
        )
    }

    @Test @Config(qualifiers = "w1280dp-h800dp-mdpi") fun docked1280() = snap("1280")

    @Test @Config(qualifiers = "w1024dp-h768dp-mdpi") fun overlay1024() = snap("1024")

    /** B1: 600dp is the phone shell (below the expanded breakpoint) with the overlay pane; Full screen still fills the window. */
    @Test @Config(qualifiers = "w600dp-h900dp-mdpi") fun phoneShell600() = snap("600", phoneShell = true)
}
