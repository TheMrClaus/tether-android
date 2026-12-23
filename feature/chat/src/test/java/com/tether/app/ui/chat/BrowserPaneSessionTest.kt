package com.tether.app.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test

/** ta-v8fe: the channel held above the shell switch belongs to one session (BrowserDock.kt, use-browser.ts :176-217). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h800dp-mdpi")
class BrowserPaneSessionTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    /** ta-i9c3: the typed address and Fit live with the channel, so a shell switch keeps them; another session or a closed pane does not. */
    @Test
    fun aShellSwitchKeepsTheTypedAddressAndFitAndReleaseClearsThem() {
        val opener = PaneOpener()
        var shell by mutableStateOf(0)
        var session: BrowserPaneSession? = null
        rule.setContent {
            ChatHost(TetherSkin.StudioDark) {
                ProvideBrowserPaneSession("s1") {
                    session = LocalBrowserPaneSession.current
                    // Each shell's chat is its own composition (here: the key).
                    if (LocalBrowserPaneControl.current!!.open) key(shell) { BrowserPaneHost(opener, "s1", onClose = {}) }
                }
            }
        }
        rule.runOnIdle { session!!.control.open = true }
        rule.waitForIdle()
        rule.onNodeWithTag(BrowserPaneTags.Url).performTextInput("localhost:3000")
        rule.onNodeWithTag(BrowserPaneTags.Fit).performClick()
        rule.waitForIdle()
        rule.runOnIdle { shell = 1 }
        rule.waitForIdle()
        rule.onNodeWithTag(BrowserPaneTags.Url).assertTextContains("localhost:3000")
        rule.onNodeWithTag(BrowserPaneTags.Fit).assertIsSelected()
        assertEquals("one socket throughout", 1, opener.sockets.size)
        rule.runOnIdle {
            session!!.channelFor(opener, "s2")
            assertEquals("", session!!.draft.url)
            assertFalse(session!!.draft.fitMode)
            session!!.draft.url = "typed"
            session!!.release()
            assertEquals("", session!!.draft.url)
        }
    }

    @Test
    fun anotherSessionGetsItsOwnChannelAndTheFirstIsClosedOnce() {
        val opener = PaneOpener()
        val session = BrowserPaneSession()
        val first = session.channelFor(opener, "s1")
        first.connect()

        val second = session.channelFor(opener, "s2")

        assertNotSame(first, second)
        assertEquals(1, opener.sockets.single().closeCount)
        assertSame(second, session.channelFor(opener, "s2"))
        assertEquals(1, opener.sockets.single().closeCount)
    }
}
