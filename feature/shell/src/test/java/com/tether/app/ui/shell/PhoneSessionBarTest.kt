package com.tether.app.ui.shell

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.tether.app.client.Handover
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * L1a (D1-01, D1-02, D1-05..07, D1-31): the phone's ONE session bar and its `⋯` menu
 * (topbar.tsx:186-531, tests/slim-chrome.spec.ts), and the no-session bar's "+ New".
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-420dpi")
class PhoneSessionBarTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val events = mutableListOf<String>()

    private fun show(
        session: com.tether.app.protocol.model.AgentSession? = ShellFixtures.idle,
        link: LinkReadout = LinkReadout.Connected,
        handover: Handover.MenuState? = null,
        state: PhoneShellState = PhoneShellState(),
    ) {
        rule.setContent { ShellUnderTest(TetherSkin.Studio, state, session, link = link, handover = handover, onEvent = { events += it }) }
    }

    @Test fun oneBarCarriesTheTitleAndTheStatusLineAndNoSecondHeader() {
        show()
        rule.onNodeWithTag(ShellTags.WorkspaceHeader).assertDoesNotExist()
        rule.onNodeWithTag(ShellTags.StatusPill).assertDoesNotExist()
        rule.onNodeWithTag(ShellTags.SessionBar).assertIsDisplayed()
        rule.onNodeWithTag(ShellTags.SessionTitle).assertIsDisplayed()
        // "Ready · parity-app": the dot, the word, then " · workspace".
        rule.onNodeWithTag(ShellTags.SessionStatusLine).assertIsDisplayed()
        rule.onNodeWithText("Ready").assertExists()
        // The bar is the web's 54px row (topbar.module.css 3.375rem) plus the status bar inset (none here).
        assertEquals(54f, rule.onNodeWithTag(ShellTags.Topbar).getBoundsInRoot().let { (it.bottom - it.top).value }, 0.6f)
    }

    @Test fun noGearOnTheBarAndTheHealthyLinkPillIsHidden() {
        show()
        rule.onNodeWithTag(ShellTags.SettingsKey).assertDoesNotExist()
        rule.onNodeWithTag(ShellTags.ConnectionReadout).assertDoesNotExist()
    }

    @Test fun aLinkProblemShowsThePill() {
        show(link = LinkReadout.Reconnecting)
        rule.onNodeWithTag(ShellTags.ConnectionReadout).assertIsDisplayed()
    }

    /** D1-07 (topbar.module.css 578-588): at 390dp (below 26rem) the pill is the shield icon only, the word is not drawn. */
    @Test fun belowTwentySixRemTheLinkWordIsNotDrawn() {
        show(link = LinkReadout.Reconnecting)
        val w = rule.onNodeWithTag(ShellTags.ConnectionReadout).getBoundsInRoot().let { (it.right - it.left).value }
        assertTrue("icon-only pill (no word): $w", w < 40f)
    }

    @Test fun theGaugeIsAPillThatOpensTheTelemetrySheet() {
        val state = PhoneShellState()
        show(state = state)
        rule.onNodeWithTag(ShellTags.TelemetryHandle).performClick()
        assertTrue(state.telemetryOpen)
    }

    @Test fun theOneMenuHoldsSessionRowsThenNavigationThenTools() {
        show()
        rule.onNodeWithTag(ShellTags.LinksKey).performClick()
        rule.onNodeWithTag(ShellTags.ToolsMenu).assertIsDisplayed()
        // The web's order, top to bottom (dashboard.tsx:2370-2390, topbar.tsx:466-531).
        val tags = listOf(
            ShellTags.RenameKey, ShellTags.PinKey, "${ShellTags.SessionMenuAction}:copy-path", "${ShellTags.SessionMenuAction}:copy-id",
            ShellTags.EndSessionKey, ShellTags.menuNav(TopBarDestination.Overview), ShellTags.SettingsKey, ShellTags.MenuFiles,
            ShellTags.MenuAccounts, ShellTags.LogKey, ShellTags.LockKey,
        )
        // Every row is composed (the menu scrolls), so their layout positions give the order.
        val ordered = tags.map { rule.onNodeWithTag(it).fetchSemanticsNode().positionInRoot.y }
        assertEquals(ordered.sorted(), ordered)
    }

    @Test fun sessionRowsActAndTheCopyRowsKeepTheMenuOpen() {
        val state = PhoneShellState()
        show(state = state)
        rule.onNodeWithTag(ShellTags.LinksKey).performClick()
        rule.onNodeWithTag("${ShellTags.SessionMenuAction}:copy-id").performClick()
        assertTrue("a copy row leaves the menu open", state.menuOpen)
        rule.onNodeWithTag(ShellTags.PinKey).performClick()
        assertTrue("Pin closes it", !state.menuOpen)
        rule.onNodeWithTag(ShellTags.LinksKey).performClick()
        rule.onNodeWithTag(ShellTags.RenameKey).performClick()
        rule.onNodeWithTag(ShellTags.LinksKey).performClick()
        rule.onNodeWithTag(ShellTags.EndSessionKey).performScrollTo().performClick()
        assertEquals(listOf("copyId", "pin", "rename", "end"), events)
    }

    @Test fun endSessionIsUnavailableOnAnEndedSession() {
        show(session = ShellFixtures.idle.copy(status = "exited"))
        rule.onNodeWithTag(ShellTags.LinksKey).performClick()
        rule.onNodeWithTag(ShellTags.EndSessionKey).performClick()
        assertTrue("an ended session cannot be ended", "end" !in events)
    }

    @Test fun noSessionBarHasTheNewKeyBrandAndGear() {
        show(session = null)
        rule.onNodeWithTag(ShellTags.NewSession).assertIsDisplayed().performClick()
        assertEquals(listOf("new"), events)
        rule.onNodeWithTag(ShellTags.Brand).assertIsDisplayed()
        rule.onNodeWithTag(ShellTags.SettingsKey).assertIsDisplayed()
        rule.onNodeWithTag(ShellTags.SessionBar).assertDoesNotExist()
    }

    /** Owner 12-19: the Browser row (the band's old chip) sits in the session menu and flips the shared pane flag. */
    @Test fun browserRowTogglesThePane() {
        val control = com.tether.app.ui.chat.BrowserPaneControl()
        val rows = sessionMenuRows(
            ShellFixtures.idle, WorkspaceHeaderActions({}, {}, {}, {}, {}),
            copiedPath = false, copiedTetherId = false, copiedResumeCommand = false,
            onToggleBrowser = { control.open = !control.open },
        )
        val row = rows.single { it.label == "Browser" }
        assertEquals(com.tether.app.ui.icons.TetherIcons.AppWindow, row.icon)
        row.onPress(); assertTrue(control.open)
        row.onPress(); assertEquals(false, control.open)
        assertTrue(sessionMenuRows(ShellFixtures.idle, WorkspaceHeaderActions({}, {}, {}, {}, {}), false, false, false).none { it.label == "Browser" })
    }

    @Test fun menuRowsFollowTheWebsOrderAndLabels() {
        val s = ShellFixtures.idle.copy(resumeCommand = "claude --resume x")
        fun labels(h: Handover.MenuState?, session: com.tether.app.protocol.model.AgentSession = s, copied: Boolean = false) = sessionMenuRows(
            session,
            WorkspaceHeaderActions({}, {}, {}, {}, {}, handover = h),
            copiedPath = copied, copiedTetherId = false, copiedResumeCommand = false,
        ).map { it.label }
        assertEquals(
            listOf("Rename session", "Pin session", "Copy working directory", "Copy resume command", "Copy Tether id", "Hand over to a new session", "End session"),
            labels(Handover.MenuState.Enabled),
        )
        // No server-built command: no resume row; Hidden handover: no row; pinned reads Unpin; a copy swaps its label.
        assertEquals(
            listOf("Rename session", "Unpin session", "Copied working directory", "Copy Tether id", "End session"),
            labels(Handover.MenuState.Hidden, s.copy(resumeCommand = null, pinned = true), copied = true),
        )
        assertEquals("Stop handover", labels(Handover.MenuState.Stop("Waiting")).let { it[it.size - 2] })
        val blocked = sessionMenuRows(s, WorkspaceHeaderActions({}, {}, {}, {}, {}, handover = Handover.MenuState.Blocked("Why not")), false, false, false)
        val row = blocked.first { it.key == "handover" }
        assertTrue(!row.enabled)
        assertEquals("Why not", row.hint)
    }

    /** GH #287 (dashboard.tsx:2378): "Restart engine…" sits between Copy Tether id and Hand over; no row without a MenuRow; disabled carries the line. */
    @Test fun restartRowSitsBetweenCopyIdAndHandover() {
        val s = ShellFixtures.idle
        var opened = 0
        fun rows(restart: com.tether.app.protocol.helpers.RestartEngineUi.MenuRow?) = sessionMenuRows(
            s, WorkspaceHeaderActions({}, {}, {}, {}, {}, handover = Handover.MenuState.Enabled, restart = restart, onRestartEngine = { opened++ }),
            false, false, false,
        )
        assertEquals(
            listOf("Rename session", "Pin session", "Copy working directory", "Copy Tether id", "Restart engine…", "Hand over to a new session", "End session"),
            rows(com.tether.app.protocol.helpers.RestartEngineUi.MenuRow(true, "")).map { it.label },
        )
        assertTrue(rows(null).none { it.key == "restart" })
        val off = rows(com.tether.app.protocol.helpers.RestartEngineUi.MenuRow(false, "Checking…")).first { it.key == "restart" }
        assertTrue(!off.enabled)
        assertEquals("Checking…", off.hint)
        rows(com.tether.app.protocol.helpers.RestartEngineUi.MenuRow(true, "")).first { it.key == "restart" }.onPress()
        assertEquals(1, opened)
    }
}

/** D1-07: from 26rem (416dp) the word shows beside the icon. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w416dp-h844dp-420dpi")
class PhoneSessionBarLinkWordTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun fromTwentySixRemTheLinkWordIsDrawn() {
        rule.setContent { ShellUnderTest(TetherSkin.Studio, PhoneShellState(), ShellFixtures.idle, link = LinkReadout.Reconnecting) }
        // The word's own semantics are cleared (the pill's description carries it), so the drawn word shows as the pill's width.
        val w = rule.onNodeWithTag(ShellTags.ConnectionReadout).getBoundsInRoot().let { (it.right - it.left).value }
        assertTrue("the pill is wider than the icon-only 36dp key: $w", w > 60f)
    }
}
