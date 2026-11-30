package com.tether.app.ui.files.edit

/** One row of the comparison: a plain line, a disk line (`disk −`), a line of yours (`yours +`) or a fold. */
sealed interface CompareRow {
    data class Ctx(val a: Int, val b: Int, val text: String) : CompareRow
    data class Del(val a: Int, val text: String) : CompareRow
    data class Add(val b: Int, val text: String) : CompareRow
    data class More(val count: Int) : CompareRow
}

data class Comparison(val rows: List<CompareRow>, val changedLines: Int, val identical: Boolean)

/**
 * The file on disk against the buffer, as the web shows it on a conflict (lib/file-edit-compare.ts): a line
 * diff, runs of more than [FOLD_OVER] unchanged lines folded to [CONTEXT] lines of context, and the changed
 * count of each hunk as the larger of its two sides. Lines keep their terminator when compared, so a missing
 * final newline is a change; the rows show them without it.
 */
object FileCompare {
    const val FOLD_OVER = 6
    const val CONTEXT = 3

    /** A line diff past this many differences is shown as one changed block (the cost grows with its square). */
    private const val MAX_DIFFERENCES = 1000

    private class Hunk(val fromA: Int, val toA: Int, val fromB: Int, val toB: Int)

    private fun linesOf(s: String): List<String> {
        val out = ArrayList<String>()
        var pos = 0
        while (pos < s.length) {
            val nl = s.indexOf('\n', pos)
            val end = if (nl < 0) s.length else nl + 1
            out += s.substring(pos, end)
            pos = end
        }
        return out
    }

    private fun shown(line: String): String = line.removeSuffix("\n").removeSuffix("\r")

    fun compare(disk: String, yours: String): Comparison {
        val a = linesOf(disk)
        val b = linesOf(yours)
        val hunks = if (disk == yours) emptyList() else hunks(a, b)
        val rows = ArrayList<CompareRow>()
        var changed = 0
        var posA = 0
        var nextA = 1
        var nextB = 1
        fun pushContext(from: Int, to: Int) {
            val n = to - from
            if (n <= 0) return
            val edgeFirst = posA == 0
            if (n > FOLD_OVER) {
                val head = if (edgeFirst) 0 else CONTEXT
                val tail = CONTEXT
                for (i in 0 until head) rows += CompareRow.Ctx(nextA + i, nextB + i, shown(a[from + i]))
                rows += CompareRow.More(n - head - tail)
                for (i in n - tail until n) rows += CompareRow.Ctx(nextA + i, nextB + i, shown(a[from + i]))
            } else {
                for (i in 0 until n) rows += CompareRow.Ctx(nextA + i, nextB + i, shown(a[from + i]))
            }
            nextA += n
            nextB += n
        }
        for (h in hunks) {
            pushContext(posA, h.fromA)
            val del = h.toA - h.fromA
            val add = h.toB - h.fromB
            for (i in 0 until del) rows += CompareRow.Del(nextA + i, shown(a[h.fromA + i]))
            for (i in 0 until add) rows += CompareRow.Add(nextB + i, shown(b[h.fromB + i]))
            nextA += del
            nextB += add
            changed += maxOf(del, add)
            posA = h.toA
        }
        // After the last hunk: the first lines of context, then a fold.
        val tail = a.size - posA
        if (tail > FOLD_OVER) {
            for (i in 0 until CONTEXT) rows += CompareRow.Ctx(nextA + i, nextB + i, shown(a[posA + i]))
            rows += CompareRow.More(tail - CONTEXT)
        } else {
            for (i in 0 until tail) rows += CompareRow.Ctx(nextA + i, nextB + i, shown(a[posA + i]))
        }
        return Comparison(rows, changed, identical = hunks.isEmpty())
    }

    private fun hunks(a: List<String>, b: List<String>): List<Hunk> {
        var pre = 0
        while (pre < a.size && pre < b.size && a[pre] == b[pre]) pre++
        var suf = 0
        while (suf < a.size - pre && suf < b.size - pre && a[a.size - 1 - suf] == b[b.size - 1 - suf]) suf++
        val keepA = BooleanArray(a.size)
        val keepB = BooleanArray(b.size)
        for (i in 0 until pre) { keepA[i] = true; keepB[i] = true }
        for (i in 0 until suf) { keepA[a.size - 1 - i] = true; keepB[b.size - 1 - i] = true }
        val ids = HashMap<String, Int>()
        fun idOf(s: String) = ids.getOrPut(s) { ids.size }
        val ma = IntArray(a.size - pre - suf) { idOf(a[pre + it]) }
        val mb = IntArray(b.size - pre - suf) { idOf(b[pre + it]) }
        if (ma.isNotEmpty() && mb.isNotEmpty()) myers(ma, mb, keepA, keepB, pre, pre)
        val out = ArrayList<Hunk>()
        var i = 0
        var j = 0
        while (i < a.size || j < b.size) {
            if (i < a.size && j < b.size && keepA[i] && keepB[j]) { i++; j++; continue }
            val fromA = i
            val fromB = j
            while (i < a.size && !keepA[i]) i++
            while (j < b.size && !keepB[j]) j++
            out += Hunk(fromA, i, fromB, j)
        }
        return out
    }

    /** Marks the lines both sides share (the longest common subsequence) in [keepA] / [keepB], offset by [aOff] / [bOff]. */
    private fun myers(a: IntArray, b: IntArray, keepA: BooleanArray, keepB: BooleanArray, aOff: Int, bOff: Int) {
        val n = a.size
        val m = b.size
        val max = minOf(n + m, MAX_DIFFERENCES)
        val off = max + 1
        val v = IntArray(2 * max + 3)
        val trace = ArrayList<IntArray>()
        for (d in 0..max) {
            trace += v.copyOf()
            var k = -d
            while (k <= d) {
                var x = if (k == -d || (k != d && v[off + k - 1] < v[off + k + 1])) v[off + k + 1] else v[off + k - 1] + 1
                var y = x - k
                while (x < n && y < m && a[x] == b[y]) { x++; y++ }
                v[off + k] = x
                if (x >= n && y >= m) {
                    backtrack(trace, d, n, m, off, keepA, keepB, aOff, bOff)
                    return
                }
                k += 2
            }
        }
        // Too different to line up cheaply: the middle stays one changed block.
    }

    private fun backtrack(trace: List<IntArray>, last: Int, n: Int, m: Int, off: Int, keepA: BooleanArray, keepB: BooleanArray, aOff: Int, bOff: Int) {
        var x = n
        var y = m
        for (d in last downTo 1) {
            val v = trace[d]
            val k = x - y
            val prevK = if (k == -d || (k != d && v[off + k - 1] < v[off + k + 1])) k + 1 else k - 1
            val prevX = v[off + prevK]
            val prevY = prevX - prevK
            while (x > prevX && y > prevY) {
                x--; y--
                keepA[aOff + x] = true
                keepB[bOff + y] = true
            }
            x = prevX
            y = prevY
        }
        while (x > 0 && y > 0) {
            x--; y--
            keepA[aOff + x] = true
            keepB[bOff + y] = true
        }
    }
}
