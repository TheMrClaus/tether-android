package com.tether.app.ui.files

import com.tether.app.protocol.i18n.I18n
import com.tether.app.client.WorkspaceFileEntry
import com.tether.app.protocol.i18n.tr
import java.text.Normalizer
import java.util.Locale

/** workspace-file-browser.tsx SortKey: the browser's sort choice (default Name). */
enum class FileSort {
    Name, Size, Modified;

    val label: String get() = when (this) {
        Name -> tr("Name")
        Size -> tr("Size")
        Modified -> tr("Modified")
    }
}

/** How the browser tints a row's icon (web `kindOfEntry`, workspace-file-browser.tsx 114-120). */
enum class EntryKind { Folder, Text, Image, Video, Other }

/** Pure list logic of the Files browser: sort, filter, kind, type label, text stats (web workspace-file-browser.tsx). */
object FileListView {
    /** web `sortEntries` then the filter: folders first; Size larger first; Modified newer first; ties and Name natural. */
    fun visible(entries: List<WorkspaceFileEntry>, sort: FileSort, filter: String): List<WorkspaceFileEntry> {
        val needle = filter.trim().lowercase(Locale.ROOT)
        val compare = Comparator<WorkspaceFileEntry> { a, b ->
            if (a.isDirectory != b.isDirectory) return@Comparator if (a.isDirectory) -1 else 1
            if (sort == FileSort.Size && a.size != b.size) return@Comparator b.size.compareTo(a.size)
            if (sort == FileSort.Modified && a.mtime != b.mtime) return@Comparator b.mtime.compareTo(a.mtime)
            naturalCompare(a.name, b.name)
        }
        return entries.sortedWith(compare).filter { needle.isEmpty() || it.name.lowercase(Locale.ROOT).contains(needle) }
    }

    /** `localeCompare(…, {numeric: true, sensitivity: "base"})`: case and accents ignored, digit runs by value. */
    fun naturalCompare(a: String, b: String): Int {
        val x = fold(a)
        val y = fold(b)
        var i = 0
        var j = 0
        while (i < x.length && j < y.length) {
            if (x[i].isDigit() && y[j].isDigit()) {
                var ei = i
                while (ei < x.length && x[ei].isDigit()) ei++
                var ej = j
                while (ej < y.length && y[ej].isDigit()) ej++
                val na = x.substring(i, ei).trimStart('0')
                val nb = y.substring(j, ej).trimStart('0')
                if (na.length != nb.length) return na.length.compareTo(nb.length)
                val c = na.compareTo(nb)
                if (c != 0) return c
                i = ei
                j = ej
            } else {
                if (x[i] != y[j]) return x[i].compareTo(y[j])
                i++
                j++
            }
        }
        return (x.length - i).compareTo(y.length - j)
    }

    private fun fold(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD).filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }.lowercase(Locale.ROOT)

    fun kindOf(entry: WorkspaceFileEntry): EntryKind {
        if (entry.isDirectory) return EntryKind.Folder
        return when (FileKinds.previewKind(entry)) {
            PreviewKind.Unsupported, PreviewKind.Audio -> EntryKind.Other
            PreviewKind.Text -> if (FileKinds.extension(entry.name) in setOf("md", "txt", "log", "csv")) EntryKind.Other else EntryKind.Text
            PreviewKind.Image -> EntryKind.Image
            PreviewKind.Video -> EntryKind.Video
        }
    }

    /** web `typeLabel`. */
    fun typeLabel(entry: WorkspaceFileEntry): String {
        if (entry.isDirectory) return tr("Folder")
        val ext = FileKinds.extension(entry.name)
        return when (FileKinds.previewKind(entry)) {
            PreviewKind.Image -> tr("{ext} image", "ext" to (ext.ifEmpty { "image" }).uppercase(Locale.ROOT))
            PreviewKind.Video -> tr("{ext} video", "ext" to (ext.ifEmpty { "video" }).uppercase(Locale.ROOT))
            PreviewKind.Audio -> tr("{ext} audio", "ext" to ext.uppercase(Locale.ROOT))
            else -> if (ext.isNotEmpty()) ext.uppercase(Locale.ROOT) else tr("File")
        }
    }

    /** The folder name of the title band's subtitle (web `folderName`): the last segment, "/" for the root. */
    fun folderName(current: String): String = current.trimEnd('/').substringAfterLast('/').ifEmpty { current.ifEmpty { "/" } }

    /** Lines of a text (web `splitCodeLines`): split on "\n", a trailing "\n" adds none; at least 1. */
    fun lineCount(text: String): Int {
        val n = text.count { it == '\n' }
        return if (text.endsWith('\n')) maxOf(n, 1) else n + 1
    }

    /** The list footer's count (web workspace-file-browser.tsx:1097): "1 folder · 3 files". */
    fun footerCounts(entries: List<WorkspaceFileEntry>): String {
        val folders = entries.count { it.isDirectory }
        val files = entries.size - folders
        return "${FilesPhrases.folders(folders)} · ${FilesPhrases.files(files)}"
    }

    /** The footer path cut at its START ("…p/work/l0-plain": the web's `direction: rtl` ellipsis): the longest tail that [fits]. */
    fun startEllipsis(path: String, fits: (String) -> Boolean): String {
        if (fits(path)) return path
        var lo = 0
        var hi = path.length
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (fits("…" + path.takeLast(mid))) lo = mid else hi = mid - 1
        }
        return "…" + path.takeLast(lo)
    }

    /** Crumbs shown when collapsed: "…" then the last two (web: more than 2 crumbs and not expanded). */
    fun collapses(crumbCount: Int, expanded: Boolean) = crumbCount > 2 && !expanded

    /** A `toLocaleString()` count: "1,234". */
    fun grouped(n: Int, locale: Locale = I18n.locale(Locale.getDefault())): String = java.text.NumberFormat.getIntegerInstance(locale).format(n)

    /** The preview footer's left note (web 1170-1190 / spec D3-26). */
    fun footerNote(kind: PreviewKind, notUtf8: Boolean, tooLargeToEdit: Boolean): String = when {
        kind != PreviewKind.Text -> tr("Read-only")
        notUtf8 -> tr("View only · not UTF-8")
        tooLargeToEdit -> tr("View only · over 5 MB")
        else -> tr("Preview · UTF-8")
    }
}

