package com.tether.app.ui.sidebar

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.requestFocus
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureScreenRoboImage
import androidx.compose.ui.unit.dp
import com.tether.app.ui.components.TetherLayoutClass
import com.tether.app.ui.theme.TetherSkin
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * W53 (ta-hkk7.8): the tablet rail's new goldens, both Studio skins: the row model's badges at the default 272 rail (the badge
 * stacks under the meta line there), the row menu hanging off the rail's edge, and the same badges at twice the text. All at 1280 dp.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h800dp-mdpi")
class TabletRailRowScreenshotTest(private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    private fun snap(shot: RowShot, name: String) = rule.snapContent(skin, name, "tablet") {
        SidebarUnderTest(skin, rowState(shot), TetherLayoutClass.Expanded, rowSeed(shot), SidebarActions(onCollapse = {}))
    }

    @Test fun badges() = snap(RowShot.Badges, "sidebar-badges")
    @Test fun rowMenu() = snap(RowShot.RowMenu, "sidebar-row-menu")

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = listOf(TetherSkin.StudioDark, TetherSkin.Studio).map { arrayOf<Any>(it) }
    }
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h800dp-mdpi", fontScale = 2.0f)
class TabletRailBadgesFont2ScreenshotTest(private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun badges() = rule.snapContent(skin, "sidebar-badges-font-2.0x", "tablet") {
        SidebarUnderTest(skin, rowState(RowShot.Badges), TetherLayoutClass.Expanded, rowSeed(RowShot.Badges), SidebarActions(onCollapse = {}))
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = listOf(TetherSkin.StudioDark, TetherSkin.Studio).map { arrayOf<Any>(it) }
    }
}

/** A window of 1440 dp or more: the shell gives the rail 320 dp, and the long "Scheduled actions" label shows (no kbd chip on a touch rail). */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w1440dp-h900dp-mdpi")
class SidebarRail320ScreenshotTest(private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun rail() = rule.snapContent(skin, "sidebar-rail-320", "tablet") {
        SidebarUnderTest(skin, sidebarState(SidebarShot.Drawer), TetherLayoutClass.Expanded, sidebarSeed(SidebarShot.Drawer), SidebarActions(onCollapse = {}), railWidth = 320.dp)
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = listOf(TetherSkin.StudioDark, TetherSkin.Studio).map { arrayOf<Any>(it) }
    }
}

/** ta-5a1w: a rail widened to 22 rem (360 dp) draws the `<kbd>N</kbd>` chip on New session (studio.css:1590). */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w1440dp-h900dp-mdpi")
class SidebarRail360KbdScreenshotTest(private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun rail() = rule.snapContent(skin, "sidebar-rail-360-kbd", "tablet") {
        SidebarUnderTest(skin, sidebarState(SidebarShot.Drawer), TetherLayoutClass.Expanded, sidebarSeed(SidebarShot.Drawer), SidebarActions(onCollapse = {}), railWidth = 360.dp)
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = listOf(TetherSkin.StudioDark, TetherSkin.Studio).map { arrayOf<Any>(it) }
    }
}

/** keys design B3: a pinned workspace's `<kbd>1</kbd>` cap (studio.css:1656-1659) while the pointer is over its header (here the star). */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w1440dp-h900dp-mdpi")
class SidebarRailDigitScreenshotTest(private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun rail() {
        rule.mainClock.autoAdvance = false
        rule.setContent { SidebarUnderTest(skin, sidebarState(SidebarShot.Groups), TetherLayoutClass.Expanded, sidebarSeed(SidebarShot.Groups), SidebarActions(onCollapse = {}), railWidth = 360.dp) }
        rule.onNodeWithContentDescription("Unpin parity-app").performMouseInput { moveTo(center) }
        rule.mainClock.advanceTimeBy(600L)
        rule.waitForIdle()
        captureScreenRoboImage(
            "src/test/screenshots/sidebar-rail-kbd-digit/${skin.id}-tablet.png",
            roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)),
        )
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = listOf(TetherSkin.StudioDark, TetherSkin.Studio).map { arrayOf<Any>(it) }
    }
}

/** ta-d5h9 R2 (studio.css:1574): keyboard focus on the rail's pinned star draws the 2px violet ring at -2px. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w1440dp-h900dp-mdpi")
class SidebarRailFocusScreenshotTest(private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun rail() {
        var input: androidx.compose.ui.input.InputModeManager? = null
        rule.setContent {
            input = androidx.compose.ui.platform.LocalInputModeManager.current
            SidebarUnderTest(skin, sidebarState(SidebarShot.Groups), TetherLayoutClass.Expanded, sidebarSeed(SidebarShot.Groups), SidebarActions(onCollapse = {}), railWidth = 360.dp)
        }
        rule.runOnIdle { input!!.requestInputMode(androidx.compose.ui.input.InputMode.Keyboard) }
        rule.onNodeWithContentDescription("Unpin parity-app").requestFocus()
        rule.waitForIdle()
        captureScreenRoboImage(
            "src/test/screenshots/sidebar-rail-focus-star/${skin.id}-tablet.png",
            roborazziOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f).let { RoborazziOptions(compareOptions = it) },
        )
    }

    /** ta-dd0j: keyboard focus on the header toggle = the 2px violet ring at -2px (studio.css:1647 at v0.2.39, radius per :1718). */
    @Test fun toggle() {
        var input: androidx.compose.ui.input.InputModeManager? = null
        rule.setContent {
            input = androidx.compose.ui.platform.LocalInputModeManager.current
            SidebarUnderTest(skin, sidebarState(SidebarShot.Groups), TetherLayoutClass.Expanded, sidebarSeed(SidebarShot.Groups), SidebarActions(onCollapse = {}), railWidth = 360.dp)
        }
        rule.runOnIdle { input!!.requestInputMode(androidx.compose.ui.input.InputMode.Keyboard) }
        rule.onNode(androidx.compose.ui.test.hasClickAction() and androidx.compose.ui.test.hasAnyDescendant(androidx.compose.ui.test.hasTestTag(SidebarTags.workspaceCount(SidebarFixtures.APP))), useUnmergedTree = true).requestFocus()
        rule.waitForIdle()
        captureScreenRoboImage(
            "src/test/screenshots/sidebar-rail-focus-toggle/${skin.id}-tablet.png",
            roborazziOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f).let { RoborazziOptions(compareOptions = it) },
        )
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = listOf(TetherSkin.StudioDark, TetherSkin.Studio).map { arrayOf<Any>(it) }
    }
}
