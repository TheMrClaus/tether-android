package com.tether.app.ui.shell

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.ui.theme.TetherSkin
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ta-7njx (W23, L4 ruling B2) as amended by W8-AND0: the expanded header's yield above text scale 1.0, on the approval
 * session ("Needs you"), Studio. Four cells; in each the status pill is whole and uncovered, because the dial leaves the
 * bar first: 768 @ 1.3 (S1 Telemetry wordless, dial off), 768 @ 2.0 (S3 End session wordless, dial off, the name back),
 * 845 @ 2.0 (S2 Pin in the "Session links" menu, dial off) and 768 @ 2.0 with the rail at its 307 dp ceiling (a stored 480
 * dp, clamped to min(30rem, 40vw); S3, dial off). 846 and 900 are behaviour cases in [HeaderActionReachTest] only.
 */
@RunWith(RobolectricTestRunner::class)
class ExpandedHeaderYieldScreenshotTest {
    @get:Rule val rule = createComposeRule()

    private val approval = ExpandedFixtures.idle.copy(name = "Approval fixture", status = "waiting")

    private fun snap(name: String, panels: PanelPrefs = PanelPrefs()) {
        rule.mainClock.autoAdvance = false
        rule.setContent { ExpandedShellUnderTest(TetherSkin.Studio, PhoneShellState(), approval, PanelStore(panels)) }
        rule.mainClock.advanceTimeBy(600L)
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(
            "src/test/screenshots/shell-expanded-header-c3/$name.png",
            roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)),
        )
    }

    @Test @Config(qualifiers = "w768dp-h1024dp-mdpi", fontScale = 1.3f)
    fun s1DialOffAt768Font1_3() = snap("studio-w768-font-1.3x")

    @Test @Config(qualifiers = "w768dp-h1024dp-mdpi", fontScale = 2.0f)
    fun s3DialOffAt768Font2() = snap("studio-w768-font-2.0x")

    @Test @Config(qualifiers = "w845dp-h1024dp-mdpi", fontScale = 2.0f)
    fun s2DialOffAt845Font2() = snap("studio-w845-font-2.0x")

    @Test @Config(qualifiers = "w768dp-h1024dp-mdpi", fontScale = 2.0f)
    fun s3DialOffAt768Font2WithTheRailAtItsCeiling() = snap("studio-w768-font-2.0x-rail307", PanelPrefs(sidebarWidth = 480))
}
