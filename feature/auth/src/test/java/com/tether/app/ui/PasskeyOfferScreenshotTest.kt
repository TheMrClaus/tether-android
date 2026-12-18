package com.tether.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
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

/**
 * PK-4: the passkey offer's card on a phone (412×915 @2.625), both skins: `passkey-offer` the question
 * (Add passkey, Not now, Don't ask again), `-waiting` the ceremony running, `-quiet` the line after a
 * Credential Manager failure (the offer will not be made again here).
 */
enum class PasskeyOfferShot(val id: String, val panel: PasskeyOfferPanel) {
    Offer("passkey-offer", PasskeyOfferPanel()),
    Waiting("passkey-offer-waiting", PasskeyOfferPanel(busy = true)),
    Quiet("passkey-offer-quiet", PasskeyOfferPanel(line = PasskeyOfferCopy.FAILED, error = true)),
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class PasskeyOfferScreenshotTest(private val shot: PasskeyOfferShot, private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun offer() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            TetherTheme(skin.mode) {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    Box(Modifier.fillMaxSize().background(LocalTetherTokens.current.graphite).padding(16.dp), contentAlignment = Alignment.Center) {
                        PasskeyOfferCard(shot.panel)
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(600)
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(
            "src/test/screenshots/${shot.id}/${skin.id}-phone.png",
            roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)),
        )
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = PasskeyOfferShot.entries.flatMap { s -> TetherSkin.entries.map { arrayOf<Any>(s, it) } }
    }
}
