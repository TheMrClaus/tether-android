package com.tether.app.ui.chat

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.protocol.AgentEvent
import com.tether.app.protocol.reduce.ev
import com.tether.app.protocol.reduce.evNullTurn
import com.tether.app.ui.theme.TetherSkin
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * AND-122 OCB-A (tether v192, W122 OCB-C; chat-view.tsx:4738-4746 and lib/delivery-state.ts:30-41 at 134f24ae): a steer OpenCode
 * accepted behind a parked approval is a waiting user bubble at the transcript's foot ("Waiting — OpenCode runs this after you
 * answer the request above."), and once OpenCode runs it in the continuation turn the bubble is that turn's steered message
 * ("Sent during the turn"), never one in the cancelled turn.
 */
private object PendingSteerFixtures {
    const val T = 7 * 3_600_000L + 60_000L
    const val STEER = "Also add a test for the empty file."

    private val parked: List<AgentEvent> = listOf(
        ev("turn_started", "t1", ts = T) { put("idempotencyKey", "k-t1") },
        ev("user_message_accepted", "t1", ts = T) { put("text", "Write the version file.") },
        ev("tool_start", "t1", ts = T) {
            put("toolId", "tool-w"); put("name", "Write")
            putJsonObject("input") { put("file_path", "src/version.ts"); put("content", "export const VERSION = \"1.1.0\";\n") }
        },
        ev("approval_request", "t1", ts = T) {
            put("requestId", "req-w"); put("toolId", "tool-w"); put("name", "Write")
            putJsonObject("input") { put("file_path", "src/version.ts"); put("content", "export const VERSION = \"1.1.0\";\n") }
        },
        evNullTurn("queued_message_added", ts = T + 1_000) { put("queueId", "q1"); put("text", STEER) },
        evNullTurn("queued_message_removed", ts = T + 1_000) { put("queueId", "q1"); put("reason", "flushed") },
        evNullTurn("queued_message_deferred", ts = T + 1_000) { put("queueId", "q1"); put("text", STEER) },
    )

    /** The form is open: the ruled waiting copy. */
    val waiting: ChatFixtures.Folded by lazy { ChatFixtures.fold(*parked.toTypedArray()) }

    /** The operator Stopped (nothing open any more): OpenCode sends it with the next message. */
    val afterStop: ChatFixtures.Folded by lazy {
        ChatFixtures.fold(*parked.toTypedArray(), ev("turn_end", "t1", ts = T + 2_000) { put("outcome", "cancelled") })
    }

    /** Rejected: T1 cancelled, OpenCode runs the steer in the continuation T2. */
    val delivered: ChatFixtures.Folded by lazy {
        ChatFixtures.fold(
            *parked.toTypedArray(),
            ev("approval_resolved", "t1", ts = T + 2_000) { put("requestId", "req-w"); put("decision", "deny") },
            ev("turn_end", "t1", ts = T + 2_000) { put("outcome", "cancelled") },
            ev("turn_started", "t2", ts = T + 3_000) { put("continuation", true) },
            ev("queued_message_delivered", "t2", ts = T + 3_000) { put("queueId", "q1"); put("text", STEER); put("via", "steer") },
        )
    }
}

private fun ComposeContentTestRule.transcript(fixture: ChatFixtures.Folded, skin: TetherSkin = TetherSkin.Studio, wellHeight: androidx.compose.ui.unit.Dp = WellHeightPhone) {
    mainClock.autoAdvance = false
    setContent {
        ChatHost(skin, wellHeight) {
            ChatTranscript(
                projection = fixture.projection,
                tree = fixture.tree,
                showThinking = false,
                onFetchTurns = { _, _ -> },
                zone = ChatFixtures.zone,
                listState = LazyListState(),
            )
        }
    }
    mainClock.advanceTimeBy(700)
    waitForIdle()
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class PendingSteerBubbleBehaviourTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun theBlocksCarryTheRuledCopyWhileTheFormIsOpenAndTheNextMessageCopyAfterAStop() {
        val open = pendingSteerBlocks(PendingSteerFixtures.waiting.projection).single()
        assertEquals(PENDING_STEER_NOTE, pendingSteerNote(open.blockId))
        assertEquals(PendingSteerFixtures.STEER, open.text)
        assertTrue(open.steered == true)
        val stopped = pendingSteerBlocks(PendingSteerFixtures.afterStop.projection).single()
        assertEquals(PENDING_STEER_NEXT_NOTE, pendingSteerNote(stopped.blockId))
        assertNull(pendingSteerNote("user:t1:q1"))
        assertTrue(pendingSteerBlocks(PendingSteerFixtures.delivered.projection).isEmpty())
    }

    @Test
    fun aParkedSteerIsAWaitingBubbleAtTheFoot() {
        rule.transcript(PendingSteerFixtures.waiting)
        rule.onAllNodesWithTag(PENDING_STEER_TAG).assertCountEquals(1)
        rule.onAllNodesWithText(PENDING_STEER_NOTE).assertCountEquals(1)
        rule.onAllNodesWithText(STEERED_STAMP).assertCountEquals(0)
    }

    /** R2 (chat-view.tsx BlockView MessageFooter copyText=block.text, hasTime=false): the waiting bubble has Copy and no time. */
    @Test
    fun theWaitingBubbleHasCopyWithoutATimeAndCopiesTheSteersText() {
        val copied = mutableListOf<String>()
        rule.mainClock.autoAdvance = false
        rule.setContent {
            ChatHost(TetherSkin.Studio, WellHeightPhone) {
                CompositionLocalProvider(LocalMessageCopier provides MessageCopier { copied += it; true }) {
                    ChatTranscript(
                        projection = PendingSteerFixtures.waiting.projection,
                        tree = PendingSteerFixtures.waiting.tree,
                        showThinking = false,
                        onFetchTurns = { _, _ -> },
                        zone = ChatFixtures.zone,
                        listState = LazyListState(),
                    )
                }
            }
        }
        rule.mainClock.advanceTimeBy(700)
        rule.waitForIdle()
        val inPending = hasAnyAncestor(hasTestTag(PENDING_STEER_TAG))
        rule.onAllNodes(hasTestTag(MESSAGE_COPY_TAG) and inPending).assertCountEquals(1)
        rule.onAllNodes(hasTestTag(MESSAGE_TIME_TAG) and inPending).assertCountEquals(0)
        // The semantics click (TalkBack's path): on a phone the right-docked timeline rail overlays the row's end edge, as the web's
        // `.timeline` (pointer-events: auto) does, so a touch at the key's centre lands on the rail (R2 open item).
        rule.onNode(hasTestTag(MESSAGE_COPY_TAG) and inPending).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertEquals(listOf(PendingSteerFixtures.STEER), copied)
    }

    @Test
    fun afterTheRejectTheSteerIsTheContinuationTurnsMessageAndNotPendingAnyMore() {
        val p = PendingSteerFixtures.delivered.projection
        assertTrue(p.turnsById.getValue("t2").blocksById.containsKey("user:t2:q1"))
        assertTrue(p.turnsById.getValue("t1").blocksById.keys.none { it.endsWith(":q1") })
        rule.transcript(PendingSteerFixtures.delivered)
        rule.onAllNodesWithTag(PENDING_STEER_TAG).assertCountEquals(0)
        rule.onAllNodesWithText(PENDING_STEER_NOTE).assertCountEquals(0)
        rule.onAllNodesWithText(STEERED_STAMP).assertCountEquals(1)
    }
}

private val exactPending = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f))

private fun ComposeContentTestRule.snapPending(skin: TetherSkin, fixture: ChatFixtures.Folded, name: String) {
    transcript(fixture, skin)
    onNodeWithTag(PENDING_STEER_TAG).assertExists()
    onNodeWithTag(WellTag).captureRoboImage("src/test/screenshots/$name/${skin.id}-phone.png", roborazziOptions = exactPending)
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class PendingSteerPhoneScreenshotTest(private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun waiting() = rule.snapPending(skin, PendingSteerFixtures.waiting, "chat-pending-steer")

    @Test fun afterStop() = rule.snapPending(skin, PendingSteerFixtures.afterStop, "chat-pending-steer-next")

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = TetherSkin.entries.map { arrayOf<Any>(it) }
    }
}
