package com.tether.app.ui.chat

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.tether.app.protocol.AgentEvent
import com.tether.app.protocol.helpers.RestartEngineUi
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** R9 + A2 (chat-view.tsx:3297, 1942-1952, 4591-4597): the pinned live row, and committing scrolls a reader who was scrolled up to it. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class RestartLiveFollowTest {
    @get:Rule val rule = createComposeRule()

    private val folded = ChatFixtures.fold(*(1..40).flatMap { n -> ChatFixtures.turn("t$n", "prompt $n", "reply #$n#", n * 1_000L).toList<AgentEvent>() }.toTypedArray())
    private val scroll = TranscriptScroll(sticky = false)
    private var live by mutableStateOf<Boolean?>(null)

    private fun host() {
        rule.setContent {
            ChatHost(TetherSkin.StudioDark) {
                ChatTranscript(
                    projection = folded.projection,
                    tree = folded.tree,
                    showThinking = false,
                    onFetchTurns = { _, _ -> },
                    zone = ChatFixtures.zone,
                    listState = scroll.listState,
                    follow = scroll.follow,
                    showTimeline = false,
                    restartLive = live,
                )
            }
        }
        settle()
    }

    private fun settle() {
        rule.mainClock.advanceTimeBy(SETTLE_MS)
        rule.waitForIdle()
    }

    @Test fun committingARestartScrollsAReaderWhoWasScrolledUpToTheLiveRow() {
        host()
        rule.runOnIdle { kotlinx.coroutines.runBlocking { scroll.listState.scrollToItem(12) } }
        settle()
        assertFalse("scrolled up, not following", scroll.follow.sticky)
        assertTrue(scroll.listState.canScrollForward)

        rule.runOnIdle { live = false }
        settle()
        assertTrue("the commit re-arms follow", scroll.follow.sticky)
        rule.onNodeWithTag(RESTART_LIVE_TAG).assertExists()
        rule.onNodeWithText(RestartEngineUi.RESTART_LIVE_LABEL).assertExists()
        assertFalse("at the end, where the live row is", scroll.listState.canScrollForward)
    }

    @Test fun theForceFlagReadsTheStoppingTheTurnWords() {
        live = true
        host()
        rule.onNodeWithText(RestartEngineUi.RESTART_LIVE_FORCE_LABEL).assertExists()
    }

    @Test fun noLiveRowWithoutAPendingCommit() {
        host()
        rule.onNodeWithTag(RESTART_LIVE_TAG).assertDoesNotExist()
    }
}
