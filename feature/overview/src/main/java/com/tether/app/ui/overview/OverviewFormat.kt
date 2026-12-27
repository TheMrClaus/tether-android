package com.tether.app.ui.overview

import com.tether.app.protocol.i18n.trn
import com.tether.app.protocol.i18n.tr
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.max

/**
 * T15.2: components/overview/overview-format.ts — small, pure display helpers. No clock reads:
 * callers pass `now`.
 */
object OverviewFormat {

    /** overview-format.ts:4 — compact elapsed time: "<1m", "4m", "2h 14m", "3d". */
    fun duration(ms: Long): String {
        if (ms < 60_000) return tr("<1m")
        val minutes = ms / 60_000
        if (minutes < 60) return tr("{minutes}m", "minutes" to minutes)
        val hours = minutes / 60
        val wholeHours = tr("{hours}h", "hours" to hours)
        if (hours < 24) return if (minutes % 60 != 0L) "$wholeHours ${tr("{minutes}m", "minutes" to minutes % 60)}" else wholeHours
        return tr("{days}d", "days" to hours / 24)
    }

    /** overview-format.ts:14 — the spoken form of [duration], for TalkBack. */
    fun describeDuration(ms: Long): String {
        if (ms < 60_000) return tr("less than a minute")
        val minutes = ms / 60_000
        if (minutes < 60) return minuteWords(minutes)
        val hours = minutes / 60
        if (hours < 24) {
            val rest = minutes % 60
            return when {
                rest == 0L -> trn(plural(hours), "{n} hour", "{n} hours", "n" to hours)
                hours == 1L -> trn(plural(rest), "1 hour {n} minute", "1 hour {n} minutes", "n" to rest)
                else -> trn(plural(rest), "{hours} hours {n} minute", "{hours} hours {n} minutes", "n" to rest, "hours" to hours)
            }
        }
        val days = hours / 24
        return trn(plural(days), "{n} day", "{n} days", "n" to days)
    }

    private fun minuteWords(minutes: Long): String = trn(plural(minutes), "{n} minute", "{n} minutes", "n" to minutes)

    /** The plural selector of a count that may not fit an Int (a hostile timestamp); the drawn number stays whole. */
    private fun plural(count: Long): Int = count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

    private val clock = DateTimeFormatter.ofPattern("HH:mm")

    /** overview-format.ts:27 — `toLocaleTimeString([], {hour: "2-digit", minute: "2-digit", hourCycle: "h23"})`. */
    fun clock(ts: Long, zone: ZoneId = ZoneId.systemDefault()): String = clock.format(Instant.ofEpochMilli(ts).atZone(zone))

    /** overview-format.ts:32 — "just now" / "3m ago"; "" when unknown. */
    fun ago(ts: Long?, now: Long): String {
        if (ts == null || ts == 0L) return ""
        val delta = max(0L, now - ts)
        if (delta < 60_000) return tr("just now")
        return tr("{duration} ago", "duration" to duration(delta))
    }
}
