package com.tether.app.ui.shell

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.client.Handover
import com.tether.app.protocol.helpers.RestartEngineUi
import com.tether.app.ui.theme.TetherSkin
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/** ta-ajzc goldens: the tablet header's "Session links" menu with the Restart engine row (workspace-header.tsx:182-201), enabled and blocked, with the web's own lines (lib/restart-engine-ui.ts:113-124), above Hand over. */
enum class RestartRowShot(val id: String, val row: RestartEngineUi.MenuRow) {
    Enabled("restart-row-enabled", RestartEngineUi.MenuRow(true, "No turn or background work running.")),
    Blocked("restart-row-blocked", RestartEngineUi.MenuRow(false, "Not running. Your next message starts it.")),
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h800dp-mdpi")
class RestartRowExpandedScreenshotTest(private val shot: RestartRowShot, private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun row() {
        rule.mainClock.autoAdvance = false
        rule.setContent { ExpandedShellUnderTest(skin, PhoneShellState(linksOpen = true), ExpandedFixtures.idle, PanelStore(PanelPrefs()), handover = Handover.MenuState.Enabled, restart = shot.row) }
        rule.mainClock.advanceTimeBy(600)
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(
            "src/test/screenshots/${shot.id}/${skin.id}-tablet.png",
            roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)),
        )
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = RestartRowShot.entries.flatMap { s -> TetherSkin.entries.map { arrayOf<Any>(s, it) } }
    }
}
