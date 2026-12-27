package com.tether.app.ui.chat

import com.tether.app.protocol.helpers.Elapsed
import com.tether.app.protocol.i18n.perLanguage
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn
import com.tether.app.protocol.model.SessionProjection
import com.tether.app.protocol.model.TurnBlock
import com.tether.app.protocol.model.Vocab
import com.tether.app.protocol.serverToolLabel
import com.tether.app.protocol.tree.JsArr
import com.tether.app.protocol.tree.JsCodec
import com.tether.app.protocol.tree.JsNum
import com.tether.app.protocol.tree.JsNumberFormat
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsStr
import com.tether.app.protocol.tree.JsValue
import com.tether.app.ui.text.SafeText

/*
 * ACTROW-a: the pure model of a compact activity row (one transcript line per tool call or thinking block), the port of
 * the web's components/step-row-model.ts:16-381 (`classify`, `antigravityRow`, `stepRowView`). Nothing here draws or holds state.
 */

/** step-row-model.ts:16-18 `StepKind`. */
internal enum class StepKind { Shell, Read, Edit, Write, Search, List, Fetch, WebSearch, Subagent, Mcp, Todos, ImageGen, Generic, Thinking }

/** step-row-model.ts:24-26 `StepIcon` (lucide names); mapped to a TetherIcons vector where it is drawn (ActivityRows.kt). */
internal enum class StepGlyph { Terminal, FileText, Image, FilePen, FilePlus, TextSearch, FolderSearch, Globe, Bot, Plug, ListChecks, Wrench, Brain, Activity }

/** step-row-model.ts:29 `StepStateIcon` for a step (a task's octagon is TaskRowModel's). */
internal enum class StepStateGlyph { Loader, Check, AlertTriangle, Ban, CircleStop }

/** step-row-model.ts:31-44 `StepRowContext`. */
internal data class StepRowContext(
    /** session.cwd: an absolute path inside it is shown relative to it. */
    val cwd: String? = null,
    val richCodex: Boolean = false,
    val richOpencode: Boolean = false,
    /** The block's turn is still open (a thinking block is only "running" while it is). */
    val turnOpen: Boolean = false,
    /** A permission denial is anchored to this block. */
    val denied: Boolean = false,
    val showThinking: Boolean = false,
)

/** step-row-model.ts:46-60 `StepRowView`: what one row (and the sheet header) says. [head] + [tail] is the argument. */
internal data class StepRowView(
    val kind: StepKind,
    val glyph: StepGlyph,
    val verb: String,
    val head: String,
    val tail: String,
    val prose: Boolean,
    val meta: String,
    val state: ToolState,
    /** done / running / error / denied / interrupted (denied is an error whose denial is anchored to the block). */
    val stateWord: String,
    val stateGlyph: StepStateGlyph,
    /** "14s" while running and known, else "". */
    val elapsed: String,
    /** The full argument (cap 1000): only the copy fallback reads it (the web's hover title). */
    val title: String,
    /** The tool name as the engine reported it (the sheet's meta line). */
    val name: String,
) {
    val denied: Boolean get() = stateGlyph == StepStateGlyph.Ban

    /** step-row.tsx:55: the state word and the elapsed time. */
    val words: String get() = if (elapsed.isNotEmpty()) "$stateWord · $elapsed" else stateWord

    /** The row's one accessible name: "<verb> <head><tail>[ <meta>], <words>" ("Ran git status, done"). */
    val label: String
        get() {
            // The argument is the agent's / a file's own text: spoken as the code rule shows it (a hidden control is a token).
            val arg = SafeText.code(head + tail)
            val parts = buildString {
                append(verb)
                if (arg.isNotEmpty()) append(' ').append(arg)
                if (meta.isNotEmpty()) append(' ').append(meta)
            }
            return "$parts, $words"
        }
}

private const val STEP_DOM_CAP = 240
private const val STEP_TITLE_CAP = 1000

private fun record(value: JsValue?): JsObj = value as? JsObj ?: JsObj.EMPTY
private fun str(value: JsValue?): String = (value as? JsStr)?.value ?: ""
private fun num(value: JsValue?): Double? = (value as? JsNum)?.value?.takeIf { it.isFinite() }
private fun numText(value: Double): String = JsNumberFormat.toJsString(value)

/** step-row-model.ts:83-87 `relativePath`: relative to cwd when inside it (a sibling prefix is not inside). */
internal fun relativePath(path: String, cwd: String?): String {
    val base = cwd?.trimEnd('/').orEmpty()
    return if (base.isNotEmpty() && path.startsWith("$base/")) path.substring(base.length + 1) else path
}

private class Arg(val text: String, val path: Boolean = false, val prose: Boolean = false, val title: String? = null)

private fun pathArg(value: String, cwd: String?): Arg {
    val raw = value.trim()
    return if (raw.isNotEmpty()) Arg(relativePath(raw, cwd), path = true, title = raw) else Arg("")
}

private fun lineArg(value: String, prose: Boolean = false): Arg {
    val raw = value.trim()
    return if (raw.isNotEmpty()) Arg(oneLine(raw), prose = prose, title = raw) else Arg("")
}

private class BuiltArg(val head: String, val tail: String, val prose: Boolean, val title: String)

/** step-row-model.ts:101-112 `buildArg`: DOM_CAP 240; a path splits at the last "/". */
private fun buildArg(arg: Arg): BuiltArg {
    val text = arg.text
    val title = (arg.title ?: text).take(STEP_TITLE_CAP)
    if (text.isEmpty()) return BuiltArg("", "", false, "")
    if (arg.path) {
        val slash = text.lastIndexOf('/')
        val tail = text.substring(slash + 1).take(STEP_DOM_CAP)
        val head = text.substring(0, slash + 1).take(maxOf(0, STEP_DOM_CAP - tail.length))
        return BuiltArg(head, tail, false, title)
    }
    return BuiltArg(text.take(STEP_DOM_CAP), "", arg.prose, title)
}

/** step-row-model.ts:114-116 `firstPath`. */
private fun firstPath(input: JsObj): String =
    str(input["file_path"]).ifEmpty { str(input["filePath"]) }.ifEmpty { str(input["path"]) }.ifEmpty { str(input["notebook_path"]) }

private fun stat(adds: Int, dels: Int) = "+$adds \u2212$dels"

private val EDIT_KEYS = listOf("old_string" to "new_string", "oldString" to "newString", "oldText" to "newText")

/** step-row-model.ts:136-150 `editPairs`. */
private fun editPairs(input: JsObj): List<Pair<String, String>> {
    val pairs = ArrayList<Pair<String, String>>()
    fun pick(source: JsObj) {
        for ((o, n) in EDIT_KEYS) {
            val ov = source[o]
            val nv = source[n]
            if (ov is JsStr && nv is JsStr) {
                pairs += ov.value to nv.value
                return
            }
        }
    }
    pick(input)
    (input["edits"] as? JsArr)?.forEach { pick(record(it)) }
    return pairs
}

/** step-row-model.ts:152-164 `editStat`. An edit over [EDIT_DIFF_MAX_CHARS] shows no stat (the diff split is bounded: R4-M2). */
private fun editStat(input: JsObj): String {
    val pairs = editPairs(input)
    if (pairs.isEmpty()) return ""
    if (pairs.sumOf { it.first.length + it.second.length + 1 } > EDIT_DIFF_MAX_CHARS) return ""
    var adds = 0
    var dels = 0
    for ((o, n) in pairs) for (row in lineDiff(o, n)) {
        if (row.t == EditDiffRow.ADD) adds++ else if (row.t == EditDiffRow.DEL) dels++
    }
    return stat(adds, dels)
}

/** step-row-model.ts:166-178 `unifiedStat`. */
private fun unifiedStat(diffs: List<String>): String {
    var adds = 0
    var dels = 0
    var any = false
    for (diff in diffs) for (line in diff.split("\n")) {
        if (line.startsWith("+++") || line.startsWith("---")) continue
        if (line.startsWith("+")) { adds++; any = true } else if (line.startsWith("-")) { dels++; any = true }
    }
    return if (any) stat(adds, dels) else ""
}

/** step-row-model.ts:181-184 `writeMeta`: "+<lines>" for a write's content, "" when the content is not a string. */
private fun writeMeta(content: JsValue?): String {
    val text = (content as? JsStr)?.value ?: return ""
    return "+" + if (text.isEmpty()) 0 else text.removeSuffix("\n").split("\n").size
}

internal fun agentsLabel(count: Int): String = trn(count, "{n} agent", "{n} agents")

internal fun changedFilesLabel(count: Int): String = trn(count, "{n} file", "{n} files")

/** step-row-model.ts:190-196 `subagentSteps`: the thread's entries; a thinking entry counts only when shown and non-empty. */
private fun subagentSteps(block: JsObj, showThinking: Boolean): Int {
    val thread = block["subagent"] as? JsObj ?: return 0
    val order = thread["order"] as? JsArr ?: return 0
    val entries = record(thread["entries"])
    return order.count { key ->
        val entry = (key as? JsStr)?.value?.let { entries[it] } as? JsObj ?: return@count false
        str(entry["kind"]) != "thinking" || (showThinking && str(entry["text"]).isNotEmpty())
    }
}

/** step-row-model.ts:198-204 `COLLAB_VERBS` (done, running). */
private val COLLAB_VERBS by perLanguage {
    mapOf(
        "spawnAgent" to (tr("Started agent") to tr("Starting agent")),
        "sendInput" to (tr("Messaged agent") to tr("Messaging agent")),
        "wait" to (tr("Waited for agents") to tr("Waiting for agents")),
        "closeAgent" to (tr("Closed agent") to tr("Closing agent")),
        "resumeAgent" to (tr("Resumed agent") to tr("Resuming agent")),
    )
}

private class Classified(val kind: StepKind, val glyph: StepGlyph, val done: String, val running: String, val arg: Arg, val meta: String)

private fun mk(kind: StepKind, glyph: StepGlyph, done: String, running: String, arg: Arg, meta: String = "") = Classified(kind, glyph, done, running, arg, meta)

/** step-row-model.ts:212-319 `classify`. */
private fun classify(block: JsObj, ctx: StepRowContext): Classified {
    val name = str(block["name"])
    val input = record(block["input"])
    val cwd = ctx.cwd
    when (name) {
        "Bash", "command_execution", "shell", "bash" -> return mk(StepKind.Shell, StepGlyph.Terminal, tr("Ran"), tr("Running"), lineArg(str(input["command"])))
        "Read", "read", "NotebookRead" -> {
            val offset = num(input["offset"])
            val limit = num(input["limit"])
            val meta = when {
                offset != null && limit != null -> "L${numText(offset)}\u2013${numText(offset + limit - 1)}"
                offset != null -> tr("from L{numText}", "numText" to numText(offset))
                else -> ""
            }
            return mk(StepKind.Read, StepGlyph.FileText, tr("Read"), tr("Reading"), pathArg(firstPath(input), cwd), meta)
        }
        "image_view" -> return mk(StepKind.Read, StepGlyph.Image, tr("Viewed"), tr("Viewing"), pathArg(firstPath(input), cwd))
        "Edit", "MultiEdit", "NotebookEdit", "edit", "patch", "apply_patch" ->
            return mk(StepKind.Edit, StepGlyph.FilePen, tr("Edited"), tr("Editing"), pathArg(firstPath(input), cwd), editStat(input))
        "Write", "write" -> return mk(StepKind.Write, StepGlyph.FilePlus, tr("Wrote"), tr("Writing"), pathArg(firstPath(input), cwd), writeMeta(input["content"]))
        "Grep", "grep" -> {
            val where = str(input["path"]).ifEmpty { str(input["glob"]) }
            return mk(
                StepKind.Search, StepGlyph.TextSearch, tr("Searched"), tr("Searching"),
                Arg(oneLine(str(input["pattern"])), title = str(input["pattern"]).trim()),
                if (where.isNotEmpty()) tr("in {relativePath}", "relativePath" to relativePath(where, cwd)) else "",
            )
        }
        "Glob", "glob", "LS", "ls", "list", "find" -> {
            val pattern = str(input["pattern"])
            val path = str(input["path"])
            if (pattern.isNotEmpty()) {
                return mk(StepKind.List, StepGlyph.FolderSearch, tr("Listed"), tr("Listing"), Arg(oneLine(pattern), title = pattern.trim()), if (path.isNotEmpty()) tr("in {relativePath}", "relativePath" to relativePath(path, cwd)) else "")
            }
            return mk(StepKind.List, StepGlyph.FolderSearch, tr("Listed"), tr("Listing"), pathArg(path, cwd))
        }
        "WebFetch", "webfetch" -> {
            val url = str(input["url"]).trim().replace(Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://"), "").replace(Regex("^www\\.", RegexOption.IGNORE_CASE), "")
            return mk(StepKind.Fetch, StepGlyph.Globe, tr("Fetched"), tr("Fetching"), if (url.isNotEmpty()) Arg(url, title = str(input["url"]).trim()) else Arg(""))
        }
        "WebSearch", "websearch", "web_search" -> return mk(StepKind.WebSearch, StepGlyph.Globe, tr("Searched web"), tr("Searching web"), lineArg(str(input["query"])))
        "TodoWrite", "todowrite" -> {
            val todos = input["todos"] as? JsArr
            val text = if (todos != null) tr("{completed} of {size} done", "completed" to todos.count { str(record(it)["status"]) == "completed" }, "size" to todos.size) else ""
            return mk(StepKind.Todos, StepGlyph.ListChecks, tr("Updated todos"), tr("Updating todos"), Arg(text))
        }
        "image_generation" -> {
            val saved = str(input["savedPath"]).trim()
            return mk(StepKind.ImageGen, StepGlyph.Image, tr("Generated image"), tr("Generating image"), if (saved.isNotEmpty()) Arg(saved.substring(saved.lastIndexOf('/') + 1), title = saved) else Arg(""))
        }
        "Agent", "Task" -> {
            val arg = lineArg(str(input["description"]).ifEmpty { str(input["prompt"]) }, prose = true)
            val steps = subagentSteps(block, ctx.showThinking)
            return mk(StepKind.Subagent, StepGlyph.Bot, tr("Delegated"), tr("Delegating"), arg, if (steps > 0) stepsLabel(steps) else "")
        }
    }

    antigravityRow(block, name, input, ctx)?.let { return it }
    if (ctx.richOpencode && (name == "task" || name == "subagent")) {
        val view = taskView(block)
        val steps = subagentSteps(block, ctx.showThinking)
        return mk(
            StepKind.Subagent, StepGlyph.Bot, tr("Delegated"), tr("Delegating"), lineArg(view.description ?: view.prompt ?: "", prose = true),
            if (steps > 0) stepsLabel(steps) else view.subagentType ?: "",
        )
    }
    if (name.startsWith("mcp__")) {
        val rest = name.substring(5)
        val cut = rest.indexOf("__")
        val server = if (cut == -1) rest else rest.substring(0, cut)
        val tool = if (cut == -1) "" else rest.substring(cut + 2)
        return mk(StepKind.Mcp, StepGlyph.Plug, tr("Called"), tr("Calling"), Arg(if (tool.isNotEmpty()) "$server \u00b7 $tool" else server))
    }
    if (ctx.richCodex) {
        if (name == "file_change") {
            val view = fileChangeView(block)
            val parts = ArrayList<String>()
            unifiedStat(view.changes.map { it.diff }).takeIf { it.isNotEmpty() }?.let { parts += it }
            if (view.changes.size > 1) parts += changedFilesLabel(view.changes.size)
            return mk(StepKind.Edit, StepGlyph.FilePen, tr("Changed"), tr("Changing"), pathArg(view.changes.firstOrNull()?.path ?: "", cwd), parts.joinToString(" \u00b7 "))
        }
        if (name.startsWith("mcp:")) {
            val view = mcpView(block)
            return mk(StepKind.Mcp, StepGlyph.Plug, tr("Called"), tr("Calling"), Arg("${view.server} \u00b7 ${view.tool}"))
        }
        if (name.startsWith("collaboration:")) {
            val view = collaborationView(block)
            val verbs = COLLAB_VERBS[view.action]
            val count = view.receivers.size.takeIf { it > 0 } ?: view.agentsTotal
            val arg = when {
                !view.prompt.isNullOrEmpty() -> lineArg(view.prompt, prose = true)
                count > 0 -> Arg(agentsLabel(count), prose = true)
                else -> Arg("")
            }
            return mk(
                StepKind.Subagent, StepGlyph.Bot,
                verbs?.first ?: tr("Coordinated {action}", "action" to view.action), verbs?.second ?: tr("Coordinating {action}", "action" to view.action), arg, view.model ?: "",
            )
        }
        // A Codex poll of a still-running command (empty-stdin terminalInteraction): tool `wait`, input {command, target}.
        if (name == "wait" && input["command"] is JsStr && input["target"] is JsStr) {
            return mk(StepKind.Shell, StepGlyph.Terminal, tr("Waited on"), tr("Waiting on"), lineArg(str(input["command"]).ifEmpty { str(input["target"]) }))
        }
        if (name == "subagent_activity") {
            return mk(StepKind.Subagent, StepGlyph.Bot, tr("Subagent"), tr("Subagent"), Arg(subagentView(block).kind, prose = true))
        }
    }
    // K13: the name, then the first string-valued input field in key order.
    var first = ""
    for (key in JsCodec.jsPropertyOrder(input.keys)) {
        val line = (input[key] as? JsStr)?.value?.let { oneLine(it) }.orEmpty()
        if (line.isNotEmpty()) { first = line; break }
    }
    return mk(StepKind.Generic, StepGlyph.Wrench, tr("Used"), tr("Using"), Arg(serverToolLabel(name).let { if (first.isNotEmpty()) "$it \u00b7 $first" else it }))
}

private const val AGY_TETHER_PREFIX = "mcp_tether_"

/** step-row-model.ts:328-350: Antigravity names its tools itself; each row is gated on the name AND agy's own arg key. */
private fun antigravityRow(block: JsObj, name: String, input: JsObj, ctx: StepRowContext): Classified? {
    if (name.startsWith(AGY_TETHER_PREFIX) && name.length > AGY_TETHER_PREFIX.length) {
        return mk(StepKind.Mcp, StepGlyph.Plug, tr("Called"), tr("Calling"), Arg("tether \u00b7 ${name.substring(AGY_TETHER_PREFIX.length)}"))
    }
    return when (name) {
        "run_command" -> if (input["CommandLine"] is JsStr) mk(StepKind.Shell, StepGlyph.Terminal, tr("Ran"), tr("Running"), lineArg(str(input["CommandLine"]))) else null
        "read_file" -> if (input["Path"] is JsStr) mk(StepKind.Read, StepGlyph.FileText, tr("Read"), tr("Reading"), pathArg(str(input["Path"]), ctx.cwd)) else null
        "write_file" -> if (input["Path"] is JsStr) mk(StepKind.Write, StepGlyph.FilePlus, tr("Wrote"), tr("Writing"), pathArg(str(input["Path"]), ctx.cwd), writeMeta(input["Content"])) else null
        "invoke_subagent" -> {
            if (input["Prompt"] !is JsStr && input["Role"] !is JsStr) return null
            val steps = subagentSteps(block, ctx.showThinking)
            mk(StepKind.Subagent, StepGlyph.Bot, tr("Delegated"), tr("Delegating"), lineArg(str(input["Prompt"]), prose = true), if (steps > 0) stepsLabel(steps) else str(input["Role"]).trim())
        }
        else -> null
    }
}

/** step-row-model.ts:353-381 `stepRowView` for a tool block (the tree object). */
internal fun stepRowView(block: JsObj, ctx: StepRowContext = StepRowContext()): StepRowView {
    val name = str(block["name"])
    val c = classify(block, ctx)
    val running = !block.isDone()
    val interrupted = !running && block.isInterrupted()
    val errored = !running && !interrupted && block.isErrorBlock()
    val state = when {
        running -> ToolState.Running
        interrupted -> ToolState.Interrupted
        errored -> ToolState.Error
        else -> ToolState.Done
    }
    val denied = errored && ctx.denied
    val arg = buildArg(c.arg)
    return StepRowView(
        kind = c.kind, glyph = c.glyph, verb = if (running) c.running else c.done,
        head = arg.head, tail = arg.tail, prose = arg.prose, meta = c.meta,
        state = state,
        stateWord = if (denied) tr("denied") else when (state) {
            ToolState.Running -> tr("running")
            ToolState.Interrupted -> tr("interrupted")
            ToolState.Error -> tr("error")
            ToolState.Done -> tr("done")
        },
        stateGlyph = when {
            running -> StepStateGlyph.Loader
            interrupted -> StepStateGlyph.CircleStop
            denied -> StepStateGlyph.Ban
            errored -> StepStateGlyph.AlertTriangle
            else -> StepStateGlyph.Check
        },
        elapsed = if (running) Elapsed.elapsedLabel(block["elapsedSeconds"]) else "",
        title = arg.title, name = name,
    )
}

/** step-row-model.ts:355-363: a thinking block's row ("Thinking" while its turn is open and it streams, else "Thought"). */
internal fun thinkingStepView(block: TurnBlock, ctx: StepRowContext = StepRowContext()): StepRowView {
    val running = block.done != true && ctx.turnOpen
    val text = block.text.orEmpty()
    val arg = buildArg(Arg(thinkingLine(text), prose = true, title = text.trim()))
    return StepRowView(
        kind = StepKind.Thinking, glyph = StepGlyph.Brain, verb = if (running) tr("Thinking") else tr("Thought"),
        head = arg.head, tail = arg.tail, prose = true, meta = "",
        state = if (running) ToolState.Running else ToolState.Done,
        stateWord = if (running) tr("running") else tr("done"),
        stateGlyph = if (running) StepStateGlyph.Loader else StepStateGlyph.Check,
        elapsed = "", title = arg.title, name = "thinking",
    )
}

/**
 * V2 (step-row.tsx:130-141 `stepRowMediaItems`): the media a tool produced stays inline under its row: its own output's, then
 * each tool entry of its sub-agent thread's. Any state (no done gate); a non-tool block has none.
 */
internal fun stepRowMediaItems(block: JsObj): List<ToolMediaItem> {
    if (!block.isToolBlock()) return emptyList()
    val items = ArrayList(extractToolMedia(block["output"]))
    val thread = block["subagent"] as? JsObj ?: return items
    val order = thread["order"] as? JsArr ?: return items
    val entries = record(thread["entries"])
    for (key in order) {
        val entry = (key as? JsStr)?.value?.let { entries[it] } as? JsObj ?: continue
        if (str(entry["kind"]) == "tool") items += extractToolMedia(entry["output"])
    }
    return items
}

/** What an open sheet shows: a tool block's tree object or a thinking block. */
internal sealed interface ActivityTarget {
    /** [denied]: a permission denial is anchored to this block (the header reads "denied"; step-sheet.tsx:182, chat-view.tsx:5908). */
    class Tool(val raw: JsObj, val denied: Boolean = false) : ActivityTarget

    /** [turnOpen]: its turn is not done (a thinking block is only "running" while it is). */
    class Thinking(val block: TurnBlock, val turnOpen: Boolean = false) : ActivityTarget

    /** L5b: a finished background task (key `task:<taskId>`), read live from the tree; [state] is the card tree its label is read from. */
    class Task(val task: JsObj, val state: JsObj) : ActivityTarget
}

internal const val TASK_SHEET_PREFIX = "task:"

/** The sheet key of a row: `<turnId>/<blockId>`. */
internal fun activityKey(turnId: String, blockId: String): String = "$turnId/$blockId"

/**
 * The block a sheet [key] names, read from the projection TREE (never from the row list, so an activity group that
 * closes as its run ends does not close the sheet), with the typed projection as the fallback the rows use. Null when
 * the block has left the projection, and for a thinking block while the showThinking gate is off (its row is gone, so its
 * open sheet closes: ta-rzgv). A turn id is matched as the longest known id the key starts with, so an id with a
 * slash in it still resolves.
 */
internal fun activityTarget(projection: SessionProjection, tree: JsObj?, key: String, showThinking: Boolean): ActivityTarget? {
    if (key.startsWith(TASK_SHEET_PREFIX)) {
        // step-sheet.tsx:186-188: the record is read live; one that is gone or no longer terminal (reopened) is an orphan: null closes the sheet.
        // A key that names no live terminal task falls through: a turn id may itself start with "task:" (`task:x/<block>`).
        val state = cardTree(projection, tree)
        terminalTask(state, key.removePrefix(TASK_SHEET_PREFIX))?.let { return ActivityTarget.Task(it, state) }
    }
    val turnId = projection.turnOrder.filter { key.startsWith("$it/") }.maxByOrNull { it.length } ?: return null
    val blockId = key.substring(turnId.length + 1)
    val turn = projection.turnsById[turnId] ?: return null
    val typed = turn.blocksById[blockId]
    val treeBlock = ((tree?.get("turnsById") as? JsObj)?.get(turnId) as? JsObj)?.let { it["blocksById"] as? JsObj }?.get(blockId) as? JsObj
    val kind = typed?.kind ?: (treeBlock?.get("kind") as? JsStr)?.value ?: return null
    return when (kind) {
        Vocab.BLOCK_TOOL -> {
            val denied = placeDenials(cardTree(projection, tree)).byTurn[turnId]?.byBlock?.get(blockId).isNullOrEmpty().not()
            ActivityTarget.Tool(treeBlock ?: typed?.asTree() ?: return null, denied)
        }
        Vocab.BLOCK_THINKING -> if (showThinking) ActivityTarget.Thinking(typed ?: return null, turn.status != Vocab.TURN_DONE) else null
        else -> null
    }
}
