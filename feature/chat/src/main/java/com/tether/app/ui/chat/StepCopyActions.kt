package com.tether.app.ui.chat

import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsStr
import com.tether.app.protocol.tree.JsValue

/*
 * ACTROW-a D5: the sheet's copy buttons for a block, a port of components/step-sheet.tsx:69-127 `copyActionsFor`. Pure: the
 * kind's primary value, then (when non-empty) the output. The text is copied verbatim (the web's `field` is the first
 * NON-EMPTY string, never trimmed). The key row that draws them (S1) is ACTROW-b.
 */

/** step-sheet.tsx:69-77 `field`: the first non-empty string of [keys] in [input]. */
private fun field(input: JsValue?, vararg keys: String): String {
    val record = input as? JsObj ?: return ""
    for (key in keys) {
        val value = (record[key] as? JsStr)?.value
        if (!value.isNullOrEmpty()) return value
    }
    return ""
}

/** step-sheet.tsx:80-127. [raw] is the block's tree object (a thinking block's holds its `text`); [view] is its [StepRowView]. */
internal fun copyActionsFor(raw: JsObj, view: StepRowView, richCodex: Boolean, richOpencode: Boolean): List<StepCopyAction> {
    val actions = ArrayList<StepCopyAction>()
    val input = raw["input"]
    val name = (raw["name"] as? JsStr)?.value
    val isTool = (raw["kind"] as? JsStr)?.value == "tool"
    val codexName = if (richCodex && isTool) name else null
    val opencodeSubagent = richOpencode && (name == "task" || name == "subagent")
    val primary: StepCopyAction = when (view.kind) {
        StepKind.Shell -> StepCopyAction(
            tr("Copy command"), "command",
            if (codexName == "command_execution") commandView(raw).command else field(input, "command", "CommandLine"),
            tr("Copied command"),
        )
        StepKind.Read, StepKind.Edit, StepKind.Write, StepKind.ImageGen ->
            if (codexName == "file_change") {
                StepCopyAction(tr("Copy diff"), "diff", fileChangeView(raw).changes.map { it.diff }.filter { it.isNotEmpty() }.joinToString("\n"), tr("Copied diff"))
            } else {
                StepCopyAction(tr("Copy path"), "path", field(input, "file_path", "filePath", "path", "notebook_path", "savedPath", "Path").ifEmpty { view.title }, tr("Copied path"))
            }
        StepKind.Search, StepKind.List ->
            StepCopyAction(tr("Copy pattern"), "pattern", field(input, "pattern").ifEmpty { field(input, "path") }.ifEmpty { view.title }, tr("Copied pattern"))
        StepKind.Fetch -> StepCopyAction(tr("Copy URL"), "URL", field(input, "url"), tr("Copied URL"))
        StepKind.WebSearch -> StepCopyAction(tr("Copy query"), "query", field(input, "query"), tr("Copied query"))
        StepKind.Subagent -> StepCopyAction(
            tr("Copy prompt"), "prompt",
            when {
                codexName != null && codexName.startsWith("collaboration:") -> collaborationView(raw).prompt.orEmpty()
                opencodeSubagent -> taskView(raw).prompt ?: field(input, "prompt")
                else -> field(input, "prompt", "Prompt")
            },
            tr("Copied prompt"),
        )
        StepKind.Thinking -> StepCopyAction(tr("Copy text"), "text", (raw["text"] as? JsStr)?.value.orEmpty(), tr("Copied text"))
        // mcp, todos, generic
        else -> StepCopyAction(tr("Copy input"), "input", if (input.isNullish()) "" else summarize(input, 1_000_000), tr("Copied input"))
    }
    if (primary.text.isNotEmpty()) actions += primary
    if (view.kind != StepKind.Thinking) {
        val output = when {
            codexName == "command_execution" -> commandView(raw).output
            codexName != null && codexName.startsWith("mcp:") -> mcpView(raw).result
            opencodeSubagent && view.kind == StepKind.Subagent -> taskView(raw).output
            else -> remainingToolText(raw["output"])
        }
        if (output.isNotEmpty()) actions += StepCopyAction(tr("Copy output"), "output", output, tr("Copied output"))
    }
    return actions
}
