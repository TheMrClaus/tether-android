package com.tether.app.ui.shell

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.client.Handover
import com.tether.app.ui.theme.TetherSkin
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ta-p6q7 goldens (workspace-header.tsx:249-261): the tablet header with no End session key, closed and with the "Session links"
 * menu open (End session its last row, below Hand over), at the web's two tablet viewports; the web captures are
 * `captures/tablet-hdr/web/header-{closed,popover}-{1024x768,1280x800}.png`.
 */
private fun TabletHeaderShot.session() = ExpandedFixtures.idle.copy(name = "Approval fixture", status = status)

enum class TabletHeaderShot(val id: String, val open: Boolean, val status: String) {
    Closed("tablet-header-closed", false, "ready"),
    Open("tablet-header-menu-open", true, "ready"),
    OpenExited("tablet-header-menu-exited", true, "exited"),
}

abstract class TabletHeaderMenuBase(private val shot: TabletHeaderShot, private val tag: String) {
    @get:Rule val rule = createComposeRule()

    @Test fun shot() {
        rule.mainClock.autoAdvance = false
        rule.setContent { ExpandedShellUnderTest(TetherSkin.Studio, PhoneShellState(linksOpen = shot.open), shot.session(), PanelStore(PanelPrefs()), handover = Handover.MenuState.Enabled) }
        rule.mainClock.advanceTimeBy(600)
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(
            "src/test/screenshots/${shot.id}/$tag.png",
            roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)),
        )
    }
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h800dp-mdpi")
class TabletHeaderMenu1280ScreenshotTest(shot: TabletHeaderShot) : TabletHeaderMenuBase(shot, "studio-1280x800") {
    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = TabletHeaderShot.entries.map { arrayOf<Any>(it) }
    }
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w1024dp-h768dp-mdpi")
class TabletHeaderMenu1024ScreenshotTest(shot: TabletHeaderShot) : TabletHeaderMenuBase(shot, "studio-1024x768") {
    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = TabletHeaderShot.entries.map { arrayOf<Any>(it) }
    }
}
