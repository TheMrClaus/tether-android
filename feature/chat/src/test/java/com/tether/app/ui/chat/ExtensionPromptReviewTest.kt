package com.tether.app.ui.chat

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import com.tether.app.protocol.reduce.evNullTurn
import com.tether.app.ui.TetherViewModel
import com.tether.app.ui.prefs.UiPrefs
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** v194: the strip is mounted in ChatScreen, and a "Review request" for one of its prompts lands on that card. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class ExtensionPromptReviewTest {
    @get:Rule val rule = createComposeRule()

    private var review by mutableStateOf<String?>(null)
    private var shown = 0

    private fun settle() {
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
    }

    @Test fun theScreenDropsTheTypedTextOfAPromptThatClosed() {
        val open = ChatFixtures.fold(ExtensionPromptFixtures.editor)
        val closed = ChatFixtures.fold(
            ExtensionPromptFixtures.editor,
            evNullTurn("session_request_closed", seq = 4, ts = 4) { put("requestId", "x-text"); put("outcome", "answered") },
        )
        val key = sessionPrompts(open.tree, "s1").single().contentFp + "/0"
        val store = CardStateStore()
        val client = ChatTestClient().also { it.show(SubagentFixtures.session, open) }
        val vm = TetherViewModel(client)
        val prefs = UiPrefs(ApplicationProvider.getApplicationContext())
        rule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(
                LocalChatDerivationDispatcher provides kotlinx.coroutines.Dispatchers.Unconfined,
                LocalCardStates provides store,
            ) {
                TetherTheme(choiceFor(TetherSkin.Studio)) {
                    val projections by client.projections.collectAsStateWithLifecycle()
                    ChatScreen(vm = vm, session = SubagentFixtures.session, projection = projections[SubagentFixtures.session.id], workspaceRoot = "/w", prefs = prefs, showWorkspaceHeader = false)
                }
            }
        }
        settle()
        rule.runOnIdle { store.setDialogText(key, "half typed") }
        settle()
        assertEquals("half typed", store.dialogText(key))
        rule.runOnIdle { client.show(SubagentFixtures.session, closed) }
        settle()
        assertNull(store.dialogText(key))
    }

    @Test fun aReviewRequestForAStripPromptIsNotHandedToTheTranscript() {
        val tree = ChatFixtures.fold(ExtensionPromptFixtures.approval).tree
        var review by mutableStateOf("x-ok")
        var left: String? = null
        rule.setContent { left = rememberSessionPrompts(SubagentFixtures.session, tree, CardStateStore(), review).transcriptReview }
        rule.waitForIdle()
        assertNull("the strip lands it", left)
        rule.runOnIdle { review = "some-transcript-row" }
        rule.waitForIdle()
        assertEquals("some-transcript-row", left)
    }

    @Test fun aReviewRequestLandsOnTheStripsCard() {
        val client = ChatTestClient().also { it.show(SubagentFixtures.session, ChatFixtures.fold(ExtensionPromptFixtures.approval)) }
        val vm = TetherViewModel(client)
        val prefs = UiPrefs(ApplicationProvider.getApplicationContext())
        rule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(LocalChatDerivationDispatcher provides kotlinx.coroutines.Dispatchers.Unconfined) {
                TetherTheme(choiceFor(TetherSkin.Studio)) {
                    val projections by client.projections.collectAsStateWithLifecycle()
                    ChatScreen(
                        vm = vm, session = SubagentFixtures.session, projection = projections[SubagentFixtures.session.id], workspaceRoot = "/w",
                        prefs = prefs, showWorkspaceHeader = false, reviewFocus = review, onReviewShown = { shown++ },
                    )
                }
            }
        }
        settle()
        rule.onNodeWithTag("extension-approval").assertIsDisplayed()
        review = "x-ok"
        settle()

        assertEquals("onReviewShown once", 1, shown)
        rule.onNodeWithTag("extension-approval").assertIsFocused()
    }
}
