package com.tether.app.ui.chat

import com.tether.app.protocol.model.TurnBlock
import org.junit.Assert.assertEquals
import org.junit.Test

/** P3-b (step-row-model.ts:126-130, 355-363): a thinking sheet's header is "Thinking"/"Thought" plus the thinking line. */
class ThinkingHeadTest {
    private fun head(text: String?, done: Boolean?) = stepHeadOf(ActivityTarget.Thinking(TurnBlock(blockId = "b", kind = "thinking", text = text, done = done), turnOpen = true))

    @Test fun theThinkingLineIsTheFirstLineStrippedAndMarkedWhenMoreFollow() {
        assertEquals("Plan the **fix** …".replace("**", ""), thinkingLine("\n## Plan the **fix**\n\n- second   line\n"))
        assertEquals("Only line", thinkingLine("  Only   line  "))
        assertEquals("", thinkingLine(" \n \n"))
    }

    @Test fun aDoneBlockSaysThoughtWithItsLineAndALiveOneSaysThinking() {
        assertEquals("Thought", head("Check the lease\nthen go", true).verb)
        assertEquals("Check the lease …", head("Check the lease\nthen go", true).head)
        assertEquals("Thinking", head("Check the lease", false).verb)
        assertEquals("", head(null, true).head)
    }

    /** ta-1tj4 (step-sheet.tsx:226 aria-labelledby the title): the pane's accessible name is the verb and the thinking line, as the task sheet's is. */
    @Test fun thePaneNameCarriesTheThinkingLine() {
        assertEquals("Thought Check the lease \u2026", head("Check the lease\nthen go", true).pane)
        assertEquals("Thinking Check the lease", head("Check the lease", false).pane)
        assertEquals("Thought", head(null, true).pane)
    }
}
