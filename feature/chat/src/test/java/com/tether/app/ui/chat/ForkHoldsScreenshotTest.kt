package com.tether.app.ui.chat

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.ui.theme.TetherSkin
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

private val exactHolds = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f))

/** L4a R2/R4: the fork-failed bar (reason + Fork again) and the "Forking…" hold above the composer, phone width, one golden per skin. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class ForkHoldsScreenshotTest(private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun failedBar() {
        val focus = FocusRequester()
        rule.setContent { ComposerHost(skin) { ForkFailedHold("engine refused", {}, focus) } }
        rule.waitForIdle()
        rule.onNodeWithTag(ComposerTag).captureRoboImage("src/test/screenshots/fork-failed-bar/${skin.id}-phone.png", roborazziOptions = exactHolds)
    }

    /** ta-opy0: Fork again holding focus (the 2 dp accent ring, 2 dp offset, globals.css:11623). */
    @Test fun failedBarFocused() {
        val focus = FocusRequester()
        rule.setContent { ComposerHost(skin) { ForkFailedHold("engine refused", {}, focus) } }
        rule.waitForIdle()
        rule.runOnIdle { focus.requestFocus() }
        rule.waitForIdle()
        rule.onNodeWithTag(ComposerTag).captureRoboImage("src/test/screenshots/fork-failed-bar-focused/${skin.id}-phone.png", roborazziOptions = exactHolds)
    }

    @Test fun forkingHold() {
        rule.mainClock.autoAdvance = false
        rule.setContent { ComposerHost(skin) { Column { ForkingHold() } } }
        rule.mainClock.advanceTimeBy(700)
        rule.waitForIdle()
        rule.onNodeWithTag(ComposerTag).captureRoboImage("src/test/screenshots/fork-status-hold/${skin.id}-phone.png", roborazziOptions = exactHolds)
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = TetherSkin.entries.map { arrayOf<Any>(it) }
    }
}
