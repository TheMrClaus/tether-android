package com.tether.app.ui.chat

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.VisualStyle
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The question family is 8 round throughout: the card (open and answered) `--r-md` (decision-gate.css:48-52) and the typed answer
 * `--radius-sm` 0.5rem (globals.css:5889). Read from the top pixel row, 7dp in: a corner of 8 draws the edge there, one of 12 or 14 does not.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xhdpi")
class QuestionCornerTest(private val skin: TetherSkin, private val style: VisualStyle) {
    @get:Rule val rule = createComposeRule()

    private fun assertEight(tag: String) {
        rule.onNodeWithTag(tag).performScrollTo()
        rule.waitForIdle()
        val px = rule.pixels(tag)
        val at = px[14, 0]
        assertTrue("$tag: ${px[0, 0]} | $at | ${px[px.width / 2, 0]}", steps(at, px[px.width / 2, 0]) < steps(at, px[0, 0]))
    }

    private fun transcript(f: ChatFixtures.Folded) {
        rule.setContent {
            ChatHost(skin, wellHeight = 800.dp, style = style) {
                ChatTranscript(projection = f.projection, tree = f.tree, showThinking = false, onFetchTurns = { _, _ -> }, zone = ChatFixtures.zone, consent = stubConsent(), listState = LazyListState())
            }
        }
        rule.mainClock.advanceTimeBy(SETTLE_MS)
        rule.waitForIdle()
    }

    @Test fun theOtherField() {
        transcript(ApprovalFixtures.question)
        assertEight("question-other")
    }

    @Test fun theAnsweredCard() {
        rule.setContent {
            ChatHost(skin, style = style) { AnsweredQuestionCard(AnsweredView("r", "t", listOf(AnsweredItemView(null, "Which database?", "Postgres")), null)) }
        }
        rule.waitForIdle()
        // The tagged node is the card's content; its box is the card's 20dp padding further out.
        val content = rule.onNodeWithTag("answered-card").fetchSemanticsNode().boundsInRoot
        val px = rule.pixels(WellTag)
        val x = content.left.toInt() - 40
        val y = content.top.toInt() - 40
        val at = px[x + 14, y]
        assertTrue("${px[x, y]} | $at | ${px[x + 80, y]}", steps(at, px[x + 80, y]) < steps(at, px[x, y]))
    }

    @Test fun anExtensionsTextField() {
        rule.setContent {
            ChatHost(skin, style = style) { ExtensionPromptStrip(sessionPrompts(ExtensionPromptFixtures.tree(ExtensionPromptFixtures.editor), "s1"), stubConsent(), null, {}) }
        }
        rule.waitForIdle()
        assertEight("extension-text")
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} {1}")
        fun looks(): List<Array<Any>> = TetherSkin.entries.flatMap { s -> VisualStyle.entries.map { arrayOf<Any>(s, it) } }
    }
}
