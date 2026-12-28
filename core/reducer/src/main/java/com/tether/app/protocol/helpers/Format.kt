package com.tether.app.protocol.helpers

import com.tether.app.protocol.i18n.dateFormatter
import com.tether.app.protocol.i18n.DateKind
import com.tether.app.protocol.fold.numberToString
import com.tether.app.protocol.i18n.I18n
import com.tether.app.protocol.i18n.perLanguage
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.tree.JsNull
import com.tether.app.protocol.tree.JsNum
import com.tether.app.protocol.tree.JsStr
import com.tether.app.protocol.tree.JsValue
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

/**
 * T2.2: faithful port of lib/format.ts (tether @ PARITY_BASE). Pure; the clock is a parameter.
 *
 * The web formats three branches with the HOST locale (`toLocale*String(undefined, …)`), which
 * the conformance corpus deliberately does not record: [relativeTime] ≥ 7 days, [absoluteTime]
 * and [clockTime]'s finite branch. Here they take a [Locale] and [ZoneId] and render the en-US
 * shape of the web's option bag (unit-tested against java.time, corpus-uncovered).
 */
object Format {

    // lib/format.ts:3
    val statusCopy: Map<String, String> by perLanguage {
        linkedMapOf(
            "ready" to tr("Ready"),
            "active" to tr("Active"),
            "waiting" to tr("Needs you"),
            "exited" to tr("Ended"),
        )
    }

    // lib/format.ts:10
    fun compactPath(value: String, root: String): String {
        if (value.isEmpty()) return "—"
        // `value.replace(root, "~")` with a string pattern replaces the FIRST occurrence only.
        return if (root.isNotEmpty() && value.startsWith(root)) value.replaceFirst(root, "~") else value
    }

    // lib/format.ts:15
    fun projectName(value: String): String = value.split("/").lastOrNull { it.isNotEmpty() } ?: tr("Root")

    /** lib/format.ts:22-34 relativeParts: null = "now" (< 1 min); else unit + count; unit "date" = 7 days or more. */
    private fun relativeBucket(timestamp: Double, nowMs: Double): Pair<Char, Double>? {
        val seconds = max(0.0, floor((nowMs - timestamp) / 1000))
        if (seconds < 60) return null
        val minutes = floor(seconds / 60)
        if (minutes < 60) return 'm' to minutes
        val hours = floor(minutes / 60)
        if (hours < 24) return 'h' to hours
        val days = floor(hours / 24)
        if (days < 7) return 'd' to days
        return 'D' to days
    }

    // toLocaleDateString(undefined, { month: "short", day: "numeric" }) → en-US "Sep 24".
    private fun shortDate(timestamp: Double, locale: Locale, zone: ZoneId): String =
        dateFormatter(DateKind.DayMonth, "MMM d", locale).format(instant(timestamp, zone))

    // lib/format.ts:19 — the ≥ 7-day branch is host-locale formatted on the web (corpus-uncovered).
    fun relativeTime(
        timestamp: Double,
        nowMs: Double = System.currentTimeMillis().toDouble(),
        locale: Locale = I18n.locale(Locale.getDefault()),
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val (unit, n) = relativeBucket(timestamp, nowMs) ?: return tr("now")
        val count = numberToString(n)
        return when (unit) {
            'm' -> tr("{minutes}m", "minutes" to count)
            'h' -> tr("{hours}h", "hours" to count)
            'd' -> tr("{days}d", "days" to count)
            else -> shortDate(timestamp, locale, zone)
        }
    }

    // lib/format.ts:53 relativeTimeAgo (GH #271): "just now", "5m ago", and a bare date from 7 days (no suffix).
    fun relativeTimeAgo(
        timestamp: Double,
        nowMs: Double = System.currentTimeMillis().toDouble(),
        locale: Locale = I18n.locale(Locale.getDefault()),
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val (unit, n) = relativeBucket(timestamp, nowMs) ?: return tr("just now")
        val count = numberToString(n)
        return when (unit) {
            'm' -> tr("{minutes}m ago", "minutes" to count)
            'h' -> tr("{hours}h ago", "hours" to count)
            'd' -> tr("{days}d ago", "days" to count)
            else -> shortDate(timestamp, locale, zone)
        }
    }

    // lib/format.ts:37 — host-locale formatted on the web (corpus-uncovered).
    // toLocaleString(undefined, { year: "numeric", month: "short", day: "numeric", hour: "2-digit",
    // minute: "2-digit" }) → en-US "Sep 24, 2026, 09:05 AM".
    fun absoluteTime(timestamp: Double, locale: Locale = I18n.locale(Locale.getDefault()), zone: ZoneId = ZoneId.systemDefault()): String =
        dateFormatter(DateKind.DayMonthYearTime, "MMM d, yyyy, hh:mm a", locale).format(instant(timestamp, zone))

    // lib/format.ts:43 — Intl.NumberFormat("en", { notation: "compact", maximumFractionDigits: 1 }).
    fun compactNumber(value: JsValue?): String {
        val d = (value as? JsNum)?.value
        if (d == null || !d.isFinite()) return "—"
        return compactEn(d)
    }

    fun compactNumber(value: Double): String = compactNumber(JsNum(value))

    // lib/format.ts:48
    fun resetTime(timestamp: JsValue?, nowMs: Double = System.currentTimeMillis().toDouble()): String {
        val ts = (timestamp as? JsNum)?.value
        if (ts == null || !ts.isFinite()) return ""
        val minutes = max(0.0, ceil((ts - nowMs) / 60_000))
        if (minutes == 0.0) return tr("resets in 0m")
        if (minutes < 60) return tr("resets in {minutes}m", "minutes" to numberToString(minutes))
        val hours = floor(minutes / 60)
        if (hours < 24) return tr("resets in {hours}h {minutes}m", "hours" to numberToString(hours), "minutes" to numberToString(minutes % 60))
        return tr("resets in {days}d {hours}h", "days" to numberToString(floor(hours / 24)), "hours" to numberToString(hours % 24))
    }

    // lib/format.ts:59 — the finite branch is host-locale formatted on the web (corpus-uncovered).
    // toLocaleTimeString(undefined, { hour: "2-digit", minute: "2-digit" }) → en-US "09:05 AM".
    fun clockTime(
        timestamp: JsValue?,
        locale: Locale = I18n.locale(Locale.getDefault()),
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val ts = (timestamp as? JsNum)?.value
        if (ts == null || !ts.isFinite()) return ""
        return dateFormatter(DateKind.Time, "hh:mm a", locale).format(instant(ts, zone))
    }

    // lib/format.ts:64
    fun providerGlyph(provider: JsValue?): String = when ((provider as? JsStr)?.value) {
        "claude" -> "C"
        "codex" -> "X"
        "opencode" -> "O"
        "reasonix" -> "R"
        "pi" -> "P"
        "gemini", "antigravity" -> "G"
        else -> "?"
    }

    fun providerGlyph(provider: String?): String = providerGlyph(if (provider == null) JsNull else JsStr(provider))

    private fun instant(ms: Double, zone: ZoneId) = Instant.ofEpochMilli(ms.toLong()).atZone(zone)

    /** UTC, the corpus environment's zone. */
    val UTC: ZoneId = ZoneOffset.UTC

    // CLDR "en" short compact decimal: K (10^3), M (10^6), B (10^9), T (10^12); nothing larger, so
    // 10^15 prints as "1000T" and 10^16 as "10,000T" (min2 grouping). The value is scaled on its DECIMAL digits (as ICU does), rounded
    // half-expand to one fraction digit, and re-bucketed when rounding carries it to 1000 of a unit.
    private val SUFFIXES = listOf("", "K", "M", "B", "T")

    /** Intl "pt-BR" compact's units, each after a no-break space: 1,3 mil; 28,4 mi. */
    private val PT_SUFFIXES = listOf("", "\u00a0mil", "\u00a0mi", "\u00a0bi", "\u00a0tri")

    private fun compactEn(value: Double): String {
        val decimal = BigDecimal(numberToString(kotlin.math.abs(value))) // shortest digits, as ICU sees them
        var unit = if (decimal.signum() == 0) 0 else ((decimal.precision() - decimal.scale() - 1) / 3).coerceIn(0, SUFFIXES.size - 1)
        var rounded = decimal.movePointLeft(3 * unit).setScale(1, RoundingMode.HALF_UP)
        if (rounded >= BigDecimal(1000) && unit < SUFFIXES.size - 1) {
            unit += 1
            rounded = decimal.movePointLeft(3 * unit).setScale(1, RoundingMode.HALF_UP)
        }
        val plain = rounded.stripTrailingZeros().let { if (it.scale() < 0) it.setScale(0) else it }.toPlainString()
        // Compact notation groups with ICU's "min2" strategy: a separator only once the integer part
        // has 5+ digits, so "1000T" but "10,000T" (only the T range can get there).
        val integer = plain.substringBefore('.')
        val portuguese = I18n.locale(Locale.US) != Locale.US
        val grouped = if (integer.length >= 5) integer.reversed().chunked(3).joinToString(if (portuguese) "." else ",").reversed() else integer
        val digits = grouped + I18n.decimalText(plain.substring(integer.length))
        // ECMA-402 signDisplay "auto": a sign for every negative number, negative zero included.
        val sign = if (value < 0 || (value == 0.0 && 1 / value < 0)) "-" else ""
        return sign + digits + (if (portuguese) PT_SUFFIXES else SUFFIXES)[unit]
    }
}
