package com.tether.app.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.tether.app.ui.chat.LocalBrowserPaneControl
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ta-xcyo (1): the PhoneShell side of the session menu's Browser row: pressing it flips the pane flag the CHAT slot reads
 * (flat-bar verify F1: a wiring plant at PhoneShell `onToggleBrowser = { }` was caught only by a scratch test). (2): the row's
 * copy is the web chip's (subagent-swimlane.tsx:26-38): the visible word "Browser", the name "Open the in-console browser",
 * pressed while open; the web has no "Open browser"/"Close browser" wording.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class PhoneShellBrowserWiringTest {
    @get:Rule val rule = createComposeRule()

    private val rowTag = "${ShellTags.SessionMenuAction}:browser"

    @Test fun pressingTheBrowserRowOpensThePaneTheChatSlotReadsAndAgainClosesIt() {
        val base = placeholderSlots()
        val slots = PhoneShellSlots(
            drawer = base.drawer,
            chat = {
                val open = LocalBrowserPaneControl.current?.open == true
                Box(Modifier.fillMaxSize().semantics { contentDescription = if (open) "pane-open" else "pane-closed" }.testTag("chat-sees-pane"))
            },
            inspector = base.inspector,
            dial = base.dial,
        )
        val state = PhoneShellState(menuOpen = true)
        rule.setContent { ShellUnderTest(TetherSkin.Studio, state, ShellFixtures.idle, slots = slots) }
        rule.waitForIdle()
        fun chat() = rule.onNodeWithTag("chat-sees-pane", useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)
        assertEquals(listOf("pane-closed"), chat())
        fun row() = rule.onNodeWithTag(rowTag, useUnmergedTree = true).fetchSemanticsNode().config
        assertEquals(ToggleableState.Off, row()[SemanticsProperties.ToggleableState])
        assertEquals("Open the in-console browser", row()[SemanticsProperties.ContentDescription].single())

        // TalkBack reads the merged node once: the web's name only (the visible word is aria-hidden there), never "Browser" as well.
        assertEquals(null, rule.onNodeWithTag(rowTag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text))

        rule.onNodeWithTag(rowTag, useUnmergedTree = true).performClick()
        rule.waitForIdle()
        assertEquals(listOf("pane-open"), chat())

        // The press closed the menu; the next open shows the row pressed, and a second press closes the pane.
        state.toggleMenu()
        rule.waitForIdle()
        assertEquals(ToggleableState.On, row()[SemanticsProperties.ToggleableState])
        rule.onNodeWithTag(rowTag, useUnmergedTree = true).performClick()
        rule.waitForIdle()
        assertEquals(listOf("pane-closed"), chat())
    }
}
