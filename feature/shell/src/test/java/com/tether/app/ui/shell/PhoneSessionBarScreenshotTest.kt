package com.tether.app.ui.shell

import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.client.Handover
import com.tether.app.protocol.model.SessionMetrics
import com.tether.app.ui.statusline.ContextGauge
import com.tether.app.ui.theme.TetherSkin
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * L1a goldens at the web's phone width (390x844): the ONE 54px session bar (D1-01, D1-31 a real 45% reading in the gauge pill),
 * its `⋯` menu (D1-02, 07-topbar-menu.png), the link problem pill, and the no-session bar (D1-05..07, 02-home-empty.png).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-420dpi")
class PhoneSessionBarScreenshotTest {
    @get:Rule val rule = createComposeRule()

    private val needsYou = ShellFixtures.idle.copy(
        name = "alpha",
        status = "waiting",
        cwd = "/srv/ws/l0-ov",
        resumeCommand = "claude --resume ZneD77FMPxwo1g",
        metrics = SessionMetrics(gitBranch = "main"),
    )

    private fun slots() = placeholderSlots().let { base ->
        PhoneShellSlots(
            drawer = base.drawer,
            chat = base.chat,
            inspector = base.inspector,
            dial = base.dial,
            gauge = { host -> ContextGauge(com.tether.app.ui.statusline.TelemetryMetrics(contextPercent = 45.0), pressed = host.open, onClick = host.onToggle, pill = true) },
        )
    }

    private fun snap(name: String, state: PhoneShellState = PhoneShellState(), session: com.tether.app.protocol.model.AgentSession? = needsYou, link: LinkReadout = LinkReadout.Connected, warnings: Int = 0, handover: Handover.MenuState? = null, restart: com.tether.app.protocol.helpers.RestartEngineUi.MenuRow? = null) {
        rule.mainClock.autoAdvance = false
        rule.setContent { ShellUnderTest(TetherSkin.Studio, state, session, slots = slots(), link = link, unseenWarnings = warnings, handover = handover, restart = restart) }
        rule.mainClock.advanceTimeBy(600)
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(
            "src/test/screenshots/$name/studio-phone.png",
            roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)),
        )
    }

    @Test fun sessionBar() = snap("session-bar")
    @Test fun sessionBarMenu() {
        // ta-6qoy: started 4 s before the dial's fixed clock (an epoch-0 start read 497244:00:00).
        snap("session-bar-menu", PhoneShellState(menuOpen = true), session = needsYou.copy(startedAt = ExpandedFixtures.Now - 4_000), warnings = 3,
            handover = Handover.MenuState.Enabled, restart = com.tether.app.protocol.helpers.RestartEngineUi.MenuRow(true, "Stops 2 background tasks."))
        rule.onNodeWithContentDescription("Session elapsed time 00:00:04").assertExists()
    }
    @Test fun sessionBarLinkProblem() = snap("session-bar-link-problem", link = LinkReadout.Reconnecting)
    @Test fun noSessionBar() = snap("session-bar-none", session = null, warnings = 3)
}
