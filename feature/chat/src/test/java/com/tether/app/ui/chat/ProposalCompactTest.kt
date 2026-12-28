package com.tether.app.ui.chat

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.tether.app.protocol.AgentEvent
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.reduce.ev
import com.tether.app.protocol.reduce.evNullTurn
import com.tether.app.protocol.tree.JsObj
import com.tether.app.ui.theme.TetherSkin
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private fun start(n: Int, name: String = "mcp:tether/propose_session") =
    ev("tool_start", "t1") { put("toolId", "tool-$n"); put("name", name); put("input", buildJsonObject {}) }

private fun end(n: Int, output: String) = ev("tool_end", "t1") { put("toolId", "tool-$n"); put("output", output) }

private fun propose(n: Int) = ev("session_proposal", "t1") { put("proposalId", "p$n"); put("title", "Card $n"); put("prompt", "Do the work $n.") }

private fun message(turn: String, block: String, text: String): Array<AgentEvent> = arrayOf(
    ev("message_started", turn) { put("blockId", block) },
    ev("message_completed", turn) { put("blockId", block); put("text", text) },
)

private fun opening(): Array<AgentEvent> = arrayOf(ev("turn_started", "t1") { put("idempotencyKey", "k") }, ev("user_message_accepted", "t1") { put("text", "plan it") })

private fun items(vararg events: AgentEvent): List<ChatItem> {
    val f = ChatFixtures.fold(*opening(), *events)
    return buildChatItems(f.projection, f.tree, showThinking = false, zone = ChatFixtures.zone, proposalCard = true)
}

/** The transcript in short: "card:p1", "text:t1:m0", "tool:tool-1". */
private fun shape(list: List<ChatItem>): List<String> = list.mapNotNull {
    when {
        it is ChatItem.Proposal -> "card:${it.proposal.proposalId}"
        it is ChatItem.ToolGroup -> "tool:${it.firstBlockId}"
        it is ChatItem.Block && it.block.blockId.contains(":m") -> "text:${it.block.blockId}"
        it is ChatItem.Block && it.block.blockId.startsWith("tool-") && !it.grouped -> "tool:${it.block.blockId}"
        else -> null
    }
}

private fun session(id: String, name: String, archived: Boolean = false) =
    AgentSession(id = id, provider = "claude", name = name, cwd = "/w", status = "idle", startedAt = 0, updatedAt = 0, runtimeArchived = archived)

private val decided = ProposalView(
    proposalId = "p1", title = "Split the parser", prompt = "Do the work.", suggestions = JsObj.EMPTY, replaced = emptyList(),
    state = ProposalState.Started, refusalCode = null, startedSessionId = "s9", startedSessionName = "Split the parser",
)

/** Where a card stands, by engine and by order, and what its link reads. */
class ProposalPlaceTest {
    @Test fun everyEnginesNameIsKnownAndAnotherServersIsNot() {
        listOf("propose_session", "mcp__tether__propose_session", "mcp:tether/propose_session", "tether_propose_session", "mcp_tether_propose_session")
            .forEach { assertTrue(it, isProposeSessionTool(it)) }
        listOf("mcp__other__propose_session", "mcp:other/propose_session", "other_propose_session", "propose_sessions", "", null)
            .forEach { assertFalse(it.toString(), isProposeSessionTool(it)) }
    }

    @Test fun theCardStandsAtItsCallAndLaterMessagesComeBelow() {
        listOf("propose_session", "mcp__tether__propose_session", "mcp:tether/propose_session", "tether_propose_session", "mcp_tether_propose_session").forEach { name ->
            // Codex sends the proposal before the call's own start.
            val list = items(*message("t1", "t1:m0", "Before."), propose(1), start(1, name), end(1, """{"proposalId":"p1"}"""), *message("t1", "t1:m1", "After."))
            assertEquals(name, listOf("text:t1:m0", "card:p1", "text:t1:m1"), shape(list))
        }
    }

    @Test fun threeCardsStandAtTheCallThatNamesThem() {
        val list = items(
            propose(1), propose(2), propose(3),
            start(1), start(2), start(3), end(1, """{"proposalId":"p2"}"""), end(2, """{"proposalId":"p3"}"""), end(3, """{"proposalId":"p1"}"""),
            *message("t1", "t1:m0", "After."),
        )
        assertEquals(listOf("card:p2", "card:p3", "card:p1", "text:t1:m0"), shape(list))
    }

    @Test fun aRunningCallTakesTheNextCardInOrder() {
        assertEquals(listOf("card:p1"), shape(items(propose(1), start(1))))
    }

    @Test fun aRefusedOrFailedCallKeepsItsRowAndShiftsNothing() {
        val refused = items(propose(1), start(1), end(1, """{"error":"too many proposals"}"""), start(2), end(2, "ok"))
        assertEquals(listOf("tool:tool-1", "card:p1"), shape(refused))
        val failed = items(
            propose(1), start(1), ev("tool_end", "t1") { put("toolId", "tool-1"); put("output", "boom"); put("isError", true) },
            start(2), end(2, """{"proposalId":"p1"}"""),
        )
        assertEquals(listOf("tool:tool-1", "card:p1"), shape(failed))
    }

    @Test fun aCardWithNoCallEndsItsTurnAndNeverTrailsLaterTurns() {
        val list = items(
            *message("t1", "t1:m0", "One."), propose(1), ev("turn_end", "t1") { put("outcome", "success") },
            ev("turn_started", "t2") { put("idempotencyKey", "k2") }, *message("t2", "t2:m0", "Two."),
        )
        assertEquals(listOf("text:t1:m0", "card:p1", "text:t2:m0"), shape(list))
    }

    @Test fun theStartedLinkReadsThePresentNameAndGoesWithTheSession() {
        val card = decided.copy(startedSessionName = "Old name")
        val own = session("s1", "Mine")
        assertEquals(StartedSessionView("s9", "New name", StartedSessionState.Live), startedSessionView(card, listOf(own, session("s9", "New name")), "s1"))
        assertEquals(StartedSessionState.Archived, startedSessionView(card, listOf(own, session("s9", "New name", archived = true)), "s1").state)
        assertEquals(StartedSessionView("s9", "Old name", StartedSessionState.Gone), startedSessionView(card, listOf(own), "s1"))
        assertEquals(StartedSessionState.Live, startedSessionView(card, emptyList(), "s1").state)
    }
}

/** The compact row, the Options popup and the reader's place. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class ProposalCompactRowTest {
    @get:Rule val rule = createComposeRule()

    private val host = ProposalOptionsHost { }

    private fun show(actions: ProposalActions, content: @Composable () -> Unit) {
        rule.setContent { ChatHost(TetherSkin.StudioDark) { CompositionLocalProvider(LocalProposalActions provides actions) { content() } } }
        rule.waitForIdle()
    }

    @Test fun aStartedCardIsOneRowWithItsLink() {
        var opened: String? = null
        show(ProposalActions(sessionId = "s1", cardShown = true, onOpenSession = { opened = it })) { ProposalCard(decided) }
        rule.onNodeWithTag("proposal-start").assertDoesNotExist()
        rule.onNodeWithTag("proposal-dismiss").assertDoesNotExist()
        rule.onNodeWithTag("proposal-status").assertTextContains("Started")
        rule.onNodeWithTag("proposal-preview").assertHeightIsAtLeast(48.dp)
        rule.onNodeWithTag("proposal-open").assertHeightIsAtLeast(48.dp).assertTextContains("Open “Split the parser”").performClick()
        assertEquals("s9", opened)
    }

    @Test fun aTitleThatIsOneLongWordStaysOnTheStatusWordsLine() {
        show(ProposalActions(sessionId = "s1", cardShown = true)) { ProposalCard(decided.copy(title = "one_long_word_".repeat(8))) }
        val title = rule.onNodeWithTag("proposal-preview").getUnclippedBoundsInRoot()
        val status = rule.onNodeWithTag("proposal-status").getUnclippedBoundsInRoot()
        assertTrue("$title $status", status.top < title.bottom && status.left >= title.right)
    }

    @Test fun anArchivedSessionSaysSo() {
        val roster = listOf(session("s1", "Mine"), session("s9", "Parser", archived = true))
        show(ProposalActions(sessionId = "s1", cardShown = true, roster = { roster })) { ProposalCard(decided) }
        rule.onNodeWithTag("proposal-open").assertTextContains("Open “Parser” (archived)")
    }

    @Test fun aGoneSessionHasNoLink() {
        val roster = listOf(session("s1", "Mine"))
        show(ProposalActions(sessionId = "s1", cardShown = true, roster = { roster })) { ProposalCard(decided) }
        rule.onNodeWithTag("proposal-open").assertDoesNotExist()
        rule.onNodeWithTag("proposal-gone").assertTextContains("“Split the parser” is no longer listed")
    }

    @Test fun theOtherDecidedStatesAreARowWithoutALink() {
        show(ProposalActions(sessionId = "s1", cardShown = true)) {
            Column {
                ProposalCard(decided.copy(proposalId = "p2", state = ProposalState.Here))
                ProposalCard(decided.copy(proposalId = "p3", state = ProposalState.Dismissed))
                ProposalCard(decided.copy(proposalId = "p4", state = ProposalState.Expired, closedBy = "started"))
            }
        }
        rule.onNodeWithTag("proposal-open").assertDoesNotExist()
        rule.onNodeWithTag("proposal-start").assertDoesNotExist()
        assertEquals(3, rule.onAllNodesWithTag("proposal-status").fetchSemanticsNodes().size)
        rule.onAllNodesWithTag("proposal-preview")[2].performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("proposal-closed-note", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun startingAndRefusedStayFullSize() {
        show(ProposalActions(sessionId = "s1", cardShown = true)) {
            Column {
                ProposalCard(decided.copy(proposalId = "p2", state = ProposalState.Starting))
                ProposalCard(decided.copy(proposalId = "p3", state = ProposalState.Refused, refusalCode = "folder_unavailable"))
            }
        }
        assertEquals(2, rule.onAllNodesWithTag("proposal-start").fetchSemanticsNodes().size)
    }

    @Test fun theOptionsPanelIsAPopupAboveTheCardsAroundIt() {
        show(ProposalActions(sessionId = "s1", cardShown = true, optionsHost = host)) {
            Column { (1..3).forEach { ProposalCard(decided.copy(proposalId = "p$it", state = ProposalState.Pending)) } }
        }
        rule.onAllNodesWithTag("proposal-options")[0].performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("proposal-options-panel").assert(hasAnyAncestor(isPopup()))
    }

    @Test fun aCardThatShrinksAboveTheReaderKeepsTheTextInPlace() {
        val events: Array<AgentEvent> = arrayOf(
            *opening(), propose(1), start(1), end(1, """{"proposalId":"p1"}"""), *message("t1", "t1:m0", "Marker after the card."),
            *(1..40).flatMap { message("t1", "t1:m$it", "Line $it").toList() }.toTypedArray(),
        )
        var fold by mutableStateOf(ChatFixtures.fold(*events))
        val list = LazyListState()
        val follow = FollowState().apply { sticky = false }
        rule.setContent {
            ChatHost(TetherSkin.StudioDark) {
                CompositionLocalProvider(LocalProposalActions provides ProposalActions(sessionId = "s1", cardShown = true)) {
                    ChatTranscript(projection = fold.projection, tree = fold.tree, showThinking = false, onFetchTurns = { _, _ -> }, zone = ChatFixtures.zone, listState = list, follow = follow)
                }
            }
        }
        rule.waitForIdle()
        rule.runOnIdle { list.requestScrollToItem(0) }
        rule.waitForIdle()
        rule.runOnIdle {
            val card = list.layoutInfo.visibleItemsInfo.first { "/proposal/" in it.key.toString() }
            list.requestScrollToItem(card.index, card.size * 3 / 4)
        }
        rule.waitForIdle()
        val before = rule.onNodeWithText("Marker after the card.").getUnclippedBoundsInRoot().top
        rule.runOnIdle { fold = ChatFixtures.fold(*events, evNullTurn("session_proposal_updated") { put("proposalId", "p1"); put("state", "dismissed") }) }
        rule.waitForIdle()
        val after = rule.onNodeWithText("Marker after the card.").getUnclippedBoundsInRoot().top
        assertEquals(before.value, after.value, 1f)
    }
}
