package com.tether.app.ui.log

import com.tether.app.protocol.i18n.I18n
import com.tether.app.protocol.i18n.dateFormatter
import com.tether.app.protocol.i18n.DateKind
import com.tether.app.client.LabelText

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tether.app.client.ServerStats
import com.tether.app.client.StatsResult
import com.tether.app.client.isWarning
import com.tether.app.protocol.LogEntry
import com.tether.app.protocol.fold.numberToString
import com.tether.app.protocol.i18n.perLanguage
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn
import com.tether.app.protocol.model.AgentSession
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.floor
import kotlin.math.max

/*
 * The pure half of components/log-dialog.tsx (tether @ PARITY_BASE 7d65611): what each row, tile
 * and meta line prints, and which entries show under the filters. The composables in LogDialog.kt
 * only lay these strings out.
 */

/** The level filter (log-dialog.tsx `levelFilter`: "all" | "warn"). */
enum class LogLevelFilter { All, Warnings }

/** The session filter's "every session" value (log-dialog.tsx `sessionFilter` "all"). */
const val AllSessions = "all"

/**
 * What the web keeps in the always-mounted `<dialog>`'s own state, so it survives a close and
 * reopen exactly as there: both filters, the last stats snapshot and the last stats error.
 */
@Stable
class LogDialogState(
    level: LogLevelFilter = LogLevelFilter.All,
    session: String = AllSessions,
    stats: ServerStats? = null,
    statsError: String = "",
) {
    var level by mutableStateOf(level)
    var session by mutableStateOf(session)
    var stats by mutableStateOf(stats)
        private set
    var statsError by mutableStateOf(statsError)
        private set

    /** refreshStats: a success replaces the snapshot and clears the error; a failure keeps the old snapshot. */
    fun onStats(result: StatsResult) {
        when (result) {
            is StatsResult.Loaded -> {
                stats = result.stats
                statsError = ""
            }
            is StatsResult.Failed -> statsError = result.message
        }
    }
}

/** One session the log mentions, for the filter menu. */
data class LoggedSession(val id: String, val name: String)

object LogReadings {

    /** log-dialog.tsx `EVENT_LABEL`: prose for the structured event slugs. */
    val EventLabels: Map<String, String> by perLanguage {
        mapOf(
            "turn.start" to tr("Turn started"),
            "turn.end" to tr("Turn ended"),
            "turn.error" to tr("Turn error"),
            "session.evict" to tr("Session evicted"),
            "session.recycle" to tr("Session recycled"),
            "background.abandoned" to tr("Background work abandoned"),
            "background.interrupted" to tr("Background work interrupted"),
            "watchdog.fired" to tr("Watchdog interrupted turn"),
            "lease.collision" to tr("Lease collision"),
        )
    }

    val EmptyText: String get() = tr("No events logged yet. Turn and lifecycle events appear here as they happen.")

    /** `EVENT_LABEL[entry.event] || entry.event`. */
    fun label(entry: LogEntry): String = EventLabels[entry.event] ?: LabelText.label(entry.event)

    /** log-dialog.tsx `entryDetail`: the event-specific trailing detail, " · " separated. */
    fun detail(entry: LogEntry): String {
        val parts = mutableListOf<String>()
        if (entry.event == "turn.end") {
            entry.outcome?.let(parts::add)
            entry.durationMs?.let { parts.add("${I18n.decimalText(toFixed1(it / 1000))}s") }
            if (entry.continuation) parts.add(tr("continuation"))
        } else if (entry.event == "turn.start" && entry.continuation) {
            parts.add(tr("continuation"))
        } else if (entry.reason != null) {
            parts.add(entry.reason!!)
        }
        entry.outstanding?.let { parts.add(trn(if (it % 1.0 == 0.0) it.toInt() else 2, "{n} outstanding", "{n} outstanding", "n" to numberToString(it))) }
        entry.message?.let(parts::add)
        return parts.joinToString(" · ")
    }

    /** `shortId`: the first 8 characters and an ellipsis when longer. */
    fun shortId(value: String?): String {
        if (value.isNullOrEmpty()) return ""
        return if (value.length > 8) "${value.take(8)}…" else value
    }

    /** `uptime`: 45s, 12m, 3h 7m, 2d 5h. */
    fun uptime(ms: Long): String {
        val seconds = max(0L, floor(ms / 1000.0).toLong())
        if (seconds < 60) return tr("{seconds}s", "seconds" to seconds)
        val minutes = seconds / 60
        if (minutes < 60) return tr("{minutes}m", "minutes" to minutes)
        val hours = minutes / 60
        if (hours < 24) return "${tr("{hours}h", "hours" to hours)} ${tr("{minutes}m", "minutes" to minutes % 60)}"
        return "${tr("{days}d", "days" to hours / 24)} ${tr("{hours}h", "hours" to hours % 24)}"
    }

    /** `mib`: `Math.round(bytes / 2^20)` MB. */
    fun mib(bytes: Long): String = "${floor(bytes / (1024.0 * 1024.0) + 0.5).toLong()} MB"

    /**
     * `clockTime`: `toLocaleTimeString(undefined, { hour/minute/second: "2-digit" })`, the en-US
     * form "09:05:03 AM" — the same fixed pattern the lib/format.ts port uses for its clock time.
     */
    fun clockTime(ts: Long, locale: Locale = Locale.getDefault(), zone: ZoneId = ZoneId.systemDefault()): String =
        dateFormatter(DateKind.TimeSeconds, "hh:mm:ss a", locale).format(Instant.ofEpochMilli(ts).atZone(zone))

    /** `nameBySid`: sid → session name. */
    fun namesById(sessions: List<AgentSession>): Map<String, String> = sessions.associate { it.id to LabelText.label(it.name) }

    /** A row's session label: its name, else its short id (`nameBySid.get(sid) || shortId(sid)`). */
    fun sessionName(sid: String, names: Map<String, String>): String = names[sid]?.takeIf { it.isNotEmpty() } ?: shortId(sid)

    /** `loggedSessions`: every sid the log mentions, in first-seen order, for the filter menu. */
    fun loggedSessions(entries: List<LogEntry>, names: Map<String, String>): List<LoggedSession> =
        entries.mapNotNull { it.sid?.takeIf(String::isNotEmpty) }.distinct().map { LoggedSession(it, sessionName(it, names)) }

    /** `filtered`: the entries the filters let through, newest first. */
    fun filtered(entries: List<LogEntry>, level: LogLevelFilter, session: String): List<LogEntry> =
        entries.filter { entry ->
            (level != LogLevelFilter.Warnings || entry.isWarning) && (session == AllSessions || entry.sid == session)
        }.asReversed()

    /** `warnCount`: every entry that is not `info`. */
    fun warnCount(entries: List<LogEntry>): Int = entries.count { it.isWarning }

    /** The Engine meta line: `mode · persistent`, or "terminal only" without a mode. */
    fun engine(stats: ServerStats): String =
        LabelText.label(stats.headlessMode).takeIf { it.isNotEmpty() }?.let { if (stats.headlessPersistent) "$it · persistent" else it } ?: tr("terminal only")

    fun sessions(stats: ServerStats): String = tr("{total} total · {chat} chat", "total" to stats.sessionsTotal, "chat" to (stats.sessionsHeadless ?: 0))

    fun memory(stats: ServerStats): String = tr("{rss} rss · {heap} heap", "rss" to mib(stats.memoryRss), "heap" to mib(stats.memoryHeapUsed))

    /** The Active-turns tile caption: "Active turns", plus " / max" when the server caps concurrency. */
    fun activeTurnsCaption(stats: ServerStats): String {
        val cap = stats.runtime?.maxConcurrentTurns ?: 0
        return if (stats.runtime != null && cap > 0) tr("Active turns / {cap}", "cap" to cap) else tr("Active turns")
    }

    /** JS `Number.prototype.toFixed(1)` for a finite double (exact decimal, ties away from zero). */
    private fun toFixed1(value: Double): String =
        if (value.isFinite()) BigDecimal(value).setScale(1, RoundingMode.HALF_UP).toPlainString() else numberToString(value)
}
