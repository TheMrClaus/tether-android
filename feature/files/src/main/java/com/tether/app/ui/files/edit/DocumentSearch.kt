package com.tether.app.ui.files.edit

import java.util.concurrent.locks.ReentrantLock
import java.util.regex.Matcher
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException
import kotlin.concurrent.withLock
import kotlin.coroutines.cancellation.CancellationException

/** What the find bar asks for: the query and the three toggles (Match case, Whole word, Regex). */
data class FindOptions(
    val query: String,
    val matchCase: Boolean = false,
    val wholeWord: Boolean = false,
    val regex: Boolean = false,
)

/** The matches found so far, in document order, as start and end offsets (document coordinates). */
class MatchList(val starts: IntArray, val ends: IntArray, val count: Int, val complete: Boolean, val capped: Boolean) {
    /** The index of the first match that starts at or after [offset], or -1. */
    fun firstAtOrAfter(offset: Int): Int {
        var lo = 0
        var hi = count
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (starts[mid] < offset) lo = mid + 1 else hi = mid
        }
        return if (lo < count) lo else -1
    }

    /** The index of the last match that starts before [offset], or -1. */
    fun lastBefore(offset: Int): Int {
        val at = firstAtOrAfter(offset)
        val idx = if (at < 0) count - 1 else at - 1
        return idx
    }

    /** The index of the first match that ends after [offset] (so one that spans it counts), or [count] when none. */
    fun firstEndingAfter(offset: Int): Int {
        var lo = 0
        var hi = count
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (ends[mid] <= offset) lo = mid + 1 else hi = mid
        }
        return lo
    }

    companion object {
        val Empty = MatchList(IntArray(0), IntArray(0), 0, complete = false, capped = false)
        val Done = MatchList(IntArray(0), IntArray(0), 0, complete = true, capped = false)
    }
}

/**
 * Lets the screen cancel a search, and lets the user decide about a regex search that runs long: past
 * [DocumentSearch.PAUSE_AFTER_MS] a regex search stops and waits ([pausedPercent] says how far it got) until
 * [resume] (no further limit) or [cancel]. A plain-text search never pauses.
 */
class SearchControl(private val nowMs: () -> Long = System::currentTimeMillis) {
    private val lock = ReentrantLock()
    private val changed = lock.newCondition()

    @Volatile var cancelled = false
        private set

    /** The share of the text a paused regex search has covered, 0..100, or -1 while it runs. */
    @Volatile var pausedPercent = -1
        private set

    @Volatile private var resumed = false
    private var startedAt = 0L

    /** Told (from the search's thread) when a regex search pauses, with the share covered so far. */
    @Volatile var onPaused: ((Int) -> Unit)? = null

    internal fun start() { startedAt = nowMs() }

    fun cancel() = lock.withLock {
        cancelled = true
        changed.signalAll()
    }

    fun resume() = lock.withLock {
        resumed = true
        pausedPercent = -1
        changed.signalAll()
    }

    /** Called from inside a regex match every few thousand characters. */
    internal fun checkpoint(position: Int, length: Int, allowPause: Boolean) {
        if (cancelled) throw CancellationException("search cancelled")
        if (!allowPause || resumed || nowMs() - startedAt < DocumentSearch.PAUSE_AFTER_MS) return
        lock.withLock {
            if (resumed || cancelled) return@withLock
            pausedPercent = if (length <= 0) 0 else (position.toLong() * 100 / length).toInt().coerceIn(0, 100)
            onPaused?.invoke(pausedPercent)
            while (!resumed && !cancelled) changed.await()
        }
        if (cancelled) throw CancellationException("search cancelled")
    }
}

/**
 * Find over the document text itself (not per block), so a match may span a block or piece join. Pure and
 * synchronous: the caller runs it off the main thread and reads the stream through [onBatch].
 */
object DocumentSearch {
    /** The count stops here and reads `10,000+`. */
    const val CAP = 10_000
    const val PAUSE_AFTER_MS = 2_000L
    private const val BATCH = 256

    sealed interface Compiled {
        data class Valid(val pattern: Pattern?) : Compiled
        data object Invalid : Compiled
    }

    /** Regex mode compiles here, so an invalid pattern is known at once; plain text needs no pattern. */
    fun compile(o: FindOptions): Compiled {
        if (!o.regex) return Compiled.Valid(null)
        return try {
            val flags = Pattern.MULTILINE or (if (o.matchCase) 0 else Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE)
            Compiled.Valid(Pattern.compile(o.query, flags))
        } catch (_: PatternSyntaxException) {
            Compiled.Invalid
        }
    }

    private fun isWordChar(c: Char) = c.isLetterOrDigit() || c == '_'

    private fun wholeWordAt(text: CharSequence, start: Int, end: Int): Boolean {
        if (start > 0 && isWordChar(text[start - 1]) && start < text.length && isWordChar(text[start])) return false
        if (end < text.length && end > 0 && isWordChar(text[end]) && isWordChar(text[end - 1])) return false
        return true
    }

    /**
     * Finds every match of [o] in [text], at most [limit]. [onBatch] sees the matches so far every few hundred
     * finds and once more at the end (`complete`); [limit] reached sets `capped`.
     */
    fun search(
        text: String,
        o: FindOptions,
        control: SearchControl = SearchControl(),
        limit: Int = CAP,
        allowPause: Boolean = true,
        onBatch: (MatchList) -> Unit = {},
    ): MatchList {
        control.start()
        var starts = IntArray(64)
        var ends = IntArray(64)
        var n = 0
        var capped = false
        fun add(s: Int, e: Int): Boolean {
            if (n == starts.size) { starts = starts.copyOf(n * 2); ends = ends.copyOf(n * 2) }
            starts[n] = s
            ends[n] = e
            n++
            if (n % BATCH == 0) onBatch(MatchList(starts.copyOf(n), ends.copyOf(n), n, complete = false, capped = false))
            return n >= limit
        }
        if (o.query.isNotEmpty()) {
            val compiled = compile(o)
            if (compiled is Compiled.Valid && compiled.pattern == null) {
                var from = 0
                while (from <= text.length - o.query.length) {
                    if (control.cancelled) throw CancellationException("search cancelled")
                    val at = text.indexOf(o.query, from, ignoreCase = !o.matchCase)
                    if (at < 0) break
                    val end = at + o.query.length
                    from = end
                    if (o.wholeWord && !wholeWordAt(text, at, end)) { from = at + 1; continue }
                    if (add(at, end)) { capped = true; break }
                }
            } else if (compiled is Compiled.Valid) {
                val guarded = GuardedText(text, control, allowPause)
                val m: Matcher = compiled.pattern!!.matcher(guarded)
                var from = 0
                while (from <= text.length && m.find(from)) {
                    val s = m.start()
                    val e = m.end()
                    if (e == s) { from = e + 1; continue }
                    from = e
                    if (o.wholeWord && !wholeWordAt(text, s, e)) { from = s + 1; continue }
                    if (add(s, e)) { capped = true; break }
                }
            }
        }
        val done = MatchList(starts.copyOf(n), ends.copyOf(n), n, complete = true, capped = capped)
        onBatch(done)
        return done
    }

    /** What replacing the match [start, end) with [replacement] writes: in regex mode `$1`, `$&`, `\n`, `\t` and `\\` are read. */
    fun expand(text: String, start: Int, end: Int, o: FindOptions, replacement: String): String {
        if (!o.regex || (replacement.indexOf('$') < 0 && replacement.indexOf('\\') < 0)) return replacement
        val compiled = compile(o) as? Compiled.Valid ?: return replacement
        val pattern = compiled.pattern ?: return replacement
        val m = pattern.matcher(text).region(start, text.length).useTransparentBounds(true).useAnchoringBounds(false)
        val groups = if (m.lookingAt() && m.end() == end) m else null
        val sb = StringBuilder()
        var i = 0
        while (i < replacement.length) {
            val c = replacement[i]
            val next = replacement.getOrNull(i + 1)
            when {
                c == '$' && next == '&' -> { sb.append(text, start, end); i += 2 }
                c == '$' && next == '$' -> { sb.append('$'); i += 2 }
                c == '$' && next != null && next.isDigit() -> {
                    val g = next - '0'
                    if (groups != null && g <= groups.groupCount()) sb.append(groups.group(g) ?: "")
                    i += 2
                }
                c == '\\' && next == 'n' -> { sb.append('\n'); i += 2 }
                c == '\\' && next == 't' -> { sb.append('\t'); i += 2 }
                c == '\\' && next == '\\' -> { sb.append('\\'); i += 2 }
                else -> { sb.append(c); i++ }
            }
        }
        return sb.toString()
    }

    /** The text with every match of [o] replaced, plus the span it changed; no cap, no pause. Null when nothing matches. */
    fun replaceAll(
        text: String,
        o: FindOptions,
        replacement: String,
        control: SearchControl = SearchControl(),
        normalize: (String) -> String = { it },
    ): ReplaceAll? {
        val all = search(text, o, control, limit = Int.MAX_VALUE, allowPause = false)
        if (all.count == 0) return null
        val first = all.starts[0]
        val last = all.ends[all.count - 1]
        val sb = StringBuilder(last - first)
        var pos = first
        for (i in 0 until all.count) {
            if (control.cancelled) throw CancellationException("search cancelled")
            sb.append(text, pos, all.starts[i])
            sb.append(normalize(expand(text, all.starts[i], all.ends[i], o, replacement)))
            pos = all.ends[i]
        }
        return ReplaceAll(first, last, sb.toString(), all.count)
    }

    class ReplaceAll(val start: Int, val end: Int, val inserted: String, val count: Int)

    /** A CharSequence that lets a running regex be cancelled or paused (checked every few thousand reads). */
    private class GuardedText(private val text: String, private val control: SearchControl, private val allowPause: Boolean) : CharSequence {
        private var reads = 0
        override val length: Int get() = text.length
        override fun get(index: Int): Char {
            if (++reads and 0xFFF == 0) control.checkpoint(index, text.length, allowPause)
            return text[index]
        }
        override fun subSequence(startIndex: Int, endIndex: Int): CharSequence = text.subSequence(startIndex, endIndex)
        override fun toString(): String = text
    }
}
