package com.tether.app.ui.chat

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * ta-9jnm: a file the agent names in its prose can be tapped to open the file viewer.
 *
 * [cwd] is the session's working directory (the base of a relative inline-code path); [open] shows
 * one absolute path in the host's file browser. The host (the shell) provides it through
 * [LocalWorkspaceFileOpener]; with none provided nothing is drawn as a link.
 */
class WorkspaceFileLinks(val cwd: String, val open: (String) -> Unit) {
    /** D3-27: a tap with the line the mention named (and whether the path was a guess under [cwd]); unset: just the path via [open]. */
    var openTarget: (FileTarget) -> Unit = { target -> open(target.path) }

    /**
     * ta-8hcc: the files the session on screen touched, published by its transcript. The identity of this object never
     * changes with the transcript, so drawing never rebuilds prose; a relative mention reads it when it is TAPPED.
     */
    internal val touched = TouchedFilesHolder()

    /**
     * A tap on a relative inline-code [mention] (as [mentionOf] reads it): the newest file the session touched at or before
     * [anchor] whose path ends with the mention's whole segments, else [fallback] (the mention under [cwd], as before).
     */
    internal fun openMention(mention: String, fallback: String, anchor: FileMentionAnchor?, range: FileLinkRange? = null) {
        val found = touched.latest.resolve(mention, anchor)
        openTarget(FileTarget(found ?: fallback, range?.line, range?.col, range?.lineEnd, relative = found == null))
    }
}

/** The host's file opener for a message's file mentions; null: no link is ever drawn. */
val LocalWorkspaceFileOpener = staticCompositionLocalOf<WorkspaceFileLinks?> { null }

/**
 * One drawn link inside a text run: the UTF-16 range [start, end) of [text] and the absolute [path] it opens.
 * ta-8hcc: a relative inline-code mention also carries its [mention] (`digests/cat.md`): a tap first looks for a file the
 * session touched that it names, and opens [path] (the mention under the working directory) only when there is none.
 */
internal data class FileLinkRange(
    val start: Int,
    val end: Int,
    val path: String,
    val mention: String? = null,
    val line: Int? = null,
    val col: Int? = null,
    val lineEnd: Int? = null,
)

/**
 * D3-27: what a tap on a file mention opens in the file viewer (file-viewer.tsx `ViewerRequest`): the absolute [path], the
 * [line] / [col] / [lineEnd] the mention named (`:12`, `:12:3`, `:12-20`, `#L12`, `#L12-L20`), and [relative] when the path is only
 * a guess under the working directory (the error copy then says so).
 */
data class FileTarget(val path: String, val line: Int? = null, val col: Int? = null, val lineEnd: Int? = null, val relative: Boolean = false)

/** Where a candidate token came from: a run of plain prose, or a whole inline-code span. */
internal enum class FileLinkSource { Text, Code }

/**
 * ta-9jnm: the detector for a file path in agent prose (the extension lists are public so the shell can check them against the file browser's). Pure and lexical: no network, no file system.
 * A path is only ever a candidate; the server decides at tap time (its words are shown verbatim). A relative mention may also be dropped by an explicit server answer that the file is missing (see [detect]).
 */
object FileLinks {
    /** At most this many links are drawn in one run of prose. */
    internal const val MAX_LINKS = 100

    private const val MAX_TOKEN = 1024

    /** The extensions a mention must end in (lowercase): the files module's preview kinds plus common source and data files. */
    val ALLOW: Set<String> = setOf(
        // images, video, text: the same sets the file browser previews (FileKinds), checked by a shell test
        "png", "jpg", "jpeg", "webp", "gif", "svg", "avif",
        "mp4", "webm", "mov",
        "c", "cc", "conf", "cpp", "css", "csv", "go", "h", "hpp", "html", "htm", "ini",
        "java", "js", "jsx", "json", "log", "md", "mjs", "cjs", "php", "properties", "py",
        "rb", "rs", "sh", "sql", "toml", "ts", "tsx", "txt", "xml", "yaml", "yml",
        // more source, config and artefact kinds
        "kt", "kts", "gradle", "swift", "cs", "lua", "mdx", "jsonc", "lock", "env", "proto", "graphql", "gql",
        "vue", "svelte", "scss", "sass", "less", "zsh", "bash", "fish", "mts", "cts", "cxx", "dart", "scala",
        "ex", "exs", "hs", "ml", "r", "pl", "bat", "ps1", "tsv", "ipynb", "pdf", "zip", "tar", "gz", "tgz",
        "apk", "aab", "jar", "wasm", "db", "sqlite", "patch", "diff", "output",
    )

    /** Extension-less file names a mention may be (lowercase). */
    val NAMES: Set<String> = setOf("dockerfile", "license", "makefile", "readme", "gemfile", "procfile", "gradlew")

    private const val LEADING = "([{<\"'`"
    private const val TRAILING = ".,;:!?\"'`>]}…"
    private const val REJECT_CHARS = "?#*<>|\\"

    /** `:N` `:N:M` `:N-M` `#LN` `#LN-LM` `#LNCM` `(N)` `(N,M)`: one, at the very end. */
    private val LINE_SUFFIX = Regex("(?::\\d+(?::\\d+|-\\d+)?|#L\\d+(?:C\\d+)?(?:-L?\\d+(?:C\\d+)?)?|\\(\\d+(?:,\\d+)?\\))\\z")

    /**
     * The links in [text]. [Text][FileLinkSource.Text]: every space, tab, line-feed or no-break-space
     * separated token. [Code][FileLinkSource.Code]: the whole trimmed span. A relative path
     * only links from inline code, and only when [cwd] is known.
     *
     * [exists] answers, for the absolute path a relative mention resolves to, what the server said about it: an explicit
     * `false` drops that mention (plain text); `true`, `null` (not known: pending, refused, unreachable, too long to ask)
     * and no [exists] at all keep it, as drawn before. Absolute mentions and hrefs never consult it.
     */
    internal fun detect(
        text: String,
        source: FileLinkSource,
        cwd: String,
        limit: Int = MAX_LINKS,
        exists: ((String) -> Boolean?)? = null,
    ): List<FileLinkRange> {
        if (limit <= 0) return emptyList()
        val out = ArrayList<FileLinkRange>()
        when (source) {
            FileLinkSource.Code -> {
                var s = 0
                var e = text.length
                while (s < e && text[s].isWhitespace()) s++
                while (e > s && text[e - 1].isWhitespace()) e--
                analyse(text, s, e, source, cwd, exists)?.let(out::add)
            }
            FileLinkSource.Text -> {
                var i = 0
                while (i < text.length && out.size < limit) {
                    while (i < text.length && isSeparator(text[i])) i++
                    val s = i
                    while (i < text.length && !isSeparator(text[i])) i++
                    if (i > s) analyse(text, s, i, source, cwd, exists)?.let(out::add)
                }
            }
        }
        return out
    }

    private fun isSeparator(c: Char) = c == ' ' || c == '\t' || c == '\n' || c == '\u00A0'

    /**
     * An href from a markdown link, by the web's rules (tether lib/file-mentions.ts `scanHref`): `/abs/path`,
     * `file:///abs/path` or `sandbox:/abs/path`; the whole string is the path, with nothing stripped from its ends.
     * A `#L` / `:L` suffix, or else any `#` or `?` tail, is cut, then the path is percent-decoded (a bad escape keeps the
     * raw text). Returns the resolved absolute path, or null. On top of the web, a path with a hidden character is refused.
     */
    internal fun hrefPath(target: String): String? {
        var rest = sandboxPath(target) ?: target
        if (rest.startsWith("file:///")) {
            rest = rest.substring("file://".length)
        } else if (!rest.startsWith("/") || rest.startsWith("//")) {
            return null
        }
        val fragment = HREF_FRAGMENT.find(rest)
        rest = if (fragment != null) {
            rest.substring(0, fragment.range.first)
        } else {
            val tail = rest.indexOfFirst { it == '#' || it == '?' }
            (if (tail >= 0) rest.substring(0, tail) else rest).replace(HREF_LINE_COL, "")
        }
        val path = percentDecode(rest) ?: rest
        if (!acceptableHref(path)) return null
        // Lexical, and never above the root: a `..` there is dropped, as on the web.
        val parts = ArrayList<String>()
        for (seg in path.split('/')) {
            when (seg) {
                "", "." -> Unit
                ".." -> parts.removeLastOrNull()
                else -> parts.add(seg)
            }
        }
        return "/" + parts.joinToString("/")
    }

    /** lib/file-mentions.ts `acceptableAbsolute`: no folder spelling, no date, a lone segment only with a known extension. */
    private fun acceptableHref(path: String): Boolean {
        if (path.length < 2 || path[0] != '/' || path.contains("//") || path.endsWith("/")) return false
        if (path.codePoints().anyMatch { hidden(it) }) return false
        val segments = path.substring(1).split('/')
        if (segments.all { seg -> seg.all { it in '0'..'9' } }) return false
        if (segments.size >= 2) return true
        val dot = segments[0].lastIndexOf('.')
        return dot > 0 && segments[0].substring(dot + 1).lowercase(java.util.Locale.ROOT) in HREF_BARE_EXTENSIONS
    }

    private val HREF_FRAGMENT = Regex("#L\\d+(?:-L?\\d+)?\\z")
    private val HREF_LINE_COL = Regex(":\\d+(?::\\d+|-\\d+)?\\z")

    /** lib/file-mentions.ts `KNOWN_EXTENSIONS`: what makes a one-segment href (`/notes.md`) a file rather than a route. */
    private val HREF_BARE_EXTENSIONS: Set<String> = setOf(
        "ts", "tsx", "mts", "cts", "js", "jsx", "mjs", "cjs", "json", "jsonc", "json5", "md", "mdx", "markdown", "txt", "rst",
        "py", "rb", "go", "rs", "java", "kt", "kts", "swift", "c", "h", "cc", "cpp", "hpp", "cs", "php", "lua", "sh", "bash",
        "zsh", "fish", "ps1", "sql", "css", "scss", "sass", "less", "html", "htm", "xml", "svg", "yml", "yaml", "toml", "ini",
        "env", "conf", "cfg", "lock", "log", "csv", "tsv", "diff", "patch", "vue", "svelte", "astro", "gradle", "proto",
        "png", "jpg", "jpeg", "gif", "webp", "avif", "bmp", "ico", "pdf", "zip", "tar", "gz", "wasm", "ipynb", "properties",
    )

    /**
     * The path part (still percent-encoded) of `sandbox:/abs` or `sandbox:///abs`, how some agents write a path on the
     * host; null for anything else (`sandbox://host/x`, `sandbox:rel`). Link and image targets only, never prose.
     */
    internal fun sandboxPath(target: String): String? {
        if (!target.startsWithAsciiIgnoreCase("sandbox:")) return null
        val rest = target.substring("sandbox:".length).let { if (it.startsWith("///")) it.substring(2) else it }
        return rest.takeIf { it.startsWith("/") && !it.startsWith("//") }
    }

    private fun analyse(text: String, from: Int, to: Int, source: FileLinkSource, cwd: String, exists: ((String) -> Boolean?)?): FileLinkRange? {
        var s = from
        while (s < to && text[s] in LEADING) s++
        val e = stripTrailing(text, s, to)
        if (e <= s || e - s > MAX_TOKEN) return null
        val token = text.substring(s, e)
        val path = token.removeSuffixLine()
        if (rejected(path)) return null
        var mention: String? = null
        val resolved: String = if (path.startsWith("/")) {
            if (path.endsWith("/")) return null
            if (path.split('/').count { it.isNotEmpty() } < 2) return null
            if (!knownFile(path)) return null
            normalize(path) ?: return null
        } else {
            if (source != FileLinkSource.Code || cwd.isEmpty() || !cwd.startsWith("/")) return null
            if (path.endsWith("/") || !knownFile(path)) return null
            mention = mentionOf(path)
            val abs = normalize("$cwd/$path") ?: return null
            if (exists?.invoke(abs) == false) return null
            abs
        }
        val (line, col, lineEnd) = lineSuffix(token)
        return FileLinkRange(s, e, resolved, mention, line, col, lineEnd)
    }

    /** The line, column and end line a token's suffix names (web lib/file-mentions.ts 75-82); all null without one. */
    internal fun lineSuffix(token: String): Triple<Int?, Int?, Int?> {
        val m = LINE_SUFFIX.find(token) ?: return Triple(null, null, null)
        val raw = m.value
        val nums = Regex("\\d+").findAll(raw).map { it.value.toIntOrNull() }.toList()
        val line = nums.getOrNull(0)?.takeIf { it > 0 } ?: return Triple(null, null, null)
        return when {
            raw.startsWith("#L") -> {
                // #L10, #L10C3, #L10-L20, #L10C3-L20C4 (the end column is not used)
                val colAt = Regex("^#L\\d+C(\\d+)").find(raw)?.groupValues?.get(1)?.toIntOrNull()
                val end = Regex("-L?(\\d+)").find(raw)?.groupValues?.get(1)?.toIntOrNull()
                Triple(line, colAt, end)
            }
            raw.startsWith("(") -> Triple(line, nums.getOrNull(1), null)
            raw.count { it == ':' } == 2 && !raw.contains('-') -> Triple(line, nums.getOrNull(1), null)
            raw.contains('-') -> Triple(line, null, nums.getOrNull(1))
            else -> Triple(line, null, null)
        }
    }

    /** [from, to) with the closing punctuation a sentence leaves behind removed; a ")" only when unmatched. */
    private fun stripTrailing(text: String, from: Int, to: Int): Int {
        var e = to
        while (e > from) {
            val c = text[e - 1]
            if (c in TRAILING) {
                e--
            } else if (c == ')') {
                var close = 0
                var open = 0
                for (n in from until e) {
                    if (text[n] == ')') close++ else if (text[n] == '(') open++
                }
                if (close > open) e-- else break
            } else {
                break
            }
        }
        return e
    }

    private fun String.removeSuffixLine(): String {
        val m = LINE_SUFFIX.find(this) ?: return this
        return substring(0, m.range.first)
    }

    private fun rejected(path: String): Boolean {
        if (path.isEmpty() || path.length > MAX_TOKEN) return true
        if (path.contains("://") || path.startsWith("//")) return true
        if (path[0] == '~' || path[0] == '-') return true
        var i = 0
        while (i < path.length) {
            val cp = path.codePointAt(i)
            if ((cp < 0x10000 && cp.toChar() in REJECT_CHARS) || hidden(cp)) return true
            i += Character.charCount(cp)
        }
        return false
    }

    /** A control, bidi, invisible, separator or unassigned code point: never part of a path the reader can see. */
    private fun hidden(cp: Int): Boolean {
        if (cp == ' '.code) return false // spaces inside a code span are allowed
        if (Character.isISOControl(cp) || Character.isWhitespace(cp) || Character.isSpaceChar(cp)) return true
        return when (Character.getType(cp)) {
            Character.FORMAT.toInt(), Character.LINE_SEPARATOR.toInt(), Character.PARAGRAPH_SEPARATOR.toInt(),
            Character.UNASSIGNED.toInt(), Character.PRIVATE_USE.toInt(), Character.SURROGATE.toInt() -> true
            else -> false
        }
    }

    private fun knownFile(path: String): Boolean {
        val name = path.substringAfterLast('/')
        if (name.isEmpty()) return false
        val ext = name.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT)
        return ext in ALLOW || name.lowercase(java.util.Locale.ROOT) in NAMES
    }

    /** `.` and `..` folded, empty segments dropped; null when `..` climbs out of the root. */
    internal fun normalize(path: String): String? {
        val parts = ArrayList<String>()
        for (seg in path.split('/')) {
            when (seg) {
                "", "." -> Unit
                ".." -> if (parts.isEmpty()) return null else parts.removeAt(parts.lastIndex)
                else -> parts.add(seg)
            }
        }
        return "/" + parts.joinToString("/")
    }

    /** `%XX` UTF-8 decoding; a bad escape (or invalid UTF-8) is null. */
    private fun percentDecode(s: String): String? {
        if (s.indexOf('%') < 0) return s
        val bytes = java.io.ByteArrayOutputStream(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '%') {
                if (i + 2 >= s.length) return null
                val hi = Character.digit(s[i + 1], 16)
                val lo = Character.digit(s[i + 2], 16)
                if (hi < 0 || lo < 0) return null
                bytes.write(hi * 16 + lo)
                i += 3
            } else {
                for (b in c.toString().toByteArray(Charsets.UTF_8)) bytes.write(b.toInt())
                i++
            }
        }
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
            .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
        return try {
            decoder.decode(java.nio.ByteBuffer.wrap(bytes.toByteArray())).toString()
        } catch (_: java.nio.charset.CharacterCodingException) {
            null
        }
    }
}
