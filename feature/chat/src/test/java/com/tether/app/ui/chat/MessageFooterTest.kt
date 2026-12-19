package com.tether.app.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.tether.app.protocol.model.TurnBlock
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** W10c-A: the message footer (time + Copy), T1-T7 of the plan. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi", shadows = [NoMagnifier::class])
class MessageFooterTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val userBlock = TurnBlock(blockId = "user:t1", kind = "user_message", text = "Please run the whole suite now.", steered = true, queueId = "q1")
    private val agentBlock = TurnBlock(blockId = "t1:m0", kind = "message", text = "**Done** with `code` here.", done = true)
    private val dp get() = rule.density.density

    private fun px(v: Float) = v / dp

    @Test fun t1_alignment_userAtBubbleEnd_agentAtColumnRightEdge() {
        rule.setContent {
            ChatHost(TetherSkin.Studio) {
                Column(Modifier.fillMaxWidth().testTag("message-column")) {
                    UserBubble(userBlock, timeLabel = "02:00", attribution = null, copyText = userBlock.text)
                    AgentBubble(TurnBlock("t1:m1", "message", text = "Hello", done = true), timeLabel = "03:00", copyText = "Hello")
                }
            }
        }
        rule.waitForIdle()
        val userText = rule.onNodeWithText("Please run the whole suite now.").fetchSemanticsNode().boundsInRoot
        val userTime = rule.onNodeWithText("02:00").fetchSemanticsNode().boundsInRoot
        val columnBox = rule.onNodeWithTag("message-column").fetchSemanticsNode().boundsInRoot
        // CHANGED (R1, studio.css:408-413): the user block is full width, so its time sits at the content end: column edge less 1dp border and 12dp padding.
        assertEquals("user time right edge = bubble content end", px(columnBox.right) - 13f, px(userTime.right), 0.5f)
        assertTrue("a short message ends well before the content end", px(userTime.right) - px(userText.right) > 40f)
        val agentText = rule.onNodeWithText("Hello").fetchSemanticsNode().boundsInRoot
        val column = rule.onNodeWithTag("message-column").fetchSemanticsNode().boundsInRoot
        val agentTime = rule.onNodeWithText("03:00").fetchSemanticsNode().boundsInRoot
        // CHANGED (was: agent time right edge = text end): a one-word reply's footer sits at the message column's right edge.
        // R3: on a phone the footer stops 8dp short of the end (the timeline rail, studio.css:436-439).
        assertEquals("agent time right edge = message column right edge less the rail inset", px(column.right) - 8f, px(agentTime.right), 0.5f)
        assertTrue("a one-word reply's text ends well before the column edge", px(column.right) - px(agentText.right) > 40f)
        val agentCopy = rule.onAllNodes(hasTestTag(MESSAGE_COPY_TAG))[1].fetchSemanticsNode().boundsInRoot
        val userCopy = rule.onAllNodes(hasTestTag(MESSAGE_COPY_TAG))[0].fetchSemanticsNode().boundsInRoot
        assertTrue("agent order is Copy then time", agentCopy.center.x < agentTime.center.x)
        assertTrue("user order is Copy then time", userCopy.center.x < userTime.center.x)
    }

    @Test fun t2_copyPutsTheStoredTextExactly() {
        val copied = mutableListOf<String>()
        rule.setContent {
            ChatHost(TetherSkin.Studio) {
                CompositionLocalProvider(LocalMessageCopier provides MessageCopier { copied += it; true }) {
                    Column {
                        UserBubble(userBlock, timeLabel = "02:00", attribution = UserAttribution(UserAttribution.Kind.Instruction, HANDOVER_INSTRUCTION_LABEL), copyText = userBlock.text)
                        AgentBubble(agentBlock, timeLabel = "03:00", copyText = agentBlock.text)
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.onAllNodes(hasTestTag(MESSAGE_COPY_TAG))[0].performClick()
        rule.onAllNodes(hasTestTag(MESSAGE_COPY_TAG))[1].performClick()
        assertEquals(listOf(userBlock.text, agentBlock.text), copied)
    }

    @Test fun t3_feedbackShowsThenResets() {
        var ok = true
        rule.setContent {
            ChatHost(TetherSkin.Studio) {
                CompositionLocalProvider(LocalMessageCopier provides MessageCopier { ok }) {
                    UserBubble(userBlock, timeLabel = "02:00", attribution = null, copyText = userBlock.text)
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(MESSAGE_COPY_TAG).performClick()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText(MESSAGE_COPIED).assertExists()
        rule.mainClock.advanceTimeBy(1300)
        rule.onNodeWithText(MESSAGE_COPIED).assertExists()
        rule.mainClock.advanceTimeBy(300)
        rule.onNodeWithText(MESSAGE_COPIED).assertDoesNotExist()
        ok = false
        rule.mainClock.autoAdvance = true
        rule.onNodeWithTag(MESSAGE_COPY_TAG).performClick()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText(MESSAGE_COPY_FAILED).assertExists()
        rule.mainClock.advanceTimeBy(1800)
        rule.onNodeWithText(MESSAGE_COPY_FAILED).assertExists()
        rule.mainClock.advanceTimeBy(300)
        rule.onNodeWithText(MESSAGE_COPY_FAILED).assertDoesNotExist()
    }

    @Test fun t4_noCopyWhereThereIsNoTimeFooterOrNoText() {
        rule.setContent {
            ChatHost(TetherSkin.Studio) {
                Column {
                    // neither a time nor a copy text: no footer, so no Copy (a text without a time has Copy: the pending steer, R2)
                    UserBubble(userBlock, timeLabel = "", attribution = null, copyText = null)
                    // an interrupted-only agent block: blank text
                    AgentBubble(TurnBlock("t1:m2", "message", text = "", aborted = true, done = true), timeLabel = "03:00", copyText = "")
                    // the public 4-arg overload (DraftLaunching's) never passes a copy text
                    UserBubble(userBlock, timeLabel = "04:00")
                }
            }
        }
        rule.waitForIdle()
        assertEquals(0, rule.onAllNodes(hasTestTag(MESSAGE_COPY_TAG)).fetchSemanticsNodes().size)
        rule.onNodeWithText("04:00").assertExists()
    }

    @Test fun t5_footerHeightIsTheSameWithAndWithoutCopy() {
        var showCopy by mutableStateOf(true)
        var scaleState by mutableStateOf(1.0f)
        rule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, scaleState)) {
                ChatHost(TetherSkin.Studio) {
                    Column {
                        UserBubble(userBlock, timeLabel = "02:00", attribution = null, copyText = if (showCopy) userBlock.text else null)
                        AgentBubble(agentBlock, timeLabel = "03:00", copyText = if (showCopy) agentBlock.text else null)
                    }
                }
            }
        }
        for (scale in listOf(1.0f, 1.3f, 2.0f)) {
            rule.runOnIdle { scaleState = scale; showCopy = true }
            rule.waitForIdle()
            val withCopy = rule.onAllNodes(hasTestTag(MESSAGE_FOOTER_TAG)).fetchSemanticsNodes().map { it.size.height / dp }
            rule.runOnIdle { showCopy = false }
            rule.waitForIdle()
            val without = rule.onAllNodes(hasTestTag(MESSAGE_FOOTER_TAG)).fetchSemanticsNodes().map { it.size.height / dp }
            assertEquals(2, withCopy.size)
            withCopy.zip(without).forEachIndexed { i, (a, b) -> assertEquals("footer height side $i at fontScale $scale", b, a, 0.5f) }
        }
    }

    @Test fun t6_copyTouchBoxIsAtLeast44dp() {
        rule.setContent {
            ChatHost(TetherSkin.Studio) { UserBubble(userBlock, timeLabel = "02:00", attribution = null, copyText = userBlock.text) }
        }
        rule.waitForIdle()
        val b = rule.onNodeWithTag(MESSAGE_COPY_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue("touch width ${px(b.width)}dp >= 44", px(b.width) >= 44f - 0.5f)
        assertTrue("touch height ${px(b.height)}dp >= 44", px(b.height) >= 44f - 0.5f)
    }

    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
    private class MenuSpy : androidx.compose.foundation.text.contextmenu.provider.TextContextMenuProvider {
        @Volatile var shown: androidx.compose.foundation.text.contextmenu.provider.TextContextMenuDataProvider? = null

        override suspend fun showTextContextMenu(dataProvider: androidx.compose.foundation.text.contextmenu.provider.TextContextMenuDataProvider) {
            shown = dataProvider
            try {
                kotlinx.coroutines.awaitCancellation()
            } finally {
                if (shown === dataProvider) shown = null
            }
        }

        fun press(key: Any) {
            val menu = checkNotNull(shown) { "no text toolbar is open" }
            val item = menu.data().components.filterIsInstance<androidx.compose.foundation.text.contextmenu.data.TextContextMenuItem>().first { it.key == key }
            item.onClick(object : androidx.compose.foundation.text.contextmenu.data.TextContextMenuSession { override fun close() = Unit })
        }
    }

    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
    @Test fun t7_longPressStillSelectsAndTheCopyChipNeverJoinsTheSelection() {
        val menu = MenuSpy()
        rule.setContent {
            CompositionLocalProvider(
                androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuToolbarProvider provides menu,
                LocalMessageCopier provides MessageCopier { true },
            ) {
                ChatHost(TetherSkin.Studio) {
                    SelectableRow { UserBubble(userBlock, timeLabel = "02:00", attribution = null, copyText = userBlock.text) }
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(MESSAGE_COPY_TAG).performClick()
        rule.waitForIdle()
        // the chip is showing while the selection is made
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText(MESSAGE_COPIED).assertExists()
        rule.onNodeWithText("Please run the whole suite now.").performTouchInput { longClick(center) }
        var spins = 0
        // the selection gesture finishes on its own threads: give it real time as well as frames (ta-1f4t, host load)
        while (menu.shown == null && spins++ < 1_500) { Thread.sleep(10); rule.mainClock.advanceTimeBy(50) }
        menu.press(androidx.compose.foundation.text.contextmenu.data.TextContextMenuKeys.SelectAllKey)
        rule.mainClock.advanceTimeBy(50)
        menu.press(androidx.compose.foundation.text.contextmenu.data.TextContextMenuKeys.CopyKey)
        rule.mainClock.advanceTimeBy(50)
        val clipboard = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
            .getSystemService(android.content.ClipboardManager::class.java)
        // The copy lands once the selection has settled: wait for the event, not a fixed number of frames (ta-1f4t).
        var waits = 0
        while (clipboard.primaryClip == null && waits++ < 200) { Thread.sleep(25); rule.mainClock.advanceTimeBy(50) }
        val copied = checkNotNull(clipboard.primaryClip?.getItemAt(0)?.text?.toString()) { "nothing was copied" }
        assertTrue("the message text is selected: $copied", copied.contains("Please run the whole suite now."))
        assertTrue("the time is part of the selection (as before): $copied", copied.contains("02:00"))
        assertTrue("the chip text never joins the selection: $copied", !copied.contains(MESSAGE_COPIED))
    }
}
