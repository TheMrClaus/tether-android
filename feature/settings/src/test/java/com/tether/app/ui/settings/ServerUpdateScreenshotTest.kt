package com.tether.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.client.ServerUpdateState
import com.tether.app.ui.theme.LocalReducedMotion
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.mode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/** The Tether server update section, one golden per state and skin. */
enum class ServerUpdateShot(val id: String, val state: ServerUpdateState, val confirming: Boolean = false, val tablet: Boolean = false) {
    Available("settings-server-update-available", ServerUpdateStates.available, tablet = true),
    Confirm("settings-server-update-confirm", ServerUpdateStates.available, confirming = true),
    Running("settings-server-update-running", ServerUpdateStates.running, tablet = true),
    Restarting("settings-server-update-restarting", ServerUpdateStates.restarting),
    Done("settings-server-update-done", ServerUpdateStates.done),
    Failed("settings-server-update-failed", ServerUpdateStates.failed, tablet = true),
    Refused("settings-server-update-refused", ServerUpdateStates.refused),
}

abstract class ServerUpdateShotBase(private val shot: ServerUpdateShot, private val skin: TetherSkin, private val size: String) {
    @get:Rule val rule = createComposeRule()

    @Test fun section() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            TetherTheme(skin.mode) {
                CompositionLocalProvider(LocalReducedMotion provides true, LocalSettingsRowsStack provides false) {
                    Box(Modifier.background(LocalTetherTokens.current.mineral).padding(horizontal = 18.dp)) {
                        ServerUpdateRows(shot.state, narrow = size == "phone", confirming = shot.confirming)
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(600)
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(
            "src/test/screenshots/${shot.id}/${skin.id}-$size.png",
            roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)),
        )
    }
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class ServerUpdatePhoneScreenshotTest(shot: ServerUpdateShot, skin: TetherSkin) : ServerUpdateShotBase(shot, skin, "phone") {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = ServerUpdateShot.entries.flatMap { s -> TetherSkin.entries.map { arrayOf<Any>(s, it) } }
    }
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w800dp-h1000dp-mdpi")
class ServerUpdateTabletScreenshotTest(shot: ServerUpdateShot, skin: TetherSkin) : ServerUpdateShotBase(shot, skin, "expanded") {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = ServerUpdateShot.entries.filter { it.tablet }.flatMap { s -> TetherSkin.entries.map { arrayOf<Any>(s, it) } }
    }
}
