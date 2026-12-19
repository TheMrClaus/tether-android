package com.tether.app.ui.chat

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertIsDisplayed
import com.tether.app.protocol.reduce.freshTree
import com.tether.app.protocol.tree.JsArr
import com.tether.app.protocol.tree.JsBool
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsStr
import com.tether.app.protocol.tree.js
import com.tether.app.ui.theme.TetherSkin
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Owner 12-19 (phone): the band under the top bar draws only while a sub-agent is RUNNING and never carries the Browser chip; tablets keep both. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class PhoneBandVisibilityTest {
    @get:Rule val rule = createComposeRule()

    private fun agentRun(): SubagentRun {
        val thread = JsObj.of("order" to JsArr.of(listOf(JsStr("e1"))), "entries" to JsObj.of("e1" to JsObj.of("key" to js("e1"), "kind" to js("tool"), "name" to js("Read"), "input" to JsObj.of("file_path" to js("e1")), "done" to JsBool.TRUE, "output" to js("ok"))))
        val block = JsObj.of("blockId" to js("task-1"), "kind" to js("tool"), "name" to js("Agent"), "input" to JsObj.of("description" to js("Read")), "subagent" to thread, "done" to JsBool.FALSE)
        val turn = JsObj.of("turnId" to js("t1"), "status" to js("running"), "blocks" to JsArr.of(listOf(JsStr("task-1"))), "blocksById" to JsObj.of("task-1" to block))
        val tree = freshTree().with("turnOrder" to JsArr.of(JsStr("t1")), "turnsById" to JsObj.of("t1" to turn), "activeTurnId" to js("t1"))
        return collectSubagentRuns(tree).single().copy(status = RUN_RUNNING)
    }

    private fun lane(runs: List<SubagentRun>) = rule.setContent {
        ComposerHost(TetherSkin.StudioDark) { SubagentSwimlane(runs = runs, activeRunId = null, onSelect = {}, browserOpen = false, onToggleBrowser = {}) }
    }

    @Test fun noBandWithNoRunningSubagent() {
        lane(emptyList())
        rule.onNodeWithTag("subrun-lane").assertDoesNotExist()
        rule.onNodeWithTag(BrowserPaneTags.Toggle).assertDoesNotExist()
    }

    @Test fun noBandWhenTheOnlyRunHasFinished() {
        lane(listOf(agentRun().copy(status = "done")))
        rule.onNodeWithTag("subrun-lane").assertDoesNotExist()
    }

    @Test fun bandShowsWithOneRunningSubagentButNoBrowserChip() {
        lane(listOf(agentRun()))
        rule.onNodeWithTag("subrun-lane").assertIsDisplayed()
        rule.onNodeWithTag(BrowserPaneTags.Toggle).assertDoesNotExist()
    }
}
