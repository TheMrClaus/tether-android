package com.tether.app.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuToolbarProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuDataProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuProvider
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalFoundationApi::class)
private class ToolbarSpy : TextContextMenuProvider {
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

/**
 * ta-9bon: the phone rail takes pointers only in its marks' band. Under the rest of the column the transcript is
 * the finger's: long-press selects, a swipe scrolls. A press on a mark still scrubs, also out of the band.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi", shadows = [NoMagnifier::class])
class TimelineHitBandTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val spy = ToolbarSpy()
    private val list = LazyListState()

    /** Prompts whose replies are full-width prose, so there is text under the rail. */
    private val prose: ChatFixtures.Folded = ChatFixtures.fold(
        *(1..12).flatMap { k ->
            ChatFixtures.turn("t$k", "Prompt $k", List(60) { "word" }.joinToString(" "), 3_600_000L + k * 60_000L).toList()
        }.toTypedArray(),
    )

    private fun show() {
        rule.setContent {
            CompositionLocalProvider(LocalTextContextMenuToolbarProvider provides spy) {
                ChatHost(TetherSkin.StudioDark) {
                    ChatTranscript(
                        projection = prose.projection, tree = prose.tree, showThinking = false, onFetchTurns = { _, _ -> },
                        zone = ChatFixtures.zone, listState = list,
                    )
                }
            }
        }
        rule.waitForIdle()
    }

    private fun rail() = rule.onNodeWithTag(TIMELINE_TAG)
    private fun bubbleShown() = rule.onAllNodes(hasTestTag(TIMELINE_BUBBLE_TAG)).fetchSemanticsNodes().isNotEmpty()
    private fun scroll() = rule.runOnIdle { list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset }
    private fun px(dp: Float) = dp * rule.density.density

    /** The first and last mark centres, rail px. */
    private fun stack(): Pair<Float, Float> {
        val cluster = TimelineModel.cluster(10, rail().fetchSemanticsNode().boundsInRoot.height, rule.density.density)
        return cluster.top to cluster.top + cluster.height
    }

    private fun swipeDownFrom(y: Float) {
        rail().performTouchInput {
            down(Offset(width / 2f, y))
            repeat(8) { moveBy(Offset(0f, 20f * density)) }
            up()
        }
        rule.waitForIdle()
    }

    @Test fun aLongPressUnderTheRailOutsideTheBandSelectsTheText() {
        show()
        val railBounds = rail().fetchSemanticsNode().boundsInRoot
        val well = rule.onNodeWithTag(WellTag).fetchSemanticsNode().boundsInRoot
        val bandTop = stack().first - px(TimelineModel.HOVER_SLOP)
        // A reply line under the rail, above the band.
        val text = rule.onAllNodes(hasText("word word", substring = true), useUnmergedTree = true)
            .fetchSemanticsNodes().map { it.boundsInRoot }
            .first { it.right > railBounds.left + px(10f) && maxOf(it.top, well.top) + px(12f) < minOf(it.bottom, bandTop) }
        val at = Offset(railBounds.left + px(6f), maxOf(text.top, well.top) + px(8f))
        rule.onNodeWithTag(WellTag).performTouchInput { longClick(at - Offset(well.left, well.top)) }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(600)
        rule.waitForIdle()
        assertTrue("a selection opened its toolbar", spy.shown != null)
        assertFalse(bubbleShown())
    }

    @Test fun aSwipeUnderTheRailOutsideTheBandScrollsTheTranscript() {
        show()
        val before = scroll()
        swipeDownFrom(px(40f))
        assertNotEquals(before, scroll())
        assertFalse(bubbleShown())
    }

    @Test fun aScrubGoesOnOutOfTheBandAndReleaseJumps() {
        show()
        val start = rule.visibleMarks().last()
        assertEquals(11, start)
        val spanDp = maxOf(120f, rail().fetchSemanticsNode().boundsInRoot.height / rule.density.density * 0.32f)
        val reached = start + Math.round(-200f / spanDp * 11)
        fun assertScrubbedTo(index: Int) {
            assertTrue(bubbleShown())
            rule.onNode(hasTestTag(TIMELINE_BUBBLE_TAG) and hasAnyDescendant(hasText("Prompt ${index + 1}")), useUnmergedTree = true).assertExists()
        }
        rail().performTouchInput { down(slotOffset(9, 10)) }
        rule.waitForIdle()
        // One move, straight out of the band (it arrives typed Exit).
        rail().performTouchInput { moveBy(Offset(0f, -200f * density)) }
        rule.waitForIdle()
        assertScrubbedTo(reached)
        // And back past the band's other end.
        rail().performTouchInput { moveBy(Offset(0f, 260f * density)) }
        rule.waitForIdle()
        assertScrubbedTo(start)
        rail().performTouchInput { moveBy(Offset(0f, -260f * density)) }
        rule.waitForIdle()
        assertScrubbedTo(reached)
        rail().performTouchInput { up() }
        rule.waitForIdle()
        assertFalse(bubbleShown())
        rule.assertRowOnWebJumpLine("Prompt ${reached + 1}", list)
    }

    @Test fun justInsideEitherEdgeOfTheBandIsTheRails() {
        show()
        val (first, last) = stack()
        for (y in listOf(first - px(17f), last + px(17f))) {
            val before = scroll()
            rail().performTouchInput { down(Offset(width / 2f, y)) }
            rule.waitForIdle()
            assertTrue("bubble at $y", bubbleShown())
            rail().performTouchInput { cancel() }
            rule.waitForIdle()
            assertEquals(before, scroll())
        }
    }

    @Test fun justAboveTheBandIsTheTranscripts() {
        show()
        val before = scroll()
        swipeDownFrom(stack().first - px(20f))
        assertNotEquals(before, scroll())
        assertFalse(bubbleShown())
    }

    @Test fun justBelowTheBandIsTheTranscripts() {
        show()
        val before = scroll()
        swipeDownFrom(stack().second + px(20f))
        assertNotEquals(before, scroll())
        assertFalse(bubbleShown())
    }

    @Test fun aWheelBrowseHoldsWhileTheMouseStaysOnTheRailOutsideTheBand() {
        show()
        val rest = rule.visibleMarks()
        rail().performMouseInput {
            moveTo(slotOffset(4, 10))
            scroll(-3f)
        }
        rule.waitForIdle()
        val browsed = rule.visibleMarks()
        assertNotEquals(rest, browsed)
        rail().performMouseInput { moveTo(Offset(width / 2f, 20f)) }
        rule.waitForIdle()
        assertFalse(bubbleShown())
        assertEquals(browsed, rule.visibleMarks())
        rail().performMouseInput { moveTo(Offset(width / 2f, -40f)) }
        rule.waitForIdle()
        assertEquals(rest, rule.visibleMarks())
    }
}
