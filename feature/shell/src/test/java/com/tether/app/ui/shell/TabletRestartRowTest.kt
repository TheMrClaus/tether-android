package com.tether.app.ui.shell

import android.view.View
import androidx.compose.ui.platform.LocalView
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocusable
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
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
    private val menuOpenAt = mutableMapOf<String, Boolean>()
    private lateinit var state: PhoneShellState
    private var composeHost: View? = null

    private fun show(restart: RestartEngineUi.MenuRow?) {
        state = PhoneShellState(linksOpen = true)
        rule.setContent {
            composeHost = LocalView.current
            ExpandedShellUnderTest(TetherSkin.Studio, state, ExpandedFixtures.idle, restart = restart, onEvent = { events += it; menuOpenAt[it] = state.linksOpen }, onMenuOpen = { events += "menu-open" })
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

    /** The press dismisses the menu, THEN hands over to the confirm panel (workspace-header.tsx:182-201). */
    @Test fun anEnabledRowClosesTheMenuBeforeItOpensThePanel() {
        show(RestartEngineUi.MenuRow(true, ""))
        rule.onNodeWithTag(ShellTags.RestartRow).performClick()
        rule.waitForIdle()
        assertEquals("the menu was already closed when Restart reached the host", false, menuOpenAt["restart"])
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

    // R3 (workspace-header.tsx:184-197): ONE node for the row, in the semantics trees and in the PLATFORM accessibility tree.
    private fun rowNodes(useUnmerged: Boolean) = rule.onAllNodes(hasTestTag(ShellTags.RestartRow) or hasAnyAncestor(hasTestTag(ShellTags.RestartRow)), useUnmergedTree = useUnmerged).fetchSemanticsNodes()

    private fun rowStops(useUnmerged: Boolean) = rowNodes(useUnmerged).filter { it.config.getOrNull(SemanticsProperties.Role) != null }

    /** The platform AccessibilityNodeInfo of every merged-tree node the row exposes (the provider is what TalkBack walks). */
    private fun platformRow(): List<AccessibilityNodeInfo> {
        val provider = composeHost!!.accessibilityNodeProvider
        return rowNodes(false).map { provider.createAccessibilityNodeInfo(it.id)!! }
    }

    @Test fun theRowIsOneAccessibilityNodeThatReadsBothTexts() {
        val line = "Checking whether this session can restart..."
        show(RestartEngineUi.MenuRow(false, line))
        assertEquals("one button-role node in the merged tree", 1, rowStops(false).size)
        assertEquals("one button-role node in the unmerged tree", 1, rowStops(true).size)
        val row = platformRow()
        assertEquals("one platform node for the row: ${row.map { it.text }}", 1, row.size)
        assertTrue("blocked is disabled", !row.single().isEnabled)
        // ta-vm9k: blocked is disabled but NOT out of the focus order (aria-disabled); the press is guarded, not removed.
        val cfg = rule.onNodeWithTag(ShellTags.RestartRow).fetchSemanticsNode().config
        assertEquals(Role.Button, cfg.getOrNull(SemanticsProperties.Role))
        val read = cfg.getOrNull(SemanticsProperties.Text)!!.map { it.text }
        assertEquals("one merged node reads the label and the reason", listOf(RestartEngineUi.RESTART_ROW_LABEL, line), read)
        assertTrue(cfg.getOrNull(SemanticsProperties.Disabled) != null)
    }

    @Test fun anEnabledRowIsOneNodeWithAClickAction() {
        show(RestartEngineUi.MenuRow(true, "No turn or background work running."))
        assertEquals(1, rowStops(true).size)
        val row = platformRow().single()
        assertTrue(row.isEnabled)
        assertTrue(row.actionList.any { it.id == AccessibilityNodeInfo.ACTION_CLICK })
    }

    // ta-vm9k (workspace-header.tsx:187 aria-disabled): a blocked row keeps its keyboard focus stop (disabled, not removed from the order).
    @Test fun aBlockedRowIsFocusableAndItsPlatformNodeIsDisabledWithAGuardedClick() {
        show(RestartEngineUi.MenuRow(false, "Checking whether this session can restart..."))
        rule.onNodeWithTag(ShellTags.RestartRow).assert(isFocusable())
        val node = platformRow().single()
        assertTrue("platform node is disabled", !node.isEnabled)
        assertTrue("platform node is focusable", node.isFocusable)
        rule.onNodeWithTag(ShellTags.RestartRow).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertTrue("OnClick on the blocked row fires no restart: $events", "restart" !in events)
        assertTrue(state.linksOpen)
    }
}
