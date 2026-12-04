package com.tether.app.ui.draft.launcher

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeWithVelocity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.mode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

internal val stripTiles = listOf(
    HarnessTileUi("claude", "Claude", null, available = true, accountCount = 3),
    HarnessTileUi("codex", "Codex", null, available = true, accountCount = 1),
    HarnessTileUi("gemini", "Gemini", null, available = false, accountCount = 0),
)

/** W10d-A P2: the launcher harness strip's behaviours (tap, disabled, selected, targets, names, count, ring). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class HarnessStripBehaviourTest {
    @get:Rule val rule = createComposeRule()

    private fun show(
        selected: String? = "claude",
        tiles: List<HarnessTileUi> = stripTiles,
        fontScale: Float = 1f,
        skin: TetherSkin = TetherSkin.Studio,
        onSelect: (String) -> Unit = {},
    ) {
        rule.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale)) {
                TetherTheme(skin.mode) {
                    Box(Modifier.fillMaxWidth().padding(12.dp)) { HarnessStrip(tiles, selected, onSelect) }
                }
            }
        }
    }

    @Test fun tappingAnAvailableTileSelectsItsHarness() {
        val got = mutableListOf<String>()
        show(onSelect = { got += it })
        rule.onNodeWithTag(harnessTileTag("codex")).performClick()
        assertEquals(listOf("codex"), got)
    }

    @Test fun anUnavailableTileIsDisabledAndSkipped() {
        val got = mutableListOf<String>()
        show(onSelect = { got += it })
        rule.onNodeWithTag(harnessTileTag("gemini")).assertIsNotEnabled().performClick()
        rule.onNodeWithTag(harnessTileTag("claude")).assertIsEnabled()
        assertTrue("an unavailable tile selected: $got", got.isEmpty())
        rule.onNodeWithText("Unavailable", useUnmergedTree = true).assertExists()
    }

    @Test fun theSelectedTileIsAnnouncedAsSelectedARadioButton() {
        show(selected = "codex")
        rule.onNodeWithTag(harnessTileTag("codex")).assertIsSelected()
        rule.onNodeWithTag(harnessTileTag("claude")).assertIsNotSelected()
        val role = rule.onNodeWithTag(harnessTileTag("codex")).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Role)
        assertEquals(Role.RadioButton, role)
    }

    private fun assertTargets(scale: Float) {
        show(fontScale = scale)
        for (t in stripTiles) {
            val b = rule.onNodeWithTag(harnessTileTag(t.provider)).getUnclippedBoundsInRoot()
            assertTrue("${t.provider} is ${b.height} tall at ${scale}x", b.height >= 44.dp)
            assertTrue("${t.provider} is ${b.width} wide at ${scale}x", b.width >= 44.dp)
        }
    }

    @Test fun everyTileIsAtLeast44dpAtFontScale1() = assertTargets(1f)

    @Test fun everyTileIsAtLeast44dpAtFontScale13() = assertTargets(1.3f)

    @Test fun tilesSpeakTheirNameAndAccountCountOrUnavailable() {
        show()
        fun desc(p: String) = rule.onNodeWithTag(harnessTileTag(p)).fetchSemanticsNode().config
            .getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
        assertEquals("Claude, 3 accounts", desc("claude"))
        assertEquals("Codex", desc("codex"))
        assertEquals("Gemini, unavailable", desc("gemini"))
    }

    @Test fun theCountShowsOnlyAboveOneAccount() {
        show()
        rule.onNodeWithText("· 3", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("· 1", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun theStripIsAHarnessGroup() {
        show()
        val d = rule.onNodeWithTag(HARNESS_STRIP_TAG).fetchSemanticsNode().config
            .getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
        assertEquals("Harness", d)
    }

    @Test fun aVerifiedLogoTileCarriesTheLineStrongRingAndALetterTileDoesNot() {
        for (p in listOf("claude", "codex", "antigravity", "opencode", "pi", "reasonix", "dsh", "gemini")) {
            assertTrue("$p has a verified mark and must be ringed", harnessLogoHasRing(p))
        }
        assertFalse("a letter tile must not be ringed", harnessLogoHasRing("kimi"))
    }

    @Test fun theStripExposesSelectableGroupSemantics() {
        show()
        assertTrue(rule.onNodeWithTag(HARNESS_STRIP_TAG).fetchSemanticsNode().config.contains(SemanticsProperties.SelectableGroup))
    }

    @Test fun aLetterTileShowsItsGlyphAndAnUnsetGlyphFallsBackToTheLabelInitial() {
        show(tiles = listOf(
            HarnessTileUi("kimi", "Kimi", "Q", available = true, accountCount = 1),
            HarnessTileUi("mistral", "Mistral", null, available = true, accountCount = 1),
        ))
        rule.onNodeWithTag(harnessLogoTag("kimi"), useUnmergedTree = true).assertExists()
        rule.onNodeWithText("Q", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("K", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithText("M", useUnmergedTree = true).assertExists()
    }

    @Test fun theRowLeavesFocusRingRoomAndTheFirstTileStaysOnTheCallersEdge() {
        show()
        val strip = rule.onNodeWithTag(HARNESS_STRIP_TAG).getUnclippedBoundsInRoot()
        val first = rule.onNodeWithTag(harnessTileTag("claude")).getUnclippedBoundsInRoot()
        assertEquals("first tile on the 12dp edge", 12f, first.left.value, 0.5f)
        assertEquals("row widened 4dp to the left", 8f, strip.left.value, 0.5f)
        assertEquals("row widened 4dp to the right", 412f - 8f, strip.right.value, 0.5f)
    }

    // Unequal widths: label length drives the tile width.
    private val unequal = listOf("A", "Mid label", "Longer harness name", "Bo", "Quite a long label here", "Cy", "Medium one", "Z", "Another long harness")
        .mapIndexed { i, l -> HarnessTileUi("p${i + 1}", l, null, available = true, accountCount = 1) }

    private data class Edge(val left: Float, val right: Float, val tag: String)

    private fun tileEdges(): List<Edge> {
        val d = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().resources.displayMetrics.density
        return rule.onAllNodes(SemanticsMatcher("a tile") {
            it.config.getOrNull(SemanticsProperties.TestTag)?.let { t -> t.startsWith("launcher-harness-p") } == true
        }).fetchSemanticsNodes().map { Edge(it.positionInRoot.x / d, (it.positionInRoot.x + it.size.width) / d, it.config.getOrNull(SemanticsProperties.TestTag)!!) }
    }

    private fun settle() {
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(3000)
        rule.waitForIdle()
    }

    private fun position() = tileEdges().filter { it.right > 0f }.minBy { it.left }.let { it.tag to it.left }

    private fun assertSnapped(what: String, edge: Float, before: Pair<String, Float>?) {
        val lefts = tileEdges().map { it.left }
        assertTrue("$what: no tile left edge within 1dp of $edge: $lefts", lefts.any { kotlin.math.abs(it - edge) <= 1f })
        if (before != null) assertTrue("$what: the list did not scroll (still $before)", position() != before)
    }

    @Test fun aFlingAlwaysRestsATileOnTheStartEdgeWhateverTheDistanceAndVelocity() {
        show(tiles = unequal)
        val edge = rule.onNodeWithTag(harnessTileTag("p1")).getUnclippedBoundsInRoot().left.value // measured, before any scroll
        assertEquals("first tile on the 12dp edge", 12f, edge, 0.5f)
        val strip = rule.onNodeWithTag(HARNESS_STRIP_TAG)
        fun fwd(dist: Float, v: Float) {
            val before = position()
            strip.performTouchInput { swipeWithVelocity(Offset(right - 20f, centerY), Offset(right - 20f - dist, centerY), endVelocity = v) }
            settle()
            assertSnapped("forward fling dist=$dist v=$v", edge, before)
        }
        fwd(300f, 1500f)
        fwd(500f, 4000f)
        fwd(200f, 800f)
        val before = position()
        strip.performTouchInput { swipeWithVelocity(Offset(left + 20f, centerY), Offset(left + 20f + 400f, centerY), endVelocity = 2500f) }
        settle()
        assertSnapped("backward fling", edge, before)
        // a slow drag released mid-tile
        val b2 = position()
        strip.performTouchInput { swipe(Offset(right - 20f, centerY), Offset(right - 20f - 420f, centerY), durationMillis = 1500) }
        settle()
        assertSnapped("slow drag", edge, b2)
    }

    @Test fun theListEndsWithTheLastTileWholeAndFlingingBackReturnsTileOneToTheEdge() {
        show(tiles = unequal)
        val edge = rule.onNodeWithTag(harnessTileTag("p1")).getUnclippedBoundsInRoot().left.value
        val strip = rule.onNodeWithTag(HARNESS_STRIP_TAG)
        val stripRight = strip.getUnclippedBoundsInRoot().right.value
        fun assertLastWhole(what: String) {
            val last = tileEdges().firstOrNull { it.tag == harnessTileTag("p9") }
            assertTrue("$what: the last tile is not composed", last != null)
            assertTrue("$what: the last tile is cut: right ${last!!.right}dp > ${stripRight - 4f}dp", last.right <= stripRight - 4f + 0.5f)
        }
        repeat(6) { strip.performTouchInput { swipeWithVelocity(Offset(right - 20f, centerY), Offset(right - 520f, centerY), endVelocity = 5000f) }; settle() }
        assertLastWhole("after fling to the end")
        val atEnd = position()
        settle()
        assertEquals("the end position moved after settling", atEnd, position())
        // a slow drag to the end from a mid position
        repeat(8) { strip.performTouchInput { swipe(Offset(left + 20f, centerY), Offset(left + 20f + 500f, centerY), durationMillis = 600) }; settle() }
        assertTrue("did not return to the start", tileEdges().any { it.tag == harnessTileTag("p1") })
        repeat(8) { strip.performTouchInput { swipe(Offset(right - 20f, centerY), Offset(right - 20f - 600f, centerY), durationMillis = 2500) }; settle() }
        assertLastWhole("after slow drags to the end")
        val atEnd2 = position(); settle()
        assertEquals("the end position moved after settling", atEnd2, position())
        // back to the start
        repeat(8) { strip.performTouchInput { swipeWithVelocity(Offset(left + 20f, centerY), Offset(left + 20f + 500f, centerY), endVelocity = 5000f) }; settle() }
        val first = tileEdges().first { it.tag == harnessTileTag("p1") }
        assertEquals("tile 1 on the edge after flinging back", edge, first.left, 1f)
    }
}
