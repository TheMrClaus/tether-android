package com.tether.app.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.requestFocus
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.testTag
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
@Config(qualifiers = "w412dp-h915dp-420dpi", shadows = [NoMagnifier::class])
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

    /** ta-opy0: a hardware Tab lands on Fork again ONCE (ring and Enter on the same stop), then leaves for the next control. */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun hardwareTabStopsOnForkAgainOnceAndEnterPressesThatStop() {
        var presses = 0
        val focus = androidx.compose.ui.focus.FocusRequester()
        rule.setContent {
            ComposerHost(TetherSkin.Studio) {
                androidx.compose.foundation.layout.Column {
                    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.size(24.dp).testTag("before").focusable())
                    ForkFailedHold("engine refused", { presses++ }, focus)
                    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.size(24.dp).testTag("after").focusable())
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("before").requestFocus()
        rule.onNodeWithTag("before").performKeyInput { pressKey(androidx.compose.ui.input.key.Key.Tab) }
        rule.waitForIdle()
        rule.onNodeWithTag(FORK_AGAIN_TAG).assertIsFocused()
        rule.onNodeWithTag(FORK_AGAIN_TAG).performKeyInput { pressKey(androidx.compose.ui.input.key.Key.Enter) }
        rule.waitForIdle()
        assertEquals(1, presses)
        rule.onNodeWithTag(FORK_AGAIN_TAG).performKeyInput { pressKey(androidx.compose.ui.input.key.Key.Tab) }
        rule.waitForIdle()
        rule.onNodeWithTag("after").assertIsFocused()
    }

    @Test fun forkAgainIsDrawnWithAnAccentRingWhenItHoldsFocus() {
        show(failed)
        val before = rule.onNodeWithTag(FORK_FAILED_HOLD_TAG).captureToImage().asAndroidBitmap()
        rule.onNodeWithTag(FORK_AGAIN_TAG).requestFocus()
        rule.waitForIdle()
        rule.onNodeWithTag(FORK_AGAIN_TAG).assertIsFocused()
        val after = rule.onNodeWithTag(FORK_FAILED_HOLD_TAG).captureToImage().asAndroidBitmap()
        assertEquals(false, before.sameAs(after)) // globals.css:11623: the 2px/2px accent ring appears around the key
    }

    /** ChatScreen's own wiring (ChatScreen.kt onForkAgain): the key sends the FORK's id, and a server below 183 draws none. */
    @Test fun theChatScreenSendsTheForksOwnIdOnForkAgain() {
        val client = ChatTestClient().also {
            it.protocol.value = 183
            it.show(failed, ChatFixtures.fold())
        }
        val vm = com.tether.app.ui.TetherViewModel(client)
        val prefs = com.tether.app.ui.prefs.UiPrefs(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        rule.setContent {
            com.tether.app.ui.theme.TetherTheme(choiceFor(TetherSkin.StudioDark)) {
                val projections by client.projections.collectAsStateWithLifecycle()
                ChatScreen(vm = vm, session = failed, projection = projections[failed.id], workspaceRoot = "/w", prefs = prefs)
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(FORK_AGAIN_TAG).performClick()
        assertEquals(listOf(failed.id), client.forkAgains)
    }
}
