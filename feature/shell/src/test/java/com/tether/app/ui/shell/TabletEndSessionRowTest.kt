package com.tether.app.ui.shell

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.tether.app.client.Handover
import com.tether.app.protocol.helpers.RestartEngineUi
import com.tether.app.protocol.model.AgentSession
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ta-p6q7 (workspace-header.tsx:249-261, P3B-1): on the expanded shell End session is the "Session links" menu's LAST row at
 * every width, never a key on the bar. Exited it is the web's `disabled` button; a press dismisses the menu, then ends.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h800dp-mdpi")
class TabletEndSessionRowTest {
    @get:Rule val rule = createComposeRule()
    private val events = mutableListOf<String>()
    /** Whether the links menu was still open at the instant each event reached the host (the order check). */
    private val menuOpenAt = mutableMapOf<String, Boolean>()
    private lateinit var state: PhoneShellState

    private fun show(open: Boolean, session: AgentSession = ExpandedFixtures.idle, restart: Boolean = false, handover: Boolean = false) {
        state = PhoneShellState(linksOpen = open)
        rule.setContent {
            ExpandedShellUnderTest(
                TetherSkin.Studio, state, session,
                restart = if (restart) RestartEngineUi.MenuRow(true, "No turn or background work running.") else null,
                handover = if (handover) Handover.MenuState.Enabled else null,
                onEvent = { events += it; menuOpenAt[it] = state.linksOpen },
            )
        }
        rule.waitForIdle()
    }

    private fun count() = rule.onAllNodesWithTag(ShellTags.EndSessionKey).fetchSemanticsNodes().size

    @Test fun theBarCarriesNoEndSessionKey() {
        show(open = false)
        assertEquals("closed menu: no End session anywhere", 0, count())
    }

    @Test fun theMenuHasOneEndSessionRowAndItIsTheLast() {
        show(open = true, restart = true, handover = true)
        assertEquals(1, count())
        val end = rule.onNodeWithTag(ShellTags.EndSessionKey).performScrollTo().fetchSemanticsNode().boundsInRoot
        for (tag in listOf(ShellTags.PinKey, ShellTags.RestartRow, ShellTags.HandoverRow)) {
            val b = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
            assertTrue("$tag above End session: ${b.bottom} <= ${end.top}", b.bottom <= end.top + 0.5f)
        }
        val menu = rule.onNodeWithTag(ShellTags.LinksPopover).fetchSemanticsNode().boundsInRoot
        assertTrue("End session is the card's last row", end.bottom <= menu.bottom && end.bottom >= menu.bottom - 24f)
        assertEquals("the web's 2.75rem row", 44f, end.height, 0.5f)
    }

    @Test fun aPressDismissesTheMenuThenEnds() {
        show(open = true)
        rule.onNodeWithTag(ShellTags.EndSessionKey).assertIsEnabled().performClick()
        rule.waitForIdle()
        assertEquals(listOf("end"), events.filter { it == "end" })
        assertTrue("the menu is dismissed", !state.linksOpen)
    }

    /** The press dismisses the menu, THEN ends (workspace-header.tsx:249-261 closes the popover before the confirm path opens). */
    @Test fun aPressClosesTheMenuBeforeItEnds() {
        show(open = true)
        rule.onNodeWithTag(ShellTags.EndSessionKey).performClick()
        rule.waitForIdle()
        assertEquals("the menu was already closed when End reached the host", false, menuOpenAt["end"])
    }

    @Test fun anExitedSessionsRowIsDisabledAndDoesNothing() {
        show(open = true, session = ExpandedFixtures.idle.copy(status = "exited"))
        rule.onNodeWithTag(ShellTags.EndSessionKey).assertIsNotEnabled().performClick()
        rule.waitForIdle()
        assertTrue("end" !in events)
        assertTrue(state.linksOpen)
    }
}
