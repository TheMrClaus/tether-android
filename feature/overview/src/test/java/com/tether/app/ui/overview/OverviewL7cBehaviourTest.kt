package com.tether.app.ui.overview

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.onChild
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** L7c R2/R3: the status strip (badges, order) and the one amber banner (nothing before the panel, the all-clear words, the entry). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h2600dp-420dpi")
class OverviewL7cBehaviourTest {
    @get:Rule val rule = createComposeRule()

    private fun show(state: com.tether.app.protocol.overview.OverviewClientState, choice: OverviewChoice = OverviewChoice(), onChoice: (OverviewChoice) -> Unit = {}, actions: OverviewActions = OverviewActions()) =
        rule.setContent { OverviewUnderTest(TetherSkin.Studio, state, choice = choice, onChoice = onChoice, actions = actions) }

    private fun desc(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = false).fetchSemanticsNode().config
        .getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString()

    // ---- R2 -------------------------------------------------------------------------------------

    @Test fun noBadgeBeforeTheFirstSnapshot() {
        show(OverviewFixtures.loading)
        for (tab in StatusTab.entries) rule.onAllNodesWithTag(OverviewTags.tabCount(tab)).assertCountEquals(0)
    }

    @Test fun eachTabsBadgeIsItsCountAndItsNameCarriesIt() {
        show(OverviewFixtures.populated)
        val counts = OverviewFixtures.populatedData.counts
        for (tab in StatusTab.entries) {
            val n = OverviewPresentation.tabCount(counts, tab)!!
            rule.onNodeWithTag(OverviewTags.tabCount(tab), useUnmergedTree = true).onChild().assertTextEquals("$n")
            assertEquals("${tab.label}, $n", desc(OverviewTags.tab(tab)))
        }
    }

    @Test fun tappingATabChoosesIt() {
        var got: OverviewChoice? = null
        show(OverviewFixtures.populated, onChoice = { got = it })
        rule.onNodeWithTag(OverviewTags.tab(StatusTab.Ready)).performScrollTo().performClick()
        assertEquals(StatusTab.Ready, got?.status)
    }

    @Test fun theFiltersPanelIsBelowTheStatusStrip() {
        show(OverviewFixtures.populated)
        rule.onNodeWithTag(OverviewTags.Filters).performClick()
        val strip = rule.onNodeWithTag(OverviewTags.StatusChips).fetchSemanticsNode().boundsInRoot
        val panel = rule.onNodeWithTag(OverviewTags.FilterPanel).fetchSemanticsNode().boundsInRoot
        assertTrue("panel top ${panel.top} >= strip bottom ${strip.bottom}", panel.top >= strip.bottom)
        assertEquals("9.6dp under the strip", 9.6f * 2.625f, panel.top - strip.bottom, 1.5f)
    }

    // ---- R3 -------------------------------------------------------------------------------------

    @Test fun beforeThePanelArrivesThereIsNoBannerAtAll() {
        show(OverviewFixtures.loading)
        rule.onAllNodesWithTag(OverviewTags.Pending).assertCountEquals(0)
        rule.onAllNodesWithTag(OverviewTags.AllClear).assertCountEquals(0)
        rule.onAllNodesWithText("Loading requests…").assertCountEquals(0)
    }

    @Test fun nothingWaitingIsTheAllClearStripInTheWebsWordsWithNoFullStop() {
        show(OverviewFixtures.clear)
        rule.onNodeWithText("Nothing is waiting for you", useUnmergedTree = true).assertExists()
        rule.onAllNodesWithText("Nothing is waiting for you.", useUnmergedTree = true).assertCountEquals(0)
        show2Filtered()
    }

    private fun show2Filtered() = Unit

    @Test fun outsideRequestsOnlyIsTheAmberBoxWithTheEmptyLineAndTheLink() {
        show(ClientIpFixtures.outsideOnly)
        rule.onNodeWithTag(OverviewTags.Pending).assertExists()
        rule.onNodeWithText("Nothing is waiting for you.", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("2 requests waiting outside these filters — show all", useUnmergedTree = true).assertExists()
        rule.onAllNodesWithTag(OverviewTags.AllClear).assertCountEquals(0)
    }

    @Test fun anApprovalWithACommandShowsTheCommandChipAndNotTheSummary() {
        show(OverviewFixtures.populated)
        rule.onNodeWithTag(OverviewTags.pendingPreview("s-sync", "r-1"), useUnmergedTree = true).assertTextEquals("\$ npm run test:integration")
        rule.onAllNodesWithText("Run integration tests?", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun aQuestionShowsItsSummary() {
        show(ClientIpFixtures.question)
        rule.onNodeWithTag(OverviewTags.pendingPreview("s-sync", "r-1"), useUnmergedTree = true).assertTextEquals("Which branch should the release come from?")
        rule.onNodeWithTag(OverviewTags.waitChip("s-sync", "r-1"), useUnmergedTree = true).assertTextEquals("Question · 4m")
    }

    @Test fun theEntryNamesItsAgeIdentityAndReviewButton() {
        val calls = mutableListOf<String>()
        show(OverviewFixtures.populated, actions = OverviewActions(onReviewRequest = { s, r -> calls += "$s:$r" }))
        rule.onNodeWithTag(OverviewTags.waitChip("s-sync", "r-1"), useUnmergedTree = true).assertTextEquals("Waiting for you · 4m")
        val spoken = rule.onAllNodes(androidx.compose.ui.test.isRoot(), useUnmergedTree = true).fetchSemanticsNodes()
            .flatMap { root -> generateSequence(listOf(root)) { l -> l.flatMap { it.children }.takeIf { it.isNotEmpty() } }.flatten().toList() }
            .flatMap { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text).orEmpty() }
            .map { it.text.replace("\u2060", "").replace("\u200B", "") }
        assertTrue("workspace named: $spoken", spoken.any { it.contains("tether") })
        assertTrue("branch named: $spoken", spoken.any { it.contains("feat/android-sync") })
        assertEquals("Review in session: Android session sync", desc(OverviewTags.reviewPending("s-sync", "r-1")))
        rule.onNodeWithTag(OverviewTags.reviewPending("s-sync", "r-1")).performScrollTo().performClick()
        assertEquals(listOf("s-sync:r-1"), calls)
    }

    @Test fun theHeadingCountsTheConsoleItemsToo() {
        show(ClientIpFixtures.withConsole(ClientIpFixtures.ask))
        assertEquals("Needs your attention: 2 requests", desc(OverviewTags.PendingHeading))
    }
}

private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithText(text: String, useUnmergedTree: Boolean = false) =
    onAllNodes(androidx.compose.ui.test.hasText(text), useUnmergedTree)
