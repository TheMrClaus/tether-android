package com.tether.app.ui.shell

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.tether.app.protocol.helpers.RestartEngineUi
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ta-ajzc (workspace-header.tsx:182-201): the tablet header's "Session links" menu carries the Restart engine row the phone
 * `⋯` menu and the drawer row already had. Enabled it closes the menu and opens the chat's confirm panel; blocked it stays
 * focusable, shows the line and does nothing; no row without a [RestartEngineUi.MenuRow] (the server-version gate lives in
 * the host, which passes null below v158).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h800dp-mdpi")
class TabletRestartRowTest {
    @get:Rule val rule = createComposeRule()

    private val events = mutableListOf<String>()
    private lateinit var state: PhoneShellState

    private fun show(restart: RestartEngineUi.MenuRow?) {
        state = PhoneShellState(linksOpen = true)
        rule.setContent {
            ExpandedShellUnderTest(TetherSkin.Studio, state, ExpandedFixtures.idle, restart = restart, onEvent = { events += it }, onMenuOpen = { events += "menu-open" })
        }
        rule.waitForIdle()
    }

    @Test fun anEnabledRowOpensThePanelAndClosesTheMenu() {
        show(RestartEngineUi.MenuRow(true, ""))
        rule.onNodeWithTag(ShellTags.RestartRow).assertIsEnabled().performClick()
        rule.waitForIdle()
        assertTrue("the host opens the confirm panel: $events", "restart" in events)
        assertTrue("the menu closes first", !state.linksOpen)
    }

    @Test fun aBlockedRowShowsItsLineStaysAndDoesNothing() {
        show(RestartEngineUi.MenuRow(false, "Checking whether this session can restart..."))
        rule.onNodeWithTag(ShellTags.RestartReason, useUnmergedTree = true).assertExists()
        rule.onNodeWithTag(ShellTags.RestartRow).assertIsNotEnabled().performClick()
        rule.waitForIdle()
        assertTrue("restart" !in events)
        assertTrue(state.linksOpen)
    }

    /** globals.css:11140 `.workspace-handover-row + .workspace-handover-reason { padding-top: 4px }`; the line sits outside the button (hover/focus are the button's only). */
    @Test fun theReasonLineSitsFourDpBelowTheButtonOutsideIt() {
        show(RestartEngineUi.MenuRow(true, "No turn or background work running."))
        val button = rule.onNodeWithTag(ShellTags.RestartButton, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val line = rule.onNodeWithTag(ShellTags.RestartReason, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertEquals(4f, line.top - button.bottom, 0.5f)
        assertEquals(44f, button.height, 0.5f)
    }

    @Test fun noMenuRowDrawsNoRow() {
        show(null)
        assertEquals(0, rule.onAllNodesWithTag(ShellTags.RestartRow).fetchSemanticsNodes().size)
    }

    @Test fun openingTheMenuRunsTheDryRunCheckOnce() {
        show(RestartEngineUi.MenuRow(true, ""))
        assertEquals(1, events.count { it == "menu-open" })
    }
}
