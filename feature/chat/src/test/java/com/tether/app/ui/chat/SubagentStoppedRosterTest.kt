package com.tether.app.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Test

/** ta-yroc: the `stopped` run status (subagent-run-model.ts:34) and the roster words around it (subagent-runs.tsx:303-309). */
class SubagentStoppedRosterTest {
    private fun summary(running: Int, stopped: Int, errored: Int, tokens: Double?) =
        SubagentRosterSummary(running + stopped + errored, running, stopped, errored, 0, tokens, 0, false)
    private val compact: (Double) -> String = { "${it.toInt() / 1000}K" }

    @Test
    fun theRosterHeadSaysStoppedBetweenRunningAndFailed() {
        assertEquals("2 running · 1 stopped · 1 failed · 12K tok", rosterSummaryText(summary(2, 1, 1, 12000.0), compact))
        assertEquals("1 stopped", rosterSummaryText(summary(0, 1, 0, null), compact))
        assertEquals("1 running · 3 stopped", rosterSummaryText(summary(1, 3, 0, null), compact))
        assertEquals("2 stopped · 5K tok", rosterSummaryText(summary(0, 2, 0, 5000.0), compact))
    }

    @Test
    fun stoppedHasItsOwnStatusWord() {
        assertEquals("stopped", STATUS_TEXT.getValue(RUN_STOPPED))
        assertEquals("stopped", RUN_STOPPED)
    }
}
