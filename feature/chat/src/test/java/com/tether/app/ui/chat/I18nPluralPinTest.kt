package com.tether.app.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Test

/** W127 A2c: the English of the plural and merged sentences, at n = 0, 1, 2 and 1500. */
class I18nPluralPinTest {
    private val counts = listOf(0, 1, 2, 1500)

    private fun pin(label: (Int) -> String, zero: String, one: String, two: String, many: String) =
        assertEquals(listOf(zero, one, two, many), counts.map(label))

    @Test
    fun countedLabels() {
        pin(::stepsLabel, "0 steps", "1 step", "2 steps", "1500 steps")
        pin(::agentsLabel, "0 agents", "1 agent", "2 agents", "1500 agents")
        pin(::changedFilesLabel, "0 files", "1 file", "2 files", "1500 files")
        pin(::tasksLabel, "0 tasks", "1 task", "2 tasks", "1500 tasks")
        pin(::editsLabel, "0 edits", "1 edit", "2 edits", "1500 edits")
        pin(::recipientThreadsLabel, "0 recipient threads", "1 recipient thread", "2 recipient threads", "1500 recipient threads")
        pin(::subagentStepsLabel, "Subagent · 0 steps", "Subagent · 1 step", "Subagent · 2 steps", "Subagent · 1500 steps")
        pin(::toolsStoppedText, "0 tools stopped", "1 tool stopped", "2 tools stopped", "1500 tools stopped")
        pin(::backgroundKilledText, "0 background tasks killed", "1 background task killed", "2 background tasks killed", "1500 background tasks killed")
        pin(
            ::backgroundUnstoppedText, "0 background tasks could not be stopped", "1 background task could not be stopped",
            "2 background tasks could not be stopped", "1500 background tasks could not be stopped",
        )
        pin(::loadEarlierLabel, "Load 0 earlier turns", "Load 1 earlier turn", "Load 2 earlier turns", "Load 1500 earlier turns")
        pin(::sendingLabel, "Sending 0 messages…", "Sending 1 message…", "Sending 2 messages…", "Sending 1500 messages…")
        pin(
            ::sessionRunningLabel, "Session · 0 sub-agents running", "Session · 1 sub-agent running",
            "Session · 2 sub-agents running", "Session · 1500 sub-agents running",
        )
    }

    /** These print the count with the device's grouping ([localeCount]). */
    @Test
    fun groupedCountLabels() {
        val many = localeCount(1500)
        pin(::moreFilesLabel, "+0 more files", "+1 more file", "+2 more files", "+$many more files")
        pin(::moreLinesLabel, "+0 more lines", "+1 more line", "+2 more lines", "+$many more lines")
        pin(::moreAgentsLabel, "+0 more agents", "+1 more agent", "+2 more agents", "+$many more agents")
        pin(::diffFilesLabel, "0 files", "1 file", "2 files", "$many files")
        pin(::earlierStepsLabel, "+0 earlier steps", "+1 earlier step", "+2 earlier steps", "+$many earlier steps")
        pin(::moreStepsLabel, "+0 more steps", "+1 more step", "+2 more steps", "+$many more steps")
        pin(::morePicturesLabel, "+0 more pictures", "+1 more pictures", "+2 more pictures", "+$many more pictures")
    }

    @Test
    fun toolCategoryCounts() {
        fun counted(category: ToolCategory) = counts.map(category::counted)
        assertEquals(listOf("0 searches", "1 search", "2 searches", "1500 searches"), counted(ToolCategory.Search))
        assertEquals(listOf("0 agents", "1 agent", "2 agents", "1500 agents"), counted(ToolCategory.Agent))
        assertEquals(listOf("0 collaborations", "1 collaboration", "2 collaborations", "1500 collaborations"), counted(ToolCategory.Collaboration))
        assertEquals(listOf("0 shell commands", "1 shell command", "2 shell commands", "1500 shell commands"), counted(ToolCategory.ShellCommand))
    }

    @Test
    fun attachmentSummaries() {
        pin({ attachmentSummary(it, it, 8.0) }, "", "1 image · 8 B", "2 images · 8 B", "1500 images · 8 B")
        pin({ attachmentSummary(it, 0, 8.0) }, "", "1 file · 8 B", "2 files · 8 B", "1500 files · 8 B")
    }

    @Test
    fun sessionNoticeSentences() {
        val tail = "advanced outside Tether (resumed in a terminal or another editor) — the latest"
        pin(
            { externalAdvancementText(it.toDouble()) },
            "0 turns $tail turns above reflect that external activity.",
            "1 turn $tail turn above reflects that external activity.",
            "2 turns $tail turns above reflect that external activity.",
            "1500 turns $tail turns above reflect that external activity.",
        )
        val lost = "A background task was interrupted by a restart and won’t report back"
        val rerun = " — re-run it if you still need the result."
        pin(
            { backgroundLossText("background_interrupted", null, it.toDouble()) },
            "$lost$rerun", "$lost$rerun", "$lost (2 tasks)$rerun", "$lost (1500 tasks)$rerun",
        )
        assertEquals(
            "A background task was dropped because the agent process terminated unexpectedly and won’t report back$rerun",
            backgroundLossText("background_abandoned", "engine_died", 1.0),
        )
        assertEquals(
            "A background task was dropped when its idle session was recycled and won’t report back (2 tasks)$rerun",
            backgroundLossText("background_abandoned", null, 2.0),
        )
    }

    @Test
    fun mergedSentences() {
        pin(
            { sidePrefixLabel(null, it) },
            "Conversation up to 0 turns", "Conversation up to 1 turn", "Conversation up to 2 turns", "Conversation up to 1500 turns",
        )
        assertEquals("Spawned agent 2", spawnedTitle(null, 2))
        assertEquals("Spawned codex 2", spawnedTitle("codex", 2))
        assertEquals(
            "The harness ran this sub-agent in its own thread. Only its lifecycle is reported to this session — its steps and token usage stay on that thread.",
            ownThreadNote(null),
        )
        assertEquals("the model is overloaded — retrying (attempt 2 of 5)", apiRetryText("overloaded", 2, 5))
        assertEquals("the provider call failed — retrying (attempt 1)", apiRetryText(null, 1, null))
        assertEquals("$RESTART_OUTCOME_MESSAGE_COPY. Send a message to continue.", RESTART_OUTCOME_NOTICE_COPY)
    }
}
