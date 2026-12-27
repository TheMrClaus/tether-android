package com.tether.app.ui.chat

import androidx.compose.runtime.Immutable
import com.tether.app.protocol.fold.Limits
import com.tether.app.protocol.helpers.BackgroundWork
import com.tether.app.protocol.helpers.BackgroundWorkGlyph
import com.tether.app.protocol.helpers.Elapsed
import com.tether.app.protocol.i18n.I18n
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.tree.JsNum
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.arr
import com.tether.app.protocol.tree.obj
import com.tether.app.protocol.tree.str
import java.text.NumberFormat
import java.util.Locale

/*
 * L5b: the finished background-task row and its sheet (GH #264 D5), a port of components/step-row-model.ts:383-470 (task
 * row, anchoring), step-sheet.tsx:129-135 (copy actions) and tool-card.tsx:174-187 (facts). Pure: reads the projection tree
 * only. The label comes from BackgroundWork.backgroundTaskLabel (the one port of queue-wait.ts:382-397).
 */

/** D1 (step-row-model.ts:393-395): a task record that has ended: completed, failed, stopped or killed. */
internal fun isTerminalTask(task: JsObj): Boolean = task["status"].str?.let { it in Limits.TASK_TERMINAL_STATUSES } == true

/** The state glyph a task row and its sheet draw (step-row-model.ts:389-391 TASK_STATES). */
internal enum class TaskStateGlyph { Check, AlertTriangle, CircleStop, OctagonX }

/** The row's whole view: immutable, so an unchanged task gives an equal item and its row does not recompose. */
@Immutable
internal data class TaskRowModel(
    val taskId: String,
    /** The web's `verb`: "Background shell" / "Background agent" / "Background task". */
    val verb: String,
    val glyph: BackgroundWorkGlyph,
    val arg: String,
    /** True: the argument is prose (UI font); false: code (mono). */
    val prose: Boolean,
    /** "4m 12s" or "" (no duration). */
    val meta: String,
    /** The provider's status word, verbatim. */
    val status: String,
    val stateGlyph: TaskStateGlyph,
) {
    /** The row's accessible name (the web's: "Background shell Start the dev server 4m 12s, completed"). */
    val description: String get() = buildString {
        append(verb)
        if (arg.isNotEmpty()) append(' ').append(arg)
        if (meta.isNotEmpty()) append(' ').append(meta)
        append(", ").append(status)
    }
}

private const val DOM_CAP = 240
// JS `\s` (the web's whitespace). Not the JVM-only Unicode-class inline flag: Android's ICU regex rejects it (PatternSyntaxException at class
// init, which crashed every launch that rendered a chat), and a plain `\s` is ASCII-only on the JVM but Unicode on ICU, so list the set.
private val WhiteSpace = Regex("[\\s\u00A0\u1680\u2000-\u200A\u2028\u2029\u202F\u205F\u3000\uFEFF]+")

/** step-row-model.ts:77-81 `oneLine`: the first non-empty line, whitespace collapsed, " …" when more lines follow. */
internal fun oneLine(value: String): String {
    val lines = value.split("\n").map { it.replace(WhiteSpace, " ").trim() }.filter { it.isNotEmpty() }
    if (lines.isEmpty()) return ""
    return if (lines.size > 1) "${lines[0]} …" else lines[0]
}

private fun stateGlyphOf(status: String): TaskStateGlyph = when (status) {
    "failed" -> TaskStateGlyph.AlertTriangle
    "stopped" -> TaskStateGlyph.CircleStop
    "killed" -> TaskStateGlyph.OctagonX
    else -> TaskStateGlyph.Check
}

private fun finiteNumber(v: com.tether.app.protocol.tree.JsValue?): Double? = (v as? JsNum)?.value?.takeIf { it.isFinite() }

/**
 * D2 (step-row-model.ts:403-421). A residue row (no launcher) leads with its summary's first line, and falls back to the
 * label when that line is empty (an output file and no summary, :407-411).
 */
internal fun taskRowView(task: JsObj, state: JsObj, residue: Boolean): TaskRowModel {
    val label = BackgroundWork.backgroundTaskLabel(state, task)
    val residueLine = if (residue) oneLine(task["summary"].str.orEmpty()) else ""
    val text = if (residueLine.isNotEmpty()) residueLine else label.label
    val prose = if (residueLine.isNotEmpty()) true else !label.labelIsCode
    val duration = finiteNumber(task["durationMs"])
    val status = task["status"].str.orEmpty()
    return TaskRowModel(
        taskId = task["taskId"].str.orEmpty(),
        verb = label.noun,
        glyph = label.glyph,
        arg = text.take(DOM_CAP),
        prose = prose,
        meta = if (duration == null) "" else Elapsed.elapsedLabel(duration / 1000.0),
        status = status,
        stateGlyph = stateGlyphOf(status),
    )
}

/** Where each terminal record's row goes (step-row-model.ts:423-470). */
internal class TaskAnchors(
    /** Top-level block id -> the terminal tasks whose launcher is that block (or sits in its sub-agent thread), projection order. */
    val afterBlock: Map<String, List<JsObj>>,
    /** No launcher id, but a summary or an output file. */
    val residue: List<JsObj>,
) {
    companion object { val None = TaskAnchors(emptyMap(), emptyList()) }
}

/** D3 (step-row-model.ts:430-470): pure; reads only the projection tree. */
internal fun anchorTaskRows(state: JsObj): TaskAnchors {
    val tasks = state["backgroundTasks"].arr
    if (tasks == null || tasks.isEmpty()) return TaskAnchors.None
    val owner = HashMap<String, String>() // launcher id -> top-level block id
    val turnsById = state["turnsById"].obj
    for (turnId in state["turnOrder"].arr.orEmpty()) {
        val turn = turnsById?.get(turnId.str ?: continue).obj ?: continue
        val blocksById = turn["blocksById"].obj
        for (blockValue in turn["blocks"].arr.orEmpty()) {
            val blockId = blockValue.str ?: continue
            val block = blocksById?.get(blockId).obj ?: continue
            if (blockId !in owner) owner[blockId] = blockId
            for (key in block["subagent"].obj?.get("order").arr.orEmpty()) {
                val k = key.str ?: continue
                if (k !in owner) owner[k] = blockId
            }
        }
    }
    val after = LinkedHashMap<String, MutableList<JsObj>>()
    val residue = ArrayList<JsObj>()
    for (taskValue in tasks) {
        val task = taskValue.obj ?: continue
        if (!isTerminalTask(task)) continue
        val toolUseId = task["toolUseId"].str
        if (!toolUseId.isNullOrEmpty()) {
            val anchor = owner[toolUseId] ?: continue // P4: the launcher is not loaded
            after.getOrPut(anchor) { ArrayList() }.add(task)
        } else if (task["summary"].str.orEmpty().isNotBlank() || task["outputFile"].str.orEmpty().isNotBlank()) {
            residue.add(task)
        }
    }
    return TaskAnchors(after, residue)
}

/** The terminal record [taskId] of [state], or null when it is gone or has reopened (step-sheet.tsx:186-188). */
internal fun terminalTask(state: JsObj, taskId: String): JsObj? =
    state["backgroundTasks"].arr.orEmpty().firstNotNullOfOrNull { v -> v.obj?.takeIf { it["taskId"].str == taskId } }?.takeIf(::isTerminalTask)

/** One Copy key of the task sheet. */
/** [noun] is the key's id (its test tag); [done] is the whole sentence said after a copy. */
internal data class StepCopyAction(val label: String, val noun: String, val text: String, val done: String)

/** D4 (step-sheet.tsx:129-135): Copy summary, Copy path; each only when its value exists. Text verbatim. */
internal fun taskCopyActions(task: JsObj): List<StepCopyAction> = buildList {
    task["summary"].str?.takeIf { it.isNotEmpty() }?.let { add(StepCopyAction(tr("Copy summary"), "summary", it, tr("Copied summary"))) }
    task["outputFile"].str?.takeIf { it.isNotEmpty() }?.let { add(StepCopyAction(tr("Copy path"), "path", it, tr("Copied path"))) }
}

internal enum class TaskFactKind { Plain, Status, Code }

internal data class TaskFact(val label: String, val value: String, val kind: TaskFactKind = TaskFactKind.Plain)

/** D5 (tool-card.tsx:174-187): the sheet's facts, in order, each only when its value exists. */
internal fun taskFacts(task: JsObj, state: JsObj): List<TaskFact> {
    val view = taskRowView(task, state, residue = false)
    val subagentType = task["subagentType"].str?.takeIf { it.isNotEmpty() }
    return buildList {
        add(TaskFact(tr("Status"), view.status, TaskFactKind.Status))
        add(TaskFact(tr("Task"), view.taskId, TaskFactKind.Code))
        add(TaskFact(tr("Kind"), if (subagentType != null) "${view.verb} · $subagentType" else view.verb))
        if (view.meta.isNotEmpty()) add(TaskFact(tr("Ran for"), view.meta))
        (task["toolUses"] as? JsNum)?.let { add(TaskFact(tr("Tool calls"), com.tether.app.protocol.fold.numberToString(it.value))) }
        (task["totalTokens"] as? JsNum)?.let { add(TaskFact(tr("Tokens"), groupedNumber(it.value))) }
    }
}

/** `toLocaleString("en-US")`: grouped thousands, up to 3 fraction digits. */
internal fun groupedNumber(value: Double): String =
    NumberFormat.getNumberInstance(I18n.locale(Locale.US)).apply { maximumFractionDigits = 3 }.format(value)
