package com.tether.app.protocol.office

import com.tether.app.protocol.i18n.tr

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
        if (minutes < 60) return "$minutes minute${if (minutes == 1L) "" else "s"}"
        val hours = minutes / 60
        if (hours < 24) {
            val rest = minutes % 60
            return "$hours hour${if (hours == 1L) "" else "s"}${if (rest != 0L) " $rest minute${if (rest == 1L) "" else "s"}" else ""}"
        }
        val days = hours / 24
        return "$days day${if (days == 1L) "" else "s"}"
    }
}
