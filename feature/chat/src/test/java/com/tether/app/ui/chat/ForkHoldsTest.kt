package com.tether.app.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.tether.app.protocol.model.AgentSession
import com.tether.app.ui.theme.TetherSkin
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * L4a R2-R4 (chat-view.tsx :5361-5376, :3910-3916): the "Forking…" hold, the fork-failed bar with "Fork again" (only when the
 * server is at 183+), and a Send on a failed fork that keeps the draft and moves focus to Fork again.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class ForkHoldsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val sends = mutableListOf<String>()
    private val forkAgains = mutableListOf<String>()

    private val failed: AgentSession = ComposerFixtures.session.copy(forkFailed = buildJsonObject { put("reason", "engine refused") })

    private fun show(session: AgentSession, forkingHere: Boolean = false, v183: Boolean = true) {
        rule.setContent {
            ComposerHost(TetherSkin.Studio) {
                Composer(
                    session = session,
                    projection = ComposerFixtures.idle.projection,
                    controls = null,
                    serverNow = { ComposerFixtures.BUSY_NOW },
                    onSend = { text, _ -> sends += text; true },
                    onInterrupt = { com.tether.app.client.InterruptResult.Sent },
                    onQueueEdit = { _, _ -> },
                    onQueueRemove = {},
                    onRequestControls = {},
                    liveness = ComposerLiveness.Live,
                    forkingHere = forkingHere,
                    onForkAgain = if (v183) ({ forkAgains += session.id }) else null,
                )
            }
        }
        rule.waitForIdle()
    }

    @Test fun theFailedForkBarShowsTheReasonAndForkAgainSendsForThisSessionsOwnId() {
        show(failed)
        rule.onNodeWithTag(FORK_FAILED_HOLD_TAG).assertIsDisplayed()
        rule.onNodeWithText("This fork could not be made: engine refused").assertIsDisplayed()
        rule.onNodeWithTag(FORK_AGAIN_TAG).performClick()
        rule.onNodeWithTag(FORK_AGAIN_TAG).performClick() // no local pending state: the key stays enabled, as the web's
        assertEquals(listOf(failed.id, failed.id), forkAgains)
    }

    @Test fun theForkingHoldIsForTheSourceSessionOnly() {
        val state = com.tether.app.client.ForkState(pending = com.tether.app.client.ForkRequest("src", "t9", "r"))
        assertEquals(true, forkingHereOf(state, "src"))
        assertEquals(false, forkingHereOf(state, "t9"))
        assertEquals(false, forkingHereOf(state, "other"))
        assertEquals(false, forkingHereOf(com.tether.app.client.ForkState(), "src"))
    }

    @Test fun aServerBelow183ShowsTheBarTextWithoutTheKey() {
        show(failed, v183 = false)
        rule.onNodeWithText("This fork could not be made: engine refused").assertIsDisplayed()
        rule.onAllNodesWithTag(FORK_AGAIN_TAG).assertCountEquals(0)
    }

    @Test fun anOrdinarySessionHasNoForkBarAndNoHold() {
        show(ComposerFixtures.session)
        rule.onAllNodesWithTag(FORK_FAILED_HOLD_TAG).assertCountEquals(0)
        rule.onAllNodesWithTag(FORKING_HOLD_TAG).assertCountEquals(0)
    }

    @Test fun theForkingHoldReadsTheWebWordsAsAPoliteLiveRegion() {
        show(ComposerFixtures.session, forkingHere = true)
        rule.onNodeWithTag(FORKING_HOLD_TAG).assertIsDisplayed()
        rule.onNodeWithText("Forking… The new session opens when it is ready.", substring = true).assertIsDisplayed()
        val live = rule.onNodeWithTag(FORKING_HOLD_TAG).fetchSemanticsNode().config.getOrNull(SemanticsProperties.LiveRegion)
        assertEquals(androidx.compose.ui.semantics.LiveRegionMode.Polite, live)
    }

    @Test fun aSendOnAFailedForkKeepsTheDraftSendsNothingAndFocusesForkAgain() {
        show(failed)
        rule.onNodeWithContentDescription("Message the agent").performTextInput("hi")
        rule.onNodeWithContentDescription("Send message").performClick()
        rule.waitForIdle()
        assertEquals(emptyList<String>(), sends)
        val text = rule.onNodeWithContentDescription("Message the agent").fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text
        assertEquals("hi", text)
        rule.onNodeWithTag(FORK_AGAIN_TAG).assertIsFocused()
    }
}
