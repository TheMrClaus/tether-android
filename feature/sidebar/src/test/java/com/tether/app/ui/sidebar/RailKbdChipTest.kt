package com.tether.app.ui.sidebar

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import com.tether.app.ui.components.TetherLayoutClass
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ta-5a1w: the `<kbd>` key hints now that the keys are bound (studio.css:339, :1581-1591, :1656-1659). The New session chip returns
 * only when the rail has room (container >= 20rem = a rail of 22rem); a workspace's digit shows on hover or focus, on the rail only.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1440dp-h900dp-mdpi")
class RailKbdChipTest {
    @get:Rule val rule = createComposeRule()

    private fun rail(width: Int, layout: TetherLayoutClass = TetherLayoutClass.Expanded) = rule.setContent {
        SidebarUnderTest(TetherSkin.Studio, sidebarState(SidebarShot.Groups), layout, sidebarSeed(SidebarShot.Groups), SidebarActions(onCollapse = {}), railWidth = width.dp)
    }

    @Test fun theNewSessionChipNeedsARailOf22rem() {
        assertFalse(SidebarKbd.newSessionChipShown(319f))
        assertTrue(SidebarKbd.newSessionChipShown(320f))
    }

    @Test fun theDefaultRailsDrawNoNewSessionChip() {
        rail(272)
        rule.onAllNodesWithTag(RailTags.NewSessionKbd, useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun aRailWidenedToTheThresholdDrawsIt() {
        rail(360)
        rule.onAllNodesWithTag(RailTags.NewSessionKbd, useUnmergedTree = true).assertCountEquals(1)
    }

    @Test fun thePhoneDrawerNeverDrawsIt() {
        rail(900, TetherLayoutClass.Phone)
        rule.onAllNodesWithTag(RailTags.NewSessionKbd, useUnmergedTree = true).assertCountEquals(0)
        rule.onAllNodesWithTag(SidebarTags.workspaceDigit(SidebarFixtures.APP), useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun aWorkspaceDigitShowsOnHoverOnTheRailOnly() {
        assertTrue(SidebarKbd.workspaceDigitShown(rail = true, index = 0, pinned = true, hovered = true, focused = false))
        assertTrue(SidebarKbd.workspaceDigitShown(rail = true, index = 8, pinned = true, hovered = false, focused = true))
        assertFalse(SidebarKbd.workspaceDigitShown(rail = false, index = 0, pinned = true, hovered = true, focused = true))
        assertFalse(SidebarKbd.workspaceDigitShown(rail = true, index = 9, pinned = true, hovered = true, focused = false))
        assertFalse(SidebarKbd.workspaceDigitShown(rail = true, index = 0, pinned = false, hovered = true, focused = false))
        assertFalse(SidebarKbd.workspaceDigitShown(rail = true, index = 0, pinned = true, hovered = false, focused = false))
        rail(272)
        val tag = SidebarTags.workspaceDigit(SidebarFixtures.APP)
        rule.onAllNodesWithTag(tag, useUnmergedTree = true).assertCountEquals(0)
        rule.onNodeWithTag(SidebarTags.workspaceCount(SidebarFixtures.APP), useUnmergedTree = true).performMouseInput { moveTo(center) }
        rule.waitForIdle()
        rule.onAllNodesWithTag(tag, useUnmergedTree = true).assertCountEquals(1)
        assertEquals(1, rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    /** keys design B4: `.workspace-block-header:hover` (studio.css:1658) is the whole band, so the star and + show the cap too. */
    @Test fun hoveringTheStarOrPlusOfTheHeaderAlsoShowsTheDigit() {
        rail(272)
        val tag = SidebarTags.workspaceDigit(SidebarFixtures.APP)
        rule.onAllNodesWithTag(tag, useUnmergedTree = true).assertCountEquals(0)
        rule.onNodeWithContentDescription("Unpin parity-app").performMouseInput { moveTo(center) }
        rule.waitForIdle()
        rule.onAllNodesWithTag(tag, useUnmergedTree = true).assertCountEquals(1)
        rule.onNodeWithContentDescription("Unpin parity-app").performMouseInput { moveTo(Offset(-4000f, -4000f)) }
        rule.waitForIdle()
        rule.onAllNodesWithTag(tag, useUnmergedTree = true).assertCountEquals(0)
        rule.onNodeWithContentDescription("New session in parity-app").performMouseInput { moveTo(center) }
        rule.waitForIdle()
        rule.onAllNodesWithTag(tag, useUnmergedTree = true).assertCountEquals(1)
    }

    private fun toggle() = rule.onNode(hasClickAction() and hasAnyDescendant(hasTestTag(SidebarTags.workspaceCount(SidebarFixtures.APP))), useUnmergedTree = true)

    private fun band() = rule.onNodeWithTag(SidebarTags.railHeaderBand(SidebarFixtures.APP), useUnmergedTree = true)

    /** The band's pixel at (x, y) in px from its top-left. */
    private fun bandPx(x: Int, y: Int): Int = band().captureToImage().asAndroidBitmap().getPixel(x, y)

    private fun rgb(c: Int) = c and 0xFFFFFF

    /**
     * ta-d5h9 (studio.css:1558, :1640-1643): the header is one band: `--sb-band-fill` at rest, ONE `--sb-band-fill-hover` over its whole width
     * (toggle, star and +) while the pointer is anywhere on it; the toggle has no hover fill of its own. Sampled on the toggle's left edge, the
     * star's top-left corner and the + key's top-left corner (clear of the glyphs): all three read the same fill, and it steps from rest to hover.
     */
    @Test fun hoveringAnywhereOnTheHeaderPaintsOneBandFillAcrossItsWholeWidth() {
        rail(272)
        val node = band().fetchSemanticsNode()
        val star = rule.onNodeWithContentDescription("Unpin parity-app").fetchSemanticsNode().boundsInRoot
        val plus = rule.onNodeWithContentDescription("New session in parity-app").fetchSemanticsNode().boundsInRoot
        val origin = node.boundsInRoot
        val pts = listOf(
            "toggle" to Pair(2, 3),
            "star" to Pair((star.left - origin.left).toInt() + 2, 3),
            "plus" to Pair((plus.left - origin.left).toInt() + 2, 3),
        )
        val rest = pts.map { (_, p) -> rgb(bandPx(p.first, p.second)) }
        assertEquals("one resting band across the header", 1, rest.toSet().size)
        val star1 = Offset(star.width / 2, star.height / 2)
        val targets = listOf(
            { rule.onNodeWithContentDescription("Unpin parity-app").performMouseInput { moveTo(star1) } },
            { rule.onNodeWithContentDescription("New session in parity-app").performMouseInput { moveTo(Offset(star.width / 2, star.height / 2)) } },
            { toggle().performMouseInput { moveTo(Offset(10f, 10f)) } },
        )
        val hovered = HashSet<Int>()
        for (go in targets) {
            go()
            rule.waitForIdle()
            val px = pts.map { (_, p) -> rgb(bandPx(p.first, p.second)) }
            assertEquals("one hover fill across toggle, star and + (got $px)", 1, px.toSet().size)
            assertFalse("the hover fill steps off the resting band", px.first() == rest.first())
            hovered += px.first()
        }
        assertEquals("the same fill wherever the pointer is", 1, hovered.size)
    }

    /**
     * studio.css:1574 (`:root:root .session-sidebar :focus-visible`): keyboard focus on the star or + draws a 2px violet ring at -2px (the band keys
     * draw no Material layer, so the ring is theirs); a pointer-mode focus draws nothing. Sampled 1 px inside the star's left edge at mid-height.
     */
    @Test fun keyboardFocusOnTheStarDrawsTheVioletRingAndPointerFocusDoesNot() {
        rule.setContent {
            input = androidx.compose.ui.platform.LocalInputModeManager.current
            view = androidx.compose.ui.platform.LocalView.current
            SidebarUnderTest(TetherSkin.Studio, sidebarState(SidebarShot.Groups), TetherLayoutClass.Expanded, sidebarSeed(SidebarShot.Groups), SidebarActions(onCollapse = {}), railWidth = 272.dp)
        }
        val star = rule.onNodeWithContentDescription("Unpin parity-app")
        val b = star.fetchSemanticsNode().boundsInRoot
        val origin = band().fetchSemanticsNode().boundsInRoot
        val x = (b.left - origin.left).toInt() + 1
        val y = (b.center.y - origin.top).toInt()
        val rest = rgb(bandPx(x, y))
        rule.runOnIdle { input!!.requestInputMode(androidx.compose.ui.input.InputMode.Keyboard) }
        star.requestFocus()
        rule.waitForIdle()
        val ring = rgb(bandPx(x, y))
        assertFalse("keyboard focus draws the ring", ring == rest)
        assertTrue("the ring is violet (blue dominates), got ${ring.toString(16)}", (ring and 0xFF) > ((ring shr 16) and 0xFF) + 60)
        // ta-aseu (N2): the star KEEPS focus while the input mode flips to Touch (a tap elsewhere); the ring goes with the mode, not with the focus.
        switchToTouch()
        assertEquals("no ring once the mode is pointer, focus held", rest, rgb(bandPx(x, y)))
    }

    /**
     * What the OS does when the operator touches the screen while a key holds focus: the window leaves keyboard mode and tells the view tree
     * (`ViewTreeObserver.dispatchOnTouchModeChanged`, hidden API, which Compose's input-mode manager listens to); the held focus stays.
     * `requestInputMode(Touch)` cannot do it (Compose refuses it unless the window is already in touch mode).
     */
    private fun switchToTouch() {
        rule.runOnUiThread {
            val m = android.view.ViewTreeObserver::class.java.getDeclaredMethod("dispatchOnTouchModeChanged", Boolean::class.javaPrimitiveType)
            m.isAccessible = true
            m.invoke(view!!.viewTreeObserver, true)
        }
        rule.waitForIdle()
        assertEquals(androidx.compose.ui.input.InputMode.Touch, input!!.inputMode)
    }

    private var view: android.view.View? = null

    private fun railDark(state: com.tether.app.ui.sidebar.SidebarState) {
        rule.setContent {
            input = androidx.compose.ui.platform.LocalInputModeManager.current
            view = androidx.compose.ui.platform.LocalView.current
            SidebarUnderTest(TetherSkin.StudioDark, state, TetherLayoutClass.Expanded, SidebarUiSeed(), SidebarActions(onCollapse = {}), railWidth = 272.dp)
        }
    }

    private var input: androidx.compose.ui.input.InputModeManager? = null

    /** The most contrasting pixel against the image's corner = the glyph's core colour. */
    private fun glyph(desc: String): Int {
        val img = rule.onNodeWithContentDescription(desc).captureToImage().asAndroidBitmap()
        val bg = img.getPixel(1, 1)
        fun d(c: Int) = Math.abs(((c shr 16) and 0xFF) - ((bg shr 16) and 0xFF)) + Math.abs(((c shr 8) and 0xFF) - ((bg shr 8) and 0xFF)) + Math.abs((c and 0xFF) - (bg and 0xFF))
        var best = bg
        for (x in 0 until img.width) for (y in 0 until img.height) if (d(img.getPixel(x, y)) > d(best)) best = img.getPixel(x, y)
        return best
    }

    private fun dist(a: Int, b: Int) = Math.abs(((a shr 16) and 0xFF) - ((b shr 16) and 0xFF)) + Math.abs(((a shr 8) and 0xFF) - ((b shr 8) and 0xFF)) + Math.abs((a and 0xFF) - (b and 0xFF))

    /**
     * ta-aseu: `.workspace-block-action:hover` whitens the glyph (studio.css:1664) on the UNPINNED star and the +; the pinned star keeps its violet
     * (`.is-pinned` wins over :hover, :1664-1665). Measured on the glyph's core pixel at rest and under a mouse hover.
     */
    @Test fun hoverWhitensTheUnpinnedStarAndPlusButNotThePinnedStar() {
        railDark(SidebarFixtures.state(SidebarFixtures.groupSessions, pinned = listOf(SidebarFixtures.DOCS), current = SidebarFixtures.APP))
        val unpinned = "Keep parity-app in the sidebar"
        val plus = "New session in parity-app"
        val before = mapOf(unpinned to glyph(unpinned), plus to glyph(plus))
        for ((desc, rest) in before) {
            rule.onNodeWithContentDescription(desc).performMouseInput { moveTo(center) }
            rule.waitForIdle()
            assertTrue("$desc whitens on hover (rest ${rest.toString(16)}, hover ${glyph(desc).toString(16)})", dist(rest, glyph(desc)) > 60)
            rule.onNodeWithContentDescription(desc).performMouseInput { moveTo(Offset(-4000f, -4000f)) }
            rule.waitForIdle()
        }
        val pinned = "Unpin docs"
        val pinnedRest = glyph(pinned)
        rule.onNodeWithContentDescription(pinned).performMouseInput { moveTo(center) }
        rule.waitForIdle()
        assertTrue("the pinned star keeps its violet on hover", dist(pinnedRest, glyph(pinned)) < 40)
    }

    /** ta-dd0j: the toggle's keyboard focus is the 2px violet ring at -2px (studio.css:1647 at v0.2.39), not an ink fill; gone once the mode is pointer. */
    @Test fun keyboardFocusOnTheToggleDrawsTheVioletRingNotAFillAndPointerModeClearsIt() {
        railDark(sidebarState(SidebarShot.Groups))
        val b = toggle().fetchSemanticsNode().boundsInRoot
        val origin = band().fetchSemanticsNode().boundsInRoot
        val left = (b.left - origin.left).toInt()
        val midY = (b.center.y - origin.top).toInt()
        val innerX = left + 40
        val rest = rgb(bandPx(left + 1, midY))
        val restInner = rgb(bandPx(innerX, 6))
        rule.runOnIdle { input!!.requestInputMode(androidx.compose.ui.input.InputMode.Keyboard) }
        toggle().requestFocus()
        rule.waitForIdle()
        val ring = rgb(bandPx(left + 1, midY))
        assertTrue("the ring is violet/accent, not the band fill (rest ${rest.toString(16)}, ring ${ring.toString(16)})", dist(rest, ring) > 90)
        assertEquals("no ink fill inside the ring", restInner, rgb(bandPx(innerX, 6)))
        switchToTouch()
        assertEquals("ring gone in pointer mode", rest, rgb(bandPx(left + 1, midY)))
    }

    /**
     * keys R3 / N-R2-1: the cap follows the count by the 0.5rem gap (studio.css:1645, :1651), not at the toggle's far end. ta-pch3: when the workspace
     * has an activity dot it sits between them in flow (session-sidebar.tsx:1511-1516), so the cap follows the DOT by that gap.
     */
    @Test fun theDigitCapSitsRightAfterTheCount() {
        rail(360)
        rule.onNodeWithContentDescription("Unpin parity-app").performMouseInput { moveTo(center) }
        rule.waitForIdle()
        val count = rule.onNodeWithTag(SidebarTags.workspaceCount(SidebarFixtures.APP), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val cap = rule.onNodeWithTag(SidebarTags.workspaceDigit(SidebarFixtures.APP), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val dot = rule.onAllNodesWithTag(SidebarTags.railDot(SidebarFixtures.APP), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot
        val gap = cap.left - (dot?.right ?: count.right)
        assertTrue("cap gap after the ${if (dot != null) "dot" else "count"} was $gap px", gap in 4f..12f)
    }
}
