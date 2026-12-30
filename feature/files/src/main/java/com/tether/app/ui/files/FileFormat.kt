package com.tether.app.ui.files

import com.tether.app.protocol.i18n.I18n
import com.tether.app.protocol.i18n.portugueseDatePattern
import com.tether.app.protocol.i18n.DateKind
import com.tether.app.client.WorkspaceFileEntry
import com.tether.app.protocol.helpers.jsToFixed
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** workspace-file-browser.tsx PreviewKind. */
enum class PreviewKind { Image, Video, Audio, Text, Unsupported }

/** The web's extension tables, verbatim (workspace-file-browser.tsx 31-39). */
object FileKinds {
    val IMAGE_EXTENSIONS = setOf("png", "apng", "jpg", "jpeg", "webp", "gif", "svg", "avif")
    val VIDEO_EXTENSIONS = setOf("mp4", "m4v", "webm", "mov", "mkv")
    val AUDIO_EXTENSIONS = setOf("mp3", "m4a", "aac", "wav", "ogg", "oga", "opus", "flac")
    val TEXT_EXTENSIONS = setOf(
        "c", "cc", "conf", "cpp", "css", "csv", "go", "h", "hpp", "html", "htm", "ini",
        "java", "js", "jsx", "json", "log", "md", "mjs", "cjs", "php", "properties", "py",
        "rb", "rs", "sh", "sql", "toml", "ts", "tsx", "txt", "xml", "yaml", "yml",
    )
    val TEXT_FILENAMES = setOf("dockerfile", "license", "makefile", "readme")

    /** web `extension(name)`: after the last dot, lower-cased; "" without one. */
    fun extension(name: String): String {
        val index = name.lastIndexOf('.')
        return if (index > -1) name.substring(index + 1).lowercase(Locale.ROOT) else ""
    }

    /** web `previewKind(entry)`. */
    fun previewKind(name: String): PreviewKind {
        val suffix = extension(name)
        return when {
            suffix in IMAGE_EXTENSIONS -> PreviewKind.Image
            suffix in VIDEO_EXTENSIONS -> PreviewKind.Video
            suffix in AUDIO_EXTENSIONS -> PreviewKind.Audio
            suffix in TEXT_EXTENSIONS || name.lowercase(Locale.ROOT) in TEXT_FILENAMES -> PreviewKind.Text
            else -> PreviewKind.Unsupported
        }
    }

    fun previewKind(entry: WorkspaceFileEntry): PreviewKind = previewKind(entry.name)

    /** Every image kind the web previews has a native preview: bitmaps are decoded, an SVG is rasterised ([SvgImages]). */
    fun nativeImage(name: String): Boolean = previewKind(name) == PreviewKind.Image

    fun isSvg(name: String): Boolean = previewKind(name) == PreviewKind.Image && extension(name) == "svg"
}

/** The host's locale and time zone for [FileFormat.modified] (the web's `Intl` default). */
data class FileFormatEnv(val locale: Locale = Locale.getDefault(), val zone: ZoneId = ZoneId.systemDefault(), val now: Instant? = null)

object FileFormat {
    private val UNITS = listOf("KB", "MB", "GB", "TB")

    /** web `formatSize(bytes)`, with JS toFixed rounding. */
    fun size(bytes: Long): String {
        if (bytes < 0) return "—"
        if (bytes < 1024) return "$bytes B"
        var value = bytes / 1024.0
        var unit = UNITS[0]
        var index = 1
        while (index < UNITS.size && value >= 1024) {
            value /= 1024
            unit = UNITS[index]
            index += 1
        }
        return "${if (value >= 10) jsToFixed(value, 0) else I18n.decimalText(jsToFixed(value, 1))} $unit"
    }

    /**
     * web `formatModified(value)`: `Intl.DateTimeFormat(undefined, {dateStyle: "medium",
     * timeStyle: "short"})` — "Jan 1, 2026, 12:00 AM" in en-US. CLDR's narrow no-break space
     * before the day period is written as a plain space, as Chrome renders it.
     */
    fun modified(value: Double, env: FileFormatEnv = FileFormatEnv()): String {
        if (!value.isFinite()) return "—"
        val formatter = (
            portugueseDatePattern(DateKind.DayMonthYearTime)?.let { DateTimeFormatter.ofPattern(it, I18n.locale(env.locale)) }
                ?: DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(env.locale)
            ).withZone(env.zone)
        return formatter.format(Instant.ofEpochMilli(value.toLong())).replace('\u202F', ' ').replace('\u00A0', ' ')
    }

    /**
     * web `formatModified` of the browser list and preview footer (workspace-file-browser.tsx 101-111): `{day, month short,
     * hour 2-digit, minute 2-digit}`, the year only when it is not the current one: "Dec 18, 09:52 AM". The hour keeps two
     * digits (ICU's best pattern keeps the skeleton's own width, so "h" is widened to "hh" and "H" to "HH").
     */
    fun listModified(value: Double, env: FileFormatEnv = FileFormatEnv(), now: Instant = env.now ?: Instant.now()): String {
        if (!value.isFinite()) return "—"
        val moment = Instant.ofEpochMilli(value.toLong()).atZone(env.zone)
        val sameYear = moment.year == now.atZone(env.zone).year
        portugueseDatePattern(if (sameYear) DateKind.DayMonthTime else DateKind.DayMonthYearTime)?.let {
            return DateTimeFormatter.ofPattern(it, I18n.locale(env.locale)).withZone(env.zone).format(moment)
        }
        val skeleton = (if (sameYear) "" else "y") + "MMMd" + "jjmm"
        var pattern = android.text.format.DateFormat.getBestDateTimePattern(env.locale, skeleton)
        pattern = widenHour(pattern)
        return DateTimeFormatter.ofPattern(pattern, env.locale).withZone(env.zone).format(moment)
            .replace('\u202F', ' ').replace('\u00A0', ' ')
    }

    /** Pads a one-letter hour field (h, H, k, K) to two letters, leaving quoted text alone. */
    internal fun widenHour(pattern: String): String {
        val out = StringBuilder()
        var quoted = false
        var i = 0
        while (i < pattern.length) {
            val c = pattern[i]
            if (c == '\'') { quoted = !quoted; out.append(c); i++; continue }
            if (!quoted && c in "hHkK") {
                var j = i
                while (j < pattern.length && pattern[j] == c) j++
                out.append(c).append(c.toString().repeat(maxOf(j - i, 2) - 1))
                i = j
                continue
            }
            out.append(c)
            i++
        }
        return out.toString()
    }
}

/**
 * A server-supplied file name made safe to use as ONE local file name (a SAF "create document"
 * suggestion or a shared copy's name). The name is untrusted: it may carry separators, `..`,
 * control or invisible characters, or be absurdly long. The result never contains a separator,
 * is never `.`/`..`/empty/hidden, carries no control, bidi or zero-width character, and is at
 * most [MAX_LOCAL_BYTES] bytes of UTF-8 (file systems count bytes, and a CJK or emoji name is
 * three or four a character) without splitting a character; the extension survives.
 */
object LocalNames {
    const val MAX_LOCAL_BYTES = 200
    private const val FALLBACK = "file"

    /** Bidi overrides / isolates / marks can disguise an extension ("txt.exe" shown as "exe.txt"). */
    private fun isBidi(ch: Char) = ch in '\u202A'..'\u202E' || ch in '\u2066'..'\u2069' || ch == '\u200E' || ch == '\u200F' || ch == '\u061C'

    /** Zero-width characters make two names look alike; they are dropped. */
    private fun isZeroWidth(ch: Char) = ch in '\u200B'..'\u200D' || ch == '\uFEFF'

    fun safe(serverName: String): String {
        // Only the last path segment, whichever separator the server used.
        val last = serverName.substringAfterLast('/').substringAfterLast('\\')
        val cleaned = buildString {
            for (ch in last) {
                when {
                    isZeroWidth(ch) -> Unit
                    ch.code < 0x20 || ch.code == 0x7F || ch == '\u2028' || ch == '\u2029' -> append('_')
                    ch in "<>:\"|?*" -> append('_')
                    isBidi(ch) -> append('_')
                    else -> append(ch)
                }
            }
        }.trim().trimStart('.').trimEnd('.', ' ')
        if (cleaned.isEmpty()) return FALLBACK
        if (utf8(cleaned) <= MAX_LOCAL_BYTES) return cleaned
        val dot = cleaned.lastIndexOf('.')
        val ext = if (dot > 0 && cleaned.length - dot <= 16) cleaned.substring(dot) else ""
        val stem = takeBytes(cleaned.substring(0, cleaned.length - ext.length), MAX_LOCAL_BYTES - utf8(ext)).trimEnd('.', ' ')
        return (stem + ext).ifEmpty { FALLBACK }
    }

    private fun utf8(text: String) = text.toByteArray(Charsets.UTF_8).size

    /** The longest prefix of whole code points that fits in [budget] bytes. */
    private fun takeBytes(text: String, budget: Int): String {
        var bytes = 0
        var end = 0
        while (end < text.length) {
            val cp = text.codePointAt(end)
            val size = String(Character.toChars(cp)).toByteArray(Charsets.UTF_8).size
            if (bytes + size > budget) break
            bytes += size
            end += Character.charCount(cp)
        }
        return text.substring(0, end)
    }
}
