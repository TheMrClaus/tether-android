package com.tether.app.protocol.helpers

import com.tether.app.protocol.BackgroundStopTarget
import com.tether.app.protocol.fold.backgroundTerminalCount
import com.tether.app.protocol.fold.stoppableBackgroundTaskIds
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.tree.JsArr
import com.tether.app.protocol.tree.JsBool
import com.tether.app.protocol.tree.JsNum
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsStr
import com.tether.app.protocol.tree.arr
import com.tether.app.protocol.tree.obj
import com.tether.app.protocol.tree.str

/**
 * Port of lib/queue-wait.ts:335-556 (the background work rows and their per-row Stop state) and components/background-band-model.ts
 * (the band order and the chip words). Pure: no clock, no I/O.
 */
typealias BackgroundWorkTarget = BackgroundStopTarget

enum class BackgroundWorkGlyph { Terminal, Bot, Activity }

data class BackgroundWorkRow(
    /** `task:{taskId}` | `terminals` | `run:{runId}`. */
    val key: String,
    val target: BackgroundWorkTarget,
    val noun: String,
    val glyph: BackgroundWorkGlyph,
    val label: String,
    val fullLabel: String,
    val labelIsCode: Boolean,
    val stopName: String,
    val nextWords: String,
    val record: String,
    val launcherToolId: String?,
    val startedAt: Double? = null,
)

/** H.1.5 per-row state: `Stopping` (tapped; kept after `stopped`), `Failed`, or `Hidden` (a `not_running` reply). */
data class BgStopState(val phase: Phase, val record: String, val error: String? = null) {
    enum class Phase { Stopping, Failed, Hidden }
}

object BackgroundWork {
    private const val LABEL_CHARS = 80
    private val WS = Regex("\\s+")

    /** The key of a target (queue-wait.ts `backgroundWorkKey`). */
    fun key(target: BackgroundWorkTarget): String = when (target) {
        is BackgroundStopTarget.Task -> "task:${target.taskId}"
        is BackgroundStopTarget.Run -> "run:${target.runId}"
        BackgroundStopTarget.Terminals -> "terminals"
    }

    private fun collapse(text: String): String = text.replace(WS, " ").trim()

    private fun bound(text: String): String {
        val collapsed = collapse(text)
        return if (collapsed.length > LABEL_CHARS) collapsed.take(LABEL_CHARS) + "…" else collapsed
    }

    private fun plural(n: Int, one: String, many: String) = "$n ${if (n == 1) one else many}"

    private fun launcherInput(state: JsObj, toolUseId: String?): JsObj? {
        if (toolUseId.isNullOrEmpty()) return null
        val order = state["turnOrder"].arr ?: return null
        for (turnId in order) {
            val turn = state["turnsById"].obj?.get((turnId as? JsStr)?.value ?: continue).obj
            val block = turn?.get("blocksById").obj?.get(toolUseId).obj
            if (block != null && block["kind"].str == "tool") block["input"].obj?.let { return it }
        }
        return null
    }

    data class TaskLabel(val noun: String, val glyph: BackgroundWorkGlyph, val label: String, val fullLabel: String, val labelIsCode: Boolean)

    /** The stop key's name: one whole sentence per kind of task, the kinds of [backgroundTaskLabel]. */
    private fun stopTaskName(taskType: String, label: String): String = when (taskType) {
        "local_bash" -> tr("Stop background shell: {label}", "label" to label)
        "local_agent", "subagent" -> tr("Stop background agent: {label}", "label" to label)
        else -> tr("Stop background task: {label}", "label" to label)
    }

    /** queue-wait.ts:382-397. */
    fun backgroundTaskLabel(state: JsObj, task: JsObj): TaskLabel {
        val taskType = task["taskType"].str ?: ""
        val (noun, glyph) = when (taskType) {
            "local_bash" -> tr("Background shell") to BackgroundWorkGlyph.Terminal
            "local_agent", "subagent" -> tr("Background agent") to BackgroundWorkGlyph.Bot
            else -> tr("Background task") to BackgroundWorkGlyph.Activity
        }
        val taskId = task["taskId"].str ?: ""
        val toolUseId = task["toolUseId"].str?.takeIf { it.isNotEmpty() }
        val input = launcherInput(state, toolUseId)
        val description = collapse(input?.get("description").str ?: "")
        val command = collapse((input?.get("command").str ?: "").substringBefore('\n'))
        val subagentType = task["subagentType"].str?.takeIf { it.isNotEmpty() }
        val fullLabel = description.ifEmpty { command.ifEmpty { subagentType ?: "task ${taskId.take(8)}" } }
        val labelIsCode = description.isEmpty() && (command.isNotEmpty() || subagentType == null)
        val label = if (description.isNotEmpty() || command.isNotEmpty()) bound(fullLabel) else fullLabel
        return TaskLabel(noun, glyph, label, fullLabel, labelIsCode)
    }

    /** queue-wait.ts:400 `backgroundTaskRowsApply`. */
    fun taskRowsApply(provider: String?, persistentSessions: Boolean): Boolean =
        (provider == "claude" && persistentSessions) || provider == "opencode"

    /** First protocol of the `stop-background` frame (queue-wait: STOP_BACKGROUND_MIN_PROTOCOL; NOT the 156 of `interrupt.stopBackground`). */
    const val STOP_BACKGROUND_FRAME_MIN = 157

    fun stopBackgroundFrameSupported(serverProtocol: Int?): Boolean = serverProtocol != null && serverProtocol >= STOP_BACKGROUND_FRAME_MIN

    /** queue-wait.ts:405-499 `backgroundWorkRows`, H.1.3 order: tasks, the Codex terminals row, running spawned runs. */
    fun rows(
        state: JsObj?,
        provider: String?,
        engineGeneration: String? = null,
        persistentSessions: Boolean = false,
        handedOffTo: String? = null,
        handoverStage: String? = null,
        runTitles: Map<String, String>? = null,
    ): List<BackgroundWorkRow> {
        if (state == null) return emptyList()
        val out = ArrayList<BackgroundWorkRow>()
        val wound = !handedOffTo.isNullOrEmpty() || handoverStage != null
        val tasks = state["backgroundTasks"].arr ?: JsArr.EMPTY
        if (taskRowsApply(provider, persistentSessions)) {
            for (taskId in stoppableBackgroundTaskIds(state)) {
                val task = tasks.firstOrNull { it.obj?.get("taskId").str == taskId }.obj ?: continue
                val taskType = task["taskType"].str ?: ""
                val l = backgroundTaskLabel(state, task)
                val short = wound && taskType != "local_agent" && taskType != "subagent"
                out += BackgroundWorkRow(
                    key = "task:$taskId",
                    target = BackgroundStopTarget.Task(taskId),
                    noun = l.noun,
                    glyph = l.glyph,
                    label = l.label,
                    fullLabel = l.fullLabel,
                    labelIsCode = l.labelIsCode,
                    stopName = stopTaskName(taskType, l.label),
                    nextWords = when {
                        short -> tr("Stops this task.")
                        provider == "opencode" || provider == "antigravity" -> tr("Stops this task. The agent is told it stopped and may reply right away.")
                        else -> tr("Stops this task. Claude is told it stopped and may reply right away.")
                    },
                    record = "${task["status"].str ?: "undefined"}|${if (task["live"] == JsBool.TRUE) "live" else "idle"}",
                    launcherToolId = task["toolUseId"].str?.takeIf { it.isNotEmpty() },
                    startedAt = (task["startedAt"] as? JsNum)?.value?.takeIf { it.isFinite() },
                )
            }
        }
        val terminals = if (provider == "codex" && engineGeneration == "codex-app-server-v2") backgroundTerminalCount(state) else 0
        if (terminals > 0) {
            val first = tr("Stops every background terminal, like /stop in Codex.")
            val label = plural(terminals, "background terminal", "background terminals")
            out += BackgroundWorkRow(
                key = "terminals",
                target = BackgroundStopTarget.Terminals,
                noun = "",
                glyph = BackgroundWorkGlyph.Terminal,
                label = label,
                fullLabel = label,
                labelIsCode = false,
                stopName = if (terminals == 1) tr("Stop the background terminal") else tr("Stop all {terminals} background terminals", "terminals" to terminals),
                nextWords = if (wound) first else tr("{first} The agent is told with your next message.", "first" to first),
                record = terminals.toString(),
                launcherToolId = null,
            )
        }
        for (value in state["spawnedRuns"].arr ?: JsArr.EMPTY) {
            val run = value.obj ?: continue
            val runId = run["runId"].str ?: continue
            if (run["status"].str != "running" || run["origin"].str != "spawned") continue
            val title = runTitles?.get(runId) ?: run["title"].str?.takeIf { it.isNotEmpty() } ?: "Spawned ${run["provider"].str?.takeIf { it.isNotEmpty() } ?: "agent"}"
            out += BackgroundWorkRow(
                key = "run:$runId",
                target = BackgroundStopTarget.Run(runId),
                noun = tr("Spawned agent"),
                glyph = BackgroundWorkGlyph.Bot,
                label = title,
                fullLabel = title,
                labelIsCode = false,
                stopName = tr("Stop spawned agent: {title}", "title" to title),
                nextWords = if (wound) tr("Stops this spawned agent.") else tr("Stops this spawned agent. The agent is told with your next message."),
                record = "running",
                launcherToolId = null,
                startedAt = (run["startedAt"] as? JsNum)?.value?.takeIf { it.isFinite() },
            )
        }
        return out
    }

    // ---- per-row state (queue-wait.ts:501-556) ----

    fun tap(states: Map<String, BgStopState>, row: BackgroundWorkRow): Map<String, BgStopState> =
        states + (row.key to BgStopState(BgStopState.Phase.Stopping, row.record))

    /** Apply a `stop_background_result` to the row it names, if that row is still listed. `stopped` and any unknown status leave the state. */
    fun reply(states: Map<String, BgStopState>, rows: List<BackgroundWorkRow>, key: String, status: String, error: String? = null): Map<String, BgStopState> {
        val row = rows.firstOrNull { it.key == key } ?: return states
        return when (status) {
            "failed" -> states + (key to BgStopState(BgStopState.Phase.Failed, row.record, error?.takeIf { it.isNotEmpty() }))
            "not_running" -> states + (key to BgStopState(BgStopState.Phase.Hidden, row.record))
            "busy" -> states - key
            else -> states
        }
    }

    /** Drop a state whose row left, and a Hidden whose record changed. */
    fun prune(states: Map<String, BgStopState>, rows: List<BackgroundWorkRow>): Map<String, BgStopState> {
        val next = states.filter { (key, s) ->
            val row = rows.firstOrNull { it.key == key }
            row != null && !(s.phase == BgStopState.Phase.Hidden && s.record != row.record)
        }
        return if (next.size == states.size) states else next
    }

    fun visible(rows: List<BackgroundWorkRow>, states: Map<String, BgStopState>): List<BackgroundWorkRow> =
        rows.filterNot { states[it.key]?.let { s -> s.phase == BgStopState.Phase.Hidden && s.record == it.record } == true }

    // ---- components/background-band-model.ts ----

    const val BAND_VISIBLE_RUNS = 6

    data class ChipWords(val long: String, val compact: String, val failed: Int)

    fun chipWords(rows: List<BackgroundWorkRow>, states: Map<String, BgStopState>): ChipWords {
        val failed = rows.count { states[it.key]?.phase == BgStopState.Phase.Failed }
        val n = rows.size
        return ChipWords(
            long = if (failed > 0) tr("{n} running · {failed} could not be stopped", "n" to n, "failed" to failed) else tr("{n} running in background", "n" to n),
            compact = if (failed > 0) tr("{n} in background · {failed} not stopped", "n" to n, "failed" to failed) else tr("{n} in background", "n" to n),
            failed = failed,
        )
    }

    /** Running first, launch order kept within each group. */
    fun <T> orderBandRuns(runs: List<T>, isRunning: (T) -> Boolean): List<T> = runs.filter(isRunning) + runs.filterNot(isRunning)

    /** Which work row belongs to which run row (background-band-model.ts:28-46). `runs` = (runId, toolId, isLauncher). */
    data class RunRef(val runId: String, val toolId: String?, val launcher: Boolean)

    fun matchRows(runs: List<RunRef>, rows: List<BackgroundWorkRow>): Pair<Map<String, BackgroundWorkRow>, List<BackgroundWorkRow>> {
        val byRun = LinkedHashMap<String, BackgroundWorkRow>()
        val unmatched = ArrayList<BackgroundWorkRow>()
        for (row in rows) {
            val run = when (val t = row.target) {
                is BackgroundStopTarget.Task ->
                    if (row.launcherToolId != null) runs.firstOrNull { it.launcher && it.toolId == row.launcherToolId && it.runId !in byRun } else null
                is BackgroundStopTarget.Run -> runs.firstOrNull { it.runId == "spawn::${t.runId}" && it.runId !in byRun }
                BackgroundStopTarget.Terminals -> null
            }
            if (run != null) byRun[run.runId] = row else unmatched += row
        }
        return byRun to unmatched
    }

    // ---- the tab-local fold (background-work.tsx:83-98 + queue-wait.ts:511-535) ----

    /** One stored reply (the client's `BackgroundStopReply`): [n] counts the replies of one row. */
    data class StopReplyIn(val status: String, val error: String?, val n: Int)

    /**
     * The rows' Stop states of the open session. [scope] = `sessionId|epoch|engineGeneration`: when it changes the states start empty
     * (A1: a switch drops "stopping…", "could not be stopped" and hidden rows). The ledger ([seen], [seenEpoch]) follows the SOCKET epoch only,
     * so a reply folded once is never folded again, while one that arrived for a session that was not open is folded on return onto empty.
     */
    data class StopModel(
        val scope: String = "",
        val states: Map<String, BgStopState> = emptyMap(),
        val seenEpoch: Int = -1,
        val seen: Map<String, Int> = emptyMap(),
    )

    fun scopeKey(sessionId: String, epoch: Int, engineGeneration: String?): String = "$sessionId|$epoch|${engineGeneration ?: ""}"

    /** Fold the replies not yet folded for [sessionId], then prune. Pure: same inputs, same model. */
    fun fold(
        model: StopModel,
        scope: String,
        sessionId: String,
        epoch: Int,
        byKey: Map<String, StopReplyIn>,
        rows: List<BackgroundWorkRow>,
    ): StopModel {
        var states = if (model.scope == scope) model.states else emptyMap()
        val seen = if (model.seenEpoch == epoch) model.seen.toMutableMap() else HashMap()
        for ((replyKey, reply) in byKey) {
            if (!replyKey.startsWith("$sessionId|") || (seen[replyKey] ?: 0) >= reply.n) continue
            seen[replyKey] = reply.n
            states = reply(states, rows, replyKey.substring(sessionId.length + 1), reply.status, reply.error)
        }
        states = prune(states, rows)
        return if (states == model.states && scope == model.scope && epoch == model.seenEpoch && seen == model.seen) model
        else StopModel(scope, states, epoch, seen)
    }

    /** A press on a Stop key: a Stopping row does nothing (the frame is never re-sent); [sent] = the frame went out. */
    fun press(model: StopModel, scope: String, row: BackgroundWorkRow, sent: () -> Boolean): StopModel {
        val states = if (model.scope == scope) model.states else emptyMap()
        if (states[row.key]?.phase == BgStopState.Phase.Stopping) return model
        if (!sent()) return model
        return model.copy(scope = scope, states = tap(states, row))
    }
}
