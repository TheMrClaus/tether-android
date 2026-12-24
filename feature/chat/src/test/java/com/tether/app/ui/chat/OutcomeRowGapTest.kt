package com.tether.app.ui.chat

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.tether.app.protocol.model.TurnProjection
import com.tether.app.protocol.model.Vocab
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.VisualStyle
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/** ta-d3tj.11: `.chat-outcome { gap: var(--space-sm) }` (globals.css:6056-6066): 8 between the glyph, the words and the time. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-420dpi")
class OutcomeRowGapTest(private val style: VisualStyle, private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    private fun wordsStart(words: String, row: @androidx.compose.runtime.Composable () -> Unit): Float {
        rule.setContent { TetherTheme(choiceFor(skin), style) { Box(Modifier.testTag("host")) { row() } } }
        rule.waitForIdle()
        val host = rule.onNodeWithTag("host").fetchSemanticsNode().boundsInRoot
        return (rule.onNodeWithText(words, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.left - host.left) / rule.density.density
    }

    // 8 padding, the 13 glyph, the 8 gap.
    @Test fun theOutcomeRow() = assertEquals(29f, wordsStart("The engine stopped.") {
        OutcomeBadge(TurnProjection(turnId = "t1", status = "done", outcome = Vocab.OUTCOME_ERROR, error = "The engine stopped."))
    }, 0.6f)

    @Test fun theSessionErrorRow() = assertEquals(29f, wordsStart("The session broke.") { SessionErrorRow("The session broke.") }, 0.6f)

    // `.chat-continuation { gap: var(--space-xs) }` (globals.css:6084-6088): the 12 glyph, the 4 gap.
    @Test fun theMarkerRow() = assertEquals(16f, wordsStart("continued after background work") { ContinuationMarker() }, 0.6f)

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = everyLook()
    }
}
