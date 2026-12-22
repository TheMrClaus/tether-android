package com.tether.app.ui.sidebar

import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import com.tether.app.ui.components.TetherLayoutClass
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val ATLAS = "/srv/atlas-web"

/** A 9-letter workspace with 12 open sessions (a two-digit count, as the web's "atlas-web 12"), one waiting on the user: the header's name, count and waiting dot at the 272 rail. */
private fun atlasState(): SidebarState {
    val sessions = listOf(
        SidebarFixtures.live("w1", "Approve the lint fix", cwd = ATLAS, status = "waiting", ago = 3),
        SidebarFixtures.live("w2", "Migrate the legacy importer", cwd = ATLAS, ago = 30),
        SidebarFixtures.live("w3", "Write the release notes", cwd = ATLAS, ago = 90),
    ) + (4..12).map { SidebarFixtures.live("w$it", "Session $it", cwd = ATLAS, ago = 100L + it) }
    return SidebarFixtures.state(sessions, current = ATLAS, activeId = "w2")
}

/**
 * ta-pch3 (supersedes the W53b / ta-hkk7.8 pin "the nine-letter name is in full at 272"). MEASURED, web v0.2.39 at 1280x800 with a COARSE pointer
 * (`matchMedia('(pointer: coarse)').matches === true`), rail 17rem = 272, "atlas-web 12" + a waiting dot: the name is ELLIPSIZED
 * (`strong.scrollWidth > clientWidth`, box 55.61 of 60 px natural; fine pointer: whole, 60 px), because the 0.375rem `.project-dot` sits IN FLOW
 * after the count with a 0.5rem toggle gap each side (session-sidebar.tsx:1511-1515, studio.css:1718/:1733), against 2.75rem star and + keys
 * (:1637-1642). So the name is not owed in full: the name yields first (`.workspace-block-copy strong` ellipsizes, :1726), the count and the dot
 * keep their width. The corner dot of W53b (a tile-corner badge out of the flow) is the app-only shape; the dot is in flow, 0.375rem.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h800dp-mdpi")
class TabletRailHeaderTest {
    @get:Rule val rule = createComposeRule()

    private fun setUp() {
        rule.setContent { SidebarUnderTest(TetherSkin.StudioDark, atlasState(), TetherLayoutClass.Expanded, SidebarUiSeed(), SidebarActions(), railWidth = 272.dp) }
        rule.waitForIdle()
    }

    private fun layoutOf(node: androidx.compose.ui.semantics.SemanticsNode): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)!!.action!!.invoke(results)
        return results.single()
    }

    /** ta-j45t: the toggle's boxes (studio.css:1718/:1722/:1725, session-sidebar.tsx:1502 at v0.2.39). */
    @Test fun theToggleKeepsTheWebsPaddingGapsAndBadgeBox() {
        setUp()
        fun node(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()
        val start = node(SidebarTags.railHeaderBand(ATLAS)).positionInRoot.x
        val chevron = node(SidebarTags.RailChevron)
        val badge = node(SidebarTags.railBadge(ATLAS))
        val name = rule.onNodeWithText("atlas-web", useUnmergedTree = true).fetchSemanticsNode()
        val count = node(SidebarTags.workspaceCount(ATLAS))
        assertEquals("a 14 px chevron", 14f, chevron.size.width.toFloat(), 0.5f)
        assertEquals("0.375rem toggle padding", start + 6f, chevron.positionInRoot.x, 0.5f)
        assertEquals("a 1.375rem badge", 22f, badge.size.width.toFloat(), 0.5f)
        assertEquals("a square badge", badge.size.width, badge.size.height)
        assertEquals("0.5rem chevron to badge", chevron.positionInRoot.x + chevron.size.width + 8f, badge.positionInRoot.x, 0.5f)
        assertEquals("the name starts 58 from the toggle start", start + 58f, name.positionInRoot.x, 0.5f)
        assertEquals("0.4rem name to count", name.positionInRoot.x + name.size.width + 6.4f, count.positionInRoot.x, 0.5f)
        // The web's 55.6 less the 8 the 48 dp keys take.
        assertEquals("the name's box at 272", 47.6f, name.size.width.toFloat(), 1.5f)
    }

    /** ta-j45t: the type of the name, count and path line (studio.css:1726-1728). */
    @Test fun theNameCountAndPathCarryTheWebsType() {
        setUp()
        val name = rule.onNodeWithText("atlas-web", useUnmergedTree = true).fetchSemanticsNode()
        val count = rule.onNodeWithTag(SidebarTags.workspaceCount(ATLAS), useUnmergedTree = true).fetchSemanticsNode()
        val path = rule.onNodeWithText(ATLAS, useUnmergedTree = true).fetchSemanticsNode()
        val nameStyle = layoutOf(name).layoutInput.style
        val countStyle = layoutOf(count).layoutInput.style
        val pathStyle = layoutOf(path).layoutInput.style
        assertEquals(13.sp, nameStyle.fontSize)
        assertEquals(FontWeight(650), nameStyle.fontWeight)
        assertEquals(1.25.em, nameStyle.lineHeight)
        assertEquals(12.sp, countStyle.fontSize)
        assertEquals(FontWeight(500), countStyle.fontWeight)
        assertEquals("the count is in the UI face", nameStyle.fontFamily, countStyle.fontFamily)
        assertEquals("tabular figures", "tnum", countStyle.fontFeatureSettings)
        assertEquals((0.66f * 16f).sp, pathStyle.fontSize)
        assertEquals(1.2.em, pathStyle.lineHeight)
        assertEquals("name and count share a baseline", name.positionInRoot.y + layoutOf(name).firstBaseline, count.positionInRoot.y + layoutOf(count).firstBaseline, 0.5f)
    }

    /** ta-yxik: the rail's star and + draw 15 px faint glyphs in 48 dp keys (session-sidebar.tsx:1526/:1535, studio.css:1736). */
    @Test fun theStarAndPlusAreFifteenAndFaint() {
        setUp()
        val t = TetherSkin.StudioDark.tokens
        fun rgb(c: androidx.compose.ui.graphics.Color) = c.toArgb() and 0xFFFFFF
        fun dist(a: Int, b: Int) = listOf(16, 8, 0).sumOf { kotlin.math.abs(((a shr it) and 0xFF) - ((b shr it) and 0xFF)) }
        for ((tag, key) in listOf(SidebarTags.railStarGlyph(ATLAS) to "Keep atlas-web in the sidebar", SidebarTags.railPlusGlyph(ATLAS) to "New session in atlas-web")) {
            val glyph = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()
            assertEquals("$key: a 15 px glyph", 15f, glyph.size.width.toFloat(), 0.5f)
            val node = rule.onNodeWithContentDescription(key)
            assertEquals("$key: a 48 dp key", 48f, node.fetchSemanticsNode().size.width.toFloat(), 0.5f)
            // The most contrasting pixel against the key's corner = the glyph's core colour.
            val img = node.captureToImage().asAndroidBitmap()
            val bg = img.getPixel(1, 1) and 0xFFFFFF
            var core = bg
            for (x in 0 until img.width) for (y in 0 until img.height) (img.getPixel(x, y) and 0xFFFFFF).let { if (dist(it, bg) > dist(core, bg)) core = it }
            // The rail's `--faint` is the skin's ink-muted (StudioSidebarScope), its violet the accent.
            assertTrue("$key: faint, not violet (core ${core.toString(16)})", dist(core, rgb(t.inkMuted)) < dist(core, rgb(t.accent)))
        }
    }

    @Test fun theActivityDotIsInFlowAfterTheCountBeforeTheKeys() {
        setUp()
        val count = rule.onNodeWithTag(SidebarTags.workspaceCount(ATLAS), useUnmergedTree = true).fetchSemanticsNode()
        val dot = rule.onNodeWithTag(SidebarTags.railDot(ATLAS), useUnmergedTree = true).fetchSemanticsNode()
        val star = rule.onNodeWithContentDescription("Keep atlas-web in the sidebar", useUnmergedTree = true).fetchSemanticsNode()
        val countEnd = count.positionInRoot.x + count.size.width
        // `.project-dot` 0.375rem (studio.css:1733) one 0.5rem toggle gap after the count (:1718).
        assertEquals("a 0.375rem dot", 6f, dot.size.width.toFloat(), 0.5f)
        assertEquals("a round 0.375rem dot", dot.size.width, dot.size.height)
        assertEquals("0.5rem after the count", countEnd + 8f, dot.positionInRoot.x, 0.5f)
        assertTrue("the dot ends before the star", dot.positionInRoot.x + dot.size.width <= star.positionInRoot.x)
        // `align-items: center` on the toggle (:1718): the dot is centred on the header band, whatever the copy column holds.
        val band = rule.onNodeWithTag(SidebarTags.railHeaderBand(ATLAS), useUnmergedTree = true).fetchSemanticsNode()
        val bandMid = band.positionInRoot.y + band.size.height / 2f
        val dotMid = dot.positionInRoot.y + dot.size.height / 2f
        assertEquals("the dot is centred on the header band", bandMid, dotMid, 1f)
    }

    /** The web draws no dot and no toggle gap unless the workspace is waiting or active (session-sidebar.tsx:1511-1516): an idle-only one keeps the 0.5rem count-to-cap gap. */
    @Test fun anIdleOnlyWorkspaceDrawsNoDotAndNoEmptyGap() {
        val idle = (1..12).map { SidebarFixtures.live("i$it", "Session $it", cwd = ATLAS, ago = 100L + it) }
        rule.setContent { SidebarUnderTest(TetherSkin.StudioDark, SidebarFixtures.state(idle, pinned = listOf(ATLAS), current = ATLAS), TetherLayoutClass.Expanded, SidebarUiSeed(), SidebarActions(), railWidth = 272.dp) }
        rule.waitForIdle()
        rule.onNodeWithTag(SidebarTags.workspaceCount(ATLAS), useUnmergedTree = true).performMouseInput { moveTo(center) }
        rule.waitForIdle()
        rule.onAllNodesWithTag(SidebarTags.railDot(ATLAS), useUnmergedTree = true).assertCountEquals(0)
        val count = rule.onNodeWithTag(SidebarTags.workspaceCount(ATLAS), useUnmergedTree = true).fetchSemanticsNode()
        val cap = rule.onNodeWithTag(SidebarTags.workspaceDigit(ATLAS), useUnmergedTree = true).fetchSemanticsNode()
        assertEquals("the cap sits 0.5rem after the count, no empty dot slot", count.positionInRoot.x + count.size.width + 8f, cap.positionInRoot.x, 0.5f)
    }

    @Test fun theDotIsNotOnTheTileCorner() {
        setUp()
        val name = rule.onNodeWithText("atlas-web", useUnmergedTree = true).fetchSemanticsNode()
        val dot = rule.onNodeWithTag(SidebarTags.railDot(ATLAS), useUnmergedTree = true).fetchSemanticsNode()
        // The old corner dot sat at the tile's top-end, BEFORE the name; the web's follows the name and the count.
        assertTrue("the dot follows the name (dot x ${dot.positionInRoot.x}, name end ${name.positionInRoot.x + name.size.width})", dot.positionInRoot.x >= name.positionInRoot.x + name.size.width)
    }

    @Test fun theNameYieldsToTheCountAndTheDotAtTheDefaultRail() {
        setUp()
        val name = rule.onNodeWithText("atlas-web", useUnmergedTree = true).fetchSemanticsNode()
        val count = rule.onNodeWithTag(SidebarTags.workspaceCount(ATLAS), useUnmergedTree = true).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        name.config.getOrNull(SemanticsActions.GetTextLayoutResult)!!.action!!.invoke(results)
        val layout = results.single()
        // The web's name is ellipsized at 272 coarse (55.61 of 60 px): the name is the part that gives, and it never pushes the count out.
        assertTrue("the name ellipsizes at the full 272 line (width ${name.size.width}, intrinsic ${layout.multiParagraph.maxIntrinsicWidth})", layout.hasVisualOverflow)
        assertTrue("the name ends before the count", name.positionInRoot.x + name.size.width <= count.positionInRoot.x)
        val countLayout = mutableListOf<TextLayoutResult>()
        count.config.getOrNull(SemanticsActions.GetTextLayoutResult)!!.action!!.invoke(countLayout)
        assertTrue("the count keeps its natural width (${count.size.width} of ${countLayout.single().multiParagraph.maxIntrinsicWidth})", count.size.width >= countLayout.single().multiParagraph.maxIntrinsicWidth - 0.5f)
    }

    @Test fun theChevronLeadsTheBadgeAndNoTrailingChevronColumnRemains() {
        rule.setContent { SidebarUnderTest(TetherSkin.StudioDark, atlasState(), TetherLayoutClass.Expanded, SidebarUiSeed(), SidebarActions(), railWidth = 272.dp) }
        rule.waitForIdle()
        val chevron = rule.onNodeWithTag(SidebarTags.RailChevron, useUnmergedTree = true).fetchSemanticsNode()
        val name = rule.onNodeWithText("atlas-web", useUnmergedTree = true).fetchSemanticsNode()
        assertTrue("the chevron precedes the name", chevron.positionInRoot.x + chevron.size.width <= name.positionInRoot.x)
        // The count, then the star: nothing but the star and + keys follow the name's column (no trailing chevron slot).
        val count = rule.onNodeWithTag(SidebarTags.workspaceCount(ATLAS), useUnmergedTree = true).fetchSemanticsNode()
        val star = rule.onNodeWithContentDescription("Keep atlas-web in the sidebar", useUnmergedTree = true).fetchSemanticsNode()
        assertTrue("count ends before the star", count.positionInRoot.x + count.size.width <= star.positionInRoot.x)
        assertEquals("a 48 dp star key", 48f, star.size.width / 1f, 0.5f)
    }
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h800dp-mdpi")
class TabletRailHeaderScreenshotTest(private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun header() = rule.snapContent(skin, "sidebar-rail-header-272", "tablet") {
        SidebarUnderTest(skin, atlasState(), TetherLayoutClass.Expanded, SidebarUiSeed(), SidebarActions(onCollapse = {}), railWidth = 272.dp)
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = listOf(TetherSkin.StudioDark, TetherSkin.Studio).map { arrayOf<Any>(it) }
    }
}
