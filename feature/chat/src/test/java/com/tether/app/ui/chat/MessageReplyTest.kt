package com.tether.app.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.protocol.model.MessageContextExcerpt
import com.tether.app.protocol.model.TurnBlock
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val DRAFTS = "Here are three drafts:\n\n- Reply to any agent message: the composer shows what you are answering.\n" +
    "- Fork a session from any finished turn; the original stays as it is.\n- Select text in a reply and ask about it in a side chat."

private val agentBlock = TurnBlock(blockId = "msg-1", kind = "message", text = DRAFTS, done = true)

private val replyBlock = TurnBlock(
    blockId = "user:t2",
    kind = "user_message",
    text = "Shorter, please. Keep the second one as written.",
    context = MessageContextExcerpt("reply", "Here are three drafts: Reply to any agent message: the composer shows what you are answering.", "t1", "msg-1"),
)

private fun actions(replyingTo: String? = null, onReply: (String, String, String) -> Unit = { _, _, _ -> }, forkBlocks: Map<String, String> = emptyMap(), onFork: (String) -> Unit = {}) =
    MessageActions(onReply = onReply, replyingTo = replyingTo, forkBlocks = forkBlocks, onFork = onFork)

/** W110 (tether v183 Reply): the Reply key under a finished agent message, the sent "Replying to" stub, the composer chip. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class MessageReplyBehaviourTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun replyUnderAnAgentMessageNamesThatMessage() {
        var replied: Triple<String, String, String>? = null
        rule.setContent {
            ComposerHost(TetherSkin.Studio) {
                CompositionLocalProvider(LocalMessageActions provides actions(onReply = { t, b, x -> replied = Triple(t, b, x) })) {
                    AgentBubble(agentBlock, timeLabel = "13:59", copyText = DRAFTS, turnId = "t1")
                }
            }
        }
        rule.onNodeWithTag(MESSAGE_REPLY_TAG).performClick()
        assertEquals(Triple("t1", "msg-1", DRAFTS), replied)
    }

    @Test
    fun withoutMessageActionsThereIsNoReply() {
        // The chat provides no actions below server protocol 183: the footer keeps Copy and the time only.
        rule.setContent { ComposerHost(TetherSkin.Studio) { AgentBubble(agentBlock, timeLabel = "13:59", copyText = DRAFTS, turnId = "t1") } }
        rule.onAllNodesWithTag(MESSAGE_REPLY_TAG).assertCountEquals(0)
        rule.onAllNodesWithTag(MESSAGE_FORK_TAG).assertCountEquals(0)
        rule.onNodeWithTag(MESSAGE_COPY_TAG).assertExists()
    }

    @Test
    fun aStreamingMessageHasNoReply() {
        rule.setContent {
            ComposerHost(TetherSkin.Studio) {
                CompositionLocalProvider(LocalMessageActions provides actions()) {
                    AgentBubble(agentBlock.copy(done = false), timeLabel = "13:59", copyText = DRAFTS, turnId = "t1")
                }
            }
        }
        rule.onAllNodesWithTag(MESSAGE_REPLY_TAG).assertCountEquals(0)
    }

    @Test
    fun aSentReplyShowsTheReplyingToStub() {
        rule.setContent { ComposerHost(TetherSkin.Studio) { UserBubble(replyBlock, timeLabel = "14:01") } }
        rule.onNodeWithTag(REPLY_STUB_TAG).assertExists()
        rule.onNodeWithText(REPLYING_TO).assertExists()
        rule.onNodeWithText("Shorter, please. Keep the second one as written.").assertExists()
    }

    @Test
    fun aPlainMessageHasNoStub() {
        rule.setContent { ComposerHost(TetherSkin.Studio) { UserBubble(replyBlock.copy(context = null), timeLabel = "14:01") } }
        rule.onAllNodesWithTag(REPLY_STUB_TAG).assertCountEquals(0)
    }

    @Test
    fun theComposerChipShowsTheExcerptAndItsXClearsIt() {
        var cleared = 0
        rule.setContent { ReplyComposer(TetherSkin.Studio, ComposerReply("Done. The notes now read: Reply to an agent message from its footer.") { cleared++ }) }
        rule.onNodeWithTag(COMPOSER_REPLY_TAG).assertExists()
        rule.onNodeWithText("Done. The notes now read: Reply to an agent message from its footer.").assertExists()
        rule.onNodeWithTag(COMPOSER_REPLY_REMOVE_TAG).performClick()
        assertEquals(1, cleared)
    }

    @Test
    fun theChipsXHasA44dpTouchBoxAndTheChipStays40dpTall() {
        rule.setContent { ReplyComposer(TetherSkin.Studio, ComposerReply("Done. The notes now read: Reply to an agent message from its footer.") {}) }
        rule.waitForIdle()
        val dp = rule.density.density
        val x = rule.onNodeWithTag(COMPOSER_REPLY_REMOVE_TAG).fetchSemanticsNode().boundsInRoot
        val chip = rule.onNodeWithTag(COMPOSER_REPLY_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue("X touch width ${x.width / dp}dp >= 44", x.width / dp >= 44f - 0.5f)
        assertTrue("X touch height ${x.height / dp}dp >= 44", x.height / dp >= 44f - 0.5f)
        assertEquals("the chip stays 40dp tall", 40f, chip.height / dp, 0.5f)
    }

    @Test
    fun noChipNoRow() {
        rule.setContent { ReplyComposer(TetherSkin.Studio, null) }
        rule.onAllNodesWithTag(COMPOSER_REPLY_TAG).assertCountEquals(0)
    }
}

@Composable
private fun ReplyComposer(skin: TetherSkin, reply: ComposerReply?) {
    ComposerHost(skin) {
        Composer(
            session = ComposerFixtures.session,
            projection = ComposerFixtures.idle.projection,
            controls = SessionControlFixtures.claudeIdleControls,
            serverNow = { ComposerFixtures.BUSY_NOW },
            onSend = { _, _ -> true },
            onInterrupt = { com.tether.app.client.InterruptResult.Sent },
            onQueueEdit = { _, _ -> },
            onQueueRemove = {},
            onRequestControls = {},
            liveness = ComposerLiveness.Live,
            initialDraft = "Good. Also say that it works on phones.",
            tree = ComposerFixtures.idle.tree,
            controlActions = SessionControlFixtures.Recorder().actions(),
            reply = reply,
        )
    }
}

private val exactReply = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f))

/** The plate (design/w110/reply-390-*.png): an agent message whose Reply is in the composer, the sent stub, the composer chip. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class MessageReplyPhoneScreenshotTest(private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test
    fun transcript() {
        rule.setContent {
            ComposerHost(skin) {
                CompositionLocalProvider(LocalMessageActions provides actions(replyingTo = "msg-1")) {
                    OnChatWell {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            AgentBubble(agentBlock, timeLabel = "13:59", copyText = DRAFTS, turnId = "t1")
                            UserBubble(replyBlock, timeLabel = "14:01")
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(ComposerTag).captureRoboImage("src/test/screenshots/chat-reply/${skin.id}-phone.png", roborazziOptions = exactReply)
    }

    @Test
    fun composer() {
        rule.mainClock.autoAdvance = false
        rule.setContent { ReplyComposer(skin, ComposerReply("Done. The notes now read: Reply to an agent message from its footer. Fork a…") {}) }
        rule.mainClock.advanceTimeBy(600)
        rule.waitForIdle()
        rule.onNodeWithTag(ComposerTag).captureRoboImage("src/test/screenshots/composer-reply/${skin.id}-phone.png", roborazziOptions = exactReply)
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = TetherSkin.entries.map { arrayOf<Any>(it) }
    }
}
