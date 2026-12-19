package com.tether.app.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.text.TextLayoutResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** L5b R2: the task row's inline-or-wrap rule, the 16 dp turn gap, and the board's open key (design-judge blocking 1, 2, 3). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-420dpi", fontScale = 1.3f)
class TaskRound2Test {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun layoutOf(m: SemanticsMatcher): TextLayoutResult {
        val results = ArrayList<TextLayoutResult>()
        rule.onNode(m, useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        return results.first()
    }

    private fun inRow(prefix: String, tag: String) = hasTestTag(tag) and hasAnyAncestor(taskRow(prefix))

    @Test fun aTasksDurationIsNeverClippedAtLargeFontsTheRowWrapsInstead() {
        val h = TaskHarness(rule, TaskFixtures.board).also { it.show() }
        val name = "Background shell Wait for the build 1:01:01, killed"
        rule.onNodeWithTag("chat-transcript").performScrollToNode(taskRow(name))
        val meta = layoutOf(inRow(name, "task-row-meta"))
        assertTrue("the meta is clipped: text ${meta.getLineRight(0)} in ${meta.size.width}", meta.getLineRight(0) <= meta.size.width + 0.5f)
        assertEquals("1:01:01", meta.layoutInput.text.text)
        assertEquals(1, meta.lineCount)
        val arg = layoutOf(inRow(name, "task-row-arg"))
        assertTrue("the arg keeps at least an ellipsis", arg.layoutInput.text.text.isNotEmpty() && arg.size.width > 0)
    }

    @Test fun anchoredTaskRowsSitOneTurnGapApart() {
        TaskHarness(rule, TaskFixtures.board).also { it.show() }
        val density = rule.density
        fun bounds(prefix: String) = rule.onNode(taskRow(prefix)).fetchSemanticsNode().boundsInRoot
        rule.onNodeWithTag("chat-transcript").performScrollToNode(taskRow("Background agent Audit the dependencies"))
        val a = bounds("Background shell Start the dev server")
        val b = bounds("Background agent Audit the dependencies")
        assertEquals(16f, with(density) { (b.top - a.bottom).toDp().value }, 0.5f)
    }

    @Test fun aRowReadsExpandedWhenTheBoardHandsTheTranscriptItsOpenKey() {
        val opener = ActivityOpener { }.also { it.openKeyOf = { "task:bsh1" } }
        rule.setContent {
            ChatHost(com.tether.app.ui.theme.TetherSkin.StudioDark) {
                CompositionLocalProvider(LocalActivityOpener provides opener, LocalToolMediaLoader provides ToolFixtures.FakeLoader()) {
                    ChatTranscript(
                        projection = TaskFixtures.board.projection, tree = TaskFixtures.board.tree, showThinking = false,
                        onFetchTurns = { _, _ -> }, zone = ChatFixtures.zone, showTimeline = false,
                    )
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("chat-transcript").performScrollToNode(taskRow("Background shell Start the dev server"))
        assertEquals("Expanded", rule.onNode(taskRow("Background shell Start the dev server")).fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
        assertEquals("Collapsed", rule.onNode(taskRow("Background agent Audit the dependencies")).fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
    }
}
