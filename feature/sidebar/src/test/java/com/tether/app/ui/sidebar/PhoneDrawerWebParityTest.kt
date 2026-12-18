package com.tether.app.ui.sidebar

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.font.FontFamily
import com.tether.app.ui.theme.LocalTetherTypography
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * L2 (run tether-android-parity-20261218): the phone drawer is the web phone sidebar (session-sidebar.tsx:1215-1414, 1464-1480,
 * 1691-1700; studio.css:1577-1830). Rows D1-13..D1-21 and the meta line D1-20.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class PhoneDrawerWebParityTest {
    @get:Rule val rule = createComposeRule()
    private val F = SidebarFixtures

    private fun show(state: SidebarState, actions: SidebarActions = SidebarActions(onOpenGlobalSearch = {}, onOpenScheduledActions = {}), seed: SidebarUiSeed = SidebarUiSeed()) {
        rule.setContent { SidebarUnderTest(TetherSkin.StudioDark, state, actions = actions, seed = seed) }
        rule.waitForIdle()
    }

    private fun bounds(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
    private fun texts(): List<String> =
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes()
            .map { it.config.getOrNull(SemanticsProperties.Text)!!.joinToString("") { t -> t.text } }

    // D1-13: the short word only below 22rem of content; the long word otherwise (studio.css:1815-1818).
    @Test fun scheduledReadsLongOnAPhoneAndShortWhenNarrow() {
        assertEquals("Scheduled actions", PhoneScheduled.label(366f))
        assertEquals("Scheduled", PhoneScheduled.label(296f))
        show(F.state(F.drawerSessions.take(2)))
        assertEquals(listOf("Scheduled actions"), texts().filter { it.startsWith("Scheduled") })
    }

    @Test fun scheduledSitsBesideCloseAtTheEndNotBesideNewSession() {
        show(F.state(F.drawerSessions.take(2)))
        val n = bounds(SidebarTags.NewSession)
        val s = bounds(SidebarTags.Scheduled)
        val c = rule.onNodeWithContentDescription("Close sessions").fetchSemanticsNode().boundsInRoot
        assertTrue("Scheduled is right of New session by more than a key gap: $n $s", s.left > n.right + 20f)
        assertTrue("Close is the last: $s $c", c.left >= s.right - 0.5f)
    }

    // D1-14: the "Workspaces N" row carries the three icon keys; the chip row has none of them.
    @Test fun theTitleRowHoldsWorkspacesCountAndTheThreeKeysAboveTheSearch() {
        val state = F.state(F.drawerSessions.take(3))
        show(state)
        val title = bounds(PhoneChromeTags.TitleRow)
        assertTrue("Workspaces is drawn: ${texts()}", texts().contains("Workspaces"))
        val open = SidebarViewModel.view(state).openCount
        assertTrue("its count ($open) is drawn: ${texts()}", texts().contains("$open"))
        for (id in listOf("harness", "sort", "hide-runs")) {
            val b = bounds(PhoneChromeTags.chip(id))
            assertTrue("$id sits in the title row: $b vs $title", b.top >= title.top - 0.5f && b.bottom <= title.bottom + 0.5f)
        }
        val search = rule.onNodeWithContentDescription("Filter sessions").fetchSemanticsNode().boundsInRoot
        assertTrue("the title row is above the search: $title vs $search", title.bottom <= search.top + 0.5f)
        val chips = bounds(PhoneChromeTags.ChipRow)
        assertTrue("the chip row is below the search", chips.top >= search.bottom - 0.5f)
    }

    @Test fun hideRunsIsASwitchInTheTitleRowAndTogglesTheLens() {
        var toggled = 0
        show(F.state(F.drawerSessions.take(2)), SidebarActions(onToggleHideAgentRuns = { toggled++ }))
        rule.onNodeWithContentDescription("Hide runs").performClick()
        assertEquals(1, toggled)
    }

    // D1-15: the default scope filters this list; the pill reads "Filter"; All is one tap away.
    @Test fun theSearchDefaultsToTheFilterScopeWithTheMagnifier() {
        show(F.state(F.drawerSessions.take(2)))
        assertTrue("placeholder: ${texts()}", texts().contains("Filter sessions…"))
        assertTrue(texts().contains("Filter"))
        assertTrue("no All door by default", rule.onAllNodesWithDescription("Search all conversations").isEmpty())
        rule.onNodeWithTag(PhoneChromeTags.SearchScope).performClick()
        rule.waitForIdle()
        assertTrue("the All scope reads: ${texts()}", texts().contains("Search all conversations…"))
        assertTrue(texts().any { it.startsWith("All · ") && it.endsWith(" ws") })
    }

    @Test fun theAllScopeFieldOpensTheGlobalSearch() {
        var opened = 0
        show(F.state(F.drawerSessions.take(2)), SidebarActions(onOpenGlobalSearch = { opened++ }), SidebarUiSeed(searchFilterScope = false))
        rule.onNodeWithContentDescription("Search all conversations").performClick()
        assertEquals(1, opened)
    }

    // D1-16 / D1-17 / D1-18: All, Active N, Unread N, Hide ended; the web's words; the UI font.
    @Test fun theChipsAreAllActiveUnreadHideEndedWithCounts() {
        val sessions = listOf(
            F.live("r1", "Running one", status = "active", ago = 1),
            F.live("r2", "Waiting one", status = "waiting", ago = 2),
            F.live("u1", "Unread one", ago = 12, historyId = "h-away"),
        )
        show(F.state(sessions, histories = mapOf(F.ROOT to listOf(F.history("h-away", "Unread one", ago = 12, seenAgo = 40, digest = com.tether.app.protocol.model.HistoryDigest(3, "done"))))))
        for (d in listOf("All", "Active 2", "Unread 1", "Hide ended")) rule.onNodeWithContentDescription(d).assertIsDisplayed()
        assertTrue("no Running / Hide runs / Created chip: ${texts()}", texts().none { it == "Running" || it == "Created" || it == "Recent" })
    }

    @Test fun aChipCountIsNotDrawnAtZeroAndNeverReadsAsZero() {
        show(F.state(listOf(F.live("p", "Plain", ago = 2))))
        rule.onNodeWithContentDescription("Active").assertIsDisplayed()
        rule.onNodeWithContentDescription("Unread").assertIsDisplayed()
    }

    @Test fun theCountsIgnoreTheToggles() {
        val sessions = listOf(F.live("r1", "Running one", status = "active", ago = 1), F.live("p", "Plain", ago = 2))
        show(F.state(sessions, activeOnly = true))
        rule.onNodeWithContentDescription("Active 1").assertIsDisplayed()
    }

    @Test fun hideEndedLatchesWhileEndedSessionsAreHiddenAndTogglesThePreference() {
        var toggled = 0
        show(F.state(F.drawerSessions.take(2)).copy(showEndedSessions = false), SidebarActions(onToggleShowEnded = { toggled++ }))
        val node = rule.onNodeWithContentDescription("Hide ended")
        assertTrue("latched", node.fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected) == true)
        node.performClick()
        assertEquals(1, toggled)
    }

    @Test fun hideEndedIsRestingWhileEndedSessionsShow() {
        show(F.state(F.drawerSessions.take(2)))
        assertNull(rule.onNodeWithContentDescription("Hide ended").fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected))
    }

    // D1-19: the header is a band with the chevron first.
    @Test fun theWorkspaceHeaderIsABandWithTheChevronBeforeTheName() {
        show(F.state(F.drawerSessions.take(2)))
        val band = bounds(SidebarTags.WorkspaceBand)
        val chevron = rule.onNodeWithTag(SidebarTags.RailChevron, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val name = rule.textNode("ws").boundsInRoot
        assertTrue("the chevron is first: $chevron $name", chevron.right <= name.left)
        assertTrue("inside the band: $band $chevron", chevron.top >= band.top && chevron.bottom <= band.bottom)
        val count = rule.onNodeWithTag(SidebarTags.workspaceCount(F.ROOT), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("the count follows the name", count.left >= name.right - 0.5f)
    }

    // D1-20: the status words, the age and the location are the UI font.
    @Test fun theRowMetaIsTheUiFont() {
        var ui: FontFamily? = null
        rule.setContent {
            ui = LocalTetherTypography.current.ui
            SidebarUnderTest(TetherSkin.StudioDark, F.state(listOf(F.live("m1", "Short one", cwd = "${F.ROOT}/repo", ago = 2))))
        }
        rule.waitForIdle()
        for (t in listOf("Ready · 2m", "~/repo")) {
            val node = rule.textNode(t)
            val out = ArrayList<androidx.compose.ui.text.TextLayoutResult>()
            node.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult)!!.action!!.invoke(out)
            assertEquals("$t is the UI font", ui, out.first().layoutInput.style.fontFamily)
        }
    }

    // D1-21: Settings (gear + label) at the start, "Private runtime" at the end, nothing about the link.
    @Test fun theFooterIsSettingsThenPrivateRuntime() {
        var opened = 0
        show(F.state(F.drawerSessions.take(2)), SidebarActions(onOpenSettings = { opened++ }))
        val settings = bounds(PhoneChromeTags.FooterSettings)
        val runtime = bounds(PhoneChromeTags.FooterStatus)
        assertTrue("Settings first: $settings $runtime", settings.right <= runtime.left)
        assertTrue(texts().contains("Private runtime"))
        assertTrue("no link word: ${texts()}", texts().none { it.contains("Secure link") || it == "Reconnecting" })
        assertTrue("above is the hairline", bounds(PhoneChromeTags.FooterRule).bottom <= settings.top + 0.5f)
        rule.onNodeWithContentDescription("Open settings").performClick()
        assertEquals(1, opened)
    }

    @Test fun theFooterStaysTheSameWhenTheLinkDrops() {
        show(F.state(F.drawerSessions.take(2), connected = false))
        assertTrue(texts().contains("Private runtime"))
        assertTrue(texts().none { it == "Reconnecting" })
    }
}

private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithDescription(d: String) =
    onAllNodes(SemanticsMatcher("desc $d") { it.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull() == d }).fetchSemanticsNodes()
