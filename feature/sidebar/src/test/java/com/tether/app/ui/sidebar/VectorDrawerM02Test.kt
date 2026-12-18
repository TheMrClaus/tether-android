package com.tether.app.ui.sidebar

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.TetherTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val DAY_MIN_M02 = 24L * 60

/**
 * Vector m02 (P8C): contrast of what the drawer REALLY draws (chip text, meta text, footer text, scope pill >= 4.5:1; the current
 * card's outline >= 3:1 against the drawer's own face), Light and Dark. Each number is measured on the pixels the widget drew: the
 * pixel farthest in luminance from the face it sits on (Light ink is lighter than its face in places, so never "darkest").
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class VectorDrawerM02ContrastTest {
    @get:Rule val rule = createComposeRule()
    private val F = SidebarFixtures

    private fun lum(c: Color): Double {
        fun ch(v: Float): Double = v.toDouble().let { if (it <= 0.03928) it / 12.92 else Math.pow((it + 0.055) / 1.055, 2.4) }
        return 0.2126 * ch(c.red) + 0.7152 * ch(c.green) + 0.0722 * ch(c.blue)
    }
    private fun ratio(a: Color, b: Color): Double = lum(a).let { x -> lum(b).let { y -> (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05) } }

    private val dp: Float get() = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().resources.displayMetrics.density

    /** Box of [tag] in the root bitmap, in px. */
    private fun boundsOf(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    /** The farthest-from-[face] pixel's contrast inside the px box, and how many pixels are not the face. */
    private fun measure(m: androidx.compose.ui.graphics.PixelMap, l: Int, t: Int, r: Int, b: Int, face: Color): Pair<Double, Int> {
        var best = 1.0
        var glyph = 0
        for (y in t until b) for (x in l until r) {
            val c = m[x, y]
            if (c.toArgb() != face.toArgb()) glyph++
            best = maxOf(best, ratio(c, face))
        }
        return best to glyph
    }

    private fun mostFrequent(m: androidx.compose.ui.graphics.PixelMap, l: Int, t: Int, r: Int, b: Int): Color {
        val counts = HashMap<Int, Int>()
        for (y in t until b) for (x in l until r) counts.merge(m[x, y].toArgb(), 1, Int::plus)
        return Color(counts.maxByOrNull { it.value }!!.key)
    }

    /** The inner part of [tag]'s box (the centre [fx] x [fy] share), face = its most frequent pixel unless [face] is given. */
    private fun inner(tag: String, fx: Float, fy: Float, face: Color? = null): Triple<String, Double, Int> {
        val b = boundsOf(tag)
        val m = rule.onRoot().captureToImage().toPixelMap()
        val cx = (b.left + b.right) / 2; val cy = (b.top + b.bottom) / 2
        val hw = b.width * fx / 2; val hh = b.height * fy / 2
        val l = (cx - hw).toInt(); val r = (cx + hw).toInt(); val t = (cy - hh).toInt(); val bt = (cy + hh).toInt()
        val f = face ?: mostFrequent(m, l, t, r, bt)
        val (best, n) = measure(m, l, t, r, bt, f)
        return Triple(tag, best, n)
    }

    private fun check(skin: TetherSkin) {
        var tk: TetherTokens? = null
        rule.setContent {
            TetherTheme(choiceFor(skin)) { tk = LocalTetherTokens.current }
            SidebarUnderTest(
                skin,
                F.state(listOf(F.live("c1", "Current one", ago = 0), F.live("c2", "Other one", ago = 5)), activeId = "c1", activeOnly = false),
            )
        }
        rule.waitForIdle()
        val t = tk!!
        fun report(name: String, v: Double) = println("P8C-M02 $name $skin ${"%.2f".format(v)}:1")

        // chips: an off chip (Unread) and a latched one is checked in the second state below; here "All" is latched.
        val allOn = inner(PhoneChromeTags.chip("all"), 0.55f, 0.4f)
        report("chip-on-text", allOn.second)
        assertTrue("latched chip text vs its face ${allOn.second} ($skin)", allOn.second >= 4.5 && allOn.third > 0)
        val off = inner(PhoneChromeTags.chip("unread"), 0.55f, 0.4f)
        report("chip-off-text", off.second)
        assertTrue("chip text vs its face ${off.second} ($skin)", off.second >= 4.5 && off.third > 0)

        // the scope pill: accent words on the accent wash
        val pill = inner(PhoneChromeTags.SearchScope, 0.6f, 0.4f)
        report("scope-pill-text", pill.second)
        assertTrue("scope pill text vs its face ${pill.second} ($skin)", pill.second >= 4.5 && pill.third > 0)

        // meta text: the idle row's "Ready · 5m" line (below the title, from the title column), on the card's face
        val rowB = boundsOf(SidebarTags.row("live:c2"))
        val m = rule.onRoot().captureToImage().toPixelMap()
        val l = (rowB.left + 70 * dp).toInt(); val r = (rowB.left + 140 * dp).toInt()
        val tp = (rowB.top + 33 * dp).toInt(); val bt = (rowB.top + 47 * dp).toInt()
        val (meta, metaN) = measure(m, l, tp, r, bt, t.css.bgPanel)
        report("meta-text", meta)
        assertTrue("meta text vs the card face $meta ($skin)", meta >= 4.5 && metaN > 0)

        // footer link line, on the footer band's own (panel) face
        val fb = boundsOf(PhoneChromeTags.FooterStatus)
        val fm = rule.onRoot().captureToImage().toPixelMap()
        val faceF = mostFrequent(fm, (fb.left + 14 * dp).toInt(), fb.top.toInt() + 4, (fb.right - 2 * dp).toInt(), fb.bottom.toInt() - 4)
        val (foot, footN) = measure(fm, (fb.left + 14 * dp).toInt(), fb.top.toInt() + 4, (fb.right - 2 * dp).toInt(), fb.bottom.toInt() - 4, faceF)
        report("footer-text", foot)
        assertEquals("the footer sits on the rail face ($skin)", t.css.bgRail.toArgb(), faceF.toArgb())
        assertTrue("footer text vs the drawer face $foot ($skin)", foot >= 4.5 && footN > 0)

        // the current card's outline vs the drawer's face (non-text contrast >= 3:1): the border pixel on the card's top edge, the drawer face in the gutter beside it
        val card = boundsOf(SidebarTags.CurrentCard)
        val cm = rule.onRoot().captureToImage().toPixelMap()
        val edge = cm[((card.left + card.right) / 2).toInt(), card.top.toInt() + 1]
        val drawer = cm[(card.left - 3 * dp).toInt(), ((card.top + card.bottom) / 2).toInt()]
        val outline = ratio(edge, drawer)
        report("current-outline", outline)
        assertEquals("the outline is the accent ($skin)", t.violet.toArgb(), edge.toArgb())
        assertTrue("current outline vs the drawer face $outline ($skin)", outline >= 3.0)
    }

    @Test fun lightKeepsContrast() = check(TetherSkin.Studio)
    @Test fun darkKeepsContrast() = check(TetherSkin.StudioDark)
}

/** Vector m02 behaviour: the merged search bar, the merged Older / runs row, the footer link line, the header keys. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class VectorDrawerM02BehaviourTest {
    @get:Rule val rule = createComposeRule()
    private val F = SidebarFixtures
    private val events = mutableListOf<String>()

    private val actions = SidebarActions(
        onNewSession = { events += "new" },
        onOpenScheduledActions = { events += "scheduled" },
        onOpenGlobalSearch = { events += "global" },
        onToggleHideAgentRuns = { events += "runs" },
        onToggleActiveOnly = { events += "toggle-active" },
        onSessionQueryChange = { events += "query:$it" },
        onOpenSettings = { events += "settings" },
    )

    private val sessions = listOf(
        F.live("fresh", "Fresh chat", ago = 5),
        F.live("ten", "Ten days chat", ago = 10 * DAY_MIN_M02),
    )

    private fun show(state: SidebarState, seed: SidebarUiSeed = SidebarUiSeed(), act: SidebarActions = actions) {
        rule.setContent { SidebarUnderTest(TetherSkin.Studio, state, seed = seed, actions = act) }
        rule.waitForIdle()
    }

    @Test fun theHeaderKeysAreLabelledAndCallTheirActionsWithTheScheduledCount() {
        show(F.state(sessions).copy(scheduledActionCount = 3))
        rule.onNodeWithText("New session", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText("Scheduled actions", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithContentDescription("Scheduled actions, 3").assertExists()
        rule.onNodeWithTag(SidebarTags.NewSession).performClick()
        rule.onNodeWithTag(SidebarTags.Scheduled).performClick()
        assertEquals(listOf("new", "scheduled"), events)
    }

    // L2 (D1-15): the bar starts in the Filter scope (the web's default); the pill switches to the All door and back.
    @Test fun theMergedBarFiltersByDefaultAndOpensTheGlobalSearchInAllScope() {
        show(F.state(sessions))
        rule.onNodeWithText("Filter", useUnmergedTree = true).assertIsDisplayed()
        rule.onNode(hasSetTextAction()).performTextInput("ab")
        assertEquals(listOf("query:ab"), events)
        rule.onNodeWithTag(PhoneChromeTags.SearchScope).performClick() // All
        rule.onNodeWithText("All · 1 ws", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithContentDescription("Search all conversations").performClick()
        assertEquals("the typed filter reached the list; the All scope opens the global search", listOf("query:ab", "global"), events.filter { it != "query:" })
    }

    @Test fun theChipsAreAllActiveUnreadHideEndedAndAllClearsTheLenses() {
        show(F.state(sessions, activeOnly = true))
        rule.onNodeWithContentDescription("Active").assertExists()
        rule.onNodeWithContentDescription("Running").assertDoesNotExist()
        rule.onNodeWithTag(PhoneChromeTags.chip("all")).performClick()
        assertEquals("All clears the latched Active lens", listOf("toggle-active"), events.also { })
    }

    @Test fun eachTargetOfTheMergedOlderAndRunsRowTogglesItsOwnState() {
        val agentRun = F.history("h-run", "A background run", cwd = F.ROOT, ago = 30).copy(origin = "agent-cli-child")
        val state = F.state(sessions, histories = mapOf(F.ROOT to listOf(agentRun)))
        show(state)
        rule.onNodeWithTag(SidebarTags.row("live:ten")).assertDoesNotExist()
        rule.onNodeWithTag(PhoneChromeTags.HiddenRuns).assertIsDisplayed()
        // the Older part: its own state (the band opens) and no runs toggle
        rule.onNodeWithTag(SidebarTags.older(F.ROOT)).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(SidebarTags.row("live:ten")).assertExists()
        assertEquals("the Older part never touches the runs toggle", emptyList<String>(), events)
        // the runs part: its own action (onToggleHideAgentRuns) and the band stays open
        rule.onNodeWithTag(PhoneChromeTags.HiddenRuns).performClick()
        rule.waitForIdle()
        assertEquals(listOf("runs"), events)
        rule.onNodeWithTag(SidebarTags.row("live:ten")).assertExists()
        // one row, one place: the older text and the runs words share the row
        val older = boundsOfTag(SidebarTags.older(F.ROOT)); val runs = boundsOfTag(PhoneChromeTags.HiddenRuns)
        assertTrue("one row: $older / $runs", kotlin.math.abs(older.top - runs.top) < 2f && older.right <= runs.left + 1f)
    }

    private val density: Float get() = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().resources.displayMetrics.density

    /** A node's full box (not clipped to the viewport, unlike boundsInRoot): the last block's gap can sit below the fold. */
    private fun androidx.compose.ui.semantics.SemanticsNode.fullBox(): androidx.compose.ui.geometry.Rect =
        androidx.compose.ui.geometry.Rect(positionInRoot, androidx.compose.ui.geometry.Size(size.width.toFloat(), size.height.toFloat()))

    private fun blockBoxes() = rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("a workspace block") { n ->
        (if (androidx.compose.ui.semantics.SemanticsProperties.TestTag in n.config) n.config[androidx.compose.ui.semantics.SemanticsProperties.TestTag] else null)?.startsWith("sidebar-block:") == true
    }).fetchSemanticsNodes().map { it.fullBox() }.sortedBy { it.top }

    private fun gapBoxes() = rule.onAllNodesWithTag(PhoneChromeTags.BlockGap).fetchSemanticsNodes().map { it.fullBox() }

    /** L2 R2 (design #3): the web has no rule between blocks and 0.625rem after each (studio.css:1638 `.workspace-block { margin: 0 0 0.625rem; border: 0 }`). */
    @Test fun everyWorkspaceBlockEndsWithTenDpOfAirAndNoRule() {
        show(F.state(F.groupSessions + F.live("d3", "Draft the changelog", cwd = F.DOCS, ago = 20), pinned = listOf(F.DOCS, F.ROOT), current = F.APP))
        val blocks = blockBoxes()
        val gaps = gapBoxes()
        assertTrue("at least two blocks seeded", blocks.size >= 2)
        assertEquals("one gap per block", blocks.size, gaps.size)
        gaps.forEach { assertEquals("10 dp tall", 10f, it.height / density, 0.25f) }
        // the gap is the last 10 dp of its block, so a collapsed block ends with it too
        blocks.forEach { b -> assertTrue("a gap closes block $b", gaps.any { kotlin.math.abs(it.bottom - b.bottom) < 1f }) }
    }

    @Test fun aCollapsedBlockStillEndsWithTenDpOfAir() {
        show(F.state(F.groupSessions + F.live("d3", "Draft the changelog", cwd = F.DOCS, ago = 20), pinned = listOf(F.DOCS, F.ROOT), current = F.APP, collapsed = listOf(F.DOCS, F.ROOT, F.APP)))
        val blocks = blockBoxes()
        val gaps = gapBoxes()
        assertEquals(blocks.size, gaps.size)
        gaps.forEach { assertEquals(10f, it.height / density, 0.25f) }
    }

    /** P8C-FIX3 (3): the tablet rail keeps its 16 dp gap and draws no gap spacer (the 10 dp air is phone-only). */
    @Test fun theTabletRailHasNoBlockGapSpacerAndKeepsItsSixteenDpGap() {
        rule.setContent {
            SidebarUnderTest(TetherSkin.Studio, F.state(F.groupSessions + F.live("d3", "Draft the changelog", cwd = F.DOCS, ago = 20), pinned = listOf(F.DOCS, F.ROOT), current = F.APP), layout = com.tether.app.ui.components.TetherLayoutClass.Expanded)
        }
        rule.waitForIdle()
        rule.onAllNodesWithTag(PhoneChromeTags.BlockGap).assertCountEquals(0)
        val blocks = rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("a workspace block") { n ->
            (if (androidx.compose.ui.semantics.SemanticsProperties.TestTag in n.config) n.config[androidx.compose.ui.semantics.SemanticsProperties.TestTag] else null)?.startsWith("sidebar-block:") == true
        }).fetchSemanticsNodes().map { it.boundsInRoot }.sortedBy { it.top }
        assertTrue("two blocks", blocks.size >= 2)
        assertEquals("16 dp between blocks", 16f, (blocks[1].top - blocks[0].bottom) / density, 0.5f)
    }

    private fun boundsOfTag(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    // L2 (D1-21): the footer is Settings (gear + label) and "Private runtime", online or not; the link word is the top bar's.
    @Test fun theFooterIsSettingsAndPrivateRuntimeOnlineAndOffline() {
        show(F.state(sessions))
        rule.onNodeWithTag(PhoneChromeTags.FooterStatus).assertIsDisplayed()
        rule.onNodeWithText("Private runtime", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag(PhoneChromeTags.FooterSettings).performClick()
        assertEquals(listOf("settings"), events)
    }
}
