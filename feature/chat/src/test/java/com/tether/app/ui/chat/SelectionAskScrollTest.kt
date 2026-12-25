package com.tether.app.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuToolbarProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuDataProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuProvider
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalFoundationApi::class)
private class ScrollMenuSpy : TextContextMenuProvider {
    @Volatile var shown: TextContextMenuDataProvider? = null

    override suspend fun showTextContextMenu(dataProvider: TextContextMenuDataProvider) {
        shown = dataProvider
        try {
            kotlinx.coroutines.awaitCancellation()
        } finally {
            if (shown === dataProvider) shown = null
        }
    }
}

private const val ONE = "Zulu."
private val MANY = "Quebec " + "romeo sierra tango uniform victor whiskey xray yankee ".repeat(3) + "papa."

private fun longChat(): ChatFixtures.Folded {
    fun filler(n: Int) = (1..8).joinToString("\n\n") { "Filler $n line $it." }
    val events = (1..9).flatMap { n ->
        val reply = if (n == 5) "${filler(n)}\n\n$ONE\n\n$MANY\n\n${filler(n)}" else filler(n)
        ChatFixtures.turn("t$n", "Prompt $n.", reply, ChatFixtures.T_IDLE + n * 60_000L).toList()
    }
    return ChatFixtures.fold(*events.toTypedArray())
}

/** ta-vcf2: the chip follows the selected words through the scroll: hidden while they are out of view, back when they return. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi", shadows = [NoMagnifier::class])
class SelectionAskScrollTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val spy = ScrollMenuSpy()
    private val list = LazyListState()

    private fun show() {
        val chat = longChat()
        rule.setContent {
            CompositionLocalProvider(LocalTextContextMenuToolbarProvider provides spy) {
                ChatHost(TetherSkin.StudioDark) {
                    val actions = MessageActions(onReply = { _, _, _ -> }, replyingTo = null, forkBlocks = emptyMap(), onFork = {})
                        .withAsk(SelectionAsk(FORK_WAIT_TEXT) {}) // tth-4gb4: only the waiting chip floats
                    CompositionLocalProvider(LocalMessageActions provides actions) {
                        ChatTranscript(
                            projection = chat.projection, tree = chat.tree, showThinking = true, onFetchTurns = { _, _ -> },
                            zone = ChatFixtures.zone, listState = list, showTimeline = false,
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun well(): Rect = rule.onNodeWithTag("chat-transcript").fetchSemanticsNode().boundsInRoot

    private fun nodes(text: String): List<SemanticsNode> =
        rule.onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes()

    private fun scroll(px: Float) {
        rule.runOnIdle { list.dispatchRawDelta(px) }
        rule.waitForIdle()
    }

    /** Scrolls until the top of [text]'s node is at [y] (root px), unclipped. */
    private fun moveTop(text: String, y: Float) {
        repeat(200) {
            val node = nodes(text).firstOrNull()
            if (node == null) {
                scroll(-400f)
            } else {
                val delta = node.positionInRoot.y - y
                if (kotlin.math.abs(delta) < 1.5f) return
                scroll(delta)
            }
        }
        error("could not bring '$text' to $y")
    }

    private fun height(text: String) = nodes(text).first().size.height.toFloat()

    private fun chipShown(): Boolean {
        val all = rule.onAllNodesWithTag("selection-ask-chip", useUnmergedTree = true)
        if (all.fetchSemanticsNodes().isEmpty()) return false
        return runCatching { all[0].assertIsDisplayed() }.isSuccess
    }

    private fun settle() {
        rule.mainClock.advanceTimeBy(600)
        rule.waitForIdle()
    }

    private fun selectOne() {
        show()
        moveTop(ONE, well().center.y)
        rule.onNodeWithText(ONE, substring = true, useUnmergedTree = true).performTouchInput { longClick(centerLeft + Offset(24f, 0f)) }
        rule.waitUntil(20_000) { spy.shown != null }
        settle()
        rule.waitUntil(20_000) { chipShown() }
    }

    private fun selectMany() {
        show()
        moveTop(MANY.take(20), well().center.y - 200f)
        rule.onNodeWithText(MANY.take(20), substring = true, useUnmergedTree = true).performTouchInput {
            down(Offset(24f, 10f))
            advanceEventTime(1_000)
            moveTo(Offset(width / 2f, height - 10f))
            up()
        }
        rule.waitUntil(20_000) { spy.shown != null }
        settle()
        rule.waitUntil(20_000) { chipShown() }
    }

    private fun assertAt(text: String, top: Float, shown: Boolean, why: String) {
        moveTop(text, top)
        settle()
        assertEquals(why, shown, chipShown())
    }

    @Test fun oneWordScrolledOutAtTheTopHidesTheChipAndComesBack() {
        selectOne()
        val h = height(ONE)
        val well = well()
        assertAt(ONE, well.top - h - 20f, false, "20px above the transcript")
        assertAt(ONE, well.top - h - 400f, false, "far above")
        assertAt(ONE, well.center.y, true, "scrolled back")
    }

    @Test fun oneWordScrolledOutAtTheBottomHidesTheChipAndComesBack() {
        selectOne()
        val well = well()
        assertAt(ONE, well.bottom + 20f, false, "20px below the transcript")
        assertAt(ONE, well.bottom + 400f, false, "far below")
        assertAt(ONE, well.center.y, true, "scrolled back")
    }

    @Test fun aWordPartlyInViewKeepsTheChip() {
        selectOne()
        val h = height(ONE)
        val well = well()
        assertAt(ONE, well.top - h / 2f, true, "half under the top edge")
        assertAt(ONE, well.bottom - h / 2f, true, "half over the bottom edge")
    }

    @Test fun severalLinesScrolledOutHideTheChipAndPartlyVisibleLinesShowIt() {
        selectMany()
        val text = MANY.take(20)
        val h = height(text)
        val well = well()
        assertTrue("the selection spans lines", h > 150f)
        assertAt(text, well.top - h / 3f, true, "first line above the top edge")
        assertAt(text, well.top - h - 20f, false, "all lines above")
        assertAt(text, well.center.y, true, "back")
        assertAt(text, well.bottom - h / 3f, true, "last lines below the bottom edge")
        assertAt(text, well.bottom + 20f, false, "all lines below")
        assertAt(text, well.center.y, true, "back again")
    }

    /** ta-dhvk, through the real layer: a word on the first line has no room for the toolbar above, so the chip goes under it. */
    private fun assertOnTheFirstLine() {
        selectOne()
        val well = well()
        moveTop(ONE, well.top + 4f)
        settle()
        val d = rule.activity.resources.displayMetrics.density
        val text = nodes(ONE).first().let { it.positionInRoot.y + it.size.height }
        val toolbarTop = text + SELECTION_HANDLE_EXTENT_PX + 8f * d
        val toolbarBottom = toolbarTop + 48f * d
        val chip = rule.onNodeWithTag("selection-ask-chip", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("chip ${chip.top}..${chip.bottom} is under the toolbar $toolbarTop..$toolbarBottom", chip.top >= toolbarBottom)
        assertEquals("by the toolbar's margin", toolbarBottom + 8f * d, chip.top, 3f)
        // lower down, with room above, it is back 28dp under the text.
        moveTop(ONE, well.center.y)
        settle()
        val back = nodes(ONE).first().let { it.positionInRoot.y + it.size.height }
        val there = rule.onNodeWithTag("selection-ask-chip", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertEquals(28f, (there.top - back) / d, 2f)
    }

    @Test fun onTheFirstLineTheChipIsUnderTheToolbarsPlace() = assertOnTheFirstLine()

    @Test @Config(qualifiers = "w412dp-h915dp-xhdpi", shadows = [NoMagnifier::class])
    fun onTheFirstLineAtDensityTwo() = assertOnTheFirstLine()

    @Test @Config(qualifiers = "w412dp-h915dp-560dpi", shadows = [NoMagnifier::class])
    fun onTheFirstLineAtDensityThreeAndAHalf() = assertOnTheFirstLine()

    @Test fun aJumpOfSeveralScreensHidesTheChipAndTheReturnBringsItBack() {
        selectOne()
        val moved = list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset
        rule.runOnIdle { kotlinx.coroutines.runBlocking { list.scrollToItem(0) } }
        rule.waitForIdle()
        settle()
        assertFalse("jumped to the start", chipShown())
        rule.runOnIdle { kotlinx.coroutines.runBlocking { list.scrollToItem(moved.first, moved.second) } }
        rule.waitForIdle()
        settle()
        assertTrue("back", chipShown())
    }
}
