package com.tether.app.ui.util

import com.tether.app.protocol.helpers.Format
import com.tether.app.protocol.i18n.datePattern
import com.tether.app.protocol.i18n.DateKind
import com.tether.app.protocol.helpers.SpinnerWords
import com.tether.app.protocol.i18n.I18n
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.floor
import kotlin.math.max

/** Ports of aidash lib/format.ts + lib/elapsed.mjs — keep the copy identical. */

fun statusCopy(status: String): String = when (status) {
    "ready" -> tr("Ready")
    "active" -> tr("Active")
    "waiting" -> tr("Needs you")
    "exited" -> tr("Ended")
    else -> status
}

fun providerGlyph(provider: String?): String = when (provider) {
    "claude" -> "C"
    "codex" -> "X"
    "opencode" -> "O"
    "reasonix" -> "R"
    "pi" -> "P"
    "gemini", "antigravity" -> "G"
    else -> "?"
}

fun projectName(path: String): String =
    path.split("/").lastOrNull { it.isNotBlank() } ?: tr("Root")

fun compactPath(value: String?, root: String?): String {
    if (value.isNullOrEmpty()) return "—"
    return if (!root.isNullOrEmpty() && value.startsWith(root)) value.replaceFirst(root, "~") else value
}

/** "now" / "5m" / "3h" / "2d" / "Jul 4" — relative to [now] millis. */
fun relativeTime(timestamp: Long, now: Long): String {
    val seconds = max(0L, (now - timestamp) / 1000)
    if (seconds < 60) return tr("now")
    val minutes = seconds / 60
    if (minutes < 60) return tr("{minutes}m", "minutes" to minutes)
    val hours = minutes / 60
    if (hours < 24) return tr("{hours}h", "hours" to hours)
    val days = hours / 24
    if (days < 7) return tr("{days}d", "days" to days)
    return SimpleDateFormat(datePattern(DateKind.DayMonth, "MMM d"), I18n.locale(Locale.getDefault())).format(Date(timestamp))
}

/** Compact elapsed label: "42s", "3m 7s", then a clock past an hour. */
fun elapsedLabel(seconds: Long?): String {
    if (seconds == null || seconds < 0) return ""
    if (seconds < 60) return tr("{seconds}s", "seconds" to seconds)
    val minutes = seconds / 60
    val remainder = seconds % 60
    if (minutes < 60) return if (remainder > 0) {
        tr("{minutes}m {remainder}s", "minutes" to minutes, "remainder" to remainder)
    } else {
        tr("{minutes}m", "minutes" to minutes)
    }
    val hours = minutes / 60
    return "%d:%02d:%02d".format(hours, minutes % 60, remainder)
}

/** Intl compact-notation equivalent: 950 -> "950", 1234 -> "1.2K", 2_400_000 -> "2.4M". */
fun compactNumber(value: Long?): String {
    if (value == null) return "—"
    // Another language takes the reducer's compact form ("1,5 mil"). English keeps this one, which rounds down.
    if (I18n.locale(Locale.US) != Locale.US) return Format.compactNumber(value.toDouble())
    val abs = if (value < 0) -value else value
    if (abs < 1000) return value.toString()
    val units = listOf(1_000_000_000L to "B", 1_000_000L to "M", 1_000L to "K")
    for ((divisor, suffix) in units) {
        if (abs >= divisor) {
            val scaled = floor(value.toDouble() / divisor * 10) / 10
            return if (scaled == floor(scaled)) "${scaled.toLong()}$suffix" else "$scaled$suffix"
        }
    }
    return value.toString()
}

fun tokenLabel(value: Long): String = trn(
    value.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
    "{count} token",
    "{count} tokens",
    "count" to compactNumber(value),
)

// --- Spinner vocabulary: the one list, [SpinnerWords.SPINNER_WORDS] in core/reducer ---

/** FNV-1a, same avalanche as the web client so both show the same word. */
private fun fnv1a(text: String): Long {
    var value = 0x811c9dc5L
    for (ch in text) {
        value = value xor ch.code.toLong()
        value = (value * 0x01000193L) and 0xffffffffL
    }
    return value
}

/** The spinner word for run [runIndex] of [turnId] — keyed on the RUN, never a clock. */
fun spinnerWordFor(turnId: String?, runIndex: Int?): String {
    val run = if (runIndex != null && runIndex > 0) runIndex else 0
    val seed = fnv1a(turnId ?: "")
    val words = SpinnerWords.SPINNER_WORDS
    val index = ((seed + run.toLong() * 47L) % words.size).toInt()
    return words[index]
}

/** aidash telemetry-readings.estimatedUSD(value, "compact"): "$1.23" / "$0.0045". */
fun estimatedUsd(value: Double?): String {
    if (value == null || !value.isFinite()) return "—"
    val digits = if (kotlin.math.abs(value) >= 0.01) 2 else 4
    val format = java.text.NumberFormat.getCurrencyInstance(I18n.locale(java.util.Locale.US))
    // US dollars in every language; only the number format follows it.
    format.currency = java.util.Currency.getInstance("USD")
    format.minimumFractionDigits = digits
    format.maximumFractionDigits = digits
    return format.format(value)
}
