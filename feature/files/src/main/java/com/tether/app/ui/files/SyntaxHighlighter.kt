package com.tether.app.ui.files

import java.util.Locale

/** The syntax colour roles of the web's code view and editor (`--syntax-*`; workspace-file-browser.tsx PRISM_ROLE, file-editor.tsx 40-47). */
enum class SyntaxRole { Keyword, Str, Type, Number, Comment, Punct }

/** One coloured run of the source: [start, end) in the text; [weight] > 0 and [italic] are the markdown emphasis. */
data class SyntaxSpan(val start: Int, val end: Int, val role: SyntaxRole, val weight: Int = 0, val italic: Boolean = false)

/**
 * Small lexers for the web's two highlighters. [Flavour.Viewer] is the browser's Prism (ts, tsx, js, jsx, json, css, md, bash;
 * `console` and the other builtins are types, a property after "." is plain); [Flavour.Editor] is the editor's lezer set (adds
 * yaml, python, html; `console` stays plain, a property after "." is a keyword). Off past [LIMIT_VIEWER] / [LIMIT_EDITOR].
 * Exact token parity is not claimed beyond the role table and the reference samples; spans only ever add colour.
 */
object SyntaxHighlighter {
    enum class Flavour { Viewer, Editor }

    /** `HIGHLIGHT_LIMIT` of the code view (262 144 characters) and of the editor (1 MiB). */
    const val LIMIT_VIEWER = 262_144
    const val LIMIT_EDITOR = 1_048_576

    enum class Lang { TypeScript, JavaScript, Json, Css, Markdown, Bash, Yaml, Python, Html }

    /** web `languageFor` (viewer) / the editor's extension map; null = plain. */
    fun languageFor(name: String, flavour: Flavour): Lang? {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val base = when (ext) {
            "ts", "mts", "cts", "tsx" -> Lang.TypeScript
            "js", "mjs", "cjs", "jsx" -> Lang.JavaScript
            "json" -> Lang.Json
            "css" -> Lang.Css
            "md" -> Lang.Markdown
            "sh", "bash", "zsh" -> Lang.Bash
            else -> null
        }
        if (base != null) return base
        if (flavour == Flavour.Viewer) return null
        return when (ext) {
            "jsonc" -> Lang.Json
            "markdown" -> Lang.Markdown
            "yaml", "yml" -> Lang.Yaml
            "py" -> Lang.Python
            "html", "htm" -> Lang.Html
            else -> null
        }
    }

    fun highlight(text: String, name: String, flavour: Flavour): List<SyntaxSpan> {
        val limit = if (flavour == Flavour.Viewer) LIMIT_VIEWER else LIMIT_EDITOR
        if (text.length > limit) return emptyList()
        val lang = languageFor(name, flavour) ?: return emptyList()
        return highlight(text, lang, flavour)
    }

    /** Thrown inside the matcher's character reads when a pass passes its deadline or is cancelled; the pass then renders plain. */
    private class PassStopped : RuntimeException(null, null, false, false)

    /** A char sequence whose reads watch the deadline and the cancel flag, so a blocking regex can be stopped from inside. */
    internal class Watched(private val src: String, private val deadlineNanos: Long, private val cancelled: () -> Boolean) : CharSequence {
        var reads = 0L
        override val length: Int get() = src.length
        override fun get(index: Int): Char {
            if (inRegexChecks && ++reads and 0x3FFL == 0L && (System.nanoTime() - deadlineNanos > 0 || cancelled())) throw PassStopped()
            return src[index]
        }
        override fun subSequence(startIndex: Int, endIndex: Int): CharSequence = src.subSequence(startIndex, endIndex)
        override fun toString(): String = src
    }

    /** A test turns the in-regex reads off to prove the slice-boundary checks alone stop a pass (a device's regex never reads through [Watched]). */
    @Volatile internal var inRegexChecks = true

    /** Wall-clock budget of one pass; past it (or once [cancelled] says so) the pass gives up and the text stays plain. */
    const val PASS_DEADLINE_MS = 3_000L

    /**
     * An untrusted file must never crash or stall the viewer or editor: any failure (a regex StackOverflowError, a passed
     * deadline, a cancelled pass) renders with no colours. A line past [MAX_LINE] is left plain and never scanned; every other
     * line is coloured (the web has no per-line cap).
     */
    fun highlight(
        text: String,
        lang: Lang,
        flavour: Flavour,
        deadlineMs: Long = PASS_DEADLINE_MS,
        cancelled: () -> Boolean = { false },
        work: LongArray? = null,
        nanoTime: () -> Long = System::nanoTime,
    ): List<SyntaxSpan> = try {
        highlightUnchecked(text, lang, flavour, nanoTime() + deadlineMs * 1_000_000, cancelled, work, nanoTime)
    } catch (_: Throwable) {
        emptyList()
    }

    /** R4 F1: several rules scan to the end of the line and retry per offset (quadratic); a line past this length is never matched. */
    const val MAX_LINE = 2000

    private fun highlightUnchecked(text: String, lang: Lang, flavour: Flavour, deadline: Long, cancelled: () -> Boolean, work: LongArray?, nanoTime: () -> Long): List<SyntaxSpan> {
        val stop = Stop(deadline, cancelled, nanoTime)
        val rules = RULES.getValue(lang)
        val out = ArrayList<SyntaxSpan>()
        val watched = Watched(text, deadline, cancelled)
        val matcher = rules.regex.matcher(watched)
        // Runs of consecutive lines of at most MAX_LINE chars; the matcher only ever sees one run (opaque bounds, anchoring bounds).
        var lineStart = 0
        var runStart = -1
        var runEnd = -1
        while (lineStart <= text.length) {
            var end = text.indexOf('\n', lineStart)
            if (end < 0) end = text.length
            if (end - lineStart <= MAX_LINE) {
                if (runStart < 0) runStart = lineStart
                runEnd = end
            } else if (runStart >= 0) {
                lexRun(text, matcher, runStart, runEnd, rules, lang, flavour, out, stop)
                runStart = -1
            }
            if (end >= text.length) break
            lineStart = end + 1
        }
        if (runStart >= 0) lexRun(text, matcher, runStart, runEnd, rules, lang, flavour, out, stop)
        work?.set(0, watched.reads)
        return out
    }

    /** R6: the deadline and cancel flag, checked between slices (Android's regex runs natively, so the in-regex check never fires there). */
    private class Stop(val deadline: Long, val cancelled: () -> Boolean, val nanoTime: () -> Long) {
        fun check() { if (nanoTime() - deadline > 0 || cancelled()) throw PassStopped() }
    }

    /** Test probe: the longest ordinary-code region handed to the matcher (a straddling token is lexed apart, by itself). */
    @Volatile internal var maxRegionSeen = 0

    /** A run is lexed in slices of whole lines of about this many characters; the stop check sits on each boundary. */
    const val SLICE = 16_384

    private fun lexRun(
        text: String, matcher: java.util.regex.Matcher, from: Int, to: Int, rules: Rules, lang: Lang, flavour: Flavour, out: MutableList<SyntaxSpan>, stop: Stop,
    ) {
        // Anchoring bounds stay ON: a token cut by the slice end ends at it (`\z`), which the straddle check below detects. A resume
        // after a lexed-alone token starts at that token's end (a newline for a fence, a `*/` for a comment), where `^` has no rule to misfire.
        var pos = from
        while (pos < to) {
            stop.check()
            val sliceEnd = if (to - pos <= SLICE) to else text.indexOf('\n', pos + SLICE).let { if (it < 0 || it > to) to else it }
            var lastStart = -1
            var lastEnd = -1
            var beforeLast = out.size
            if (sliceEnd - pos > maxRegionSeen) maxRegionSeen = sliceEnd - pos
            matcher.region(pos, sliceEnd)
            while (matcher.find()) {
                lastStart = matcher.start(); lastEnd = matcher.end(); beforeLast = out.size
                emit(text, matcher, rules, lang, flavour, out)
            }
            pos = sliceEnd + 1
            if (sliceEnd < to && lastEnd == sliceEnd && text.indexOf('\n', lastStart).let { it in 0..lastEnd }) {
                // R6b: a multi-line token (block comment, template string) met the slice end. Lex ONLY that token again (one anchored match
                // bounded by its own end), then resume ordinary slices after it: ordinary code is never lexed in a region over SLICE.
                while (out.size > beforeLast) out.removeAt(out.size - 1)
                matcher.region(lastStart, to)
                if (matcher.lookingAt() && matcher.end() > lastStart) {
                    emit(text, matcher, rules, lang, flavour, out)
                    pos = matcher.end()
                }
            }
        }
    }

    private fun emit(text: String, matcher: java.util.regex.Matcher, rules: Rules, lang: Lang, flavour: Flavour, out: MutableList<SyntaxSpan>) {
        for (i in rules.groups.indices) {
            if (matcher.start(i + 1) < 0) continue
            val kind = rules.groups[i]
            val s = matcher.start(i + 1)
            val e = matcher.end(i + 1)
            if (e <= s) break
            when (kind) {
                K.Skip -> {}
                K.Word -> wordSpan(text, s, e, text.substring(s, e), lang, flavour)?.let { out += it }
                K.Comment -> out += SyntaxSpan(s, e, SyntaxRole.Comment)
                K.Str -> out += SyntaxSpan(s, e, SyntaxRole.Str)
                K.Number -> out += SyntaxSpan(s, e, SyntaxRole.Number)
                K.Punct -> out += SyntaxSpan(s, e, SyntaxRole.Punct)
                K.Key -> out += SyntaxSpan(s, e, SyntaxRole.Keyword)
                K.Type -> out += SyntaxSpan(s, e, SyntaxRole.Type)
                K.Heading -> out += SyntaxSpan(s, e, SyntaxRole.Keyword, weight = 600)
                K.Bold -> out += SyntaxSpan(s, e, SyntaxRole.Keyword, weight = 650)
                K.Italic -> out += SyntaxSpan(s, e, SyntaxRole.Keyword, italic = true)
            }
            break
        }
    }

    private fun wordSpan(text: String, s: Int, e: Int, word: String, lang: Lang, flavour: Flavour): SyntaxSpan? {
        val afterDot = s > 0 && text[s - 1] == '.'
        if (afterDot) return if (flavour == Flavour.Editor && lang in CODE_LANGS) SyntaxSpan(s, e, SyntaxRole.Keyword) else null
        val kw = KEYWORDS[lang].orEmpty()
        val consts = CONSTANTS[lang].orEmpty()
        return when {
            word in consts -> SyntaxSpan(s, e, SyntaxRole.Number)
            word in kw -> SyntaxSpan(s, e, SyntaxRole.Keyword)
            flavour == Flavour.Viewer && lang in CODE_LANGS && word in BUILTINS -> SyntaxSpan(s, e, SyntaxRole.Type)
            lang in CODE_LANGS && word[0].isUpperCase() -> SyntaxSpan(s, e, SyntaxRole.Type)
            lang == Lang.Python && precededBy(text, s, "def") -> SyntaxSpan(s, e, SyntaxRole.Type)
            else -> null
        }
    }

    private fun precededBy(text: String, at: Int, word: String): Boolean {
        // Scans backwards without copying: a 1 MiB file with many identifiers stays linear.
        var end = at
        while (end > 0 && text[end - 1] == ' ') end--
        val start = end - word.length
        if (start < 0 || !text.regionMatches(start, word, 0, word.length)) return false
        return start == 0 || !text[start - 1].isLetterOrDigit()
    }

    private enum class K { Comment, Str, Number, Punct, Word, Key, Type, Heading, Bold, Italic, Skip }

    private class Rules(val groups: List<K>, pattern: String) {
        val regex: java.util.regex.Pattern = java.util.regex.Pattern.compile(pattern, java.util.regex.Pattern.MULTILINE)
    }

    private fun rules(vararg parts: Pair<K, String>) = Rules(parts.map { it.first }, parts.joinToString("|") { "(${it.second})" })

    private val CODE_LANGS = setOf(Lang.TypeScript, Lang.JavaScript)
    private const val DQ = "\"(?:\\\\.|[^\"\\\\\\n])*+\"?"
    private const val SQ = "'(?:\\\\.|[^'\\\\\\n])*+'?"
    private const val NUM = "\\b(?:0[xX][0-9a-fA-F_]+|\\d[\\d_]*(?:\\.\\d+)?(?:[eE][+-]?\\d+)?)n?\\b"

    private val RULES: Map<Lang, Rules> = run {
        val js = rules(
            K.Comment to "//[^\\n]*|/\\*[\\s\\S]*?(?:\\*/|\\z)", K.Str to "$DQ|$SQ|`(?:\\\\[\\s\\S]|[^`\\\\])*+`?",
            K.Number to NUM, K.Word to "[A-Za-z_$][\\w$]*", K.Punct to "[{}()\\[\\];,.<>:?=+\\-*/%&|^!~@]",
        )
        mapOf(
            Lang.TypeScript to js, Lang.JavaScript to js,
            Lang.Json to rules(
                K.Key to "\"(?:\\\\.|[^\"\\\\\\n])*+\"(?=[ \\t]*:)", K.Comment to "//[^\\n]*|/\\*[\\s\\S]*?(?:\\*/|\\z)", K.Str to DQ,
                K.Number to "-?\\b\\d[\\d.]*(?:[eE][+-]?\\d+)?\\b", K.Word to "\\b(?:true|false|null)\\b", K.Punct to "[{}\\[\\],:]",
            ),
            Lang.Css to rules(
                K.Comment to "/\\*[\\s\\S]*?(?:\\*/|\\z)", K.Str to "$DQ|$SQ", K.Key to "@[\\w-]+",
                K.Number to "#[0-9a-fA-F]{3,8}\\b|-?(?:\\d++(?:\\.\\d++)?|\\.\\d++)(?:%|[a-zA-Z]++)?",
                K.Type to "(?<![^{}:;\\n@/])[^{}:;\\n@/][^{};\\n]*+(?=\\{)", K.Key to "(?<![\\w-])[\\w-]++(?=[ \\t]*:)", K.Punct to "[{}();:,>+~]",
            ),
            Lang.Markdown to rules(
                K.Str to "^(?:```|~~~)[\\s\\S]*?(?:^(?:```|~~~)[^\\n]*|\\z)", K.Heading to "^#{1,6}[ \\t].*$", K.Str to "`[^`\\n]+`",
                K.Bold to "\\*\\*[^*\\n]+\\*\\*|__[^_\\n]+__", K.Italic to "\\*[^*\\n]+\\*|_[^_\\n]+_", K.Str to "\\]\\([^)\\n]*+\\)", K.Skip to "\\]\\([^)\\n]*+",
            ),
            Lang.Bash to rules(
                K.Comment to "#[^\\n]*", K.Str to "$DQ|$SQ", K.Type to "\\$(?:\\{[^}\\n]*+\\}|[\\w@*#?$!-]++)", K.Skip to "\\$\\{[^}\\n]*+",
                K.Number to NUM, K.Word to "[A-Za-z_][\\w-]*", K.Punct to "[|&;<>(){}\\[\\]=]",
            ),
            Lang.Yaml to rules(
                K.Comment to "#[^\\n]*", K.Key to "^[ \\t-]*+[\\w.\\-/]++(?=[ \\t]*:)", K.Str to "$DQ|$SQ", K.Number to "-?\\b\\d[\\d.]*\\b",
                K.Word to "\\b(?:true|false|null|yes|no|~)\\b", K.Punct to "[:\\-\\[\\]{},|>]",
            ),
            Lang.Python to rules(
                K.Comment to "#[^\\n]*", K.Str to "\"\"\"[\\s\\S]*?(?:\"\"\"|\\z)|'''[\\s\\S]*?(?:'''|\\z)|$DQ|$SQ", K.Number to NUM,
                K.Word to "[A-Za-z_][\\w]*", K.Punct to "[{}()\\[\\];,.:=+\\-*/%&|^!~<>@]",
            ),
            Lang.Html to rules(
                K.Comment to "<!--[\\s\\S]*?(?:-->|\\z)|<![A-Za-z][^>\\n]*+>", K.Skip to "<![A-Za-z][^>\\n]*+", K.Str to "(?<==)(?:\"[^\"]*\"?|'[^']*'?)", K.Type to "</?[A-Za-z][\\w:-]*",
                K.Key to "(?<![\\w:.-])[A-Za-z_:][\\w:.-]*+(?=[ \\t]*=)", K.Punct to "/?>|=",
            ),
        )
    }

    private val KEYWORDS: Map<Lang, Set<String>> = run {
        val js = ("abstract as async await break case catch class const continue debugger declare default delete do else enum export extends " +
            "finally for from function get if implements import in instanceof interface is keyof let namespace new of override private protected " +
            "public readonly return satisfies set static super switch this throw try type typeof var void while with yield").split(' ').toSet()
        mapOf(
            Lang.TypeScript to js, Lang.JavaScript to js,
            Lang.Bash to "if then else elif fi for while until do done case esac in function select time export local return exit set unset source alias echo cd".split(' ').toSet(),
            Lang.Python to ("and as assert async await break class continue def del elif else except finally for from global if import in is lambda " +
                "nonlocal not or pass raise return try while with yield self print").split(' ').toSet(),
        )
    }

    private val CONSTANTS: Map<Lang, Set<String>> = mapOf(
        Lang.TypeScript to setOf("true", "false", "null", "undefined", "NaN", "Infinity"),
        Lang.JavaScript to setOf("true", "false", "null", "undefined", "NaN", "Infinity"),
        Lang.Json to setOf("true", "false", "null"), Lang.Yaml to setOf("true", "false", "null", "yes", "no", "~"),
        Lang.Python to setOf("True", "False", "None"),
    )

    /** Prism's builtins (the viewer colours them as types; the editor leaves `console` plain). */
    private val BUILTINS = ("console Array Promise Object Map Set Date Error JSON Math Number String Boolean RegExp Symbol WeakMap WeakSet Buffer " +
        "string number boolean any unknown never object bigint").split(' ').toSet()
}
