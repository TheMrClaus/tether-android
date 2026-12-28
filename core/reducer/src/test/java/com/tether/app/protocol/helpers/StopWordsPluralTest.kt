package com.tether.app.protocol.helpers

import org.junit.Assert.assertEquals
import org.junit.Test

/** English pins of the counted sentences of queue wait, restart engine and stop programs. */
class StopWordsPluralTest {
    private val counts = listOf(0, 1, 2, 1500)

    private fun pin(expected: List<String>, make: (Int) -> String) = assertEquals(expected, counts.map(make))

    @Test
    fun stopItemsAndSteeredLines() {
        pin(listOf("", "1 background task", "2 background tasks", "1500 background tasks")) {
            QueueWait.stopItems(QueueWait.BackgroundStoppable(tasks = it, terminals = 0, spawned = 0))
        }
        pin(listOf("", "1 background terminal", "2 background terminals", "1500 background terminals")) {
            QueueWait.stopItems(QueueWait.BackgroundStoppable(tasks = 0, terminals = it, spawned = 0))
        }
        pin(listOf("", "1 spawned agent", "2 spawned agents", "1500 spawned agents")) {
            QueueWait.stopItems(QueueWait.BackgroundStoppable(tasks = 0, terminals = 0, spawned = it))
        }
        assertEquals(
            "1 background task, 2 background terminals and 1 spawned agent",
            QueueWait.stopItems(QueueWait.BackgroundStoppable(tasks = 1, terminals = 2, spawned = 1)),
        )
        for ((provider, tail) in listOf(
            "claude" to "may still run after Stop.",
            "opencode" to "may wait and go with your next message.",
            "codex" to "may go back to the queue, after any newer messages.",
        )) {
            pin(
                listOf(
                    "",
                    "The message you sent into this turn $tail",
                    "The 2 messages you sent into this turn $tail",
                    "The 1500 messages you sent into this turn $tail",
                ),
            ) { QueueWait.steeredStopCopy(provider, it) }
        }
    }

    @Test
    fun interruptCost() {
        fun cost(tools: Int, spared: Boolean = false) = QueueWait.interruptCostCopy(
            QueueWait.LiveWork(openTools = tools, outstandingBackground = tools),
            foregroundCertain = true,
            backgroundVisible = true,
            backgroundSpared = spared,
        )
        pin(
            listOf(
                "Stops the current response.",
                "Stops the current response and 1 running tool call, and may stop 1 background task.",
                "Stops the current response and 2 running tool calls, and may stop 2 background tasks.",
                "Stops the current response and 1500 running tool calls, and may stop 1500 background tasks.",
            ),
        ) { cost(it) }
        pin(
            listOf(
                "Stops the current response.",
                "Stops the current response and 1 running tool call. 1 background task keeps running.",
                "Stops the current response and 2 running tool calls. 2 background tasks keep running.",
                "Stops the current response and 1500 running tool calls. 1500 background tasks keep running.",
            ),
        ) { cost(it, spared = true) }
    }

    @Test
    fun restartEngine() {
        fun counts(n: Int) = RestartEngineUi.Counts(killedSubagents = n)
        pin(listOf("", "1 subagent", "2 subagents", "1500 subagents")) { RestartEngineUi.restartItems(counts(it)) }
        pin(
            listOf(
                "Engine restarted",
                "Engine restarted · 1 subagent stopped",
                "Engine restarted · 2 subagents stopped",
                "Engine restarted · 1500 subagents stopped",
            ),
        ) { RestartEngineUi.noticeMessage(counts(it)) }
        assertEquals(
            "Engine restarted · 1 background task stopped · 2 background terminals stopped",
            RestartEngineUi.noticeMessage(RestartEngineUi.Counts(killedBackgroundTasks = 1, killedBackgroundTerminals = 2)),
        )
        val dry = RestartEngineUi.DryView.Ready(RestartEngineUi.Reply(dryRun = true))
        val tail = " Same session and history; your next message reopens the engine."
        val idle = "No turn or background work is running."
        pin(
            listOf(
                "$idle$tail",
                "$idle Your queued message goes after the restart. 1 spawned agent keeps running.$tail",
                "$idle Your queued messages go after the restart. 2 spawned agents keep running.$tail",
                "$idle Your queued messages go after the restart. 1500 spawned agents keep running.$tail",
            ),
        ) { RestartEngineUi.panelSentence(dry, busy = false, spawnedRunning = it, queuedRows = it) }
    }

    @Test
    fun stopPrograms() {
        val idle = StopProgramsUi.Turn.None
        pin(listOf("Stop 0 programs", "Stop 1 program", "Stop 2 programs", "Stop 1500 programs")) { StopProgramsUi.commitLabel(it, idle) }
        pin(
            listOf("Stop turn and 0 programs", "Stop turn and 1 program", "Stop turn and 2 programs", "Stop turn and 1500 programs"),
        ) { StopProgramsUi.commitLabel(it, StopProgramsUi.Turn.Running) }
        pin(listOf("0 programs will stop.", "1 program will stop.", "2 programs will stop.", "1500 programs will stop.")) {
            StopProgramsUi.countSentence(it)
        }
        pin(listOf("Stopping 0 programs…", "Stopping 1 program…", "Stopping 2 programs…", "Stopping 1500 programs…")) {
            StopProgramsUi.liveStatus(it, engineWarm = false)
        }
        pin(
            listOf("0 programs", "1 program", "2 programs", "1500 programs").map { "Closing the engine, then stopping $it…" },
        ) { StopProgramsUi.liveStatus(it, engineWarm = true) }
        pin(listOf("Stopped 0 programs.", "Stopped 1 program.", "Stopped 2 programs.", "Stopped 1500 programs.")) {
            StopProgramsUi.doneBody(it, engineWarm = false)
        }
        pin(
            listOf("0 programs", "1 program", "2 programs", "1500 programs").map {
                "Stopped $it. The agent’s engine is closed; your next message starts it again."
            },
        ) { StopProgramsUi.doneBody(it, engineWarm = true) }
        val after = "started after the list was shown and kept running. Check again to see"
        pin(listOf("0 programs $after them.", "1 program $after it.", "2 programs $after them.", "1500 programs $after them.")) {
            StopProgramsUi.newSinceLine(it)
        }
    }
}
