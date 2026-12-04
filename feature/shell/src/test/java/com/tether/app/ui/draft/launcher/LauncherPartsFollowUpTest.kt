package com.tether.app.ui.draft.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.tether.app.client.ControlOption
import com.tether.app.client.SelectControl
import com.tether.app.ui.theme.LocalTetherTokens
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

/** W10d-A parts follow-up: balanced effort rows, the clamp, one label style, the pressed overlay, tile ids. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi", fontScale = 1.0f)
class LauncherPartsFollowUpTest {
    @get:Rule val rule = createComposeRule()

    private fun show(skin: TetherSkin = TetherSkin.Studio, content: @Composable () -> Unit) = rule.setContent {
        TetherTheme(skin.mode) { Box(Modifier.padding(12.dp)) { content() } }
    }

    private fun d() = rule.density.density

    // ---- balanced rows (P4 r3 N2) ----

    @Test fun sixLevelsBalanceTo3Plus3() = assertEquals(listOf(3, 3), effortRows(List(6) { 150 }, 5, 800))
    @Test fun eightLevelsBalanceTo4Plus4() = assertEquals(listOf(4, 4), effortRows(List(8) { 150 }, 5, 800))
    @Test fun fourLevelsStayOneRow() = assertEquals(listOf(4), effortRows(List(4) { 150 }, 5, 800))
    @Test fun balancingNeverAddsARowAndFallsBackToGreedyWhenARowWouldOverflow() {
        val n = listOf(100, 100, 100, 100, 100, 400)
        assertEquals(listOf(5, 1), effortRows(n, 5, 600)) // balanced 3+3 would put 100+100+400 (+gaps) = 610 on a 600 row
        for (k in 1..12) assertTrue(effortRows(List(k) { 150 }, 5, 800).size <= greedyRows(List(k) { 150 }, 5, 800).size)
    }

    @Test fun theRealSixLevelRowIs3Plus3AtFontScale1() {
        // the golden's nesting (12dp + 12dp panel padding): a 364dp well, where six levels do not fit one row
        show { Box(Modifier.padding(12.dp)) { SegmentedEffort(LauncherFixtures.effort(6), null, {}) } }
        val tops = listOf("default", "low", "medium", "high", "xhigh", "max")
            .map { rule.onNodeWithTag(LauncherEffortTags.segment(it)).getUnclippedBoundsInRoot().top.value }
        val rows = tops.groupBy { it.toInt() }.values.map { it.size }
        assertEquals("rows by segment count", listOf(3, 3), rows)
    }

    // ---- clamp (P4 r3 N4) ----

    @Config(fontScale = 2.0f)
    @Test fun aLabelWiderThanTheWellWrapsInsideItsSegmentAndNeverLeavesTheWell() {
        val long = "A very long effort label that is wider than the well"
        val effort = SelectControl("a", listOf(ControlOption("a", long), ControlOption("b", "Low")))
        show { SegmentedEffort(effort, null, {}) }
        val well = rule.onNodeWithTag(LauncherEffortTags.Group).getUnclippedBoundsInRoot()
        val innerRight = well.right.value // the tag sits inside the border and padding: this is the row's own width
        for (v in listOf("a", "b")) {
            val seg = rule.onNodeWithTag(LauncherEffortTags.segment(v)).getUnclippedBoundsInRoot()
            assertTrue("$v: segment right ${seg.right.value} <= well inner right $innerRight", seg.right.value <= innerRight + 0.5f)
        }
        val seg = rule.onNodeWithTag(LauncherEffortTags.segment("a")).getUnclippedBoundsInRoot()
        val out = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        rule.onNodeWithTag(LauncherEffortTags.segment("a"), useUnmergedTree = true).fetchSemanticsNode().children
            .firstNotNullOfOrNull { it.config.getOrNull(SemanticsActions.GetTextLayoutResult) }?.action?.invoke(out)
        val room = (seg.right.value - seg.left.value - 20f) * d()
        val r = out.first()
        assertTrue("ink ${r.getLineRight(0) - r.getLineLeft(0)}px inside the ${room}px of its segment", r.getLineRight(0) - r.getLineLeft(0) <= room + 1f)
        assertTrue("wraps to at most 2 lines, got ${r.lineCount}", r.lineCount in 2..2)
        val last = rule.onNodeWithTag(LauncherEffortTags.segment("b")).getUnclippedBoundsInRoot()
        assertEquals("the row ends at the well", Math.round(innerRight * d()), Math.round(maxOf(last.right.value, seg.right.value) * d()))
    }

    // ---- one label style (P3 r2 N4) ----

    @Test fun theCaptionAndTheEffortLabelResolveOneStyle() {
        val seen = mutableMapOf<String, TextStyle>()
        var shared: TextStyle? = null
        rule.setContent {
            TetherTheme(TetherSkin.Studio.mode) {
                shared = launcherLabelStyle()
                CompositionLocalProvider(LocalLabelStyleSink provides { k, s -> seen[k] = s }) {
                    androidx.compose.foundation.layout.Column {
                        AccountsCaption(AccountCardsFixtures.two())
                        SegmentedEffort(LauncherFixtures.effort(4), null, {})
                        LauncherBlockHead("1 · Harness")
                        LauncherSettingsGrid(LauncherFixtures.claude(), "~/git/tether", "Local checkout", "", {}, {})
                    }
                }
            }
        }
        rule.waitForIdle()
        fun key(s: TextStyle) = listOf(s.fontFamily, s.fontSize, s.fontWeight, s.letterSpacing, s.color)
        val want = key(shared!!)
        assertEquals("caption", want, key(seen["caption"]!!))
        assertEquals("effort label", want, key(seen["effort"]!!))
        assertEquals("block label", want, key(seen["block"]!!))
        assertEquals("grid cell label", want, key(seen["grid"]!!))
        assertEquals(11f, shared!!.fontSize.value, 0f)
        assertEquals(650, shared!!.fontWeight!!.weight)
    }

    // ---- pressed overlay (P2 r1 N3) ----

    private fun pressedPixel(skin: TetherSkin): Triple<Int, Color, Color> {
        val src = MutableInteractionSource()
        var graphite: Color = Color.Unspecified
        var shade: Color = Color.Unspecified
        var mineral: Color = Color.Unspecified
        rule.setContent {
            TetherTheme(skin.mode) {
                val t = LocalTetherTokens.current
                graphite = t.graphite; shade = t.pressShade; mineral = t.mineral
                Box(Modifier.background(t.mineral).padding(12.dp)) {
                    CompositionLocalProvider(LocalHarnessTileSources provides mapOf("codex" to src)) {
                        HarnessStrip(stripTiles, "claude", {})
                    }
                }
            }
        }
        rule.runOnIdle { src.tryEmit(PressInteraction.Press(Offset.Zero)) }
        rule.waitForIdle()
        val b = rule.onNodeWithTag(harnessTileTag("codex")).getUnclippedBoundsInRoot()
        val img = rule.onRoot().captureToImage().toPixelMap()
        // 6dp inside the tile's left edge: past the 1dp border, before the logo (12dp padding)
        val px = img[((b.left.value + 6f) * d()).toInt(), ((b.top.value + b.bottom.value) / 2f * d()).toInt()]
        return Triple(px.toArgb(), shade.compositeOver(graphite), shade.compositeOver(mineral))
    }

    private fun close(a: Int, b: Int) = listOf(16, 8, 0).all { Math.abs(((a shr it) and 255) - ((b shr it) and 255)) <= 2 }

    private fun assertPressedOverGraphite(skin: TetherSkin) {
        val (px, want, _) = pressedPixel(skin)
        assertTrue("$skin pressed pixel ${Integer.toHexString(px)} vs graphite+shade ${Integer.toHexString(want.toArgb())}", close(px, want.toArgb()))
    }

    @Test fun aPressedTileIsPressShadeOverGraphiteInLight() = assertPressedOverGraphite(TetherSkin.Studio)
    @Test fun aPressedTileIsPressShadeOverGraphiteInDark() = assertPressedOverGraphite(TetherSkin.StudioDark)

    // ---- tile ids ----

    private val acp = listOf(
        HarnessTileUi("acp", "Agent A", null, available = true, accountCount = 1, id = "acp:a"),
        HarnessTileUi("acp", "Agent B", null, available = true, accountCount = 1, id = "acp:b"),
    )

    @Test fun twoTilesOfOneProviderSelectIndependentlyById() {
        val sel = mutableStateOf<String?>("acp:a")
        val got = mutableListOf<String>()
        show { HarnessStrip(acp, sel.value, { got += it; sel.value = it }) }
        rule.onNodeWithTag(harnessTileTag("acp:a")).assertIsSelected()
        rule.onNodeWithTag(harnessTileTag("acp:b")).assertIsNotSelected()
        rule.onNodeWithTag(harnessTileTag("acp:b")).performClick()
        assertEquals(listOf("acp:b"), got)
        rule.onNodeWithTag(harnessTileTag("acp:b")).assertIsSelected()
        rule.onNodeWithTag(harnessTileTag("acp:a")).assertIsNotSelected()
    }

    @Test fun twoTilesOfOneProviderBothShowTheProvidersLogo() {
        show { HarnessStrip(acp, null, {}) }
        rule.onAllNodesWithTag(harnessLogoTag("acp"), useUnmergedTree = true).assertCountEquals(2)
        rule.onAllNodesWithTag(harnessLogoTag("acp:a"), useUnmergedTree = true).assertCountEquals(0)
        rule.onAllNodesWithTag(harnessLogoTag("acp:b"), useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun anInjectedSourceUnderATileIdDrivesOnlyThatTile() {
        val src = MutableInteractionSource()
        var graphite: Color = Color.Unspecified
        var shade: Color = Color.Unspecified
        rule.setContent {
            TetherTheme(TetherSkin.Studio.mode) {
                val t = LocalTetherTokens.current
                graphite = t.graphite; shade = t.pressShade
                Box(Modifier.background(t.mineral).padding(12.dp)) {
                    CompositionLocalProvider(LocalHarnessTileSources provides mapOf("acp:b" to src)) {
                        HarnessStrip(acp, null, {})
                    }
                }
            }
        }
        rule.runOnIdle { src.tryEmit(PressInteraction.Press(Offset.Zero)) }
        rule.waitForIdle()
        val img = rule.onRoot().captureToImage().toPixelMap()
        fun px(tag: String): Int {
            val b = rule.onNodeWithTag(harnessTileTag(tag)).getUnclippedBoundsInRoot()
            return img[((b.left.value + 6f) * d()).toInt(), ((b.top.value + b.bottom.value) / 2f * d()).toInt()].toArgb()
        }
        assertTrue("acp:b is pressed", close(px("acp:b"), shade.compositeOver(graphite).toArgb()))
        assertTrue("acp:a is untouched", close(px("acp:a"), graphite.toArgb()))
    }

    @Test fun anOddCountBalancesWithTheEarlierRowsLarger() {
        assertEquals(listOf(4, 3), effortRows(List(7) { 150 }, 5, 800))
        assertEquals(listOf(3, 2, 2), effortRows(List(7) { 150 }, 5, 480))
    }

    @Test fun theDefaultIdIsTheProvider() {
        assertEquals("claude", stripTiles[0].id)
    }
}
