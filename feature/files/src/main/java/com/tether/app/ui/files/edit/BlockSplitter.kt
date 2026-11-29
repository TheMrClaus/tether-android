package com.tether.app.ui.files.edit

/**
 * Cuts a document into blocks of about [TARGET] characters for the editor's lazy list. A block is an
 * implementation unit only: the blocks, concatenated, are the text byte for byte (line breaks stay in the
 * block they end), so nothing about a cut ever reaches the saved file.
 *
 * Blocks end at line ends where they can. A line longer than a block becomes consecutive pieces (a soft
 * wrap's look): a piece ends after the last space or punctuation in its final [TAIL] characters when there
 * is one, so the join reads like a word wrap.
 */
object BlockSplitter {
    const val TARGET = 4000
    const val TAIL = 200
    private const val BREAKS = " \t,;:.)]}-/"

    fun split(text: String, target: Int = TARGET): List<String> {
        if (text.isEmpty()) return listOf("")
        val out = ArrayList<String>()
        var cur = 0
        var pos = 0
        while (pos < text.length) {
            val nl = text.indexOf('\n', pos)
            val lineEnd = if (nl < 0) text.length else nl + 1
            if (lineEnd - pos > target) {
                if (pos > cur) out += text.substring(cur, pos)
                var p = pos
                while (lineEnd - p > target) {
                    val cut = pieceCut(text, p, p + target)
                    out += text.substring(p, cut)
                    p = cut
                }
                cur = p
            } else if (lineEnd - cur > target) {
                if (pos > cur) out += text.substring(cur, pos)
                cur = pos
            }
            pos = lineEnd
        }
        if (cur < text.length) out += text.substring(cur)
        return out
    }

    /** Where the piece that starts at [from] and may reach [hardEnd] stops. */
    private fun pieceCut(text: String, from: Int, hardEnd: Int): Int {
        var cut = hardEnd
        for (i in hardEnd - 1 downTo maxOf(from + 1, hardEnd - TAIL)) {
            if (BREAKS.indexOf(text[i]) >= 0) {
                cut = i + 1
                break
            }
        }
        // Never between the two halves of a surrogate pair or of a CRLF.
        if (cut < text.length && cut - 1 > from) {
            if (text[cut - 1].isHighSurrogate() && text[cut].isLowSurrogate()) cut -= 1
            else if (text[cut - 1] == '\r' && text[cut] == '\n') cut -= 1
        }
        return cut
    }
}
