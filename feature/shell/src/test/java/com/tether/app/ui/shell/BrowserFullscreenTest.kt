package com.tether.app.ui.shell

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertContentDescriptionEquals
import com.tether.app.ui.chat.BrowserPaneTags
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
 * browser-pane.tsx :186-203 + browser-pane.module.css :57-66 (`.panelMaximized`: fixed, inset 0, z 150 over the
 * bar): on a wide window the pane's Full screen fills the whole window, over the top bar and the workspace
 * header, in the docked layout (from 80rem) and in the overlay layout (33-80rem); leaving it restores the
 * pane where it was with its page state (the same channel, a toggled option).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h800dp-mdpi")
class BrowserFullscreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val harness = DockHarness()

    private fun show() {
        harness.open = true
        rule.setContent { ExpandedShellUnderTest(TetherSkin.StudioDark, PhoneShellState(), ExpandedFixtures.idle, slots = dockSlots(harness)) }
        rule.waitForIdle()
    }

    private fun bounds(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
    private fun count(tag: String) = rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().size
    private fun fullscreen() = rule.onNodeWithTag(BrowserPaneTags.Fullscreen).performClick().also { rule.waitForIdle() }

    private fun assertFillsTheWindow() {
        val root = bounds(ShellTags.Shell)
        val pane = bounds(BrowserPaneTags.Pane)
        assertEquals("left", root.left, pane.left, 1f)
        assertEquals("top: over the top bar", root.top, pane.top, 1f)
        assertEquals("right", root.right, pane.right, 1f)
        assertEquals("bottom", root.bottom, pane.bottom, 1f)
        assertTrue("the pane is drawn by the shell's root slot, not under the bar or the header", rule.onAllNodes(hasTestTag(BrowserPaneTags.Pane) and hasAnyAncestor(hasTestTag(ShellTags.BrowserFullscreen))).fetchSemanticsNodes().size == 1)
        assertTrue("it covers the top bar", pane.top <= bounds(ShellTags.Topbar).top)
    }

    @Test
    fun dockedFullScreenFillsTheWindowOverTheBarAndExitRestoresTheColumnWithItsState() {
        show()
        val dockBefore = bounds(ShellTags.BrowserDock)
        rule.onNodeWithTag(BrowserPaneTags.ShotOnPick).performClick()
        rule.onNodeWithTag(BrowserPaneTags.ShotOnPick).assertIsOff()
        fullscreen()
        assertFillsTheWindow()
        assertEquals("one pane", 1, count(BrowserPaneTags.Pane))
        fullscreen()
        assertEquals("the pane is back in the dock", 1, rule.onAllNodes(hasTestTag(BrowserPaneTags.Pane) and hasAnyAncestor(hasTestTag(ShellTags.BrowserDock))).fetchSemanticsNodes().size)
        assertEquals("no root slot left", 0, count(ShellTags.BrowserFullscreen))
        assertEquals("the dock width", dockBefore.width, bounds(ShellTags.BrowserDock).width, 1f)
        assertEquals("the same page channel: opened once, never reloaded", 1, harness.opener.opens)
        rule.onNodeWithTag(BrowserPaneTags.ShotOnPick).assertIsOff()
    }

    @Test
    @Config(qualifiers = "w1279dp-h800dp-mdpi")
    fun overlayFullScreenFillsTheWindowOverTheBarAndExitRestoresTheOverlay() {
        show()
        assertEquals(0, count(ShellTags.BrowserDock))
        val before = bounds(BrowserPaneTags.Pane)
        rule.onNodeWithTag(BrowserPaneTags.ShotOnPick).performClick()
        rule.onNodeWithTag(BrowserPaneTags.ShotOnPick).assertIsOff()
        fullscreen()
        assertFillsTheWindow()
        fullscreen()
        assertEquals("no root slot left", 0, count(ShellTags.BrowserFullscreen))
        assertEquals("the overlay width", before.width, bounds(BrowserPaneTags.Pane).width, 1f)
        assertEquals(1, harness.opener.opens)
        rule.onNodeWithTag(BrowserPaneTags.ShotOnPick).assertIsOff()
    }

    @Test
    fun closingWhileMaximizedLeavesNothingOverTheShell() {
        show()
        fullscreen()
        rule.onNodeWithTag(BrowserPaneTags.Close).performClick()
        rule.waitForIdle()
        assertEquals(0, count(ShellTags.BrowserFullscreen))
        assertEquals(0, count(BrowserPaneTags.Pane))
        assertEquals(1, harness.closes)
    }

    private fun assertReopensNotMaximized() {
        rule.runOnIdle { harness.open = true }
        rule.waitForIdle()
        assertEquals("one pane after reopening", 1, count(BrowserPaneTags.Pane))
        assertEquals("a pane closed while maximized does not reopen maximized", 0, count(ShellTags.BrowserFullscreen))
        rule.onNodeWithTag(BrowserPaneTags.Fullscreen).assertContentDescriptionEquals("Full screen")
    }

    @Test
    fun closeKeyWhileMaximizedResetsFullScreenForTheNextOpen() {
        show()
        fullscreen()
        rule.onNodeWithTag(BrowserPaneTags.Close).performClick()
        rule.waitForIdle()
        assertReopensNotMaximized()
    }

    @Test
    fun closedFromOutsideWhileMaximizedDockedResetsFullScreen() {
        show()
        fullscreen()
        rule.runOnIdle { harness.open = false }
        rule.waitForIdle()
        assertEquals(0, count(ShellTags.BrowserFullscreen))
        assertEquals(0, count(BrowserPaneTags.Pane))
        assertReopensNotMaximized()
    }

    @Test
    @Config(qualifiers = "w1279dp-h800dp-mdpi")
    fun closedFromOutsideWhileMaximizedOverlayResetsFullScreen() {
        show()
        fullscreen()
        rule.runOnIdle { harness.open = false }
        rule.waitForIdle()
        assertEquals(0, count(ShellTags.BrowserFullscreen))
        assertEquals(0, count(BrowserPaneTags.Pane))
        assertReopensNotMaximized()
    }

    @Test
    @Config(qualifiers = "w390dp-h844dp-mdpi")
    fun aPhoneKeepsItsSheetAndTheShellDrawsNoRootSlot() {
        harness.open = true
        rule.setContent {
            com.tether.app.ui.theme.TetherTheme(choiceFor(TetherSkin.StudioDark)) {
                com.tether.app.ui.chat.BrowserPaneHost(harness.opener, "s1", { harness.open = false })
            }
        }
        rule.waitForIdle()
        fullscreen()
        assertEquals("a phone: the pane stays where it is", 1, count(BrowserPaneTags.Pane))
        assertEquals(0, count(ShellTags.BrowserFullscreen))
        rule.onNodeWithTag(BrowserPaneTags.Fullscreen).assertContentDescriptionEquals("Exit full screen")
    }
}

