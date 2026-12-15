package com.tether.app.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.tether.app.client.SessionControl
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val SUGGESTION = "Run the tests again and fix the failures"

private fun withSuggestion(text: String?) = SessionControlFixtures.claude.copy(promptSuggestion = text?.let { JsonPrimitive(it) })

/** v188 (W118 SUGGEST-1): the tap-to-use chip in the composer, and the per-session switch on the phone sheet. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class PromptSuggestionBehaviourTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val h = ControlsHost(rule)

    private fun chips() = rule.onAllNodesWithTag(PROMPT_SUGGESTION_CHIP_TAG)
    private fun input() = rule.onNodeWithContentDescription("Message the agent")
    private fun inputText(): String = input().fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty()

    @Test fun anEmptyFieldOnAnIdleSessionShowsTheChipWithTheSuggestion() {
        h.session = withSuggestion(SUGGESTION)
        h.show()
        chips().assertCountEquals(1)
        rule.onNodeWithText(SUGGESTION).assertExists()
    }

    @Test fun aRestoredNonEmptyDraftHidesTheChip() {
        h.storedDraft = "half-written reply"
        h.session = withSuggestion(SUGGESTION)
        h.show()
        h.settle()
        assertEquals("half-written reply", inputText())
        chips().assertCountEquals(0)
    }

    @Test fun theChipHasAnAccessibilityLabelNamingTheSuggestion() {
        h.session = withSuggestion(SUGGESTION)
        h.show()
        val label = rule.onNodeWithTag(PROMPT_SUGGESTION_CHIP_TAG).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)
        assertEquals(listOf("Use suggestion: $SUGGESTION"), label)
        assertEquals(androidx.compose.ui.semantics.Role.Button, rule.onNodeWithTag(PROMPT_SUGGESTION_CHIP_TAG).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Role))
    }

    @Test fun tappingItPutsTheTextInTheFieldAndNeverSendsIt() {
        h.session = withSuggestion(SUGGESTION)
        h.show()
        rule.onNodeWithTag(PROMPT_SUGGESTION_CHIP_TAG).performClick()
        h.settle()
        assertEquals(SUGGESTION, inputText())
        assertTrue("nothing was sent: ${h.prompts}", h.prompts.isEmpty())
        chips().assertCountEquals(0)
    }

    @Test fun typingHidesItAndClearingTheFieldDoesNotBringTheSameTextBack() {
        h.session = withSuggestion(SUGGESTION)
        h.show()
        input().performTextInput("x")
        h.settle()
        chips().assertCountEquals(0)
        input().performTextClearance()
        h.settle()
        chips().assertCountEquals(0)
        // A different suggestion shows again.
        h.session = withSuggestion("Ship it")
        h.settle()
        chips().assertCountEquals(1)
    }

    @Test fun aNonEmptyFieldHidesIt() {
        h.session = withSuggestion(SUGGESTION)
        h.show()
        input().performTextInput("half a thought")
        h.settle()
        chips().assertCountEquals(0)
    }

    @Test fun aRunningTurnHidesIt() {
        h.session = withSuggestion(SUGGESTION)
        h.projection = ComposerFixtures.busy.projection
        h.show()
        chips().assertCountEquals(0)
    }

    @Test fun theNextRowWithoutTheFieldClearsIt() {
        h.session = withSuggestion(SUGGESTION)
        h.show()
        chips().assertCountEquals(1)
        h.session = withSuggestion(null)
        h.settle()
        chips().assertCountEquals(0)
    }

    @Test fun anotherEngineShowsNoChip() {
        h.session = withSuggestion(SUGGESTION)!!.copy(provider = "codex")
        h.show()
        chips().assertCountEquals(0)
    }

    // ---- the per-session switch (the phone sheet) ----------------------------------------------

    private fun openSuggestionsSheet() {
        h.click("session-settings-trigger")
        rule.onNodeWithText(com.tether.app.client.PromptSuggestionCopy.SESSION_ROW, useUnmergedTree = true).performClick()
        h.settle()
    }

    @Test fun theSwitchSendsSetPromptSuggestionsFrom188() {
        h.serverProtocol = 188
        h.show()
        openSuggestionsSheet()
        rule.onNodeWithTag("control-option-false").performClick()
        h.settle(0)
        assertEquals(listOf<SessionControl>(SessionControl.PromptSuggestions(false)), h.recorder.sent)
        assertEquals(listOf(webFrame("set-prompt-suggestions") { put("enabled", JsonPrimitive(false)) }), h.frames())
    }

    @Test fun belowTheFloorThereIsNoSwitch() {
        h.serverProtocol = 187
        h.show()
        h.click("session-settings-trigger")
        rule.onAllNodesWithText(com.tether.app.client.PromptSuggestionCopy.SESSION_ROW, useUnmergedTree = true).assertCountEquals(0)
        assertTrue(h.recorder.sent.isEmpty())
    }
}

/** v188: the Suggestions pill on the wide row (the web's "Suggestions" checkbox). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h800dp-mdpi")
class PromptSuggestionPillBehaviourTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val h = ControlsHost(rule)

    @Test fun thePillFlipsTheDrawnValueFrom188() {
        h.serverProtocol = 188
        h.show()
        h.click("control-prompt-suggestions")
        assertEquals(listOf<SessionControl>(SessionControl.PromptSuggestions(false)), h.recorder.sent)
    }

    @Test fun thePillIsAbsentBelow188() {
        h.serverProtocol = 187
        h.show()
        rule.onAllNodesWithTag("control-prompt-suggestions").assertCountEquals(0)
    }
}
