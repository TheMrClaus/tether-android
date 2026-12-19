package com.tether.app.ui.settings

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.tether.app.client.ClientIpCopy
import com.tether.app.ui.theme.LocalReducedMotion
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.mode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** S1: the sign-in-limits warning: copy, a 44dp "See how to fix it", the fix by mode, polite status. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class ClientIpWarningBehaviourTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun show(mode: String?, open: Boolean = false) = compose.setContent {
        TetherTheme(TetherSkin.Studio.mode) { Box(Modifier.padding(16.dp)) { ClientIpWarning(mode, open = open) } }
    }

    @Test fun theWarningNamesTheProblemAndTheFixIsClosedUntilAsked() {
        show("nginx")
        compose.onNodeWithText(ClientIpCopy.NO_VISITOR_ADDRESS).assertIsDisplayed()
        compose.onNodeWithTag(ClientIpWarningTags.FixText).assertDoesNotExist()
        compose.onNodeWithTag(ClientIpWarningTags.Fix).performClick()
        compose.onNodeWithTag(ClientIpWarningTags.FixText).assertTextEquals(ClientIpCopy.fix("nginx").replace("`", ""))
        compose.onNodeWithTag(ClientIpWarningTags.Fix).performClick()
        compose.onNodeWithTag(ClientIpWarningTags.FixText).assertDoesNotExist()
    }

    @Test fun seeHowToFixItIsAFortyFourDpTarget() {
        show("custom")
        compose.onNodeWithTag(ClientIpWarningTags.Fix).assertHeightIsAtLeast(44.dp)
    }

    @Test fun openStartsWithTheFixShown() {
        show("cloudflare", open = true)
        compose.onNodeWithTag(ClientIpWarningTags.FixText).assertTextContains(ClientIpCopy.fix("cloudflare"))
    }

    @Test fun theStateIsAnnounced() {
        show("nginx")
        val state = compose.onNodeWithTag(ClientIpWarningTags.Fix).fetchSemanticsNode().config[SemanticsProperties.StateDescription]
        assertEquals("Collapsed", state)
        compose.onNodeWithTag(ClientIpWarningTags.Fix).performClick()
        assertEquals("Expanded", compose.onNodeWithTag(ClientIpWarningTags.Fix).fetchSemanticsNode().config[SemanticsProperties.StateDescription])
    }
}


enum class ClientIpWarningShot(val id: String, val open: Boolean) {
    Closed("client-ip-warning", false),
    Open("client-ip-warning-open", true),
}

/** Goldens of the warning, phone width, both skins: collapsed, and with the fix open (nginx: the code span). */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class ClientIpWarningScreenshotTest(private val shot: ClientIpWarningShot, private val skin: TetherSkin) {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun warning() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            TetherTheme(skin.mode) {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    Box(Modifier.padding(16.dp)) { ClientIpWarning("nginx", open = shot.open) }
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
        fun params(): List<Array<Any>> = ClientIpWarningShot.entries.flatMap { s -> TetherSkin.entries.map { arrayOf<Any>(s, it) } }
    }
}
