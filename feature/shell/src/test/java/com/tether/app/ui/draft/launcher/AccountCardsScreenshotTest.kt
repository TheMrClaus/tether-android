package com.tether.app.ui.draft.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.client.LauncherHarness
import com.tether.app.ui.shell.choiceFor
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/** W10d-A P3 goldens: launcher-accounts-<shot>[-font-1.3x]/<skin>-phone.png (the card block at a 412dp phone's sheet width). */
enum class AccountsShot(val id: String, val harness: () -> LauncherHarness, val selected: String?) {
    Two("two", AccountCardsFixtures::two, "claude"),
    ThreeWarnCritical("three-warn-critical", AccountCardsFixtures::three, "claude"),
    OneLoaded("one-loaded", AccountCardsFixtures::oneLoaded, "claude"),
    OneLoading("one-loading", AccountCardsFixtures::oneLoading, "claude"),
    OneUnreported("one-unreported", AccountCardsFixtures::oneUnreported, "claude"),
    Stale("stale", AccountCardsFixtures::stale, "work"),
    UnavailableExpired("unavailable-expired", AccountCardsFixtures::unavailable, "claude"),
}

private val exact = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f))

private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.snap(shot: AccountsShot, skin: TetherSkin, name: String) {
    mainClock.autoAdvance = false
    setContent {
        TetherTheme(choiceFor(skin)) {
            Box(Modifier.width(412.dp).background(LocalTetherTokens.current.mineral).padding(16.dp)) {
                AccountCards(shot.harness(), shot.selected, {})
            }
        }
    }
    mainClock.advanceTimeBy(600)
    waitForIdle()
    onNodeWithTag(AccountCardsTags.Block).captureRoboImage("src/test/screenshots/$name/${skin.id}-phone.png", roborazziOptions = exact)
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class AccountCardsScreenshotTest(private val shot: AccountsShot, private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun cards() = rule.snap(shot, skin, "launcher-accounts-${shot.id}")

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = AccountsShot.entries.flatMap { s -> TetherSkin.entries.map { arrayOf<Any>(s, it) } }
    }
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi", fontScale = 1.3f)
class AccountCardsFontScaleScreenshotTest(private val shot: AccountsShot, private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun cards() = rule.snap(shot, skin, "launcher-accounts-${shot.id}-font-1.3x")

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> =
            listOf(AccountsShot.ThreeWarnCritical, AccountsShot.OneLoading, AccountsShot.OneLoaded).flatMap { s -> TetherSkin.entries.map { arrayOf<Any>(s, it) } }
    }
}

/** DD B2: the selected card keyboard-focused; the ring (2dp accent, 2dp offset) shows on all four sides inside the frame. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class AccountCardsFocusScreenshotTest(private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun focus() {
        val source = androidx.compose.foundation.interaction.MutableInteractionSource()
        rule.mainClock.autoAdvance = false
        rule.setContent {
            TetherTheme(choiceFor(skin)) {
                androidx.compose.runtime.CompositionLocalProvider(LocalAccountCardSources provides mapOf("claude" to source)) {
                    Box(Modifier.testTag("focus-frame").width(412.dp).background(LocalTetherTokens.current.mineral).padding(16.dp)) {
                        AccountCards(AccountCardsFixtures.two(), "claude", {})
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(600)
        rule.waitForIdle()
        kotlinx.coroutines.runBlocking { source.emit(androidx.compose.foundation.interaction.FocusInteraction.Focus()) }
        rule.mainClock.advanceTimeBy(600)
        rule.waitForIdle()
        rule.onNodeWithTag("focus-frame").captureRoboImage("src/test/screenshots/launcher-accounts-focus/${skin.id}-phone.png", roborazziOptions = exact)
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = TetherSkin.entries.map { arrayOf<Any>(it) }
    }
}
