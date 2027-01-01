package com.tether.app.ui.sidebar

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.tether.app.client.ArchivedPage
import com.tether.app.client.ArchivedRow
import com.tether.app.client.ArchivedSource
import com.tether.app.client.ArchivedVerdict
import com.tether.app.client.ReopenOutcome
import com.tether.app.protocol.model.AgentSession
import com.tether.app.ui.components.TetherLayoutClass
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.VisualStyle
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** GH #350: the "Archived" row, its sheet, and a server without the list. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class ArchivedSheetTest {
    @get:Rule val rule = createComposeRule()

    private fun chat(id: String, name: String) = AgentSession(
        id = id, provider = "claude", name = name, cwd = SidebarFixtures.APP, status = "exited",
        startedAt = SidebarFixtures.NOW, updatedAt = SidebarFixtures.NOW, runtimeArchived = true,
    )

    private class Source(private val pages: (String?) -> ArchivedPage) : ArchivedSource {
        val reopened = mutableListOf<String>()
        override suspend fun page(query: String, before: String?): ArchivedPage = pages(before)
        override suspend fun reopen(sessionId: String): ReopenOutcome {
            reopened += sessionId
            return ReopenOutcome.Opened(sessionId)
        }
    }

    private fun sheet(source: ArchivedSource, onOpen: (String) -> Unit = {}) {
        rule.setContent {
            TetherTheme(choiceFor(TetherSkin.StudioDark), VisualStyle.LiquidGlass) {
                ArchivedSheetContent(source, SidebarFixtures.ROOT, SidebarFixtures.NOW, onOpen)
            }
        }
        rule.waitForIdle()
    }

    @Test fun showMoreAddsTheNextPageAndReopenOpensTheChat() {
        val source = Source { before ->
            if (before == null) {
                ArchivedPage.Ok(listOf(ArchivedRow(chat("a1", "First chat"), ArchivedVerdict(ok = true))), "1:a1")
            } else {
                ArchivedPage.Ok(listOf(ArchivedRow(chat("b2", "Second chat"), ArchivedVerdict(ok = false, code = "folder_missing"))), null)
            }
        }
        var opened: String? = null
        sheet(source) { opened = it }
        rule.onNodeWithTag(ArchivedTags.More).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Second chat").assertIsDisplayed()
        rule.onNodeWithText("Its folder is gone, so you can read this chat but not continue it.").assertIsDisplayed()
        rule.onNodeWithTag(ArchivedTags.reopen("b2")).assertDoesNotExist()
        rule.onNodeWithTag(ArchivedTags.reopen("a1")).performClick()
        rule.waitForIdle()
        assertEquals(listOf("a1"), source.reopened)
        assertEquals("a1", opened)
    }

    @Test fun aReopenFromSearchOpensEvenWhenItsRowIsGoneFirst() {
        val old = chat("Zz99", "First chat")
        val answer = CompletableDeferred<ReopenOutcome>()
        val source = object : ArchivedSource {
            override suspend fun page(query: String, before: String?): ArchivedPage = ArchivedPage.Ok(emptyList(), null)
            override suspend fun reopen(sessionId: String): ReopenOutcome = answer.await()
        }
        var state by mutableStateOf(
            SidebarFixtures.state(listOf(old), query = "zz99").copy(archivedListed = true, archivedSessions = listOf(old)),
        )
        var opened: String? = null
        rule.setContent {
            TetherTheme(choiceFor(TetherSkin.StudioDark), VisualStyle.LiquidGlass) {
                val scope = rememberCoroutineScope()
                ArchivedEntry(state, emptySet(), source, scope, onOpenSheet = {}, onOpen = { opened = it })
            }
        }
        rule.onNodeWithTag(ArchivedTags.reopen("Zz99")).performClick()
        rule.waitForIdle()
        state = state.copy(archivedSessions = emptyList())
        rule.waitForIdle()
        rule.onNodeWithTag(ArchivedTags.reopen("Zz99")).assertDoesNotExist()
        answer.complete(ReopenOutcome.Opened("Zz99"))
        rule.waitForIdle()
        assertEquals("Zz99", opened)
    }

    @Test fun restartNeededIsAPlainSentence() {
        sheet(Source { ArchivedPage.Failed(restart = true) })
        rule.onNodeWithText("Restart Tether to finish updating, then try again.").assertIsDisplayed()
    }

    private fun announced(mode: LiveRegionMode) = SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, mode)

    @Test fun loadingAFailureAndARefusedReopenAreAnnounced() {
        val page = CompletableDeferred<ArchivedPage>()
        var pages = 0
        val source = object : ArchivedSource {
            override suspend fun page(query: String, before: String?): ArchivedPage =
                if (pages++ == 0) page.await() else ArchivedPage.Ok(listOf(ArchivedRow(chat("a1", "First chat"), ArchivedVerdict(ok = true))), null)
            override suspend fun reopen(sessionId: String): ReopenOutcome = ReopenOutcome.Failed
        }
        sheet(source)
        rule.onNodeWithText("Loading…").assert(announced(LiveRegionMode.Polite))
        page.complete(ArchivedPage.Failed(restart = false))
        rule.waitForIdle()
        rule.onNodeWithText("Could not load the archived chats.").assert(announced(LiveRegionMode.Polite))
        rule.onNodeWithTag(ArchivedTags.Retry).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(ArchivedTags.reopen("a1")).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Could not reopen this chat. Try again.").assert(announced(LiveRegionMode.Assertive))
    }

    @Test fun anOlderServerKeepsTodaysGroupAndNoReopen() {
        val old = chat("a1", "First chat")
        val state = SidebarFixtures.state(listOf(old), query = "First").copy(archivedSessions = listOf(old))
        rule.setContent {
            TetherTheme(choiceFor(TetherSkin.StudioDark), VisualStyle.LiquidGlass) {
                SessionSidebar(state, SidebarActions(), layout = TetherLayoutClass.Phone)
            }
        }
        rule.onNodeWithTag(ArchivedTags.Entry).assertDoesNotExist()
        rule.onNodeWithTag(ArchivedTags.reopen("a1")).assertDoesNotExist()
        rule.onNodeWithText("Archived").assertExists()
    }

    @Test fun aPressedRowHandsItselfOverBeforeItIsOpened() {
        val source = Source { ArchivedPage.Ok(listOf(ArchivedRow(chat("a1", "First chat"), ArchivedVerdict(ok = true))), null) }
        val events = mutableListOf<String>()
        rule.setContent {
            TetherTheme(choiceFor(TetherSkin.StudioDark), VisualStyle.LiquidGlass) {
                ArchivedSheetContent(source, SidebarFixtures.ROOT, SidebarFixtures.NOW, { events += "open $it" }, onAdopt = { events += "adopt ${it.id}" })
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(ArchivedTags.row("a1")).performClick()
        assertEquals(listOf("adopt a1", "open a1"), events)
    }

    @Test fun aLongListDrawsOnlyWhatIsOnScreen() {
        sheet(Source { ArchivedPage.Ok((0 until 500).map { ArchivedRow(chat("c$it", "Chat $it"), ArchivedVerdict(ok = true)) }, null) })
        rule.onNodeWithTag(ArchivedTags.row("c0")).assertIsDisplayed()
        rule.onNodeWithTag(ArchivedTags.row("c499")).assertDoesNotExist()
    }

    @Test fun aSearchByIdListsTheChatWithReopen() {
        val old = chat("Zz99", "First chat")
        val state = SidebarFixtures.state(listOf(old), query = "zz99").copy(archivedListed = true, archivedSessions = listOf(old))
        assertEquals(listOf("Zz99"), archivedSearchMatches(state, emptySet()).map { it.id })
    }
}
