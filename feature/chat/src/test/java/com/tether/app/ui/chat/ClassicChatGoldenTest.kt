package com.tether.app.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.VisualStyle
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/** ta-hcps: the phone's session settings sheet with Liquid Glass off (web v0.2.40 `data-visual-style="classic"`). */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-420dpi")
class ClassicSessionSettingsGoldenTest(private val skin: TetherSkin) {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun classicSessionSettings() {
        rule.mainClock.autoAdvance = false
        var seen: VisualStyle? = null
        rule.setContent {
            ComposerHost(skin, style = VisualStyle.Classic, probe = { seen = LocalTetherTokens.current.style }) {
                Composer(
                    session = SessionControlFixtures.claude,
                    projection = ComposerFixtures.idle.projection,
                    controls = SessionControlFixtures.claudeControls,
                    serverNow = { ComposerFixtures.BUSY_NOW },
                    onSend = { _, _ -> true },
                    onInterrupt = { com.tether.app.client.InterruptResult.Sent },
                    onQueueEdit = { _, _ -> },
                    onQueueRemove = {},
                    onRequestControls = {},
                    liveness = ComposerLiveness.Live,
                    controlActions = SessionControlFixtures.Recorder().actions(),
                )
            }
        }
        fun step() {
            rule.mainClock.advanceTimeBy(16); rule.waitForIdle()
            rule.mainClock.advanceTimeBy(300); rule.waitForIdle()
        }
        step()
        rule.onNodeWithTag("session-settings-trigger").performClick(); step()
        assertEquals(VisualStyle.Classic, seen)
        captureScreenRoboImage("src/test/screenshots/classic-session-settings/${skin.id}-phone.png", roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)))
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = listOf(TetherSkin.Studio, TetherSkin.StudioDark).map { arrayOf<Any>(it) }
    }
}

/** ta-hcps: the stop-programs sheet with Liquid Glass off (studio light). */
@RunWith(org.robolectric.RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-420dpi")
class ClassicStopProgramsGoldenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun classicStopPrograms() {
        rule.mainClock.autoAdvance = false
        var seen: VisualStyle? = null
        rule.setContent {
            ComposerHost(TetherSkin.Studio, style = VisualStyle.Classic, probe = { seen = LocalTetherTokens.current.style }) {
                StopProgramsSheet(
                    view = StopProgramsFixtures.view(StopProgramsShot.List),
                    name = StopProgramsFixtures.NAME,
                    restartAvailable = true,
                    identity = "s1" to 1,
                    now = StopProgramsFixtures.NOW,
                    onCommit = {},
                    onCheck = {},
                    onClose = {},
                )
            }
        }
        rule.mainClock.advanceTimeBy(16); rule.waitForIdle()
        rule.mainClock.advanceTimeBy(700); rule.waitForIdle()
        assertEquals(VisualStyle.Classic, seen)
        captureScreenRoboImage("src/test/screenshots/classic-stop-programs/studio-phone.png", roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)))
    }
}

/** L15: the composer's waiting lines and the approval card's grant boxes with Liquid Glass off. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-420dpi")
class ClassicConsentGoldenTest(private val skin: TetherSkin) {
    @get:Rule val rule = androidx.compose.ui.test.junit4.createComposeRule()

    @Test fun waitingApproval() = rule.snapComposer(ComposerShot.WaitingApproval, skin, "classic-composer-waiting-approval", "phone", style = VisualStyle.Classic)
    @Test fun waitingQuestion() = rule.snapComposer(ComposerShot.WaitingQuestion, skin, "classic-composer-waiting-question", "phone", style = VisualStyle.Classic)
    @Test fun grants() = rule.snapApproval(ApprovalShot.Grants, skin, "classic-approval-grants", "phone", WellHeightPhone, style = VisualStyle.Classic)

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = listOf(TetherSkin.Studio, TetherSkin.StudioDark).map { arrayOf<Any>(it) }
    }
}
