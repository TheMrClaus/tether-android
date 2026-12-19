package com.tether.app.ui.shell

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.tether.app.ui.statusline.SessionStatusline
import com.tether.app.ui.statusline.TelemetryMetrics
import com.tether.app.ui.statusline.TelemetryWindow
import com.tether.app.ui.theme.TetherSkin
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Crash on tapping the phone session bar's more key (1.6.37/1.6.38): the menu's readouts held the REAL statusline,
 * a BoxWithConstraints (SubcomposeLayout), inside a column sized `IntrinsicSize.Max`, and a SubcomposeLayout refuses
 * intrinsic measurements. The shell fixtures' statusline slot is empty, so no other test composed it in the menu.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-420dpi")
class SessionMenuRealReadoutsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val metrics = TelemetryMetrics(
        contextPercent = 30.0,
        contextTokens = 60_000.0,
        contextWindow = 200_000.0,
        fiveHour = TelemetryWindow(41.0, System.currentTimeMillis() + 125 * 60_000.0),
    )

    private fun realSlots() = PhoneShellSlots(
        drawer = { }, chat = { }, inspector = { },
        // The app's own dial slot (real clock) and statusline slot (MainShell.kt).
        dial = { s -> com.tether.app.ui.statusline.SessionDial(s.startedAt, s.endedAt, active = s.status != "exited") },
        statusline = { SessionStatusline(metrics, null) },
    )

    @Test fun pressingMoreWithARealStatuslineOpensTheMenu() {
        val state = PhoneShellState()
        rule.setContent {
            ShellUnderTest(
                TetherSkin.Studio, state,
                ShellFixtures.idle.copy(startedAt = System.currentTimeMillis() - 600_000),
                slots = realSlots(),
                restart = com.tether.app.protocol.helpers.RestartEngineUi.MenuRow(true, "Checking…"),
            )
        }
        rule.onNodeWithTag(ShellTags.LinksKey).performClick()
        rule.onNodeWithTag(ShellTags.ToolsMenu).assertIsDisplayed()
    }
}
