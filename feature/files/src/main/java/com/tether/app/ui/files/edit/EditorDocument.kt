package com.tether.app.ui.files.edit

/**
 * The editor's ONE document: the file as continuous text kept in blocks (see [BlockSplitter]), with offsets in
 * document coordinates, one selection, and ONE undo/redo history. The fields on screen are views of blocks;
 * every edit, selection and history step goes through this class, so a block border is never visible to the
 * user and never reaches the saved text ([text] == the file's text).
 *
 * [eol] is the file's own line ending (`lf`, `crlf`, `mixed`, `none`): user input follows the web's rules
 * (lib/file-edit-model.ts normalizePasted): a CRLF file takes CRLF line breaks, any other takes LF, and a CRLF
 * pair is never torn in two.
 */
class EditorDocument(initial: String, val eol: String = "lf", private val now: () -> Long = System::currentTimeMillis) {
    private val blocks = ArrayList<String>()
    private val ids = ArrayList<Long>()
    private val breaks = ArrayList<Int>()
    private var starts = IntArray(0)
    private var firstLines = IntArray(0)
    private var nextId = 0L

    /** The text the file holds on disk (the last open or save): "Edited" is an exact compare against it. */
    private var baseline: String = initial

    var length = 0
        private set

    /** Bumped on every change to the text, the selection or the cut: the UI re-reads what it shows. */
    var revision = 0
        private set

    /** Bumps only when the text itself changes (an edit, an undo, a redo): what a running find must re-read. */
    var textVersion = 0
        private set

    var anchor = 0
        private set
    var focus = 0
        private set

    private class Step(var offset: Int, var removed: String, var inserted: String, val caretBefore: Int, var at: Long)

    private val undoStack = ArrayList<Step>()
    private val redoStack = ArrayList<Step>()

    init {
        BlockSplitter.split(initial).forEach { addBlock(blocks.size, it) }
        reindex()
    }

    val blockCount: Int get() = blocks.size
    fun blockText(i: Int): String = blocks[i]
    fun blockId(i: Int): Long = ids[i]
    fun blockStart(i: Int): Int = starts[i]

    /** The 0-based line the block's first character is on (a running prefix of the line breaks before it). */
    fun firstLine(i: Int): Int = firstLines[i]

    /** True when the block begins a line (the first block, or the one before ends with a line break): its first row gets a number. */
    fun startsLine(i: Int): Boolean = i == 0 || blocks[i - 1].endsWith('\n')

    val lineCount: Int get() = firstLines.last() + breaks.last() + 1

    fun text(): String {
        val sb = StringBuilder(length)
        blocks.forEach { sb.append(it) }
        return sb.toString()
    }

    /** The blocks as they are now: a cheap copy of the list, joined off the main thread by whoever searches. */
    fun blocksSnapshot(): List<String> = ArrayList(blocks)

    /**
     * The document offset where the 0-based [line] begins (clamped to the last line). The running line counts
     * find the block, then one scan inside it.
     */
    fun lineStartOffset(line: Int): Int {
        val target = line.coerceIn(0, lineCount - 1)
        if (target == 0) return 0
        // The first block whose last line is at or past the target holds the line break that ends line target - 1.
        var lo = 0
        var hi = blocks.size - 1
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (firstLines[mid] + breaks[mid] >= target) hi = mid else lo = mid + 1
        }
        var need = target - firstLines[lo]
        val text = blocks[lo]
        var i = 0
        while (i < text.length) {
            if (text[i] == '\n' && --need == 0) return starts[lo] + i + 1
            i++
        }
        return starts[lo] + text.length
    }

    fun slice(start: Int, end: Int): String {
        if (start >= end) return ""
        val sb = StringBuilder(end - start)
        var i = blockAt(start)
        while (i < blocks.size && starts[i] < end) {
            val b = blocks[i]
            sb.append(b, maxOf(start - starts[i], 0), minOf(end - starts[i], b.length))
            i++
        }
        return sb.toString()
    }

    /** The block holding [offset] (the end of the text belongs to the last block). */
    fun blockAt(offset: Int): Int {
        var lo = 0
        var hi = blocks.size - 1
        while (lo < hi) {
            val mid = (lo + hi + 1) ushr 1
            if (starts[mid] <= offset) lo = mid else hi = mid - 1
        }
        return lo
    }

    /** Where a caret at document [offset] sits in a field: its block and the offset INSIDE that block. */
    fun fieldCaretFor(offset: Int): FieldCaret {
        val o = offset.coerceIn(0, length)
        val b = blockAt(o)
        return FieldCaret(b, o - starts[b])
    }

    /** The 1-based column of [offset] on its line (a line cut into pieces counts across the pieces). */
    fun columnOf(offset: Int): Int {
        val o = offset.coerceIn(0, length)
        val b = blockAt(o)
        val local = o - starts[b]
        val at = if (local == 0) -1 else blocks[b].lastIndexOf('\n', local - 1)
        if (at >= 0) return local - at
        var col = local
        for (k in b - 1 downTo 0) {
            val j = blocks[k].lastIndexOf('\n')
            if (j >= 0) return col + blocks[k].length - 1 - j + 1
            col += blocks[k].length
        }
        return col + 1
    }

    /** True when the text ends with a line break. */
    fun endsWithNewline(): Boolean = blocks.last().endsWith('\n')

    fun lineOf(offset: Int): Int {
        val o = offset.coerceIn(0, length)
        val b = blockAt(o)
        val local = blocks[b]
        var n = firstLines[b]
        for (k in 0 until o - starts[b]) if (local[k] == '\n') n++
        return n
    }

    /** True when the text is not exactly the baseline. No allocation: block-wise region compares. */
    fun isDirty(): Boolean {
        if (length != baseline.length) return true
        for (i in blocks.indices) if (!baseline.regionMatches(starts[i], blocks[i], 0, blocks[i].length)) return true
        return false
    }

    /** The saved text is now what "clean" means (the buffer itself is untouched). */
    fun markSaved() = markSavedAs(text())

    /** [saved] is what reached the disk (the buffer may have moved on while the save was in flight). */
    fun markSavedAs(saved: String) {
        baseline = saved
        revision++
    }

    /** What the disk holds as far as this editor knows (the last open or save). */
    fun baselineText(): String = baseline

    // ---- selection --------------------------------------------------------------------------

    val selStart: Int get() = minOf(anchor, focus)
    val selEnd: Int get() = maxOf(anchor, focus)
    val hasSelection: Boolean get() = anchor != focus

    fun select(anchor: Int, focus: Int) {
        val a = anchor.coerceIn(0, length)
        val f = focus.coerceIn(0, length)
        if (a == this.anchor && f == this.focus) return
        this.anchor = a
        this.focus = f
        revision++
    }

    fun placeCaret(offset: Int) = select(offset, offset)

    fun selectAll() = select(0, length)

    fun selectedText(): String = slice(selStart, selEnd)

    /** The part of the selection inside block [i], in that block's own coordinates, or null. */
    fun selectionInBlock(i: Int): IntRange? {
        if (!hasSelection) return null
        val s = maxOf(selStart, starts[i]) - starts[i]
        val e = minOf(selEnd, starts[i] + blocks[i].length) - starts[i]
        return if (s < e) s until e else null
    }

    /** Cut: the selected text goes back to the caller (the clipboard); the edit is one undo step. */
    fun cut(): String {
        val text = selectedText()
        if (text.isNotEmpty()) userEdit(selStart, selEnd, "")
        return text
    }

    /** Paste: replaces the selection (or inserts at the caret); the caret lands after the pasted text. */
    fun paste(text: String) = userEdit(selStart, selEnd, text)

    // ---- editing ----------------------------------------------------------------------------

    /** An edit as the user makes it: the line-ending rules apply, then it is one history step (typing coalesces). */
    fun userEdit(start: Int, end: Int, insert: String, coalesce: Boolean = false, caretAfter: Int? = null) {
        var s = start.coerceIn(0, length)
        var e = end.coerceIn(s, length)
        val text = normalizeInput(insert)
        if (eol == "crlf") {
            // A CRLF pair is one character to the user: never tear it.
            val insertion = s == e
            if (s > 0 && s < length && charAt(s - 1) == '\r' && charAt(s) == '\n') s -= 1
            if (insertion) e = s
            else if (e < length && charAt(e - 1) == '\r' && charAt(e) == '\n') e += 1
        }
        replace(s, e, text, coalesce, caretAfter)
    }

    /** [text] as the document takes it: a CRLF file gets CRLF breaks, any other LF (the web's normalizePasted). */
    fun normalizeInput(text: String): String {
        if (text.indexOf('\r') < 0 && (eol != "crlf" || text.indexOf('\n') < 0)) return text
        val lf = text.replace("\r\n", "\n").replace('\r', '\n')
        return if (eol == "crlf") lf.replace("\n", "\r\n") else lf
    }

    private fun charAt(offset: Int): Char {
        val b = blockAt(offset)
        return blocks[b][offset - starts[b]]
    }

    /** The raw edit: [start, end) becomes [insert], recorded as (offset, removed text, inserted text). */
    fun replace(start: Int, end: Int, insert: String, coalesce: Boolean = false, caretAfter: Int? = null) {
        val s = start.coerceIn(0, length)
        val e = end.coerceIn(s, length)
        if (s == e && insert.isEmpty()) return
        val removed = slice(s, e)
        val before = focus
        val caret = caretAfter ?: (s + insert.length)
        apply(s, e, insert)
        val t = now()
        val last = undoStack.lastOrNull()
        val merged = coalesce && last != null && t - last.at <= COALESCE_MS && redoStack.isEmpty() && mergeInto(last, s, removed, insert)
        if (merged) last!!.at = t else undoStack += Step(s, removed, insert, before, t)
        if (undoStack.size > MAX_STEPS) undoStack.removeAt(0)
        redoStack.clear()
        anchor = caret.coerceIn(0, length)
        focus = anchor
        revision++
    }

    private fun mergeInto(last: Step, offset: Int, removed: String, inserted: String): Boolean {
        // Typing on: the new text lands right where the last insertion ended, and neither crosses a line break.
        if (removed.isEmpty() && last.removed.isEmpty() && offset == last.offset + last.inserted.length && '\n' !in inserted && '\n' !in last.inserted) {
            last.inserted += inserted
            return true
        }
        // Backspacing on: the new removal ends where the last one began.
        if (inserted.isEmpty() && last.inserted.isEmpty() && offset + removed.length == last.offset && '\n' !in removed && '\n' !in last.removed) {
            last.offset = offset
            last.removed = removed + last.removed
            return true
        }
        return false
    }

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun undo(): Boolean {
        val step = undoStack.removeLastOrNull() ?: return false
        apply(step.offset, step.offset + step.inserted.length, step.removed)
        redoStack += step
        anchor = (step.offset + step.removed.length).coerceIn(0, length)
        focus = anchor
        revision++
        return true
    }

    fun redo(): Boolean {
        val step = redoStack.removeLastOrNull() ?: return false
        apply(step.offset, step.offset + step.removed.length, step.inserted)
        undoStack += step
        anchor = (step.offset + step.inserted.length).coerceIn(0, length)
        focus = anchor
        revision++
        return true
    }

    // ---- blocks -----------------------------------------------------------------------------

    private fun addBlock(at: Int, text: String) {
        blocks.add(at, text)
        ids.add(at, nextId++)
        breaks.add(at, text.count { it == '\n' })
    }

    /** Rewrites [start, end) in the blocks it touches, then re-cuts those blocks (a block past twice its size, or empty, is re-cut). */
    private fun apply(start: Int, end: Int, insert: String) {
        val bi = blockAt(start)
        // The end of a range that stops at a block border belongs to the block before it, so a deletion never touches the next block.
        val bj = if (end > start) blockAt(end - 1) else bi
        val sb = StringBuilder()
        for (k in bi..bj) sb.append(blocks[k])
        val base = starts[bi]
        sb.replace(start - base, end - base, insert)
        val merged = sb.toString()
        val oldId = ids[bi]
        for (k in bj downTo bi) {
            blocks.removeAt(k)
            ids.removeAt(k)
            breaks.removeAt(k)
        }
        val pieces = if (merged.length <= BlockSplitter.TARGET * 2) listOf(merged) else BlockSplitter.split(merged)
        pieces.forEachIndexed { n, p ->
            blocks.add(bi + n, p)
            ids.add(bi + n, if (n == 0) oldId else nextId++)
            breaks.add(bi + n, p.count { it == '\n' })
        }
        // An emptied block is dropped, but the document always keeps one block.
        if (blocks.size > 1) {
            val empty = blocks.indices.filter { blocks[it].isEmpty() }.asReversed()
            for (k in empty) if (blocks.size > 1) {
                blocks.removeAt(k)
                ids.removeAt(k)
                breaks.removeAt(k)
            }
        }
        textVersion++
        reindex()
    }

    private fun reindex() {
        starts = IntArray(blocks.size)
        firstLines = IntArray(blocks.size)
        var pos = 0
        var line = 0
        for (i in blocks.indices) {
            starts[i] = pos
            firstLines[i] = line
            pos += blocks[i].length
            line += breaks[i]
        }
        length = pos
        anchor = anchor.coerceAtMost(length)
        focus = focus.coerceAtMost(length)
    }

    companion object {
        const val COALESCE_MS = 1000L

        /** The history keeps at least 100 steps (the spec's floor); this is the cap. */
        const val MAX_STEPS = 1000
    }
}

/** A caret in a field: block [block], [inBlock] characters into that block's text. */
data class FieldCaret(val block: Int, val inBlock: Int)

/**
 * What one block's field reports after the user typed: the block's new text and its own selection. The document
 * finds the change (common prefix and suffix against the block's old text) and applies it in document coordinates;
 * the caret the field reports is kept, in-block offset and all.
 */
fun EditorDocument.applyFieldEdit(block: Int, newText: String, selStart: Int, selEnd: Int, coalesce: Boolean = true) {
    val old = blockText(block)
    val base = blockStart(block)
    if (old != newText) {
        var p = 0
        val max = minOf(old.length, newText.length)
        while (p < max && old[p] == newText[p]) p++
        var q = 0
        while (q < max - p && old[old.length - 1 - q] == newText[newText.length - 1 - q]) q++
        val inserted = newText.substring(p, newText.length - q)
        val before = length
        userEdit(base + p, base + old.length - q, inserted, coalesce, caretAfter = base + selEnd)
        // A line-ending rule changed the inserted text: the caret the field reported no longer fits, the edit's own stands.
        val plain = length - before == newText.length - old.length
        if (plain) select(base + selStart, base + selEnd)
    } else {
        select(base + selStart, base + selEnd)
    }
}
