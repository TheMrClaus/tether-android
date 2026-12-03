package com.tether.app.ui.draft.launcher

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import com.tether.app.client.DraftComposerModel
import com.tether.app.client.DraftSessionOptions
import com.tether.app.ui.components.FixedKeyboardInset
import com.tether.app.ui.components.LocalKeyboardInset
import com.tether.app.ui.components.TetherLayoutClass
import com.tether.app.ui.draft.DraftComposerFrame
import com.tether.app.ui.draft.DraftComposerTags
import com.tether.app.ui.draft.DraftFixtures
import com.tether.app.ui.draft.DraftOptionsTags
import com.tether.app.ui.draft.DraftSheetActions
import com.tether.app.ui.draft.DraftSheetInputs
import com.tether.app.ui.draft.DraftTestClient
import com.tether.app.ui.draft.ModelBrowserTags
import com.tether.app.ui.draft.draftBrowserInputs
import com.tether.app.ui.draft.workspaceQuickPicks
import com.tether.app.ui.prefs.InMemoryDraftStore
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.ThemeMode
import com.tether.app.ui.theme.mode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import androidx.compose.ui.test.performScrollToNode
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

/**
 * W10d-A P5+6, design rows (design/w10d-a-p56-notes.md): the real sheet, a seeded draft through the real engine, the options
 * and the theme injected. The pixel samples are written and shape-checked on the Mac; their authoritative run is the Linux batch.
 */
abstract class LauncherDesignBase : LauncherSheetBase() {
    private val job2 = Job()

    @After fun stopDesign() = job2.cancel()

    protected fun build(
        options: DraftSessionOptions = LauncherFixtures.claude(),
        v151: Boolean = true,
        text: String = "",
        usageFailed: Boolean = false,
        providerLabels: Map<String, String> = emptyMap(),
        catalog: List<com.tether.app.client.ProviderCatalogEntry> = DraftFixtures.catalog,
        pick: Pair<String, String>? = null,
    ): DraftSheetInputs {
        val client = DraftTestClient(failOnSend = true).also { it.providerCatalog.value = catalog }
        val model = DraftComposerModel(client, InMemoryDraftStore(), CoroutineScope(Dispatchers.Unconfined + job2), currentWorkspace = { null })
        model.onOrigin(DraftFixtures.ORIGIN)
        model.refresh()
        if (pick != null) model.selectProviderAndModel(pick.first, pick.second) else model.selectProvider("work")
        model.setText(text)
        val state = model.state.value
        return DraftSheetInputs(
            state,
            draftBrowserInputs(state, catalog, DraftFixtures.providers, com.tether.app.ui.chat.IcuJsCollator.forLocale(java.util.Locale.US), 0L),
            workspaceQuickPicks(emptyList(), "", DraftFixtures.ROOT, DraftFixtures.ROOT),
            DraftFixtures.ROOT,
            model.readiness(),
            options = options,
            v151 = v151,
            usageFailed = usageFailed,
            providerLabels = providerLabels,
        )
    }

    protected fun showWith(
        i: DraftSheetInputs,
        keyboard: Dp = 0.dp,
        layout: TetherLayoutClass = TetherLayoutClass.Phone,
        sheet: Boolean = layout == TetherLayoutClass.Phone,
        mode: ThemeMode = TetherSkin.Studio.mode,
        actions: DraftSheetActions = DraftSheetActions(),
        w: Dp? = null,
        h: Dp? = null,
    ) {
        rule.setContent {
            TetherTheme(mode) {
                CompositionLocalProvider(LocalKeyboardInset provides FixedKeyboardInset(keyboard)) {
                    Box(if (w != null && h != null) Modifier.size(w, h) else Modifier.fillMaxSize()) {
                        DraftComposerFrame(i, actions, layout = layout, sheet = sheet)
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    protected fun tagged(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true)

    protected fun exists(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    protected fun unclipped(tag: String): DpRect = tagged(tag).getUnclippedBoundsInRoot()

    /** Every merged node whose tag matches [pattern]. */
    protected fun matching(pattern: Regex): List<String> =
        rule.onAllNodes(SemanticsMatcher("tag ~ $pattern") { n -> n.config.getOrNull(SemanticsProperties.TestTag)?.let(pattern::matches) == true })
            .fetchSemanticsNodes().mapNotNull { it.config.getOrNull(SemanticsProperties.TestTag) }.distinct()

    protected fun cardKeys() = matching(Regex("launcher-account-[a-z]+"))

    protected fun argbAt(x: Dp, y: Dp): Int {
        val d = rule.density.density
        return rule.onRoot().captureToImage().toPixelMap().let { it[(x.value * d).toInt(), (y.value * d).toInt()].toArgb() }
    }

    protected fun assertNear(label: String, expected: Int, actual: Int, slack: Int = 2) {
        for (shift in listOf(16, 8, 0)) {
            val e = (expected shr shift) and 0xFF
            val a = (actual shr shift) and 0xFF
            assertTrue("$label: channel at $shift expected ${"%08X".format(expected)} was ${"%08X".format(actual)}", abs(e - a) <= slack)
        }
    }

    protected fun textLayout(tag: String): TextLayoutResult {
        val out = mutableListOf<TextLayoutResult>()
        tagged(tag).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(out)
        return out.first()
    }
}

/** T-R3-7 (:17): the sheet's colour split in both skins (m06 pixels). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class LauncherColourSplit412Test : LauncherDesignBase() {
    private fun check(mode: ThemeMode, skin: TetherSkin, mineral: Int, graphite: Int) {
        val t = skin.tokens
        assertEquals("the comp's body colour is the mineral token", mineral, t.mineral.toArgb() or 0xFF000000.toInt())
        assertEquals("the comp's panel colour is the graphite token", graphite, t.graphite.toArgb() or 0xFF000000.toInt())
        showWith(build(options = LauncherFixtures.gemini()), mode = mode)
        // (a) the 12dp gap between two blocks (Model panel -> grid) is the body.
        val model = bounds(LauncherBlockTags.ModelPanel)
        val grid = bounds(LauncherGridTags.Grid)
        assertNear("body gap", mineral, argbAt((grid.left + grid.right) / 2, (model.bottom + grid.top) / 2))
        assertEquals("the gap is the 12dp block gap", 12f, (grid.top - model.bottom).value, 0.5f)
        // (b) the header and the footer bars.
        val header = bounds(DraftComposerTags.Header)
        assertNear("header fill", graphite, argbAt(header.right - 20.dp, (header.top + header.bottom) / 2))
        val foot = bounds(DraftComposerTags.Composer)
        assertNear("footer fill", graphite, argbAt((foot.left + foot.right) / 2, foot.bottom - 3.dp))
        // (c) the prompt box interior.
        val box = bounds(DraftComposerTags.PromptBox)
        assertNear("prompt box interior", graphite, argbAt(box.right - 20.dp, (box.top + box.bottom) / 2))
        // (d) an unselected strip tile, account card and cell.
        val tile = bounds(harnessTileTag("codex"))
        assertNear("unselected strip tile", graphite, argbAt(tile.right - 4.dp, (tile.top + tile.bottom) / 2))
        val card = bounds(AccountCardsTags.card("personal"))
        assertNear("unselected account card", graphite, argbAt(card.right - 4.dp, card.top + 6.dp))
        val cell = bounds(DraftComposerTags.WorkspaceChip)
        assertNear("settings cell", graphite, argbAt(cell.right - 3.dp, (cell.top + cell.bottom) / 2))
    }

    @Test fun lightSplitsBodyMineralAndBarsGraphite() = check(TetherSkin.Studio.mode, TetherSkin.Studio, 0xFFEEF1F5.toInt(), 0xFFFFFFFF.toInt())

    @Test fun darkSplitsBodyMineralAndBarsGraphite() = check(TetherSkin.StudioDark.mode, TetherSkin.StudioDark, 0xFF0A0C10.toInt(), 0xFF11141B.toInt())
}

/** T-R3-7 (:18): no focus ring of the options is cut by the edge of their scroll (4dp: 2dp offset + 2dp stroke). */
abstract class LauncherRingRoomBase : LauncherDesignBase() {
    protected fun scroll(to: Float) {
        tagged(LauncherBodyTags.Options).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, to) }
        rule.waitForIdle()
    }

    /** Which scroll position the node is checked at: the content's start, its end, or centred in the viewport. */
    protected enum class At { Start, End, Mid }

    protected fun room(label: String, tag: String, viewport: DpRect, at: At) {
        when (at) {
            At.Start -> scroll(-100000f)
            At.End -> scroll(100000f)
            At.Mid -> {
                val n = unclipped(tag)
                val dy = ((n.top + n.bottom) / 2 - (viewport.top + viewport.bottom) / 2).value * rule.density.density
                scroll(dy)
            }
        }
        val b = unclipped(tag)
        val e = 4.dp
        val fits = (b.bottom - b.top) + e * 2 <= viewport.bottom - viewport.top
        if (at == At.Start || (at == At.Mid && fits)) assertTrue("$label: the ring is whole at the top: ${b.top} - 4 vs ${viewport.top}", b.top - e >= viewport.top - 0.5.dp)
        if (at == At.End || (at == At.Mid && fits)) assertTrue("$label: the ring is whole at the bottom: ${b.bottom} + 4 vs ${viewport.bottom}", b.bottom + e <= viewport.bottom + 0.5.dp)
        assertTrue("$label: the ring is whole at the start", b.left - e >= viewport.left - 0.5.dp)
        assertTrue("$label: the ring is whole at the end", b.right + e <= viewport.right + 0.5.dp)
    }

    protected fun run(keyboard: Dp, w: Dp? = null, h: Dp? = null) {
        showWith(build(), keyboard = keyboard, w = w, h = h)
        val viewport = bounds(LauncherBodyTags.Options)
        val cards = cardKeys()
        assertTrue("the account cards are drawn: $cards", cards.size >= 2)
        room("first strip tile", harnessTileTag("claude"), viewport, At.Start)
        room("first account card", cards.first(), viewport, At.Mid)
        room("Model trigger", ModelBrowserTags.Chip, viewport, At.Mid)
        room("first Effort segment", LauncherEffortTags.segment("default"), viewport, At.Mid)
        room("last Effort segment", LauncherEffortTags.segment("ultra"), viewport, At.Mid)
        room("last account card", cards.last(), viewport, At.Mid)
        room("last grid cell", DraftComposerTags.NameRow, viewport, At.End)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class LauncherRingRoom412Test : LauncherRingRoomBase() {
    @Test fun noLauncherFocusRingIsClipped() = run(0.dp)
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi", fontScale = 1.3f)
class LauncherRingRoom412Font13Test : LauncherRingRoomBase() {
    @Test fun noLauncherFocusRingIsClipped() = run(0.dp)
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w393dp-h660dp-420dpi")
class LauncherRingRoomShortTest : LauncherRingRoomBase() {
    @Test fun noLauncherFocusRingIsClipped() = run(340.dp, 393.dp, 660.dp)
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w393dp-h660dp-420dpi", fontScale = 1.3f)
class LauncherRingRoomShortFont13Test : LauncherRingRoomBase() {
    @Test fun noLauncherFocusRingIsClipped() = run(340.dp, 393.dp, 660.dp)
}

/** T-R3-7 (:19, spec §8): the sheet opens with focus on the sheet card, no ring on any strip tile or account card. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class LauncherOpenFocusTest : LauncherDesignBase() {
    @Test fun theSheetCardHoldsTheFocusOnOpenAndNoRingIsDrawn() {
        showWith(build())
        tagged(DraftComposerTags.Sheet).assertIsFocused()
        tagged(DraftComposerTags.Input).assertIsNotFocused()
        for (key in cardKeys()) tagged(key).assertIsNotFocused()
        for (p in listOf("claude", "codex")) tagged(harnessTileTag(p)).assertIsNotFocused()
        val accent = TetherSkin.Studio.tokens.accent.toArgb()
        // No accent ring 3dp above the unselected tile or the unselected card (the selected ones draw their own edge inside).
        for (tag in listOf(harnessTileTag("codex"), AccountCardsTags.card("personal"))) {
            val b = bounds(tag)
            assertTrue("no accent ring above $tag", argbAt((b.left + b.right) / 2, b.top - 3.dp) != accent)
        }
    }
}

/** T-R3-7 (:20): the block label row, in the sheet and with a long harness name at 1.3. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class LauncherCaptionRow412Test : LauncherDesignBase() {
    private fun headWith(text: String) =
        rule.onAllNodes(SemanticsMatcher("head $text") { n ->
            n.config.getOrNull(SemanticsProperties.TestTag) == LauncherBlockTags.Head && n.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }?.contains(text) == true
        }, useUnmergedTree = true).onFirst()

    private fun baseline(node: SemanticsNodeInteraction, tag: String? = null): Float {
        val d = rule.density.density
        val top = node.getBoundsInRoot().top.value * d
        val out = mutableListOf<TextLayoutResult>()
        node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(out)
        return top + out.first().getLineBaseline(0)
    }

    @Test fun theCaptionSharesTheLabelsBaselineAndEndsAtTheRowsEnd() {
        showWith(build())
        val label = headWith("ACCOUNT")
        val caption = tagged(AccountCardsTags.Caption)
        assertEquals("one baseline", baseline(label), baseline(caption), 0.5f * rule.density.density)
        assertEquals("the caption ends at the row's end", bounds(AccountCardsTags.Block).right.value, caption.getBoundsInRoot().right.value, 0.5f)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi", fontScale = 1.3f)
class LauncherCaptionRow412Font13Test : LauncherDesignBase() {
    @Test fun aLongHarnessNameStacksTheCaptionUnderTheLabelWithoutOverflow() {
        val long = "Some Long Agent Name Xy"
        showWith(build(usageFailed = true, providerLabels = mapOf("claude" to long)))
        val head = rule.onAllNodes(SemanticsMatcher("account head") { n ->
            n.config.getOrNull(SemanticsProperties.TestTag) == LauncherBlockTags.Head && n.config.getOrNull(SemanticsProperties.Text)?.joinToString("")?.contains("ACCOUNT") == true
        }, useUnmergedTree = true).onFirst()
        val caption = tagged(AccountCardsTags.Caption)
        val h = head.getBoundsInRoot()
        val c = caption.getBoundsInRoot()
        assertTrue("the caption sits under the label: ${c.top} vs ${h.bottom}", c.top >= h.bottom - 0.5.dp)
        assertEquals("the caption ends at the row's end", bounds(AccountCardsTags.Block).right.value, c.right.value, 0.5f)
        val labelLayout = mutableListOf<TextLayoutResult>().also { head.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(it) }.first()
        val capLayout = textLayout(AccountCardsTags.Caption)
        // hasVisualOverflow is true for any shrink-wrapped single-line text here (size 875 < paragraph width 1017 px), so the claim
        // "neither text is cut" is pinned directly: no line ellipsized, no height overflow, every character laid out.
        for ((name, layout) in listOf("label" to labelLayout, "caption" to capLayout)) {
            assertFalse("the $name is not cut by height", layout.didOverflowHeight)
            for (line in 0 until layout.lineCount) assertFalse("the $name's line $line is not ellipsized", layout.isLineEllipsized(line))
            assertEquals("every character of the $name is laid out", layout.layoutInput.text.length, layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
        }
    }
}

/** Two ACP agents share the provider `acp`: each tile has its own id, and picking one picks that agent's account. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class LauncherAcpTilesTest : LauncherDesignBase() {
    @Test fun twoAgentsOfOneProviderGetTheirOwnTilesAndPicks() {
        fun acp(key: String, label: String) = com.tether.app.client.ProviderCatalogEntry(
            key, "acp", "ready", listOf(com.tether.app.protocol.SessionModelOption("m1", "Model 1")), label = label,
        )
        val picked = mutableListOf<String>()
        showWith(build(catalog = DraftFixtures.catalog + acp("agent-a", "Agent A") + acp("agent-b", "Agent B")), actions = DraftSheetActions(onSelectAccount = { picked += it }))
        val strip = rule.onNodeWithTag(HARNESS_STRIP_TAG, useUnmergedTree = true)
        strip.performScrollToNode(androidx.compose.ui.test.hasTestTag(harnessTileTag("acp:agent-a")))
        assertTrue("a tile for agent A", exists(harnessTileTag("acp:agent-a")))
        strip.performScrollToNode(androidx.compose.ui.test.hasTestTag(harnessTileTag("acp:agent-b")))
        assertTrue("a tile for agent B", exists(harnessTileTag("acp:agent-b")))
        tagged(harnessTileTag("acp:agent-b")).performClick()
        rule.waitForIdle()
        assertEquals("the second agent's tile picks the second agent", listOf("agent-b"), picked)
    }
}

/** T-R3-7 (:43): at fontScale 1.3 on a 412dp phone the Mode cell grows and the real Auto chip stays whole inside it. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi", fontScale = 1.3f)
class LauncherAutoChip412Font13Test : LauncherDesignBase() {
    @Test fun theAutoChipWrapsInsideTheGrownModeCell() {
        showWith(build(options = LauncherFixtures.opencode()))
        val cell = unclipped(DraftOptionsTags.Mode)
        val chip = unclipped(DraftOptionsTags.Auto)
        assertTrue("the Mode cell grew well past its 60dp floor: ${cell.bottom - cell.top}", cell.bottom - cell.top > 80.dp)
        assertTrue("the chip keeps its whole height (two lines at 1.3): ${chip.bottom - chip.top}", chip.bottom - chip.top > 30.dp)
        assertTrue("the chip is inside the cell: $chip in $cell",
            chip.left >= cell.left - 0.5.dp && chip.right <= cell.right + 0.5.dp && chip.top >= cell.top - 0.5.dp && chip.bottom <= cell.bottom + 0.5.dp)
        val grid = unclipped(LauncherGridTags.Grid)
        assertTrue("the cell stays inside the grid", cell.right <= grid.right + 0.5.dp && cell.left >= grid.left - 0.5.dp)
    }
}

/** T-R3-7 (:37, spec §2): three account cards per row at Expanded (>= 768dp), two on a phone. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h800dp-mdpi")
class LauncherExpandedColumnsTest : LauncherDesignBase() {
    @Test fun threeCardsShareARowAtExpanded() {
        showWith(build(), layout = TetherLayoutClass.Expanded, sheet = false)
        val keys = cardKeys()
        assertEquals("three accounts", 3, keys.size)
        val tops = keys.map { bounds(it).top.value }
        assertTrue("one row: $tops", tops.all { abs(it - tops.first()) <= 0.5f })
        assertEquals("distinct columns", 3, keys.map { bounds(it).left.value.toInt() }.distinct().size)
    }

    /** T-R3-7 (:47): Model and Effort side by side, 4 : 3 and 16dp apart, one height. */
    @Test fun modelAndEffortSitSideBySideAtExpanded() {
        showWith(build(), layout = TetherLayoutClass.Expanded, sheet = false)
        val m = bounds(LauncherBlockTags.ModelPanel)
        val e = bounds(LauncherBlockTags.EffortPanel)
        assertEquals("same top", m.top.value, e.top.value, 0.5f)
        assertEquals("same height", (m.bottom - m.top).value, (e.bottom - e.top).value, 0.5f)
        assertEquals("16dp apart", 16f, (e.left - m.right).value, 0.5f)
        assertEquals("4 : 3", 4f / 3f, (m.right - m.left).value / (e.right - e.left).value, 0.02f)
        val seg = bounds(LauncherEffortTags.segment("ultra"))
        assertTrue("the segments are inside the Effort panel", seg.left >= e.left && seg.right <= e.right && seg.bottom <= e.bottom + 0.5.dp)
    }

    /** DD-C1 N4 (spec §7): the keyboard hint is the Expanded card's (the text follows the keyboard, pinned by draftHintFor). */
    @Test fun theKeyboardHintIsDrawnAtExpanded() {
        showWith(build(), layout = TetherLayoutClass.Expanded, sheet = false)
        assertTrue("the hint is in the prompt box's deck", exists(DraftComposerTags.Hint))
        val hint = bounds(DraftComposerTags.Hint)
        val box = bounds(DraftComposerTags.PromptBox)
        assertTrue("inside the box", hint.left >= box.left && hint.right <= box.right && hint.bottom <= box.bottom)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class LauncherPhoneRowsTest : LauncherDesignBase() {
    @Test fun twoCardsShareARowOnAPhoneAndModelAndEffortAreOnePanel() {
        showWith(build())
        val keys = cardKeys()
        assertEquals("three accounts", 3, keys.size)
        val tops = keys.map { bounds(it).top.value }.sorted()
        assertTrue("two in the first row, the third wraps: $tops", abs(tops[0] - tops[1]) <= 0.5f && tops[2] > tops[1] + 20f)
        assertFalse("no separate Effort panel on a phone", exists(LauncherBlockTags.EffortPanel))
        val panel = bounds(LauncherBlockTags.ModelPanel)
        val seg = bounds(LauncherEffortTags.segment("ultra"))
        assertTrue("Effort is inside the Model panel", seg.bottom <= panel.bottom + 0.5.dp && seg.left >= panel.left)
    }

    @Test fun thePhoneHasNoKeyboardHint() {
        showWith(build())
        assertFalse("no hint on a phone", exists(DraftComposerTags.Hint))
    }

    /** DD-C1 N2 (spec §7): the readiness line is above the footer bar, under the prompt box, not inside the bar. */
    @Test fun theReadinessLineSitsAboveTheFooterBar() {
        showWith(build(text = ""))
        assertTrue("an empty message is not ready", exists(DraftComposerTags.Readiness))
        val line = bounds(DraftComposerTags.Readiness)
        val foot = bounds(DraftComposerTags.Composer)
        val box = bounds(DraftComposerTags.PromptBox)
        assertTrue("above the footer bar: ${line.bottom} vs ${foot.top}", line.bottom <= foot.top + 0.5.dp)
        assertTrue("under the prompt box: ${line.top} vs ${box.bottom}", line.top >= box.bottom - 0.5.dp)
    }

    /** p56-notes (:18): the one 12dp gap between the options and the prompt box is the scroll's own bottom padding, not two gaps. */
    @Test fun theGapBetweenTheOptionsAndThePromptBoxIsTwelve() {
        showWith(build(options = LauncherFixtures.gemini()))
        val last = bounds(DraftComposerTags.NameRow)
        val box = bounds(DraftComposerTags.PromptBox)
        assertEquals("options -> prompt box gap", 12f, (box.top - last.bottom).value, 0.5f)
    }

    /** T-R3-7 (:44): the Name cell draws the accent ring when its field is focused, and none otherwise. */
    @Test fun theNameCellDrawsTheFocusRing() {
        showWith(build(options = LauncherFixtures.gemini()))
        val accent = TetherSkin.Studio.tokens.accent.toArgb()
        val cell = bounds(DraftComposerTags.NameRow)
        val x = (cell.left + cell.right) / 2
        assertTrue("no ring before focus", argbAt(x, cell.top - 3.dp) != accent)
        tagged(DraftComposerTags.NameField).performSemanticsAction(SemanticsActions.RequestFocus)
        rule.waitForIdle()
        assertEquals("the ring is accent 2-4dp outside the cell", accent, argbAt(x, cell.top - 3.dp))
        assertEquals("and at its start", accent, argbAt(cell.left - 3.dp, (cell.top + cell.bottom) / 2))
    }

    /** T-R3-7 (:43): the real DraftAutoChip is the Mode cell's (opencode), it toggles through the sheet's action. */
    @Test fun theRealAutoChipIsInTheModeCell() {
        var toggled: String? = null
        showWith(build(options = LauncherFixtures.opencode()), actions = DraftSheetActions(onToggleAuto = { toggled = it }))
        val cell = bounds(DraftOptionsTags.Mode)
        val chip = bounds(DraftOptionsTags.Auto)
        assertTrue("inside the Mode cell: $chip in $cell", chip.left >= cell.left && chip.right <= cell.right && chip.bottom <= cell.bottom + 0.5.dp)
        val node = tagged(DraftOptionsTags.Auto).fetchSemanticsNode().config
        assertEquals("the real chip's name", listOf("Auto mode"), node.getOrNull(SemanticsProperties.ContentDescription))
        assertTrue("a switch, with its state in words", node.getOrNull(SemanticsProperties.StateDescription)?.startsWith("Off") == true)
        tagged(DraftOptionsTags.Auto).performClick()
        assertEquals("opencode", toggled)
    }

    /** T-R3-7 (:47, code wins): Reasonix has Approvals and no Mode, so its grid is four cells, 2 + 2. */
    @Test fun reasonixHasApprovalsAndNoModeCell() {
        showWith(build(options = LauncherFixtures.reasonix()))
        assertTrue("Approvals", exists(com.tether.app.ui.chat.ApprovalsControlTags.Pill))
        assertFalse("no Mode cell", exists(DraftOptionsTags.Mode))
        val ap = bounds(com.tether.app.ui.chat.ApprovalsControlTags.Pill)
        val name = bounds(DraftComposerTags.NameRow)
        assertEquals("Approvals and Name share the second row", ap.top.value, name.top.value, 0.5f)
        assertEquals("equal columns", (ap.right - ap.left).value, (name.right - name.left).value, 0.5f)
    }

    /** T-R3-7 (:47): an odd last cell takes the whole row (a server below protocol 151 has no Name cell: Mode spans). */
    @Test fun anOddLastCellSpansTheRow() {
        showWith(build(options = LauncherFixtures.opencode(), v151 = false))
        val grid = bounds(LauncherGridTags.Grid)
        val mode = bounds(DraftOptionsTags.Mode)
        assertEquals("Mode spans the grid", (grid.right - grid.left).value, (mode.right - mode.left).value, 0.5f)
    }
}
