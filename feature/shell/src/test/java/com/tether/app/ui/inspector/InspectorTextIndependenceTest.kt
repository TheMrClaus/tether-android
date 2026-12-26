package com.tether.app.ui.inspector

import com.tether.app.client.GitSlot
import com.tether.app.client.GitTone
import com.tether.app.protocol.tree.JsCodec
import com.tether.app.protocol.tree.obj
import com.tether.app.ui.chat.SubagentRun
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** AI-A1b: logic here reads structure, never the drawn words. Each case hands it other words (pt-BR) and expects the same behaviour. */
class InspectorTextIndependenceTest {
    private fun obj(json: String) = JsCodec.parse(json).obj!!

    /** A run titled like the app's own words is still the run's words. */
    @Test fun aContributorSaysWhetherItIsTheAppsOwnWords() {
        val run = SubagentRun(
            runId = "r", toolId = "t", turnId = "u", index = 0, title = "Main session", agentType = null, prompt = null,
            requestedModel = null, requestedEffort = null, childProvider = null, delegateMode = null, provider = null,
            source = "task", usage = obj("""{"model":"m2"}"""), totalTokens = null, status = "done", background = false,
            taskStatus = null, unconfirmed = false, steps = 0, elapsedSeconds = null, thread = null, output = null,
            isError = false, parentRunId = null, depth = 0, children = emptyList(), agentThreadId = null, agentPath = null,
            lifecycle = emptyList(), spawned = null,
        )
        fun of(model: String, runs: List<SubagentRun>) = modelUsageContributors(obj("""{"model":"$model"}"""), runs, "m1", null)
        assertEquals(listOf(UsageContributor("Main session", isApp = false)), of("m2", listOf(run)))
        assertEquals(listOf(UsageContributor("Main session", isApp = true)), of("m1", listOf(run)))
        assertEquals(listOf(UsageContributor("Unidentified sub-agent", isApp = true)), of("m3", listOf(run)))
    }

    @Test fun aHooksOutputStartsOpenByFlagNotByHeading() {
        fun slot(tone: GitTone, label: String, hook: Boolean) = GitSlot(tone, "x", output = "o", outputLabel = label, hookOutput = hook)
        assertTrue(gitOutputStartsOpen(slot(GitTone.Err, "Saída do hook", true)))
        assertFalse(gitOutputStartsOpen(slot(GitTone.Err, "Hook output", false)))
        assertFalse(gitOutputStartsOpen(slot(GitTone.Ok, "Saída do hook", true)))
    }
}
