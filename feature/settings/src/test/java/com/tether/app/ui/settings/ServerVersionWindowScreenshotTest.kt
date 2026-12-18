package com.tether.app.ui.settings

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureScreenRoboImage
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

/** The server version window over the Settings row that opens it, and the row at rest: phone, both skins. */
enum class ServerVersionShot(val id: String, val state: ServerUpdateState, val open: Boolean) {
    WindowUpdate("server-version-window-update", ServerUpdateStates.available, open = true),
    WindowAhead("server-version-window-ahead", ServerUpdateStates.ahead, open = true),
    WindowNotes("server-version-window-notes", ServerUpdateStates.currentWithNotes, open = true),
    WindowOldServer("server-version-window-old-server", ServerUpdateStates.upToDate, open = true),
    WindowRunning("server-version-window-running", ServerUpdateStates.running, open = true),
    WindowDone("server-version-window-done", ServerUpdateStates.done, open = true),
    WindowFailed("server-version-window-failed", ServerUpdateStates.failed, open = true),
    RowUpToDate("server-version-row-up-to-date", ServerUpdateStates.currentWithNotes, open = false),
    RowAvailable("server-version-row-available", ServerUpdateStates.available, open = false),
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class ServerVersionWindowPhoneScreenshotTest(private val shot: ServerVersionShot, private val skin: TetherSkin) {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun window() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            TetherTheme(skin.mode) {
                CompositionLocalProvider(LocalReducedMotion provides true, LocalSettingsRowsStack provides false) {
                    Box(Modifier.fillMaxSize().background(LocalTetherTokens.current.mineral).padding(16.dp)) {
                        ServerUpdateRows(shot.state, narrow = true, windowOpen = shot.open, now = { 120_000L })
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(700)
        rule.waitForIdle()
        captureScreenRoboImage(
            "src/test/screenshots/${shot.id}/${skin.id}-phone.png",
            roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)),
        )
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = ServerVersionShot.entries.flatMap { s -> TetherSkin.entries.map { arrayOf<Any>(s, it) } }
    }
}
