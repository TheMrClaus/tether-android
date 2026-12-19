package com.tether.app.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.tether.app.client.SendStatus
import com.tether.app.protocol.model.MessageSource
import com.tether.app.protocol.model.TurnBlock
import com.tether.app.protocol.model.TurnProjection
import com.tether.app.protocol.model.TurnUsage
import com.tether.app.protocol.model.Vocab
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private fun blk(id: String, kind: String, text: String? = null, aborted: Boolean? = null, done: Boolean? = null) =
    TurnBlock(blockId = id, kind = kind, text = text, aborted = aborted, done = done)

private fun turnOf(status: String, vararg blocks: TurnBlock, model: String? = null) = TurnProjection(
    turnId = "t1",
    status = status,
    blocks = blocks.map { it.blockId },
    blocksById = blocks.associateBy { it.blockId },
    usage = model?.let { TurnUsage(model = it) },
)

/** R2 / R10 pure rules (chat-view.tsx:836-843, components/live-thinking.ts:20-35). */
class L3ChatRulesTest {
    @Test fun firstReplyBlockSkipsEmptyAndCountsAnAbortedEmptyOne() {
        assertNull(firstReplyBlockId(turnOf("running", blk("th", "thinking", "x"))))
        assertEquals("m2", firstReplyBlockId(turnOf("running", blk("m1", "message", ""), blk("m2", "message", "hi"), blk("m3", "message", "later"))))
        assertEquals("m1", firstReplyBlockId(turnOf("running", blk("m1", "message", "", aborted = true), blk("m2", "message", "hi"))))
    }

    @Test fun liveThinkingRule() {
        val running = Vocab.TURN_RUNNING
        val th = { id: String, t: String? -> blk(id, "thinking", t) }
        // off, or the turn is done
        assertNull(liveThinkingBlockId(turnOf(running, th("a", "x")), showThinking = false))
        assertNull(liveThinkingBlockId(turnOf(Vocab.TURN_DONE, th("a", "x")), showThinking = true))
        // one thinking, no message -> it; two -> the newest
        assertEquals("a", liveThinkingBlockId(turnOf(running, th("a", "x")), true))
        assertEquals("b", liveThinkingBlockId(turnOf(running, th("a", "x"), th("b", "y")), true))
        // a message with text (even before a later tool call) ends it
        assertNull(liveThinkingBlockId(turnOf(running, th("a", "x"), blk("m", "message", "reply")), true))
        assertNull(liveThinkingBlockId(turnOf(running, blk("m", "message", "reply"), th("a", "x")), true))
        // an aborted empty message and a whitespace-only message do not count
        assertEquals("a", liveThinkingBlockId(turnOf(running, th("a", "x"), blk("m", "message", "", aborted = true)), true))
        assertEquals("a", liveThinkingBlockId(turnOf(running, th("a", "x"), blk("m", "message", "  \n")), true))
        // empty thinking text is not a candidate
        assertNull(liveThinkingBlockId(turnOf(running, th("a", "")), true))
    }

    @Test fun buildChatItemsGivesExactlyOneReplyHeadPerTurnWithTheServedModel() {
        val s = ActivityFixtures.Script()
        s.start("Hi")
        s.message("m1", "First reply.")
        s.message("m2", "Second reply.")
        val f = s.fold()
        val withModel = f.projection.copy(
            turnsById = f.projection.turnsById.mapValues { (_, t) -> t.copy(usage = TurnUsage(model = "claude-opus-4-7")) },
        )
        val items = buildChatItems(withModel, f.tree, showThinking = false, zone = ChatFixtures.zone)
        val heads = items.filterIsInstance<ChatItem.Block>().filter { it.replyLead != null }
        assertEquals(1, heads.size)
        assertEquals("m1", heads.single().block.blockId)
        assertEquals("claude-opus-4-7", heads.single().replyLead!!.servedModel)
        assertEquals("Claude", heads.single().replyLead!!.label)
        // never the session's current pin: no usage.model, no model node
        val bare = buildChatItems(f.projection, f.tree, showThinking = false, zone = ChatFixtures.zone)
        assertNull(bare.filterIsInstance<ChatItem.Block>().single { it.replyLead != null }.replyLead!!.servedModel)
    }
}

/** R1 / R2 / R3: the user block, the agent head, the time (studio.css:408-441). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class L3BubbleBehaviourTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun textOf(tag: String): String =
        rule.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)!!.joinToString("") { it.text }

    @Test fun userBubbleHeadIsYouForTheOperatorAndTheSenderForAPeer() {
        rule.setContent {
            ComposerHost(TetherSkin.Studio) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    UserBubble(blk("user:1", "user_message", "plain words"))
                    UserBubble(blk("user:2", "user_message", "Message from session s (id-2): from a peer").copy(from = MessageSource("id-2", "")))
                }
            }
        }
        rule.waitForIdle()
        // the operator's block says "You"; the peer's does not, and its unnamed label is all uppercase
        rule.onAllNodesWithTag(MESSAGE_YOU_TAG).assertCountEquals(1)
        assertEquals("You", textOf(MESSAGE_YOU_TAG))
        assertEquals("ANOTHER SESSION · AGENT", textOf(PEER_SENDER_TAG))
    }

    @Test fun aSendDoesNotJumpSidesWhenItIsConfirmed() {
        rule.setContent {
            ComposerHost(TetherSkin.Studio) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    UserBubble(blk("user:1", "user_message", "sent"), modifier = Modifier.testTag("sent"))
                    PendingSendBubble(SendFixtures.pending("k1", "pending"), Modifier.testTag("pend"))
                    PendingSendBubble(SendFixtures.pending("k2", "waiting", SendStatus.Waiting), Modifier.testTag("wait"))
                    FailedSendBubble(SendFixtures.failed("k3", "failed"), onDismiss = {}, modifier = Modifier.testTag("fail"))
                }
            }
        }
        rule.waitForIdle()
        val sent = rule.onNodeWithTag("sent").fetchSemanticsNode().boundsInRoot
        listOf("pend", "wait", "fail").forEach { tag ->
            val b = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
            assertEquals("$tag left", sent.left, b.left, 0.5f)
            assertEquals("$tag width", sent.width, b.width, 0.5f)
        }
        // the FRAME (not the tagged outer Box, which is always full width) is the same x and width too: a send is not a shrunk bubble
        val frames = rule.onAllNodesWithTag(BUBBLE_FRAME_TAG, useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot }
        assertEquals(4, frames.size)
        frames.forEach {
            assertEquals("a send's frame starts where the sent block's does", frames[0].left, it.left, 0.5f)
            assertEquals("a send's frame is as wide as the sent block's", frames[0].width, it.width, 0.5f)
        }
        // each of them carries the "You" stand-in head, and the heads start at one x: the tagged node is the full-width outer Box,
        // so a right-aligned or shrunk send shows only in where its inner content starts
        rule.onAllNodesWithTag(MESSAGE_YOU_TAG).assertCountEquals(4)
        val lefts = rule.onAllNodesWithTag(MESSAGE_YOU_TAG).fetchSemanticsNodes().map { it.boundsInRoot.left }
        lefts.forEach { assertEquals("a send's head starts where the sent block's does", lefts[0], it, 0.5f) }
        // and the block is the full column, not a shrunk bubble
        assertTrue(sent.width > 300f * rule.density.density)
    }

    @Test fun theAgentHeadNamesTheProviderAndTheServedModelOnlyWhenGiven() {
        var head by mutableStateOf<AgentHead?>(AgentHead("Claude", "claude", "claude-opus-4-7"))
        rule.setContent {
            ComposerHost(TetherSkin.Studio) { AgentBubble(blk("m1", "message", "Hello", done = true), timeLabel = "12:00", head = head) }
        }
        rule.waitForIdle()
        rule.onAllNodesWithTag(AGENT_HEAD_TAG).assertCountEquals(1)
        rule.onAllNodesWithContentDescription("Claude, claude-opus-4-7").assertCountEquals(1)
        rule.onAllNodesWithTag("agent-head-model").assertCountEquals(1)
        head = AgentHead("Claude", "claude", null)
        rule.waitForIdle()
        rule.onAllNodesWithTag("agent-head-model").assertCountEquals(0)
        head = null
        rule.waitForIdle()
        rule.onAllNodesWithTag(AGENT_HEAD_TAG).assertCountEquals(0)
    }

    @Test fun aStreamingReplyShowsItsTimeAndNoCopy() {
        rule.setContent {
            ComposerHost(TetherSkin.Studio) {
                AgentBubble(blk("m1", "message", "still typing", done = false), timeLabel = "12:00", copyText = "still typing")
            }
        }
        rule.waitForIdle()
        rule.onAllNodesWithTag(MESSAGE_TIME_TAG).assertCountEquals(1)
        rule.onAllNodesWithContentDescription(MESSAGE_COPY_DESCRIPTION).assertCountEquals(0)
    }
}

/** R10: the live inline thinking window under the row: present while live, gone the frame the reply starts, clipped to 6em. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class LiveThinkingWindowTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val longThinking = (1..40).joinToString("\n") { "reasoning line $it" }

    private fun show(f: ChatFixtures.Folded) = rule.setContent {
        ChatHost(TetherSkin.Studio) {
            ChatTranscript(
                projection = f.projection, tree = f.tree, showThinking = true, onFetchTurns = { _, _ -> },
                zone = ChatFixtures.zone, showTimeline = false,
            )
        }
    }

    @Test fun theWindowShowsWhileLiveIsHeightLimitedAndGoneOnceReplyTextStarts() {
        val live = ActivityFixtures.Script().apply { start("Think"); thinking("th1", longThinking, done = false) }.fold()
        show(live)
        rule.waitForIdle()
        rule.onAllNodesWithTag(THINKING_LIVE_TAG).assertCountEquals(1)
        val h = rule.onNodeWithTag(THINKING_LIVE_TAG).fetchSemanticsNode().boundsInRoot.height
        // 6em of 13sp = 78dp (+ the 6dp bottom pad): never the 40 lines it holds
        assertTrue("window height $h px", h <= (78f + 6f + 1f) * rule.density.density)
        assertTrue(h > 0f)
    }

    @Test fun theWindowIsGoneAfterAReplyDeltaAndAfterTheTurnEnds() {
        val reply = ActivityFixtures.Script().apply { start("Think"); thinking("th1", longThinking); message("m1", "Done thinking.") }.fold()
        show(reply)
        rule.waitForIdle()
        rule.onAllNodesWithTag(THINKING_LIVE_TAG).assertCountEquals(0)
        // the one-line row stays and still opens the sheet
        rule.onAllNodesWithTag("activity-row").assertCountEquals(1)
    }

    @Test fun anEndedTurnHasNoLiveWindow() {
        val f = ChatFixtures.fold(*ChatFixtures.turn("t1", "Think", "", ChatFixtures.T_IDLE, thinking = longThinking))
        show(f)
        rule.waitForIdle()
        rule.onAllNodesWithTag(THINKING_LIVE_TAG).assertCountEquals(0)
    }
}
