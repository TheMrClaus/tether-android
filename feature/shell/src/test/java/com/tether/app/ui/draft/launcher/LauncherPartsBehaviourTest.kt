package com.tether.app.ui.draft.launcher

import androidx.compose.foundation.layout.padding
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Text
import com.tether.app.client.SelectControl
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.mode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** W10d-A P4: the behaviour of SegmentedEffort and LauncherSettingsGrid (spec sections 5-6, 8). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi", fontScale = 1.3f)
class LauncherPartsBehaviourTest {
    @get:Rule val rule = createComposeRule()

    private fun show(content: @Composable () -> Unit) = rule.setContent {
        TetherTheme(TetherSkin.Studio.mode) { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.padding(12.dp)) { content() } }
    }

    // ---- SegmentedEffort ----

    @Test fun theSegmentsAreTheModelsOwnList() {
        show { SegmentedEffort(LauncherFixtures.effort(6), null, {}) }
        rule.onAllNodesWithTag("launcher-effort-default").assertCountEquals(1)
        for (v in listOf("low", "medium", "high", "xhigh", "max")) rule.onNodeWithTag(LauncherEffortTags.segment(v)).assertExists()
        rule.onNodeWithTag(LauncherEffortTags.segment("ultra")).assertDoesNotExist()
    }

    @Test fun theLevelInForceIsSelectedAndAnnounced() {
        show { SegmentedEffort(LauncherFixtures.effort(4, value = "medium"), null, {}) }
        rule.onNodeWithTag(LauncherEffortTags.segment("medium")).assertIsSelected()
        rule.onNodeWithTag(LauncherEffortTags.segment("high")).assertIsNotSelected()
        rule.onNodeWithTag(LauncherEffortTags.segment("medium")).assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.RadioButton))
    }

    @Test fun aTapPicksThatLevel() {
        var picked: String? = null
        show { SegmentedEffort(LauncherFixtures.effort(4), null, { picked = it }) }
        rule.onNodeWithTag(LauncherEffortTags.segment("low")).performClick()
        assertEquals("low", picked)
    }

    @Test fun everySegmentIsATouchTargetAtFontScale13() {
        show { SegmentedEffort(LauncherFixtures.effort(8), null, {}) }
        for (v in listOf("default", "off", "low", "medium", "high", "xhigh", "max", "ultra")) {
            rule.onNodeWithTag(LauncherEffortTags.segment(v)).assertHeightIsAtLeast(44.dp).assertWidthIsAtLeast(56.dp)
        }
    }

    @Test fun aPickNeverReflowsTheRow() {
        val value = mutableStateOf("low")
        show { SegmentedEffort(SelectControl(value.value, LauncherFixtures.effort(8).options), null, {}) }
        val before = rule.onNodeWithTag(LauncherEffortTags.segment("high")).getUnclippedBoundsInRoot().let { it.right - it.left }
        value.value = "high"
        rule.waitForIdle()
        val after = rule.onNodeWithTag(LauncherEffortTags.segment("high")).getUnclippedBoundsInRoot().let { it.right - it.left }
        assertEquals("the selected (600-weight) segment keeps its width", before.value, after.value, 0.5f)
    }

    @Test fun everySegmentReservesItsSemiboldWidth() {
        show { SegmentedEffort(LauncherFixtures.effort(8), null, {}) }
        rule.onAllNodesWithTag(LauncherEffortTags.Reserve, useUnmergedTree = true).assertCountEquals(8)
    }

    @Test fun noneIsAnInertFocusablePill() {
        show { SegmentedEffort(null, "This model has no effort setting", {}) }
        rule.onNodeWithTag(LauncherEffortTags.None).assertExists().assertHasNoClickAction()
        rule.onNodeWithTag(LauncherEffortTags.None).assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Effort. This model has no effort setting")))
        rule.onNodeWithTag(LauncherEffortTags.None).assertHeightIsAtLeast(44.dp)
    }

    @Test fun absentDrawsNothing() {
        show { SegmentedEffort(null, null, {}) }
        rule.onNodeWithTag(LauncherEffortTags.Group).assertDoesNotExist()
        rule.onNodeWithTag(LauncherEffortTags.None).assertDoesNotExist()
    }

    // ---- LauncherSettingsGrid ----

    @Test fun cellsFollowTheHarness() {
        fun kinds(o: com.tether.app.client.DraftSessionOptions) = launcherGridCells(o, "/w", "Local checkout", "").map { it.kind }
        assertEquals(listOf(LauncherCellKind.Workspace, LauncherCellKind.Isolation, LauncherCellKind.Mode, LauncherCellKind.Name), kinds(LauncherFixtures.claude()))
        assertEquals(listOf(LauncherCellKind.Workspace, LauncherCellKind.Isolation, LauncherCellKind.Approvals, LauncherCellKind.Name), kinds(LauncherFixtures.reasonix()))
        assertEquals(listOf(LauncherCellKind.Workspace, LauncherCellKind.Isolation, LauncherCellKind.Name), kinds(LauncherFixtures.gemini()))
    }

    @Test fun anOddLastCellTakesTheWholeRow() {
        val cells = launcherGridCells(LauncherFixtures.gemini(), "/w", "Local checkout", "")
        val rows = launcherGridRows(cells, 2)
        assertEquals(listOf(2, 1), rows.map { it.size })
        assertEquals(LauncherCellKind.Name, rows.last().single().kind)
        assertEquals(listOf(4), launcherGridRows(launcherGridCells(LauncherFixtures.claude(), "/w", "x", ""), 4).map { it.size })
    }

    @Test fun aCellOpensItsSelect() {
        val opened = mutableListOf<LauncherCellKind>()
        show { Grid(LauncherFixtures.claude(), onOpen = { opened += it }) }
        rule.onNodeWithTag(LauncherGridTags.Workspace).performClick()
        rule.onNodeWithTag(LauncherGridTags.Isolation).performClick()
        rule.onNodeWithTag(LauncherGridTags.Mode).performClick()
        assertEquals(listOf(LauncherCellKind.Workspace, LauncherCellKind.Isolation, LauncherCellKind.Mode), opened)
    }

    @Config(fontScale = 1.0f)
    @Test fun everyCellIsATargetWithAName() {
        show { Grid(LauncherFixtures.claude(), onOpen = {}) }
        for (tag in listOf(LauncherGridTags.Workspace, LauncherGridTags.Isolation, LauncherGridTags.Mode, LauncherGridTags.Name)) {
            rule.onNodeWithTag(tag).assertHeightIsAtLeast(60.dp).assertWidthIsAtLeast(44.dp)
        }
        rule.onNodeWithTag(LauncherGridTags.Workspace).assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Workspace, ~/git/tether")))
        rule.onNodeWithTag(LauncherGridTags.Workspace).assertHasClickAction()
        rule.onNodeWithTag(LauncherGridTags.Mode).assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Permission mode, Manual")))
    }

    @Test fun theNameFieldTypes() {
        var typed = ""
        show { Grid(LauncherFixtures.claude(), onName = { typed = it }) }
        rule.onNodeWithTag(LauncherGridTags.NameField).performTextInput("Sidebar")
        assertEquals("Sidebar", typed)
    }

    @Test fun theAutoChipLivesInTheModeCellAndWorktreeDetailsUnderTheGrid() {
        show {
            Grid(
                LauncherFixtures.opencode(),
                autoChip = { Text("AUTO-CHIP", modifier = androidx.compose.ui.Modifier.testTag("chip")) },
                worktreeDetails = { Text("WT-DETAILS", modifier = androidx.compose.ui.Modifier.testTag("wt")) },
            )
        }
        val mode = rule.onNodeWithTag(LauncherGridTags.Mode, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val chip = rule.onNodeWithTag("chip", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val grid = rule.onNodeWithTag(LauncherGridTags.Grid).getUnclippedBoundsInRoot()
        val wt = rule.onNodeWithTag("wt", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("the chip sits inside the Mode cell", chip.top >= mode.top && chip.bottom <= mode.bottom + 0.5.dp)
        assertTrue("details are full width under the last cell", wt.top >= mode.bottom)
        assertTrue((grid.right - grid.left) > 0.dp)
    }

    @Test fun aDangerModeSaysItInWords() {
        val cell = launcherGridCells(LauncherFixtures.claude("bypassPermissions"), "/w", "Local checkout", "").first { it.kind == LauncherCellKind.Mode }
        assertTrue(cell.danger)
        assertEquals("Auto", cell.value)
    }

    // ---- P4-FIX1: fill the well, focus ring, shared label line, 60dp floor ----

    private fun w(d: androidx.compose.ui.unit.Dp) = d.value

    @Test fun effortRowOf4FillsTheWell() = rowFills(4)
    @Test fun effortRowOf6FillsTheWell() = rowFills(6)
    @Test fun effortRowOf8FillsTheWell() = rowFills(8)

    private fun rowFills(n: Int) {
        run {
            show { SegmentedEffort(LauncherFixtures.effort(n), null, {}) }
            val values = LauncherFixtures.effort(n).options.map { it.value.ifEmpty { "default" } }
            val well = rule.onNodeWithTag(LauncherEffortTags.Group).getUnclippedBoundsInRoot()
            val boxes = values.map { rule.onNodeWithTag(LauncherEffortTags.segment(it)).getUnclippedBoundsInRoot() }
            for ((_, row) in boxes.groupBy { it.top.value.toInt() }) {
                // Compose rounds each weighted segment down to a whole pixel: allow 1px per segment.
                assertEquals("row of $n fills to the well's end edge", w(well.right), row.maxOf { w(it.right) }, row.size / rule.density.density + 0.1f)
                // and the row's LAST segment ends exactly on the well's end: the remainder pixels belong to it (0px tolerance at the row end)
                val d = rule.density.density
                assertEquals("row of $n: last segment ends exactly at the well's end", Math.round(w(well.right) * d), Math.round(row.maxOf { w(it.right) } * d))
            }
        }
    }

    @Test fun noEffortLabelOverflowsItsSegmentAt13() {
        show { SegmentedEffort(LauncherFixtures.effort(8), null, {}) }
        for (v in listOf("default", "off", "low", "medium", "high", "xhigh", "max", "ultra")) {
            val out = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            rule.onNodeWithTag(LauncherEffortTags.segment(v), useUnmergedTree = true).fetchSemanticsNode().children
                .firstNotNullOfOrNull { it.config.getOrNull(SemanticsActions.GetTextLayoutResult) }?.action?.invoke(out)
            val seg = rule.onNodeWithTag(LauncherEffortTags.segment(v)).getUnclippedBoundsInRoot()
            val room = (w(seg.right) - w(seg.left) - 20f) * rule.density.density
            assertTrue("$v: one line and its line width ${out.firstOrNull()?.let { it.getLineRight(0) - it.getLineLeft(0) }} fits the ${room}px of its segment", out.isNotEmpty() && out[0].lineCount == 1 && out[0].getLineRight(0) - out[0].getLineLeft(0) <= room + 1f)
        }
    }

    /** P4-FIX2: the golden's own Part(Effort8) at 1.3x; every value selected in turn (600 weight on that label). */
    @Test fun noLabelOfTheGoldensOwnEffort8ClipsAt13() {
        val sel = mutableStateOf("ultra")
        // reference labels: each segment's own text and style, drawn unconstrained below the Part, to measure the ink a label SHOULD have
        val refs = mutableStateOf<Map<String, Pair<androidx.compose.ui.text.AnnotatedString, androidx.compose.ui.text.TextStyle>>>(emptyMap())
        rule.setContent {
            TetherTheme(TetherSkin.Studio.mode) {
                androidx.compose.foundation.layout.Column {
                    Part(PartShot.Effort8, sel.value)
                    for ((v, ts) in refs.value) {
                        val bgc = if (ts.second.color.luminance() < 0.5f) androidx.compose.ui.graphics.Color.White else androidx.compose.ui.graphics.Color.Black
                        androidx.compose.foundation.layout.Box(
                            androidx.compose.ui.Modifier.testTag("ref-$v").fillMaxWidth().height(60.dp).background(bgc),
                            contentAlignment = androidx.compose.ui.Alignment.CenterStart,
                        ) {
                            Text(ts.first, style = ts.second, softWrap = false, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Clip,
                                modifier = androidx.compose.ui.Modifier.padding(start = 10.dp).wrapContentWidth(androidx.compose.ui.Alignment.Start, unbounded = true))
                        }
                    }
                }
            }
        }
        val d = rule.density.density
        val values = listOf("default", "off", "low", "medium", "high", "xhigh", "max", "ultra")
        val fails = mutableListOf<String>()
        fun layoutOf(v: String): androidx.compose.ui.text.TextLayoutResult? {
            val out = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            rule.onNodeWithTag(LauncherEffortTags.segment(v), useUnmergedTree = true).fetchSemanticsNode().children
                .firstNotNullOfOrNull { it.config.getOrNull(SemanticsActions.GetTextLayoutResult) }?.action?.invoke(out)
            return out.firstOrNull()
        }
        /** Horizontal ink span (first, last column) of pixels that differ from bg inside the box, or null. */
        fun inkSpan(px: androidx.compose.ui.graphics.PixelMap, x0: Int, x1: Int, yMid: Int, bg: androidx.compose.ui.graphics.Color): IntRange? {
            var lo = Int.MAX_VALUE; var hi = Int.MIN_VALUE
            for (x in x0..x1) for (y in (yMid - 20)..(yMid + 20)) {
                val c = px[x, y]
                if (kotlin.math.abs(c.red - bg.red) + kotlin.math.abs(c.green - bg.green) + kotlin.math.abs(c.blue - bg.blue) > 0.15f) { lo = minOf(lo, x); hi = maxOf(hi, x); break }
            }
            return if (lo > hi) null else lo..hi
        }
        for (pick in values) {
            sel.value = if (pick == "default") "" else pick
            rule.waitForIdle()
            refs.value = values.mapNotNull { v -> layoutOf(v)?.layoutInput?.let { v to (it.text to it.style) } }.toMap()
            rule.waitForIdle()
            val img = rule.onRoot().captureToImage().toPixelMap()
            for (v in values) {
                val out = layoutOf(v)
                val b = rule.onNodeWithTag(LauncherEffortTags.segment(v), useUnmergedTree = true).getBoundsInRoot()
                val segW = (w(b.right) - w(b.left)) * d
                // the label's FULL width: re-measure its own text and style unconstrained, one line, so an ellipsized or clipped label still reports what it needs
                val lineW = if (out == null) -1f else out.layoutInput.let { li ->
                    androidx.compose.ui.text.TextMeasurer(li.fontFamilyResolver, li.density, li.layoutDirection)
                        .measure(li.text, li.style, softWrap = false, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Clip).let { it.getLineRight(0) - it.getLineLeft(0) }
                }
                val need = kotlin.math.ceil(lineW.toDouble()).toFloat() + 20f * d
                if (out == null || out.lineCount != 1 || segW < need - 0.5f) fails += "sel=$pick $v: segment ${segW}px < label ${lineW}px + 20dp (${need}px), lines=${out?.lineCount}"
                // placement probe: the 2px columns just OUTSIDE the content bounds (inside the 10dp padding); a label wider than or shifted out of its content box inks there
                val cL = kotlin.math.floor((w(b.left) + 10f) * d).toInt(); val cR = kotlin.math.ceil((w(b.right) - 10f) * d).toInt()
                val pbg = img[((w(b.left) + 4f) * d).toInt(), ((w(b.top) + w(b.bottom)) / 2f * d).toInt()]
                val py0 = ((w(b.top) + w(b.bottom)) / 2f * d).toInt() - 6; val py1 = py0 + 12
                for (x in (cL - 2 until cL) + (cR until cR + 2)) for (y in py0..py1) {
                    val c = img[x, y]
                    if (kotlin.math.abs(c.red - pbg.red) + kotlin.math.abs(c.green - pbg.green) + kotlin.math.abs(c.blue - pbg.blue) > 0.15f) { fails += "sel=$pick $v: label ink in the padding column x=$x y=$y"; break }
                }
                // ink probe: the label's RENDERED ink span (inside its segment) must be at least its unconstrained ink span - 1px
                val yMid = ((w(b.top) + w(b.bottom)) / 2f * d).toInt()
                val segBg = img[((w(b.left) + 4f) * d).toInt(), yMid]
                val got = inkSpan(img, kotlin.math.ceil(w(b.left) * d).toInt() + 1, kotlin.math.floor(w(b.right) * d).toInt() - 2, yMid, segBg)
                val rb = rule.onNodeWithTag("ref-$v", useUnmergedTree = true).getBoundsInRoot()
                val rMid = ((w(rb.top) + w(rb.bottom)) / 2f * d).toInt()
                val refBg = img[2, ((w(rb.top)) * d).toInt() + 2]
                val want = inkSpan(img, 0, (w(rb.right) * d).toInt() - 1, rMid, refBg)
                if (want == null) { fails += "sel=$pick $v: no reference ink"; continue }
                val gotW = if (got == null) 0 else got.last - got.first + 1
                val wantW = want.last - want.first + 1
                if (gotW < wantW - 1) fails += "sel=$pick $v: rendered label ink ${gotW}px < unconstrained ink ${wantW}px - 1px"
            }
        }
        assertTrue(fails.joinToString("\n"), fails.isEmpty())
    }

    private fun androidx.compose.ui.graphics.ImageBitmap.px(xDp: Float, yDp: Float, density: Float): Int =
        toPixelMap()[(xDp * density).toInt(), (yDp * density).toInt()].toArgb()

    private fun ringAbove(tag: String): Boolean {
        val node = rule.onNodeWithTag(tag)
        val b = node.getBoundsInRoot()
        val img = rule.onRoot().captureToImage()
        val d = rule.density.density
        val c = img.px((w(b.left) + w(b.right)) / 2f, w(b.top) - 3f, d)
        return c == accentArgb
    }

    private var accentArgb = 0
    private var inputMode: androidx.compose.ui.input.InputModeManager? = null

    /** A clickable only takes focus in keyboard mode (touch mode has no focus): the D-pad / keyboard case. */
    private fun keyboardFocus(tag: String) {
        rule.runOnIdle { inputMode!!.requestInputMode(androidx.compose.ui.input.InputMode.Keyboard) }
        rule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.RequestFocus)
        rule.waitForIdle()
        rule.onNodeWithTag(tag).assertIsFocused()
    }

    private fun showWithAccent(content: @Composable () -> Unit) = rule.setContent {
        TetherTheme(TetherSkin.Studio.mode) {
            accentArgb = com.tether.app.ui.theme.LocalTetherTokens.current.accent.toArgb()
            inputMode = androidx.compose.ui.platform.LocalInputModeManager.current
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.padding(12.dp)) { content() }
        }
    }

    @Test fun aFocusedSegmentDrawsTheAccentRing() {
        showWithAccent { SegmentedEffort(LauncherFixtures.effort(4), null, {}) }
        assertTrue("no ring before focus", !ringAbove(LauncherEffortTags.segment("low")))
        keyboardFocus(LauncherEffortTags.segment("low"))
        assertTrue("2dp accent ring above the focused segment", ringAbove(LauncherEffortTags.segment("low")))
    }

    @Test fun aFocusedCellDrawsTheAccentRing() {
        showWithAccent { Grid(LauncherFixtures.claude()) }
        assertTrue("no ring before focus", !ringAbove(LauncherGridTags.Mode))
        keyboardFocus(LauncherGridTags.Mode)
        assertTrue("2dp accent ring above the focused cell", ringAbove(LauncherGridTags.Mode))
    }

    private fun labelTops(o: com.tether.app.client.DraftSessionOptions): List<Float> {
        show { Grid(o, autoChip = if (o.mode != null) ({ Text("AUTO", modifier = androidx.compose.ui.Modifier.padding(top = 30.dp)) }) else null) }
        val labels = rule.onAllNodesWithTag(LauncherGridTags.Label, useUnmergedTree = true)
        return (0 until labels.fetchSemanticsNodes().size).map { w(labels[it].getUnclippedBoundsInRoot().top) }
    }

    private fun assertRowsShareALine(tops: List<Float>) {
        for (row in tops.chunked(2).filter { it.size == 2 }) assertEquals("labels of a row share a top", row[0], row[1], 0.5f)
    }

    @Config(fontScale = 1.0f)
    @Test fun cellLabelsShareALinePerRow10() { assertRowsShareALine(labelTops(LauncherFixtures.opencode())) }

    @Test fun cellLabelsShareALinePerRow13() { assertRowsShareALine(labelTops(LauncherFixtures.opencode())) }

    @Config(fontScale = 1.0f)
    @Test fun claudeLabelsShareALinePerRow10() { assertRowsShareALine(labelTops(LauncherFixtures.claude())) }

    @Config(fontScale = 0.8f)
    @Test fun aMinimalCellStillHolds60dp() {
        show { Grid(LauncherFixtures.claude()) }
        for (tag in listOf(LauncherGridTags.Isolation, LauncherGridTags.Mode)) rule.onNodeWithTag(tag).assertHeightIsAtLeast(60.dp)
    }

    @Composable
    private fun Grid(
        o: com.tether.app.client.DraftSessionOptions,
        onOpen: (LauncherCellKind) -> Unit = {},
        onName: (String) -> Unit = {},
        autoChip: (@Composable () -> Unit)? = null,
        worktreeDetails: (@Composable () -> Unit)? = null,
    ) = LauncherSettingsGrid(o, "~/git/tether", "Local checkout", "", onName, onOpen, autoChip = autoChip, worktreeDetails = worktreeDetails)
}
