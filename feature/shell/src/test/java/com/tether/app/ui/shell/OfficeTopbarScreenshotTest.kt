package com.tether.app.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.ui.theme.LocalReducedMotion
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.statusline.screenshots.choiceFor
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.roundToInt

private fun ComposeContentTestRule.snapOffice(wide: Boolean, menuOpen: Boolean, path: String) {
    mainClock.autoAdvance = false
    setContent {
        TetherTheme(choiceFor(TetherSkin.Studio)) {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                val t = LocalTetherTokens.current
                BoxWithConstraints(Modifier.fillMaxSize().background(t.graphite)) {
                    val state = TopbarState(
                        current = TopBarDestination.Office, link = LinkReadout.Connected, wide = wide, workspaceLabel = "office", drawerKey = false,
                        menuOpen = menuOpen, viewportWidth = maxWidth.value.roundToInt(), unseenWarnings = 0, fileBrowserDisabled = false,
                    )
                    val actions = TopbarActions(onOpenDrawer = {}, onLogout = {}, onOpenFiles = {}, onOpenUsage = {}, onOpenUsageAnalytics = {}, onOpenSettings = {}, onNavigate = {}, views = DashboardView.entries.toSet())
                    val fold = androidx.compose.runtime.remember { TopbarFold() }
                    Box(Modifier.fillMaxSize()) {
                        TetherTopbar(actions, state, onToggleMenu = {}, fold = fold)
                        if (menuOpen) TopbarMenu(actions, state, onDismiss = {}, fold = fold)
                    }
                }
            }
        }
    }
    mainClock.advanceTimeBy(600L)
    waitForIdle()
    onRoot().captureRoboImage(path, roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)))
}

/** L8b R2 "menu golden": the phone menu with Office last (topbar.tsx:59-66). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class OfficeTopbarPhoneScreenshotTest {
    @get:Rule val rule = createComposeRule()
    @Test fun menuWithOfficeLast() = rule.snapOffice(false, true, "src/test/screenshots/topbar-office-menu/studio-phone.png")
}

/** L8b judge #2: the wide bar with Office after Files and Accounts (topbar.tsx:386-402). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h800dp-mdpi")
class OfficeTopbarTabletScreenshotTest {
    @get:Rule val rule = createComposeRule()
    @Test fun barWithOfficeAfterAccounts() = rule.snapOffice(true, false, "src/test/screenshots/topbar-office-bar/studio-tablet.png")
}
