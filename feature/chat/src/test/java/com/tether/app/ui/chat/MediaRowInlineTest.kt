package com.tether.app.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** ta-a5jl A10: a tool that returned a picture draws its row AND the picture's tile in the transcript, before any tap. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class MediaRowInlineTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun theTileSitsUnderItsRowWithNoSheetOpen() {
        val loader = ToolFixtures.FakeLoader()
        rule.showTranscript(ActivityFixtures.rows, showThinking = true, loader = loader, groupsOpen = true)
        rule.onNodeWithTag("chat-transcript").performScrollToNode(rowLabel("Read chart.png, done"))
        rule.onNode(rowLabel("Read chart.png, done")).assertExists()
        rule.onNodeWithTag("chat-transcript").performScrollToNode(hasContentDescription("View image full size"))
        rule.onNodeWithContentDescription("View image full size").assertExists()
        rule.onAllNodes(isDialog()).assertCountEquals(0)
        // The tile is the transcript's own (it loaded through the loader), not a sheet's.
        rule.onAllNodesWithContentDescription("View image full size").assertCountEquals(1)
    }

    /** ta-0jtb: the picture sits bare under its row: the gap is 4 dp (V1: studio.css:545 `.step-row-media` padding 4 0 8 55) and nothing (no 1 px rule, no chrome padding) is added to it. */
    @Test fun theTileSitsBareUnderItsRowAtTheSmallGap() {
        rule.showTranscript(ActivityFixtures.rows, showThinking = true, groupsOpen = true)
        rule.onNodeWithTag("chat-transcript").performScrollToNode(rowLabel("Read chart.png, done"))
        val row = rule.onNode(rowLabel("Read chart.png, done")).fetchSemanticsNode().boundsInRoot
        val media = rule.onNodeWithTag("tool-media").fetchSemanticsNode().boundsInRoot
        val gap = 4f * rule.density.density
        assertEquals("gap between the row and its picture, px", gap, media.top - row.bottom, 0.5f)
    }

    private val chart = """[{"type":"media_ref","mediaKind":"image","mediaType":"image/png","url":"${ToolFixtures.CHART_URL}","bytes":163}]"""

    /** V2 (step-row.tsx:130-151): the tile shows under the row in ANY state: an interrupted call's own picture is drawn. */
    @Test fun anInterruptedToolRowShowsItsOwnPictureTile() {
        val s = ActivityFixtures.Script()
        s.start("Look.")
        s.tool("v1", "Read", """{"file_path":"/w/p/chart.png"}""", chart, interrupted = true)
        rule.showTranscript(s.foldIn("/w/p"), showThinking = true, groupsOpen = true)
        rule.onNodeWithTag("chat-transcript").performScrollToNode(rowLabel("Read chart.png, interrupted"))
        rule.onNode(rowLabel("Read chart.png, interrupted")).assertExists()
        rule.onAllNodesWithContentDescription("View image full size").assertCountEquals(1)
    }

    /** V2: a sub-agent's tool entry's picture shows under the Agent row, at the row's media inset. */
    @Test fun aSubagentToolEntrysPictureShowsUnderTheAgentRow() {
        val raw = com.tether.app.protocol.tree.JsCodec.parse(
            """{"blockId":"ag","kind":"tool","name":"Agent","input":{"description":"Shoot it"},"done":true,"output":"ok","subagent":{"order":["e1"],"entries":{"e1":{"key":"e1","kind":"tool","name":"Read","done":true,"output":$chart}}}}""",
        ) as com.tether.app.protocol.tree.JsObj
        rule.setContent {
            ChatHost(com.tether.app.ui.theme.TetherSkin.StudioDark, 400.dp) {
                androidx.compose.runtime.CompositionLocalProvider(LocalToolMediaLoader provides ToolFixtures.FakeLoader()) {
                    ActivityToolRow(raw, "t1/ag", nested = false)
                }
            }
        }
        rule.onAllNodesWithContentDescription("View image full size").assertCountEquals(1)
    }
}
