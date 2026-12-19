package com.tether.app.ui.chat

/** step-row-model.ts:115-124: [stripMarkdown] (web) of one line of a thinking block. */
private fun stripMarkdown(value: String): String = value
    .replace(Regex("^[\\s#>]+"), "")
    .replace(Regex("^(?:[-+*]|\\d+\\.)\\s+"), "")
    .replace(Regex("[*`]"), "")
    .replace(Regex("(?<![A-Za-z0-9])_+|_+(?![A-Za-z0-9])"), "")

/**
 * step-row-model.ts:126-130 `thinkingLine`: the first non-empty line, markdown stripped and spaces collapsed, with " …" when
 * more lines follow. It is the argument of a thinking row's sheet header (step-row-model.ts:357-362), capped as `buildArg` does.
 */
internal fun thinkingLine(text: String): String {
    val lines = text.split("\n")
        .map { stripMarkdown(it.trim()).replace(Regex("\\s+"), " ").trim() }
        .filter { it.isNotEmpty() }
    if (lines.isEmpty()) return ""
    val line = if (lines.size > 1) "${lines[0]} …" else lines[0]
    return line.take(THINKING_ARG_CAP)
}

private const val THINKING_ARG_CAP = 240 // DOM_CAP, step-row-model.ts buildArg
