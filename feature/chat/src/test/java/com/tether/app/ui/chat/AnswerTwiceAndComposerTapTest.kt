package com.tether.app.ui.chat

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.input.TextFieldValue
import com.tether.app.ui.theme.TetherTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * tth-jlci.13: the answered card draws an "Other" answer once (card level, so reverting the call site to `view.response` fails).
 * tth-jlci.14: a tap in the composer's padding band still focuses the field (the padding moved out of decorationBox).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h900dp-mdpi")
class AnswerTwiceAndComposerTapTest {
    @get:Rule val rule = createComposeRule()

    private fun view(response: String?, answer: String?) =
        AnsweredView("r", "t", listOf(AnsweredItemView(null, "Q", answer)), response)

    private fun count(needle: String) = rule.onAllNodes(hasText(needle, substring = true)).fetchSemanticsNodes().size

    private fun card(v: AnsweredView) = rule.setContent { TetherTheme { Box(Modifier.fillMaxWidth()) { AnsweredQuestionCard(v) } } }

    @Test fun cardShowsATypedOtherAnswerOnce() {
        card(view("typedzzz", "A, typedzzz"))
        assertEquals(1, count("typedzzz"))
    }

    @Test fun cardShowsAnEmailAnswerOnce() {
        card(view("me@example.com", "me@example.com"))
        assertEquals(1, count("me@example.com"))
    }

    @Test fun cardStillShowsAResponseOnlyRow() {
        card(view("legacyzzz", null))
        assertEquals(1, count("legacyzzz"))
    }

    private fun composer() {
        rule.setContent {
            TetherTheme {
                Box(Modifier.fillMaxWidth().testTag("host")) {
                    ComposerInput(
                        value = TextFieldValue("hello"), onValueChange = {}, placeholder = "p", enabled = true,
                        metrics = ComposerMetrics(phone = true, touchKeys = true), onKey = { false },
                        interactionSource = remember { MutableInteractionSource() },
                    )
                }
            }
        }
        rule.waitForIdle()
        rule.onNode(hasSetTextAction()).assertIsNotFocused()
    }

    private fun tapAt(at: androidx.compose.ui.test.TouchInjectionScope.() -> Offset) {
        composer()
        rule.onNodeWithTag("host").performTouchInput { click(at()) }
        rule.waitForIdle()
        rule.onNode(hasSetTextAction()).assertIsFocused()
    }

    @Test fun tapInTheLeftPaddingFocuses() = tapAt { Offset(5f, height / 2f) }
    @Test fun tapInTheTopPaddingFocuses() = tapAt { Offset(width / 2f, 5f) }
    @Test fun tapInTheRightPaddingFocuses() = tapAt { Offset(width - 5f, height / 2f) }
    @Test fun tapInTheCentreFocuses() = tapAt { Offset(width / 2f, height / 2f) }
}
