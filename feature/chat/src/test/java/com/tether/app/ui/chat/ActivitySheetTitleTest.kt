package com.tether.app.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.tether.app.protocol.tree.JsCodec
import com.tether.app.protocol.tree.JsObj
import androidx.compose.ui.semantics.getOrNull
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ta-ktlw: the detail sheet's title names the action. A built-in kind keeps its verb ("Shell"); the generic kind, whose
 * row verb is "Tool" (an unknown tool, an mcp__ name), is titled by the tool's display name. The row verb is unchanged.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class ActivitySheetTitleTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun paneTitles(): List<String> = rule.onAllNodes(SemanticsMatcher("pane") { it.config.contains(SemanticsProperties.PaneTitle) }, useUnmergedTree = true)
        .fetchSemanticsNodes().map { it.config[SemanticsProperties.PaneTitle] }

    private fun metaTexts(): List<String> = rule.onAllNodes(hasTestTag("sheet-meta"), useUnmergedTree = true)
        .fetchSemanticsNodes().map { n -> n.children.flatMap { c -> c.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } }.joinToString(" ") }

    private fun open(label: String) {
        rule.showTranscript(ToolFixtures.tools, groupsOpen = true)
        rule.onNodeWithTag("chat-transcript").performScrollToNode(rowLabel(label))
        rule.onNode(rowLabel(label)).performClick()
        rule.waitForIdle()
    }

    /** S2 (step-sheet.tsx:60-64, :226-247): the title is the web row's verb and argument; the meta line is the tool name as the engine reported it. */
    @Test fun aBashSheetIsTitledRanWithItsCommandAndItsMetaNamesBash() {
        open("Ran npm test, done")
        assertEquals(listOf("Ran npm test"), paneTitles())
        assertEquals(listOf("Bash \u00b7 done"), metaTexts())
    }

    @Test fun anMcpSheetIsCalledServerDotToolWithMcpServerAsItsMeta() {
        open("Called parity \u00b7 render_chart")
        assertEquals(listOf("Called parity \u00b7 render_chart"), paneTitles())
        assertEquals(listOf("MCP \u00b7 parity \u00b7 done"), metaTexts())
    }

    @Test fun theModelsTitlesAndMetaLabelsFollowTheWebTable() {
        val tools = ToolFixtures.tools
        val generic = activityTarget(tools.projection, tools.tree, "t1/t1:tool10", showThinking = false) as ActivityTarget.Tool
        val view = generic.stepView(StepRowContext())!!
        assertEquals("Called", view.verb)
        assertEquals("parity \u00b7 render_chart", view.head + view.tail)
        assertEquals("MCP \u00b7 parity", stepMetaLabel(view))
        val head = stepHeadOf(generic)
        assertEquals("Called parity \u00b7 render_chart", head.pane)
        // a path argument keeps its file name as the tail (S2)
        val read = StepRowContext(cwd = "/w/p").let { stepHeadOf(ActivityTarget.Tool(com.tether.app.protocol.tree.JsCodec.parse("""{"kind":"tool","name":"Read","done":true,"input":{"file_path":"/w/p/lib/deep/x.ts"}}""") as JsObj), it) }
        assertEquals(listOf("Read", "lib/deep/", "x.ts"), listOf(read.verb, read.head, read.tail))
        // a denied Edit's meta label is the tool name and its state word reads "denied"
        val edit = JsCodec.parse("""{"kind":"tool","name":"Edit","done":true,"isError":true,"input":{"file_path":"a"}}""") as JsObj
        val denied = ActivityTarget.Tool(edit, denied = true).stepView(StepRowContext())!!
        assertEquals(listOf("Edit", "denied"), listOf(stepMetaLabel(denied), denied.words))
        assertEquals("error", ActivityTarget.Tool(edit).stepView(StepRowContext())!!.words)
        // thinking: "Thought" + the first line, meta "Thinking"
        val thought = ActivityTarget.Thinking(com.tether.app.protocol.model.TurnBlock("t", "thinking", text = "weigh options\nmore", done = true)).stepView(StepRowContext())!!
        assertEquals(listOf("Thought", "weigh options \u2026", "Thinking"), listOf(thought.verb, thought.head, stepMetaLabel(thought)))
    }
}
