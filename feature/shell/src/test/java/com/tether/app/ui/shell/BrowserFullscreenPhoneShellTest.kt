package com.tether.app.ui.shell

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.tether.app.ui.chat.BrowserPaneTags
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * browser-pane.module.css :57-66 / browser-pane.tsx :186-203: a phone-shell window from 33rem (528dp) to the expanded
 * breakpoint (a 600dp portrait tablet, a foldable's inner screen) draws the pane as an overlay, and its Full screen
 * fills the whole window over the top bar, like the web. Below 33rem the Dialog sheet is unchanged.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w600dp-h900dp-mdpi")
class BrowserFullscreenPhoneShellTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val harness = DockHarness()

    private fun show() {
        harness.open = true
        rule.setContent { ShellUnderTest(TetherSkin.StudioDark, PhoneShellState(), ShellFixtures.idle, slots = dockSlots(harness)) }
        rule.waitForIdle()
    }

    private fun bounds(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
    private fun count(tag: String) = rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().size
    private fun fullscreen() = rule.onNodeWithTag(BrowserPaneTags.Fullscreen).performClick().also { rule.waitForIdle() }

    @Test
    fun fullScreenFillsTheWholeWindowOverTheBarAndExitKeepsTheStateAndChannel() {
        show()
        val before = bounds(BrowserPaneTags.Pane)
        rule.onNodeWithTag(BrowserPaneTags.ShotOnPick).performClick()
        rule.onNodeWithTag(BrowserPaneTags.ShotOnPick).assertIsOff()
        fullscreen()
        val root = bounds(ShellTags.Shell)
        val pane = bounds(BrowserPaneTags.Pane)
        assertEquals("left", root.left, pane.left, 1f)
        assertEquals("top: over the top bar", root.top, pane.top, 1f)
        assertEquals("right", root.right, pane.right, 1f)
        assertEquals("bottom", root.bottom, pane.bottom, 1f)
        assertEquals("one pane, in the shell's root slot", 1, rule.onAllNodes(hasTestTag(BrowserPaneTags.Pane) and hasAnyAncestor(hasTestTag(ShellTags.BrowserFullscreen))).fetchSemanticsNodes().size)
        assertEquals("one pane", 1, count(BrowserPaneTags.Pane))
        assertTrue("it covers the top bar", pane.top <= bounds(ShellTags.Topbar).top)
        fullscreen()
        assertEquals("no root slot left", 0, count(ShellTags.BrowserFullscreen))
        assertEquals("the overlay width", before.width, bounds(BrowserPaneTags.Pane).width, 1f)
        assertEquals("the same page channel: opened once, never reloaded", 1, harness.opener.opens)
        rule.onNodeWithTag(BrowserPaneTags.ShotOnPick).assertIsOff()
    }

    @Test
    fun closedFromOutsideWhileMaximizedResetsFullScreen() {
        show()
        fullscreen()
        rule.runOnIdle { harness.open = false }
        rule.waitForIdle()
        assertEquals(0, count(ShellTags.BrowserFullscreen))
        rule.runOnIdle { harness.open = true }
        rule.waitForIdle()
        assertEquals(0, count(ShellTags.BrowserFullscreen))
        rule.onNodeWithTag(BrowserPaneTags.Fullscreen).assertContentDescriptionEquals("Full screen")
    }
}
