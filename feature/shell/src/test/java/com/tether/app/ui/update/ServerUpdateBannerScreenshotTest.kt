package com.tether.app.ui.update

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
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

/** The app-level server update banner, one golden per state and skin. */
enum class ServerUpdateBannerShot(val id: String, val state: ServerUpdateState, val tablet: Boolean = false) {
    Available("server-update-banner-available", ServerUpdateBannerStates.available, tablet = true),
    Running("server-update-banner-running", ServerUpdateBannerStates.running),
    Restarting("server-update-banner-restarting", ServerUpdateBannerStates.restarting),
    Done("server-update-banner-done", ServerUpdateBannerStates.done),
    Failed("server-update-banner-failed", ServerUpdateBannerStates.failed),
}

abstract class ServerUpdateBannerShotBase(private val shot: ServerUpdateBannerShot, private val skin: TetherSkin, private val size: String) {
    @get:Rule val rule = createComposeRule()

    @Test fun banner() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            TetherTheme(skin.mode) {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    Box(Modifier.background(LocalTetherTokens.current.mineral)) { ServerUpdateBanner(shot.state, onOpen = {}) }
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
class ServerUpdateBannerPhoneScreenshotTest(shot: ServerUpdateBannerShot, skin: TetherSkin) : ServerUpdateBannerShotBase(shot, skin, "phone") {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = ServerUpdateBannerShot.entries.flatMap { s -> TetherSkin.entries.map { arrayOf<Any>(s, it) } }
    }
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w800dp-h1000dp-mdpi")
class ServerUpdateBannerTabletScreenshotTest(shot: ServerUpdateBannerShot, skin: TetherSkin) : ServerUpdateBannerShotBase(shot, skin, "expanded") {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = ServerUpdateBannerShot.entries.filter { it.tablet }.flatMap { s -> TetherSkin.entries.map { arrayOf<Any>(s, it) } }
    }
}
