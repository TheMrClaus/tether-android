package com.tether.app.ui.chat

import com.tether.app.protocol.AgentEvent
import com.tether.app.protocol.model.LegacyProjectionAdapter
import com.tether.app.protocol.reduce.ev
import com.tether.app.protocol.reduce.evNullTurn
import com.tether.app.protocol.reduce.foldTree
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** L5b fixtures: a turn that launched background work, and the finished task records that join its launchers. */
object TaskFixtures {
    const val T = 7_200_000L

    /** A launcher tool call that is acknowledged and over (the task runs on without it). */
    fun launcher(id: String, name: String, input: JsonObjectBuilder.() -> Unit, turnId: String = "t1"): List<AgentEvent> = listOf(
        ev("tool_start", turnId, ts = T) { put("toolId", id); put("name", name); putJsonObject("input", input) },
        ev("tool_end", turnId, ts = T) { put("toolId", id); put("output", "launched"); put("isError", false) },
    )

    fun started(taskId: String, toolUseId: String?, taskType: String, subagentType: String? = null): AgentEvent =
        evNullTurn("task_started", ts = T) {
            put("taskId", taskId); toolUseId?.let { put("toolUseId", it) }; put("taskType", taskType)
            subagentType?.let { put("subagentType", it) }
        }

    fun completed(
        taskId: String, toolUseId: String?, status: String = "completed", summary: String? = null, outputFile: String? = null,
        durationMs: Long? = null, toolUses: Int? = null, totalTokens: Long? = null, subagentType: String? = null,
    ): AgentEvent = evNullTurn("task_completed", ts = T + 1) {
        put("taskId", taskId); toolUseId?.let { put("toolUseId", it) }; put("status", status)
        summary?.let { put("summary", it) }; outputFile?.let { put("outputFile", it) }
        durationMs?.let { put("durationMs", it) }; toolUses?.let { put("toolUses", it) }; totalTokens?.let { put("totalTokens", it) }
        subagentType?.let { put("subagentType", it) }
    }

    fun foldMore(from: ChatFixtures.Folded, vararg events: AgentEvent): ChatFixtures.Folded {
        val tree = foldTree(from.tree, *events)
        return ChatFixtures.Folded(checkNotNull(LegacyProjectionAdapter.adaptOnce(tree)), tree)
    }

    private fun turnHead(): List<AgentEvent> = listOf(
        ev("turn_started", "t1", ts = T) { put("idempotencyKey", "k-t1") },
        ev("user_message_accepted", "t1", ts = T) { put("text", "Start the dev server and audit the dependencies.") },
    )

    private fun turnEnd(): List<AgentEvent> = listOf(
        ev("message_started", "t1", ts = T) { put("blockId", "t1:m1") },
        ev("message_completed", "t1", ts = T) { put("blockId", "t1:m1"); put("text", "Both are running in the background.") },
        ev("turn_end", "t1", ts = T) { put("outcome", "ok") },
    )

    /** The launchers of [board], all acknowledged. */
    private fun launchers(): List<AgentEvent> =
        launcher("toolu_sh", "Bash", { put("command", "npm run dev"); put("description", "Start the dev server"); put("run_in_background", true) }) +
            launcher("toolu_ag", "Agent", { put("description", "Audit the dependencies"); put("prompt", "Audit"); put("run_in_background", true) }) +
            launcher("toolu_cm", "Bash", { put("command", "tail -f /var/log/app.log"); put("run_in_background", true) }) +
            launcher("toolu_st", "Agent", { put("description", "Survey the tests"); put("prompt", "Survey"); put("run_in_background", true) }) +
            launcher("toolu_kl", "Bash", { put("command", "sleep 600"); put("description", "Wait for the build"); put("run_in_background", true) })

    /** One of each state: completed shell (meta, prose), failed agent, completed code-arg shell, stopped agent, killed shell. */
    val board: ChatFixtures.Folded by lazy {
        ChatFixtures.fold(
            *(
                turnHead() + launchers() + turnEnd() + listOf(
                    started("bsh1", "toolu_sh", "local_bash"),
                    completed("bsh1", "toolu_sh", summary = "Dev server stopped cleanly", outputFile = "/tmp/claude/tasks/bsh1.output", durationMs = 252_000),
                    started("bag1", "toolu_ag", "local_agent", "general-purpose"),
                    completed("bag1", "toolu_ag", "failed", summary = "Two advisories could not be resolved.\nSee the output file.", outputFile = "/tmp/claude/tasks/bag1.output", durationMs = 431_000, toolUses = 17, totalTokens = 48_210, subagentType = "general-purpose"),
                    started("bcm1", "toolu_cm", "local_bash"),
                    completed("bcm1", "toolu_cm", durationMs = 45_000),
                    started("bst1", "toolu_st", "local_agent"),
                    completed("bst1", "toolu_st", "stopped", durationMs = 62_000),
                    started("bkl1", "toolu_kl", "local_bash"),
                    completed("bkl1", "toolu_kl", "killed", durationMs = 3_661_000),
                    // no launcher: a residue row (summary), and one with nothing to show (no row)
                    completed("res1", null, summary = "Reviewed the diff\nand found nothing to change."),
                    completed("orphan01", null, "killed"),
                )
                ).toTypedArray(),
        )
    }

    /** Only the first launcher and its task: the smallest fixture for ordering and live tests. */
    fun one(summary: String? = "Dev server stopped cleanly", outputFile: String? = "/tmp/claude/tasks/bsh1.output", status: String = "completed", durationMs: Long? = 252_000, description: String = "Start the dev server"): ChatFixtures.Folded =
        ChatFixtures.fold(
            *(
                turnHead() +
                    launcher("toolu_sh", "Bash", { put("command", "npm run dev"); put("description", description); put("run_in_background", true) }) +
                    turnEnd() +
                    listOf(started("bsh1", "toolu_sh", "local_bash"), completed("bsh1", "toolu_sh", status, summary, outputFile, durationMs))
                ).toTypedArray(),
        )
}
