package com.tether.app.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.requestFocus
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * ACTROW-b: the step row's geometry and states at the web's values. A1 (studio.css:524-526: padding 0 12 0 33 on every row,
 * 48 dp floor), A2 (glyph 14), A7 (studio.css:542-545: the open sheet's row, the 2 dp violet focus ring), G1 (studio.css:523:
 * 2 dp inside an open group, the turn gap outside it), V1 (studio.css:545, globals.css:6167: media and the live window at 55).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class ActivityRowGeometryTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val dp get() = rule.density.density

    private fun reach(label: String) {
        rule.onNodeWithTag("chat-transcript").performScrollToNode(rowLabel(label))
    }

    private fun row(label: String): Rect = rule.onNode(rowLabel(label)).fetchSemanticsNode().boundsInRoot

    private fun part(label: String, tag: String): Rect =
        rule.onNode(hasTestTag(tag) and hasAnyAncestor(rowLabel(label)), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private fun near(want: Float, got: Float, what: String) = assertTrue("$what: want ${want}dp, got ${got}dp", abs(want - got) <= 0.6f)

    @Test fun everyRowStartsItsGlyphAt33DpAndIsAtLeast48DpTall() {
        rule.showTranscript(ActivityFixtures.rows, showThinking = true, groupsOpen = true)
        for (label in listOf("Ran git status, done", "Read chart.png")) { // a grouped row, and a Single
            reach(label)
            val r = row(label)
            val g = part(label, "activity-row-glyph")
            near(33f, (g.left - r.left) / dp, "$label glyph x")
            near(14f, g.width / dp, "$label glyph size")
            near(48f, r.height / dp, "$label height")
        }
    }

    @Test fun theVerbSitsAt55DpAndTheMediaTileUnderItAt55Dp() {
        rule.showTranscript(ActivityFixtures.rows, showThinking = true, groupsOpen = true)
        reach("Read chart.png")
        val r = row("Read chart.png")
        near(55f, (part("Read chart.png", "activity-row-verb").left - r.left) / dp, "verb x")
        val tile = rule.onNodeWithTag("tool-media").fetchSemanticsNode().boundsInRoot
        near(55f, (tile.left - r.left) / dp, "media tile x")
        // padding 4 0 8 55: the tile is 4 dp under the row, and runs to the lane's right edge (no end inset)
        near(4f, (tile.top - r.bottom) / dp, "media top gap")
    }

    @Test fun theLiveThinkingWindowStartsAt55Dp() {
        val live = ActivityFixtures.Script().apply { start("Think"); thinking("th1", "line one\nline two", done = false) }.fold()
        rule.showTranscript(live, showThinking = true)
        val r = rule.onNode(thinkingRow).fetchSemanticsNode().boundsInRoot
        val w = rule.onNodeWithTag(THINKING_LIVE_TAG).fetchSemanticsNode().boundsInRoot
        near(55f, (w.left - r.left) / dp, "live window x")
    }

    @Test fun rowsInsideAnOpenGroupAre2DpApart() {
        rule.showTranscript(ActivityFixtures.rows, showThinking = true, groupsOpen = true)
        reach("Read src/config.ts, done")
        near(2f, (row("Edited src/config.ts +1 −1, error").top - row("Read src/config.ts, done").bottom) / dp, "gap between grouped rows")
    }

    @Test fun twoUngroupedRowsOfOneTurnAreOneTurnGapApart() {
        rule.showTranscript(ActivityFixtures.singles, showThinking = true)
        val thought = rule.onNode(thinkingRow).fetchSemanticsNode().boundsInRoot
        val read = row("Read chart.png")
        near(16f, (read.top - thought.bottom) / dp, "gap between Single rows")
    }

    @Test fun theRowWhoseSheetIsOpenReadsExpandedAndTheOthersDoNot() {
        rule.showTranscript(ActivityFixtures.rows, showThinking = true, groupsOpen = true)
        fun state(label: String) = rule.onNode(rowLabel(label)).fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)
        reach("Ran git status, done")
        assertEquals("Collapsed", state("Ran git status, done"))
        rule.openRow("Ran git status, done")
        assertEquals("Expanded", state("Ran git status, done"))
        reach("Read src/config.ts, done")
        assertEquals("Collapsed", state("Read src/config.ts, done"))
    }

    /** The pixel [dpIn] dp inside the row's left edge, level with its middle. */
    private fun insideLeft(label: String, dpIn: Float): Color {
        val image = rule.onNodeWithTag(WellTag).captureToImage().toPixelMap()
        val well = rule.onNodeWithTag(WellTag).fetchSemanticsNode().boundsInRoot
        val r = row(label)
        return image[Math.round(r.left + dpIn * dp - well.left), Math.round(r.center.y - well.top)]
    }

    @Test fun keyboardFocusDrawsTheTwoDpVioletRingInsideTheRow() {
        var violet = Color.Unspecified
        var input: androidx.compose.ui.input.InputModeManager? = null
        rule.setContent { input = androidx.compose.ui.platform.LocalInputModeManager.current; ChatHost(TetherSkin.StudioDark) { violet = com.tether.app.ui.theme.LocalTetherTokens.current.violet; ActivityBoardContent(ActivityFixtures.rows, null, false, true, true, openKey = null) } }
        rule.waitForIdle()
        reach("Ran git status, done")
        rule.runOnUiThread { input!!.requestInputMode(androidx.compose.ui.input.InputMode.Keyboard) } // a touch-mode clickable takes no focus
        val before = insideLeft("Ran git status, done", 1f)
        rule.onNode(rowLabel("Ran git status, done")).requestFocus()
        rule.waitForIdle()
        rule.onNode(rowLabel("Ran git status, done")).assertIsFocused()
        val ring = insideLeft("Ran git status, done", 1f)
        assertNotEquals("the row took focus", before, ring)
        assertTrue("1 dp in is the violet ring: $ring vs $violet", abs(ring.red - violet.red) < 0.04f && abs(ring.green - violet.green) < 0.04f && abs(ring.blue - violet.blue) < 0.04f)
        // 3 dp in is past the 2 dp ring: not violet any more
        val past = insideLeft("Ran git status, done", 3f)
        assertTrue("3 dp in is clear of the ring: $past", abs(past.red - violet.red) > 0.04f || abs(past.green - violet.green) > 0.04f)
    }
}
