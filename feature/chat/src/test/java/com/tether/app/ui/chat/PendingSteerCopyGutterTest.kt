package com.tether.app.ui.chat

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.tether.app.protocol.model.TurnBlock
import com.tether.app.ui.theme.TetherSkin
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * W122 COPY-GUTTER (tether e777c7dd app/studio.css): on a phone the right-docked timeline rail overlays the transcript's end edge, and
 * the waiting steer bubble's time-less footer put Copy under it. While the rail shows, that footer ends where the rail's column starts,
 * so Copy's whole 44dp touch box is clear of the rail and a touch reaches it; a footer with a time keeps its place.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class PendingSteerCopyGutterTest {
    @get:Rule val rule = createComposeRule()

    private val inPending = hasAnyAncestor(hasTestTag(PENDING_STEER_TAG))

    private fun waitingTranscript(copied: MutableList<String>) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            ChatHost(TetherSkin.Studio, WellHeightPhone) {
                CompositionLocalProvider(LocalMessageCopier provides MessageCopier { copied += it; true }) {
                    ChatTranscript(
                        projection = CopyGutterFixtures.waiting.projection,
                        tree = CopyGutterFixtures.waiting.tree,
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
    }

    @Test
    fun theWaitingCopyKeysTouchBoxEndsWhereTheRailStarts() {
        waitingTranscript(mutableListOf())
        val copy = rule.onNode(hasTestTag(MESSAGE_COPY_TAG) and inPending).getUnclippedBoundsInRoot()
        val rail = rule.onNodeWithTag(TIMELINE_TAG).getUnclippedBoundsInRoot()
        // The tagged node is Copy's 44dp touch box itself (it overflows the 16dp glyph's layout box by 14dp a side, MessageFooter.kt).
        // Within one pixel: at 420dpi 44dp is 115.5px and lays out as 116px (44.19dp).
        assertEquals(MessageCopyTouch.value, (copy.right - copy.left).value, 1f / 2.625f)
        val gap = rail.left - copy.right
        println("COPY-GUTTER gap: touch right ${copy.right}, rail left ${rail.left}, gap $gap")
        // At least 1dp clear of the rail (the web note's bar: the block's 1px border is the clearance, studio.css COPY-GUTTER) ...
        assertTrue("Copy's touch box ends at ${copy.right}, the rail starts at ${rail.left}: gap $gap, under 1dp", gap >= 1.dp)
        // ... and ends right at it (within the block's 1dp border and rounding), not anywhere left of it.
        assertTrue("Copy's touch box ends $gap before the rail", gap < 3.dp)
    }

    @Test
    fun aTouchOnTheWaitingCopyKeyCopiesTheSteer() {
        val copied = mutableListOf<String>()
        waitingTranscript(copied)
        rule.onNode(hasTestTag(MESSAGE_COPY_TAG) and inPending).performClick()
        rule.waitForIdle()
        assertEquals(listOf(CopyGutterFixtures.STEER), copied)
    }

    @Test
    fun aTimedUserFooterKeepsItsPlaceBesideTheRail() {
        val block = TurnBlock(blockId = "user:t1:0", kind = "user", text = "Write the version file.")
        var clearance by mutableStateOf(0.dp)
        rule.setContent {
            ChatHost(TetherSkin.Studio, WellHeightPhone) {
                UserBubble(block, timeLabel = "07:01", attribution = null, copyText = block.text, railClearance = clearance)
            }
        }
        val before = rule.onNodeWithTag(MESSAGE_FOOTER_TAG).getUnclippedBoundsInRoot()
        clearance = 37.6.dp
        rule.waitForIdle()
        assertEquals(before, rule.onNodeWithTag(MESSAGE_FOOTER_TAG).getUnclippedBoundsInRoot())
    }
}

private object CopyGutterFixtures {
    const val STEER = "Also add a test for the empty file."
    private const val T = 7 * 3_600_000L + 60_000L

    val waiting: ChatFixtures.Folded by lazy {
        ChatFixtures.fold(
            com.tether.app.protocol.reduce.ev("turn_started", "t1", ts = T) { put("idempotencyKey", "k-t1") },
            com.tether.app.protocol.reduce.ev("user_message_accepted", "t1", ts = T) { put("text", "Write the version file.") },
            com.tether.app.protocol.reduce.ev("tool_start", "t1", ts = T) { put("toolId", "tool-w"); put("name", "Write") },
            com.tether.app.protocol.reduce.ev("approval_request", "t1", ts = T) { put("requestId", "req-w"); put("toolId", "tool-w"); put("name", "Write") },
            com.tether.app.protocol.reduce.evNullTurn("queued_message_added", ts = T + 1_000) { put("queueId", "q1"); put("text", STEER) },
            com.tether.app.protocol.reduce.evNullTurn("queued_message_removed", ts = T + 1_000) { put("queueId", "q1"); put("reason", "flushed") },
            com.tether.app.protocol.reduce.evNullTurn("queued_message_deferred", ts = T + 1_000) { put("queueId", "q1"); put("text", STEER) },
        )
    }
}
