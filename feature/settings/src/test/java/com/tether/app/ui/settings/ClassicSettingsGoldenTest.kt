package com.tether.app.ui.settings

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.tether.app.ui.theme.LocalReducedMotion
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.VisualStyle
import com.tether.app.ui.theme.mode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/** ta-hcps: Settings > Appearance on a phone, the switch off, with Liquid Glass off (web v0.2.40 `data-visual-style="classic"`). */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-420dpi")
class ClassicSettingsPhoneGoldenTest(private val skin: TetherSkin) : SettingsShotBase() {
    @Test fun classicAppearance() {
        var seen: VisualStyle? = null
        rule.snapSettings(
            store, SettingsShot.Appearance, skin, "phone", name = "classic-settings-appearance",
            style = VisualStyle.Classic, probe = { seen = LocalTetherTokens.current.style },
        )
        assertEquals(VisualStyle.Classic, seen)
        rule.onNodeWithTag(SettingsPanelTags.LiquidGlass).assertIsOff()
    }

    /** ta-u8et: the fixture code in classic. */
    @Test fun classicPairingCode() =
        rule.snapSettings(store, SettingsShot.DevicesCode, skin, "phone", name = "classic-settings-devices-code", style = VisualStyle.Classic)

    /** ta-0ssx, ta-4eho: a profile card and a switch that is on, in classic. */
    @Test fun classicProfiles() =
        rule.snapSettings(store, SettingsShot.Profiles, skin, "phone", name = "classic-settings-profiles", style = VisualStyle.Classic)

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = listOf(TetherSkin.Studio, TetherSkin.StudioDark).map { arrayOf<Any>(it) }
    }
}

/** ta-hcps: the same page in the tablet's centred dialog (studio light). */
@RunWith(org.robolectric.RobolectricTestRunner::class)
@Config(qualifiers = "w800dp-h1000dp-mdpi")
class ClassicSettingsTabletGoldenTest : SettingsShotBase() {
    @Test fun classicAppearance() {
        var seen: VisualStyle? = null
        rule.snapSettings(
            store, SettingsShot.Appearance, TetherSkin.Studio, "expanded", name = "classic-settings-appearance",
            style = VisualStyle.Classic, probe = { seen = LocalTetherTokens.current.style },
        )
        assertEquals(VisualStyle.Classic, seen)
        rule.onNodeWithTag(SettingsPanelTags.LiquidGlass).assertIsOff()
    }

    /** ta-4eho: the rail's selected row, light and dark. */
    @Test fun classicDesk() =
        rule.snapSettings(store, SettingsShot.Desk, TetherSkin.Studio, "expanded", name = "classic-runtime-desk", style = VisualStyle.Classic)

    @Test fun classicDeskDark() =
        rule.snapSettings(store, SettingsShot.Desk, TetherSkin.StudioDark, "expanded", name = "classic-runtime-desk", style = VisualStyle.Classic)
}

/** ta-hcps: a confirm dialog (revoking this phone) with Liquid Glass off. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-420dpi")
class ClassicConfirmDialogGoldenTest(private val skin: TetherSkin) {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun classicConfirm() {
        rule.mainClock.autoAdvance = false
        var seen: VisualStyle? = null
        rule.setContent {
            TetherTheme(skin.mode, VisualStyle.Classic) {
                seen = LocalTetherTokens.current.style
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    DevicesConfirmDialog(DevicesConfirmShot.Self.confirm, onCancel = {}, onConfirm = {})
                }
            }
        }
        rule.mainClock.advanceTimeBy(700)
        rule.waitForIdle()
        assertEquals(VisualStyle.Classic, seen)
        captureScreenRoboImage("src/test/screenshots/classic-devices-confirm/${skin.id}-phone.png", roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)))
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = listOf(TetherSkin.Studio, TetherSkin.StudioDark).map { arrayOf<Any>(it) }
    }
}
