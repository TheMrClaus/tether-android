package com.tether.app.ui.shell

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.tether.app.ui.chat.BrowserPaneSession
import com.tether.app.ui.chat.LocalBrowserPaneControl
import com.tether.app.ui.chat.LocalBrowserPaneSession
import com.tether.app.ui.chat.BrowserPaneTags
import com.tether.app.ui.chat.ProvideBrowserPaneSession
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ta-ncrz, use-browser.ts :176-217 (one mount, whatever the width): the shell switch at the expanded breakpoint (MainShell) must not
 * cost the open pane its channel or its Full screen. The root here is what MainShell is: [ProvideBrowserPaneSession] above a switch
 * between [ExpandedShellUnderTest] and [ShellUnderTest]; the window stays 1280dp (the pane draws as the overlay in both shells; a real
 * <528dp phone draws its Dialog sheet, which has no Full screen node).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h800dp-mdpi")
class BrowserPaneCrossingTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val harness = DockHarness()
    private var wide by mutableStateOf(true)
    private var session: BrowserPaneSession? = null

    private fun show() {
        rule.setContent {
            ProvideBrowserPaneSession("s1") {
                session = LocalBrowserPaneSession.current
                // The chat reads the control at ITS site, under whichever shell is drawn (a shell that re-provides its own would show).
                val slots = dockSlots(harness, control = { LocalBrowserPaneControl.current })
                if (wide) ExpandedShellUnderTest(TetherSkin.StudioDark, PhoneShellState(), ExpandedFixtures.idle, slots = slots)
                else ShellUnderTest(TetherSkin.StudioDark, PhoneShellState(), ShellFixtures.idle, slots = slots)
            }
        }
        rule.runOnIdle { session!!.control.open = true }
        rule.waitForIdle()
    }

    private fun cross() {
        rule.runOnIdle { wide = !wide }
        rule.waitForIdle()
    }

    private fun count(tag: String) = rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().size

    @Test
    fun fullScreenSurvivesTheCrossingBothWaysWithoutReconnecting() {
        show()
        rule.onNodeWithTag(BrowserPaneTags.Fullscreen).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(ShellTags.BrowserFullscreen).assertIsDisplayed()
        cross()
        rule.onNodeWithTag(ShellTags.BrowserFullscreen).assertIsDisplayed()
        assertEquals("one pane after the crossing", 1, count(BrowserPaneTags.Pane))
        assertEquals("maximized kept", true, session!!.fullscreen.maximized)
        rule.onNodeWithTag(BrowserPaneTags.Fullscreen).assertContentDescriptionEquals("Exit full screen")
        cross()
        rule.onNodeWithTag(ShellTags.BrowserFullscreen).assertIsDisplayed()
        assertEquals("the channel opened exactly once", 1, harness.opener.opens)
        assertEquals("and was never disposed", 0, harness.opener.closed)
        assertNotNull(session)
    }

    @Test
    fun closingThePaneAfterACrossingDisposesTheChannelOnceAndEndsFullScreen() {
        show()
        rule.onNodeWithTag(BrowserPaneTags.Fullscreen).performClick()
        cross()
        rule.onNodeWithTag(BrowserPaneTags.Close).performClick()
        rule.waitForIdle()
        assertEquals(0, count(ShellTags.BrowserFullscreen))
        assertEquals(0, count(BrowserPaneTags.Pane))
        assertEquals("disposed once, when the pane really closed", 1, harness.opener.closed)
        assertEquals(false, session!!.fullscreen.maximized)
    }
}
