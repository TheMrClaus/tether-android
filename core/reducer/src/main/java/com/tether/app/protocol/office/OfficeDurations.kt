package com.tether.app.protocol.office

import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn

// Port of the two console duration formatters the office view injects (components/overview/overview-format.ts:3-25, andpar-ref 83ac0ea5).
// Kept on Double here (the web's number; NaN and +-Infinity read as "<1m"): core/reducer cannot see feature/overview's Long-based OverviewFormat.
/** The two formatters the view takes as an injected pair (office-view.ts:142). */
interface DurationFormats {
    fun formatDuration(ms: Double): String
    fun describeDuration(ms: Double): String
}

object OfficeDurations : DurationFormats {
    /** Compact elapsed time: "<1m", "4m", "2h 14m", "3d". */
    override fun formatDuration(ms: Double): String {
        if (!ms.isFinite() || ms < 60_000) return tr("<1m")
        val minutes = Math.floor(ms / 60_000).toLong()
        if (minutes < 60) return tr("{minutes}m", "minutes" to minutes)
        val hours = minutes / 60
        val wholeHours = tr("{hours}h", "hours" to hours)
        if (hours < 24) return if (minutes % 60 != 0L) "$wholeHours ${tr("{minutes}m", "minutes" to minutes % 60)}" else wholeHours
        return tr("{days}d", "days" to hours / 24)
    }

    /** Spoken form of [formatDuration], for screen readers and titles. */
    override fun describeDuration(ms: Double): String {
        if (!ms.isFinite() || ms < 60_000) return tr("less than a minute")
        val minutes = Math.floor(ms / 60_000).toLong()
        if (minutes < 60) return trn(plural(minutes), "{n} minute", "{n} minutes", "n" to minutes)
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

    /** The plural selector of a count that may not fit an Int; the drawn number stays whole. */
    private fun plural(count: Long): Int = count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
}
