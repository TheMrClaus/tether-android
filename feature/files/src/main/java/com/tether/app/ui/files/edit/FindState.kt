package com.tether.app.ui.files.edit

import com.tether.app.protocol.i18n.I18n
import com.tether.app.ui.files.FilesPhrases
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tether.app.protocol.i18n.tr
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Find and replace over the editor's one document (spec 3.3.1). The search runs on [work], never on the main
 * thread, over the text joined from the blocks, so a match may cross a block or piece join; the count streams
 * in and stops at [DocumentSearch.CAP]. The current match is the document's selection. Replace and Replace all
 * are each one step in the document's single undo history.
 */
class FindState(
    private val doc: () -> EditorDocument?,
    private val scope: CoroutineScope,
    private val work: CoroutineDispatcher = Dispatchers.Default,
    /** The screen should redraw (text or selection changed). */
    private val changed: () -> Unit = {},
    /** Put the caret (and focus) back in the text, at the document's selection. */
    private val returnToText: () -> Unit = {},
) {
    var isOpen by mutableStateOf(false)
        private set
    var options by mutableStateOf(FindOptions(""))
        private set
    var replacement by mutableStateOf("")
        private set
    var replaceOpen by mutableStateOf(false)
        private set

    /** The pattern does not compile (Regex on): the field says `Not a valid pattern`. */
    var invalid by mutableStateOf(false)
        private set

    /** The matches found so far; streams in while [searching]. */
    var matches by mutableStateOf(MatchList.Empty)
        private set

    /** The index of the current match in [matches], or -1. */
    var current by mutableIntStateOf(-1)
        private set

    /** A paused regex search: the share of the text it covered, else -1. */
    var pausedPercent by mutableIntStateOf(-1)
        private set

    /** Counts requests to show the current match; [jumpOffset] is where. */
    var jumpSeq by mutableIntStateOf(0)
        private set
    var jumpOffset by mutableIntStateOf(0)
        private set

    private var control: SearchControl? = null
    private var producer: Job? = null
    private var consumer: Job? = null
    private var selectFrom: Int? = null
    private var seenDoc: EditorDocument? = null
    private var seenVersion = -1

    val searching: Boolean get() = isOpen && options.query.isNotEmpty() && !invalid && !matches.complete

    /** The count row: `3 of …` while it streams, `3 of 1,204`, `3 of 10,000+`, `No matches`. */
    val countText: String get() = if (options.query.isEmpty() || invalid) "" else countLabel(matches, current)

    fun open() {
        val d = doc() ?: return
        isOpen = true
        if (d.hasSelection && d.selEnd - d.selStart <= 200) {
            val picked = d.selectedText()
            if ('\n' !in picked) options = options.copy(query = picked)
        }
        restart(select = d.selStart)
    }

    /** Close find: the caret goes back to the current match (the selection it holds), in the text. */
    fun close() {
        if (!isOpen) return
        cancelSearch()
        isOpen = false
        matches = MatchList.Empty
        current = -1
        pausedPercent = -1
        invalid = false
        returnToText()
    }

    fun setQuery(q: String) { options = options.copy(query = q); restart(select = doc()?.selStart) }
    fun toggleMatchCase() { options = options.copy(matchCase = !options.matchCase); restart(select = doc()?.selStart) }
    fun toggleWholeWord() { options = options.copy(wholeWord = !options.wholeWord); restart(select = doc()?.selStart) }
    fun toggleRegex() { options = options.copy(regex = !options.regex); restart(select = doc()?.selStart) }
    fun enterReplacement(r: String) { replacement = r }
    fun toggleReplace() { replaceOpen = !replaceOpen }

    /** A regex search the user lets run on: no further pause. */
    fun keepSearching() {
        pausedPercent = -1
        control?.resume()
    }

    private fun cancelSearch() {
        control?.cancel()
        producer?.cancel()
        consumer?.cancel()
        control = null
    }

    /** Search again (the query, a toggle or the text changed). [select]: where the first match to select must start at or after; null leaves the selection alone. */
    private fun restart(select: Int?) {
        cancelSearch()
        val d = doc()
        seenDoc = d
        seenVersion = d?.textVersion ?: -1
        matches = MatchList.Empty
        current = -1
        pausedPercent = -1
        selectFrom = select
        val o = options
        if (d == null || o.query.isEmpty()) { invalid = false; matches = MatchList.Done; return }
        val compiled = DocumentSearch.compile(o)
        invalid = compiled is DocumentSearch.Compiled.Invalid
        if (invalid) { matches = MatchList.Done; return }
        val ctl = SearchControl()
        control = ctl
        val events = Channel<Any>(Channel.CONFLATED)
        ctl.onPaused = { events.trySend(it) }
        val blocks = d.blocksSnapshot()
        producer = scope.launch(work) {
            try {
                val sb = StringBuilder()
                blocks.forEach { sb.append(it) }
                DocumentSearch.search(sb.toString(), o, ctl) { events.trySend(it) }
            } catch (_: kotlin.coroutines.cancellation.CancellationException) {
                // A newer search, or find closed.
            } finally {
                events.close()
            }
        }
        consumer = scope.launch {
            for (e in events) when (e) {
                is MatchList -> arrived(e)
                is Int -> pausedPercent = e
            }
        }
    }

    private fun arrived(list: MatchList) {
        val d = doc() ?: return
        matches = list
        pausedPercent = -1
        val from = selectFrom
        if (from != null) {
            val at = list.firstAtOrAfter(from)
            when {
                at >= 0 -> { selectFrom = null; choose(at) }
                list.complete -> { selectFrom = null; if (list.count > 0) choose(0) }
            }
        } else {
            current = list.firstAtOrAfter(d.selStart)
        }
    }

    private fun choose(index: Int) {
        val d = doc() ?: return
        val m = matches
        if (index !in 0 until m.count) return
        current = index
        d.select(m.starts[index], m.ends[index])
        jumpOffset = m.starts[index]
        jumpSeq++
        changed()
    }

    private fun currentIsSelected(d: EditorDocument): Boolean {
        val m = matches
        return current in 0 until m.count && d.selStart == m.starts[current] && d.selEnd == m.ends[current]
    }

    /** Mod-g / F3 (Shift: previous): CodeMirror's findNext runs the search, and opens the panel when there is none yet. */
    fun nextOrOpen(backwards: Boolean) {
        if (!isOpen) { open(); return }
        if (backwards) previous() else next()
    }

    fun next() {
        val d = doc() ?: return
        val m = matches
        if (m.count == 0) return
        val at = if (currentIsSelected(d)) current + 1 else m.firstAtOrAfter(d.selStart)
        choose(if (at < 0 || at >= m.count) (if (m.complete) 0 else m.count - 1) else at)
    }

    fun previous() {
        val d = doc() ?: return
        val m = matches
        if (m.count == 0) return
        val at = if (currentIsSelected(d)) current - 1 else m.lastBefore(d.selStart)
        choose(if (at < 0) (if (m.complete) m.count - 1 else 0) else at)
    }

    /** Replace the current match (when none is selected yet, the next one is selected first); one undo step. */
    fun replaceOne() {
        val d = doc() ?: return
        if (invalid || options.query.isEmpty()) return
        if (!currentIsSelected(d)) { next(); return }
        val m = matches
        val s = m.starts[current]
        val e = m.ends[current]
        val needText = options.regex && (replacement.indexOf('$') >= 0 || replacement.indexOf('\\') >= 0)
        val text = if (needText) d.text() else ""
        val rep = d.normalizeInput(DocumentSearch.expand(text, s, e, options, replacement))
        d.replace(s, e, rep)
        // The next match after what was written is selected once the search of the new text arrives.
        restart(select = s + rep.length)
        changed()
    }

    /** Replace every match in the text as ONE undo step (the whole text is searched, no 10,000 cap). */
    fun replaceAll() {
        val d = doc() ?: return
        if (invalid || options.query.isEmpty()) return
        val o = options
        val rep = replacement
        val version = d.textVersion
        val blocks = d.blocksSnapshot()
        scope.launch {
            val result = withContext(work) {
                val sb = StringBuilder()
                blocks.forEach { sb.append(it) }
                DocumentSearch.replaceAll(sb.toString(), o, rep, normalize = d::normalizeInput)
            } ?: return@launch
            if (d.textVersion != version) return@launch
            d.replace(result.start, result.end, result.inserted, caretAfter = result.start + result.inserted.length)
            restart(select = null)
            changed()
        }
    }

    /** The screen calls this after any change: a changed text (typing, undo, a reload) is searched again. */
    fun documentChanged() {
        if (!isOpen) return
        val d = doc()
        if (d !== seenDoc || d?.textVersion != seenVersion) restart(select = null)
    }

    companion object {
        fun countLabel(m: MatchList, current: Int): String {
            val total = String.format(I18n.locale(Locale.US), "%,d", m.count) + if (m.capped) "+" else ""
            if (!m.complete) return if (current >= 0) tr("{current} of …", "current" to current + 1) else "…"
            if (m.count == 0) return tr("No matches")
            return if (current >= 0) tr("{current} of {total}", "current" to current + 1, "total" to total) else FilesPhrases.matches(m.count, total)
        }
    }
}
