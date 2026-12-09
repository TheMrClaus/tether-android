package com.tether.app.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.protocol.model.MessageSource
import com.tether.app.protocol.model.TurnBlock
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val PEER_ID = "sess-sender-01"
private const val PEER_PREFIX = "Message from session vsender ($PEER_ID): "
private const val PEER_BODY = "Peer note: please rebase onto main before the release build."

private fun peerBlock(structured: Boolean, steered: Boolean = false) = TurnBlock(
    blockId = if (steered) "user:t1:q1" else "user:t1",
    kind = "user_message",
    text = PEER_PREFIX + PEER_BODY,
    from = if (structured) MessageSource(PEER_ID, "vsender") else null,
    steered = if (steered) true else null,
    queueId = if (steered) "q1" else null,
)

/** w114-A (tether W110 V1, tth-tzaz): a message another session sent is headed by its sender, never shown as the operator's. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class PeerSenderBubbleBehaviourTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun aPeerMessageIsHeadedBySenderAndDropsTheServerPrefix() {
        rule.setContent { ComposerHost(TetherSkin.Studio) { UserBubble(peerBlock(structured = true, steered = true)) } }
        rule.waitForIdle()
        rule.onNodeWithTag(PEER_SENDER_TAG).assertExists()
        rule.onAllNodesWithText("vsender", substring = true).assertCountEquals(1)
        rule.onNodeWithText(PEER_BODY).assertExists()
        rule.onAllNodesWithText(PEER_PREFIX, substring = true).assertCountEquals(0)
    }

    @Test
    fun aLegacyPeerRowWithoutFromIsHeadedByThePrefixSender() {
        rule.setContent { ComposerHost(TetherSkin.Studio) { UserBubble(peerBlock(structured = false)) } }
        rule.waitForIdle()
        rule.onNodeWithTag(PEER_SENDER_TAG).assertExists()
        rule.onNodeWithText(PEER_BODY).assertExists()
    }

    @Test
    fun theOperatorsOwnMessageHasNoSenderHead() {
        rule.setContent {
            ComposerHost(TetherSkin.Studio) {
                UserBubble(TurnBlock(blockId = "user:t1", kind = "user_message", text = "Message from session x (abc): hi"))
            }
        }
        rule.waitForIdle()
        rule.onAllNodesWithTag(PEER_SENDER_TAG).assertCountEquals(0)
    }

    @Test
    fun peerSenderRules() {
        val structured = peerSender(peerBlock(structured = true))!!
        assertEquals("vsender", structured.name)
        assertEquals(PEER_BODY, structured.shownText)
        assertEquals(PEER_ID, structured.sessionId)
        assertEquals("vsender", peerSender(peerBlock(structured = false))?.name)
        // A structured `from` whose text does not start with its prefix keeps the whole text.
        assertEquals("plain", peerSender(TurnBlock("b", "user_message", text = "plain", from = MessageSource(PEER_ID, "vsender")))?.shownText)
        // An unnamed sender reads "Another session".
        assertEquals(null, peerSender(TurnBlock("b", "user_message", text = "x", from = MessageSource(PEER_ID, "  ")))?.name)
        // The operator's text that merely looks like a prefix (id too short) is not a peer row.
        assertNull(peerSender(TurnBlock("b", "user_message", text = "Message from session a (b): hi")))
        // A name the server would have sanitised (brackets) is not a legacy match.
        assertNull(peerSender(TurnBlock("b", "user_message", text = "Message from session a]b ($PEER_ID): hi")))
        assertNull(peerSender(TurnBlock("b", "message", text = PEER_PREFIX + PEER_BODY)))
    }
}

private val exactPeer = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f))

/** The plate's pair (receipts/w110-V1-shots-r2/live-390-*.png): the operator's prompt, then a steered peer note. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class PeerSenderPhoneScreenshotTest(private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test
    fun bubble() {
        rule.setContent {
            ComposerHost(skin) {
                OnChatWell {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        UserBubble(TurnBlock(blockId = "user:t1", kind = "user_message", text = "start the release"), timeLabel = "18:13")
                        UserBubble(peerBlock(structured = true, steered = true), timeLabel = "18:13")
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(ComposerTag).captureRoboImage("src/test/screenshots/chat-peer-sender/${skin.id}-phone.png", roborazziOptions = exactPeer)
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = TetherSkin.entries.map { arrayOf<Any>(it) }
    }
}
