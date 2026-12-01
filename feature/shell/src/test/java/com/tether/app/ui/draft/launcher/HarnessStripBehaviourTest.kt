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

    @Test fun aFlingSettlesWithATileAtTheStartEdge() {
        val many = (1..9).map { HarnessTileUi("p$it", "Harness$it", null, available = true, accountCount = 1) }
        show(tiles = many)
        rule.onNodeWithTag(HARNESS_STRIP_TAG).performTouchInput { swipeWithVelocity(Offset(right - 20f, centerY), Offset(right - 500f, centerY), endVelocity = 4000f) }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(3000)
        rule.waitForIdle()
        val d = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().resources.displayMetrics.density
        val tiles = rule.onAllNodes(SemanticsMatcher("a tile") {
            it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("launcher-harness-p") == true
        }).fetchSemanticsNodes().map { it.boundsInRoot }
        // Robolectric measurement (snap on): the first whole tile settles at ~23dp (strip edge 8dp + padding 4dp + one
        // gap-ish remainder); a free fling (snap removed) leaves it at ~64dp. 30dp separates the two.
        val firstWhole = tiles.first { it.width / d > 100f }
        assertTrue("the first whole tile did not settle at the start edge: ${firstWhole.left / d}dp", firstWhole.left / d < 30f)
        rule.onNodeWithTag(harnessTileTag("p1")).assertDoesNotExist() // it scrolled
    }
}
