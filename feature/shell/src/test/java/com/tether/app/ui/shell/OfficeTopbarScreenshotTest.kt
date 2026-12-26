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
import com.tether.app.ui.office.toCssHex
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
    @get:Rule(order = -2) val officeOn = OfficeOn()
    @get:Rule val rule = createComposeRule()
    @Test fun menuWithOfficeLast() = rule.snapOffice(false, true, "src/test/screenshots/topbar-office-menu/studio-phone.png")
}

/** L8b judge #2: the wide bar with Office after Files and Accounts (topbar.tsx:386-402). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h800dp-mdpi")
class OfficeTopbarTabletScreenshotTest {
    @get:Rule(order = -2) val officeOn = OfficeOn()
    @get:Rule val rule = createComposeRule()
    @Test fun barWithOfficeAfterAccounts() = rule.snapOffice(true, false, "src/test/screenshots/topbar-office-bar/studio-tablet.png")
}

/**
 * L8b-ui judge #1 (owner ruling 12-19 Q2): the phone Office layout at every width. The Expanded shell (w1280dp) with Office current and the office-whole scene
 * drawn in the content area under the wide bar.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h800dp-mdpi")
class OfficeWideShellScreenshotTest {
    @get:Rule(order = -2) val officeOn = OfficeOn()
    @get:Rule val rule = createComposeRule()

    @Test fun theWholeOfficeInsideTheExpandedShell() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val art = (com.tether.app.ui.office.loadOfficeArt(ctx) as com.tether.app.ui.office.OfficeArtLoad.Ready).art
        val now = 1_800_000_000_000.0
        val providers = listOf(
            com.tether.app.ui.office.OfficeProvider("claude", "Claude Code", true), com.tether.app.ui.office.OfficeProvider("codex", "Codex", true),
            com.tether.app.ui.office.OfficeProvider("pi", "Pi", true), com.tether.app.ui.office.OfficeProvider("dsh", "DeepSeek Harness", true),
            com.tether.app.ui.office.OfficeProvider("antigravity", "Antigravity", true),
        )
        fun sub(id: String, status: String = "running") = com.tether.app.protocol.office.OfficeCardSubagent(id, "spawned", "Agent $id", status, "working", "claude", now - 30_000.0)
        val subs = listOf(sub("s1"), sub("s2"), sub("s3", "done"))
        val card = com.tether.app.protocol.office.OfficeCard(
            sessionId = "c1", title = "Lead c1", provider = "claude", status = "running", statusSince = now - 60_000.0, turnStartedAt = now - 60_000.0, startedAt = now - 60_000.0,
            lastActivityAt = now - 60_000.0, attention = null, pending = emptyList(), workspace = com.tether.app.protocol.office.OfficeCardWorkspace("/work/app", "app"),
            subagents = subs, subagentsRunning = 2,
        )
        val skin = TetherSkin.Studio
        val scene = com.tether.app.ui.office.OfficeSceneModel().build(
            com.tether.app.ui.office.OfficeSceneInput(
                listOf(card), 1, providers.mapIndexed { i, p -> com.tether.app.protocol.office.OfficeCatalogEntry(p.id, p.label, null, i.toDouble()) }, providers, emptyList(),
                "view=office", skin.isDark, now, skin.tokens.sceneDim.toCssHex(), com.tether.app.protocol.office.OfficeCollator { a, b -> a.compareTo(b, ignoreCase = true) },
            ),
            art.sprites.set,
        )
        rule.mainClock.autoAdvance = false
        rule.setContent {
            TetherTheme(choiceFor(skin)) {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    val t = LocalTetherTokens.current
                    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().background(t.graphite)) {
                        val state = TopbarState(
                            current = TopBarDestination.Office, link = LinkReadout.Connected, wide = true, workspaceLabel = "office", drawerKey = false,
                            menuOpen = false, viewportWidth = maxWidth.value.roundToInt(), unseenWarnings = 0, fileBrowserDisabled = false,
                        )
                        val actions = TopbarActions(onOpenDrawer = {}, onLogout = {}, onOpenFiles = {}, onOpenUsage = {}, onOpenUsageAnalytics = {}, onOpenSettings = {}, onNavigate = {}, views = DashboardView.entries.toSet())
                        androidx.compose.foundation.layout.Column(Modifier.fillMaxSize()) {
                            TetherTopbar(actions, state, onToggleMenu = {}, fold = androidx.compose.runtime.remember { TopbarFold() })
                            Box(Modifier.weight(1f)) { com.tether.app.ui.office.OfficeScreen(null, false, scene, art, false, {}) }
                        }
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(600L)
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("src/test/screenshots/office-expanded-shell/studio-tablet.png", roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)))
    }
}
