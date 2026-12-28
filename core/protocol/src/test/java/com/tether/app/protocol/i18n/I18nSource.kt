package com.tether.app.protocol.i18n

/*
 * Kotlin, as far as I18nGuardTest needs it: comments, chars, strings and their ${} code, and which
 * token ranges run when called. tools/i18n/check_extraction.py mirrors this; change both together.
 */

internal enum class Kind { ID, STR, CHR, PUNCT }

/** A piece of a string: literal text (raw, escapes kept) or the code of an interpolation. */
internal class Part(val text: String?, val code: List<Token>?)

internal class Token(
    val kind: Kind,
    val value: String,
    val line: Int,
    val newline: Boolean,
    val parts: List<Part> = emptyList(),
)

private val OPERATORS = setOf("?.", "?:", "::", "->", "==", "!=", "&&", "||", "+=", "-=", "++", "--", "..")

private class Lexer(private val src: String) {
    private var pos = 0
    private var line = 1

    fun tokens(inTemplate: Boolean): List<Token> {
        val out = ArrayList<Token>()
        var depth = 0
        var newline = false
        while (pos < src.length) {
            val c = src[pos]
            if (c == '\n') {
                line++
                pos++
                newline = true
                continue
            }
            if (c.isWhitespace()) {
                pos++
                continue
            }
            if (src.startsWith("//", pos)) {
                val end = src.indexOf('\n', pos)
                pos = if (end < 0) src.length else end
                continue
            }
            if (src.startsWith("/*", pos)) {
                blockComment()
                continue
            }
            when {
                c == '"' -> out.add(string(newline))
                c == '\'' -> {
                    val start = pos
                    pos++
                    while (pos < src.length && src[pos] != '\'') pos += if (src[pos] == '\\') 2 else 1
                    pos++
                    out.add(Token(Kind.CHR, src.substring(start, pos), line, newline))
                }
                c == '`' -> {
                    val end = src.indexOf('`', pos + 1)
                    out.add(Token(Kind.ID, src.substring(pos + 1, end), line, newline))
                    pos = end + 1
                }
                c.isLetterOrDigit() || c == '_' -> {
                    val start = pos
                    while (pos < src.length && (src[pos].isLetterOrDigit() || src[pos] == '_')) pos++
                    out.add(Token(Kind.ID, src.substring(start, pos), line, newline))
                }
                else -> {
                    val two = src.substring(pos, minOf(pos + 2, src.length))
                    val op = if (two in OPERATORS) two else c.toString()
                    if (inTemplate) {
                        if (op == "{") {
                            depth++
                        } else if (op == "}") {
                            if (depth == 0) {
                                pos++
                                return out
                            }
                            depth--
                        }
                    }
                    pos += op.length
                    out.add(Token(Kind.PUNCT, op, line, newline))
                }
            }
            newline = false
        }
        return out
    }

    private fun blockComment() {
        var depth = 0
        while (pos < src.length) {
            if (src.startsWith("/*", pos)) {
                depth++
                pos += 2
            } else if (src.startsWith("*/", pos)) {
                depth--
                pos += 2
                if (depth == 0) return
            } else {
                if (src[pos] == '\n') line++
                pos++
            }
        }
    }

    private fun string(newline: Boolean): Token {
        val first = line
        val triple = src.startsWith("\"\"\"", pos)
        pos += if (triple) 3 else 1
        val start = pos
        var text = pos
        val parts = ArrayList<Part>()
        fun flush(end: Int) {
            if (end > text) parts.add(Part(src.substring(text, end), null))
        }
        while (pos < src.length) {
            val c = src[pos]
            if (triple && src.startsWith("\"\"\"", pos) && !src.startsWith("\"\"\"\"", pos)) break
            if (!triple && c == '"') break
            if (!triple && c == '\\') {
                pos += 2
                continue
            }
            if (c == '$' && src.startsWith("\${", pos)) {
                flush(pos)
                pos += 2
                parts.add(Part(null, tokens(true)))
                text = pos
                continue
            }
            if (c == '$' && pos + 1 < src.length && (src[pos + 1].isLetter() || src[pos + 1] == '_')) {
                flush(pos)
                pos++
                val name = pos
                while (pos < src.length && (src[pos].isLetterOrDigit() || src[pos] == '_')) pos++
                parts.add(Part(null, listOf(Token(Kind.ID, src.substring(name, pos), line, false))))
                text = pos
                continue
            }
            if (c == '\n') line++
            pos++
        }
        flush(pos)
        val raw = src.substring(start, minOf(pos, src.length))
        pos += if (triple) 3 else 1
        return Token(Kind.STR, raw, first, newline, parts)
    }
}

internal fun lex(src: String): List<Token> = Lexer(src).tokens(false)

/** A template used as a table key: one `tr` text, or a `trn` pair. */
internal sealed interface UsedKey {
    data class Text(val en: String, val ctx: String?) : UsedKey

    data class Plural(val one: String, val other: String, val ctx: String?) : UsedKey
}

internal class Scan {
    /** Prose literals outside `tr` / `trn`, in allow-file form, with their line. */
    val loose = ArrayList<Pair<String, Int>>()

    /** Rule (b) breaks, with their line. */
    val problems = ArrayList<Pair<String, Int>>()
    val keys = HashSet<UsedKey>()
}

internal fun scanSource(src: String): Scan = Scan().also { scan(lex(src), null, it) }

private fun List<Token>.isP(i: Int, value: String) = i in indices && this[i].kind == Kind.PUNCT && this[i].value == value

private fun List<Token>.isId(i: Int) = i in indices && this[i].kind == Kind.ID

private fun List<Token>.isId(i: Int, vararg values: String) = isId(i) && this[i].value in values

private val OPENERS = setOf("(", "[", "{")
private val CLOSERS = setOf(")", "]", "}")

private fun List<Token>.matching(i: Int): Int {
    var depth = 0
    for (k in i until size) {
        val t = this[k]
        if (t.kind != Kind.PUNCT) continue
        if (t.value in OPENERS) {
            depth++
        } else if (t.value in CLOSERS) {
            depth--
            if (depth == 0) return k
        }
    }
    return size - 1
}

private fun List<Token>.callArgs(open: Int): List<IntRange> {
    val close = matching(open)
    val args = ArrayList<IntRange>()
    var depth = 0
    var start = open + 1
    for (k in open + 1 until close) {
        val t = this[k]
        if (t.kind != Kind.PUNCT) continue
        if (t.value in OPENERS) {
            depth++
        } else if (t.value in CLOSERS) {
            depth--
        } else if (t.value == "," && depth == 0) {
            args.add(start until k)
            start = k + 1
        }
    }
    if (start < close) args.add(start until close)
    return args
}

private fun List<Token>.isTrCall(i: Int) =
    isId(i, "tr", "trn") && isP(i + 1, "(") && !isId(i - 1, "fun") && !isP(i - 1, ".")

/** The markers of ServerSentence.kt and the ctx their keys carry. */
private val SERVER_MARKERS = mapOf("serverSent" to null, "serverStatus" to "server-status")

/** serverSent("..") / serverStatus(".."): a table key kept as data, so it may sit in an initializer. */
private fun List<Token>.isServerSent(i: Int) =
    isId(i) && this[i].value in SERVER_MARKERS && isP(i + 1, "(") && !isId(i - 1, "fun") && !isP(i - 1, ".")

private class TrParts(val templates: List<IntRange>, val ctx: IntRange?, val argNames: List<Int>)

private fun List<Token>.trParts(i: Int): TrParts {
    val positional = ArrayList<IntRange>()
    val names = ArrayList<Int>()
    var ctx: IntRange? = null
    for (arg in callArgs(i + 1)) {
        var start = arg.first
        if (isId(start) && isP(start + 1, "=")) {
            if (this[start].value == "ctx") {
                ctx = start + 2..arg.last
                continue
            }
            start += 2
        }
        if (start < arg.last && this[start].kind == Kind.STR && isId(start + 1, "to")) names.add(start)
        positional.add(start..arg.last)
    }
    val templates = if (this[i].value == "tr") positional.take(1) else positional.drop(1).take(2)
    return TrParts(templates, ctx, names)
}

/** "a" or "a" + "b" with no interpolation: the joined text, else null. */
private fun List<Token>.literal(range: IntRange): String? {
    if ((range.last - range.first) % 2 != 0) return null
    val out = StringBuilder()
    for (k in range) {
        if ((k - range.first) % 2 == 0) {
            val t = this[k]
            if (t.kind != Kind.STR || t.parts.any { it.code != null }) return null
            out.append(unescape(t.value))
        } else if (!isP(k, "+")) {
            return null
        }
    }
    return out.toString()
}

private fun unescape(raw: String): String {
    if (raw.indexOf('\\') < 0) return raw
    val out = StringBuilder()
    var i = 0
    while (i < raw.length) {
        val c = raw[i]
        if (c != '\\' || i + 1 >= raw.length) {
            out.append(c)
            i++
            continue
        }
        val e = raw[i + 1]
        i += 2
        when (e) {
            't' -> out.append('\t')
            'b' -> out.append('\b')
            'n' -> out.append('\n')
            'r' -> out.append('\r')
            'u' -> {
                out.append(raw.substring(i, i + 4).toInt(16).toChar())
                i += 4
            }
            else -> out.append(e)
        }
    }
    return out.toString()
}

private val DECLARATION = setOf(
    "fun", "val", "var", "class", "object", "interface", "private", "internal", "public",
    "protected", "override", "companion", "enum", "sealed", "typealias", "const", "suspend",
    "lateinit", "abstract", "tailrec",
)
private val SOFT_DECLARATION = setOf("data", "value", "open", "operator", "annotation", "infix", "inline", "final")

private fun List<Token>.startsDeclaration(k: Int): Boolean = when {
    isP(k, "@") || isP(k, "}") -> true
    isId(k, "init") -> isP(k + 1, "{")
    isId(k) && this[k].value in SOFT_DECLARATION -> isId(k + 1)
    else -> isId(k) && this[k].value in DECLARATION
}

/** The body region starting at or after [from] (a block or an `=` expression), or null. */
private fun List<Token>.bodyAfter(from: Int): IntRange? {
    var depth = 0
    var k = from
    while (k < size) {
        val t = this[k]
        if (depth == 0) {
            if (isP(k, "{")) return k..matching(k)
            if (isP(k, "=")) return k..expressionEnd(k)
            if ((t.newline && k > from && startsDeclaration(k)) || isP(k, "}") || isP(k, ")")) return null
        }
        if (t.kind == Kind.PUNCT && (t.value == "(" || t.value == "<")) {
            depth++
        } else if (t.kind == Kind.PUNCT && (t.value == ")" || t.value == ">")) {
            depth--
        }
        k++
    }
    return null
}

private fun List<Token>.expressionEnd(equals: Int): Int {
    var depth = 0
    var k = equals + 1
    while (k < size) {
        val t = this[k]
        if (t.kind == Kind.PUNCT && t.value in OPENERS) {
            depth++
        } else if (t.kind == Kind.PUNCT && t.value in CLOSERS) {
            if (depth == 0) break
            depth--
        } else if (depth == 0 && t.newline && k > equals + 1 && startsDeclaration(k)) {
            break
        }
        k++
    }
    return k - 1
}

/** Token ranges that run when called, not when the object that holds them is built. */
private fun List<Token>.deferredRegions(): List<IntRange> {
    val regions = ArrayList<IntRange>()
    for (i in indices) {
        val t = this[i]
        if (t.kind != Kind.ID) continue
        if (t.value == "fun" && !isId(i + 1, "interface")) {
            var k = i + 1
            var angle = 0
            while (k < size && !(angle == 0 && isP(k, "("))) {
                if (isP(k, "<")) angle++ else if (isP(k, ">")) angle--
                k++
            }
            if (k >= size) continue
            val close = matching(k)
            regions.add(k..close)
            bodyAfter(close + 1)?.let(regions::add)
        } else if ((t.value == "get" || t.value == "set") && isP(i + 1, "(") && !isP(i - 1, ".")) {
            val close = matching(i + 1)
            if (isP(close + 1, "{") || isP(close + 1, "=") || isP(close + 1, ":")) {
                bodyAfter(close + 1)?.let(regions::add)
            }
        } else if (t.value == "perLanguage" && isP(i + 1, "{")) {
            regions.add(i + 1..matching(i + 1))
        }
    }
    return regions
}

private val ARGUMENT_NAMES = arrayOf("label", "title", "contentDescription", "placeholder", "hint")
private val TWO_WORDS = Regex("[A-Za-z][A-Za-z'\u2019]*[,.:;!?\u2026]? +[A-Za-z][A-Za-z'\u2019]*")

internal fun allowForm(raw: String): String = raw.replace("\r", "").replace("\n", "\\n").replace("\t", "\\t")

private fun List<Token>.isProse(i: Int): Boolean {
    val parts = this[i].parts
    if (TWO_WORDS.containsMatchIn(parts.mapNotNull { it.text }.joinToString("\u0000"))) return true
    val argument = (isP(i - 1, "(") && isId(i - 2, "Text")) ||
        (
            isP(i - 1, "=") && (
                isId(i - 2, *ARGUMENT_NAMES) ||
                    (isId(i - 2, "text") && isP(i - 3, "(") && isId(i - 4, "Text"))
                )
            )
    val first = parts.firstOrNull()?.text ?: return false
    return argument && first.length > 1 && first[0].isUpperCase() && first[1].isLowerCase()
}

/** [inherited] is null at file level; inside an interpolation it is the string's own answer. */
private fun scan(tokens: List<Token>, inherited: Boolean?, out: Scan) {
    val regions = if (inherited == null) tokens.deferredRegions() else null
    fun deferred(i: Int) = if (regions == null) inherited == true else regions.any { i in it }

    val exempt = HashSet<Int>()
    for (i in tokens.indices) {
        if (tokens.isServerSent(i)) {
            val args = tokens.callArgs(i + 1)
            val template = args.singleOrNull()?.let { tokens.literal(it) }
            if (template == null) {
                out.problems.add("${tokens[i].value}( needs a literal template" to tokens[i].line)
            } else {
                args[0].forEach(exempt::add)
                out.keys.add(UsedKey.Text(template, SERVER_MARKERS[tokens[i].value]))
            }
        }
        if (!tokens.isTrCall(i)) continue
        val call = tokens.trParts(i)
        val name = tokens[i].value
        exempt.addAll(call.argNames)
        val ctx = call.ctx?.let { range -> tokens.literal(range).also { range.forEach(exempt::add) } }
        val templates = call.templates.map { range -> tokens.literal(range)?.also { range.forEach(exempt::add) } }
        if (templates.size != (if (name == "tr") 1 else 2) || null in templates) {
            out.problems.add("$name( needs a literal template" to tokens[i].line)
        } else if (name == "tr") {
            out.keys.add(UsedKey.Text(templates[0]!!, ctx))
        } else {
            out.keys.add(UsedKey.Plural(templates[0]!!, templates[1]!!, ctx))
        }
        if (!deferred(i)) out.problems.add("$name( in a plain initializer freezes the language" to tokens[i].line)
    }
    for (i in tokens.indices) {
        val t = tokens[i]
        if (t.kind != Kind.STR) continue
        if (i !in exempt && tokens.isProse(i)) out.loose.add(allowForm(t.value) to t.line)
        for (part in t.parts) {
            if (part.code != null) scan(part.code, deferred(i), out)
        }
    }
}
