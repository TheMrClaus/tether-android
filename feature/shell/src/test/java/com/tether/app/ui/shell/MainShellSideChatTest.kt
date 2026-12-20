package com.tether.app.ui.shell

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.IntSize
import androidx.test.core.app.ApplicationProvider
import com.tether.app.client.ReplyChip
import com.tether.app.client.SideChatReply
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.reduce.freshTree
import com.tether.app.ui.MainShell
import com.tether.app.ui.TetherViewModel
import com.tether.app.ui.chat.SIDE_CHAT_ANNOUNCE_TAG
import com.tether.app.ui.chat.SIDE_CHAT_KEEP_TAG
import com.tether.app.ui.chat.SIDE_CHAT_SHEET_TAG
import com.tether.app.ui.prefs.UiPrefs
import com.tether.app.ui.theme.TetherTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ta-rk9b (3): MainShell hosts the side chat. [com.tether.app.ui.chat.SideChatHost] draws the sheet over the chat slot of the session
 * on screen, and [com.tether.app.ui.chat.SideChatMainSignals] wraps the main chat so Keep says "Kept as a session". The pieces have
 * their own tests; this is the one that fails when the shell stops wiring them (dashboard.tsx:1078-1094, :2806-2816).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1200dp-h1000dp-mdpi")
class MainShellSideChatTest {
    @get:Rule val rule = createComposeRule()

    private val window = object : WindowInfo {
        override val isWindowFocused: Boolean get() = true
        override val containerSize: IntSize get() = IntSize(1200, 1000)
    }

    @Test
    fun anAskOpensTheSheetOverTheChatAndKeepClosesItAndAnnouncesKept() {
        val client = ShellConsentClient()
        client.show(AgentSession(id = "s1", provider = "claude", name = "s1", cwd = "/w", status = "active", startedAt = 1, updatedAt = 1, historyId = "h-s1"), freshTree())
        client.show(AgentSession(id = "side1", provider = "claude", name = "side", cwd = "/w", status = "idle", startedAt = 1, updatedAt = 1, historyId = "h-side1"), freshTree())
        val vm = TetherViewModel(client)
        vm.selectSession("s1")
        val prefs = UiPrefs(ApplicationProvider.getApplicationContext())
        rule.setContent { TetherTheme { CompositionLocalProvider(LocalWindowInfo provides window) { MainShell(vm, prefs) } } }
        rule.waitForIdle()
        rule.onAllNodesWithTag(SIDE_CHAT_SHEET_TAG).assertCountEquals(0)
        // The live region is in the main chat's wrapper from the start and says nothing.
        assertEquals(listOf(""), rule.onNodeWithTag(SIDE_CHAT_ANNOUNCE_TAG).fetchSemanticsNode().config[SemanticsProperties.ContentDescription])

        // The opening sheet runs an endless spinner: drive the clock by hand from here (idle would never come).
        rule.mainClock.autoAdvance = false
        vm.sideChat.ask("s1", ReplyChip(turnId = "t1", blockId = "b1", text = "quoted"))
        vm.sideChat.onReply(SideChatReply("side-req", "s1", "side1", null))
        // The opening sheet animates (a spinner) until its answer is folded: wait on the node, not on idle.
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithTag(SIDE_CHAT_SHEET_TAG).assertExists()

        rule.onNodeWithTag(SIDE_CHAT_KEEP_TAG).performClick()
        rule.mainClock.advanceTimeBy(1_000)
        assertEquals(listOf("side1"), client.sideChatKept.toList())
        rule.onAllNodesWithTag(SIDE_CHAT_SHEET_TAG).assertCountEquals(0)
        val said = rule.onNodeWithTag(SIDE_CHAT_ANNOUNCE_TAG).fetchSemanticsNode().config[SemanticsProperties.ContentDescription]
        assertEquals(listOf("Kept as a session"), said.map { it.removeSuffix("\u200b") })
    }
}
