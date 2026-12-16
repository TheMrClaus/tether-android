package com.tether.app.ui.chat

import com.tether.app.protocol.tree.JsCodec
import com.tether.app.protocol.tree.JsObj
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** tth-p1cu A7: the launcher vocabulary mirrors the web's subagent-run-model (OpenCode 2.0 `subagent`, Antigravity). */
class SubagentLauncherVocabularyTest {
    private fun tool(name: String, input: String = "{}"): JsObj =
        JsCodec.parse("""{"blockId":"b1","kind":"tool","name":"$name","input":$input,"done":true}""") as JsObj

    private fun session(provider: String, name: String, input: String): JsObj = JsCodec.parse(
        """{"provider":"$provider","turnOrder":["t1"],"turnsById":{"t1":{"turnId":"t1","status":"done","blocks":["b1"],
        "blocksById":{"b1":{"blockId":"b1","kind":"tool","name":"$name","input":$input,"done":true}}}}}""",
    ) as JsObj

    @Test fun openCodeTwoSubagentIsALauncherBesideTheOneXTask() {
        assertTrue(isSubagentLauncher(tool("subagent"), "opencode"))
        assertTrue(isSubagentLauncher(tool("task"), "opencode"))
        assertTrue(isSubagentLauncher(tool("subagent")))
    }

    @Test fun antigravityLaunchersAreScopedToItsProvider() {
        assertTrue(isSubagentLauncher(tool("invoke_subagent"), "antigravity"))
        assertTrue(isSubagentLauncher(tool("mcp_tether_delegate"), "antigravity"))
        assertTrue(isSubagentLauncher(tool("mcp__tether__delegate"), "antigravity"))
        assertFalse(isSubagentLauncher(tool("invoke_subagent")))
        assertFalse(isSubagentLauncher(tool("mcp_tether_delegate")))
        assertFalse(isSubagentLauncher(tool("invoke_subagent"), "claude"))
    }

    @Test fun anAntigravityDelegateCarriesItsChildProvider() {
        val run = collectSubagentRuns(session("antigravity", "mcp_tether_delegate", """{"provider":"codex","mode":"review","prompt":"p"}""")).single()
        assertEquals("codex", run.childProvider)
        assertEquals("review", run.delegateMode)
    }

    @Test fun anOpenCodeTwoSubagentNamesItsAgentType() {
        val run = collectSubagentRuns(session("opencode", "subagent", """{"agent":"explore"}""")).single()
        assertEquals("explore", run.agentType)
    }
}
