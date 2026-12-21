package com.tether.app.ui.sidebar

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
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
}
