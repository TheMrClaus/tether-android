package com.tether.app.ui.files

import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn

/**
 * The counted and composed sentences of the file browser, viewer and editor: one template per case,
 * so a translation words each whole. [n] picks the plural; [shown] is the number as drawn.
 */
internal object FilesPhrases {
    fun folders(n: Int): String = trn(n, "{n} folder", "{n} folders")

    fun files(n: Int): String = trn(n, "{n} file", "{n} files")

    /** English says "items" at every count (web parity). */
    fun items(n: Int): String = trn(n, "{n} items", "{n} items")

    fun folderItems(folder: String, n: Int): String = trn(n, "{folder} · {n} items", "{folder} · {n} items", "folder" to folder)

    fun lines(n: Int, shown: String = "$n"): String = trn(n, "{n} line", "{n} lines", "n" to shown)

    /** The viewer sheet's meta: English says "lines" at every count (web parity). */
    fun metaLines(n: Int): String = trn(n, "{n} lines", "{n} lines")

    fun linesChanged(n: Int, shown: String = "$n"): String = trn(n, "{n} line changed", "{n} lines changed", "n" to shown)

    fun linesDiffer(name: String, n: Int, shown: String = "$n"): String =
        trn(n, "{name} · {n} line differs", "{name} · {n} lines differ", "name" to name, "n" to shown)

    fun unchangedLines(n: Int, shown: String = "$n"): String = trn(n, "{n} unchanged line", "{n} unchanged lines", "n" to shown)

    /** [total] may carry a "+" (the search is capped). English says "matches" at every count. */
    fun matches(n: Int, total: String): String = trn(n, "{total} matches", "{total} matches", "total" to total)

    fun pastEnd(line: Int, shownLines: Int): String = trn(
        shownLines,
        "Line {line} is past the end of this file ({n} lines).",
        "Line {line} is past the end of this file ({n} lines).",
        "line" to line,
    )

    fun truncated(size: String, canEdit: Boolean): String =
        if (canEdit) {
            tr("Showing the first 1 MB of {size}. Download the file to see all of it. Edit opens the whole file.", "size" to size)
        } else {
            tr("Showing the first 1 MB of {size}. Download the file to see all of it.", "size" to size)
        }

    fun destination(move: Boolean, name: String): String = if (move) tr("Move {name}", "name" to name) else tr("Copy {name}", "name" to name)

    /** The save conflict's sentence: the choice offered ([compare]) and why the disk's text is missing. */
    fun conflict(compare: Boolean, tooLarge: Boolean, notUtf8: Boolean): String = when {
        compare && tooLarge -> tr("Your edits are still here and nothing was saved. Compare the two versions, or choose which one to keep. The file on disk is now larger than 5 MB, so the two versions cannot be compared here.")
        compare && notUtf8 -> tr("Your edits are still here and nothing was saved. Compare the two versions, or choose which one to keep. The file on disk is now not UTF-8 text, so the two versions cannot be compared here.")
        compare -> tr("Your edits are still here and nothing was saved. Compare the two versions, or choose which one to keep.")
        tooLarge -> tr("Your edits are still here and nothing was saved. Choose which version to keep. The file on disk is now larger than 5 MB, so the two versions cannot be compared here.")
        notUtf8 -> tr("Your edits are still here and nothing was saved. Choose which version to keep. The file on disk is now not UTF-8 text, so the two versions cannot be compared here.")
        else -> tr("Your edits are still here and nothing was saved. Choose which version to keep.")
    }
}
