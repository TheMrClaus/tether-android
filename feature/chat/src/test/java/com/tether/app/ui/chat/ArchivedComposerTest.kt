package com.tether.app.ui.chat

import androidx.compose.runtime.CompositionLocalProvider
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
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** GH #350: the bar in place of an archived chat's composer. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class ArchivedComposerTest {
    @get:Rule val rule = createComposeRule()

    private val session = AgentSession(
        id = "Ab12", provider = "claude", name = "Fix login", cwd = "/w", status = "exited", startedAt = 0, updatedAt = 0, runtimeArchived = true,
    )

    private class Source(private val answer: ArchivedPage) : ArchivedSource {
        val reopened = mutableListOf<String>()
        override suspend fun page(query: String, before: String?): ArchivedPage = answer
        override suspend fun reopen(sessionId: String): ReopenOutcome {
            reopened += sessionId
            return ReopenOutcome.Opened(sessionId)
        }
    }

    private fun listed(verdict: ArchivedVerdict) = ArchivedPage.Ok(listOf(ArchivedRow(session, verdict)), null)

    private fun show(source: Source, drafts: QueueDrafts = QueueDrafts(), onOpen: (String) -> Unit = {}) {
        rule.setContent {
            ChatHost(TetherSkin.StudioDark) {
                CompositionLocalProvider(LocalArchivedSource provides source, LocalQueueDrafts provides drafts) {
                    ArchivedComposer(session, emptyList(), onOpen)
                }
            }
        }
        rule.waitForIdle()
    }

    @Test fun reopenOpensTheChat() {
        val source = Source(listed(ArchivedVerdict(ok = true)))
        var opened: String? = null
        show(source) { opened = it }
        rule.onNodeWithText("Archived. Read only.").assertIsDisplayed()
        rule.onNodeWithTag(ARCHIVED_REOPEN_TAG).performClick()
        rule.waitForIdle()
        assertEquals(listOf("Ab12"), source.reopened)
        assertEquals("Ab12", opened)
    }

    @Test fun aRefusalShowsTheReasonInPlaceOfTheButton() {
        show(Source(listed(ArchivedVerdict(ok = false, code = "folder_missing"))))
        rule.onNodeWithText("Its folder is gone, so you can read this chat but not continue it.").assertIsDisplayed()
        rule.onNodeWithTag(ARCHIVED_REOPEN_TAG).assertDoesNotExist()
    }

    private fun announced(mode: LiveRegionMode) = SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, mode)

    @Test fun theReasonAndAPressRefusalAreAnnounced() {
        val source = object : ArchivedSource {
            override suspend fun page(query: String, before: String?): ArchivedPage = listed(ArchivedVerdict(ok = true))
            override suspend fun reopen(sessionId: String): ReopenOutcome = ReopenOutcome.Failed
        }
        rule.setContent {
            ChatHost(TetherSkin.StudioDark) {
                CompositionLocalProvider(LocalArchivedSource provides source) { ArchivedComposer(session, emptyList(), {}) }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(ARCHIVED_REOPEN_TAG).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Could not reopen this chat. Try again.").assert(announced(LiveRegionMode.Assertive))
    }

    @Test fun aLookedUpRefusalIsAnnouncedPolitely() {
        show(Source(listed(ArchivedVerdict(ok = false, code = "folder_missing"))))
        rule.onNodeWithText("Its folder is gone, so you can read this chat but not continue it.").assert(announced(LiveRegionMode.Polite))
    }

    @Test fun aSideChatReadsItsOwnArchivedFlag() {
        var seen: Boolean? = null
        val side = session.copy(id = "side", runtimeArchived = false)
        rule.setContent {
            CompositionLocalProvider(LocalChatArchived provides true) {
                SideChatLocals(side, SideChatEnv("main", side.id, 1, null, null), TranscriptScrollStore()) { seen = LocalChatArchived.current }
            }
        }
        rule.waitForIdle()
        assertEquals(false, seen)
    }

    @Test fun anOlderServerHasNoReopen() {
        show(Source(ArchivedPage.Failed(restart = true, olderServer = true)))
        rule.onNodeWithText("Archived. Read only.").assertIsDisplayed()
        rule.onNodeWithTag(ARCHIVED_REOPEN_TAG).assertDoesNotExist()
    }

    @Test fun typedTextStaysUntilThrownAway() {
        val drafts = QueueDrafts().apply { keep("Ab12", "q1", "my unsent words") }
        show(Source(listed(ArchivedVerdict(ok = true))), drafts)
        rule.onNodeWithText("my unsent words").assertIsDisplayed()
        rule.onNodeWithText("Discard typed text").performClick()
        rule.onNodeWithTag(ARCHIVED_DRAFT_TAG).assertDoesNotExist()
        assertNull(drafts.text("Ab12", "q1"))
    }
}
