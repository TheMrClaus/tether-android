package com.tether.app.ui.usage

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.tether.app.client.ServiceOpenSource
import com.tether.app.client.UsageAnalytics
import com.tether.app.client.UsageCall
import com.tether.app.client.UsageFailure
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn
import java.time.Instant
import java.time.ZoneOffset

/** usage-dashboard.tsx:60-64 `RANGES`: the key, the label, the days (null = all) and the key's name. */
enum class UsageRange(val key: String, val days: Int?) {
    Week("7d", 7),
    Month("30d", 30),
    All("all", null),
    ;

    val label: String
        get() = when (this) {
            Week -> tr("7d")
            Month -> tr("30d")
            All -> tr("All")
        }

    val description: String
        get() = when (this) {
            Week -> tr("Last 7 days")
            Month -> tr("Last 30 days")
            All -> tr("All time")
        }

    companion object {
        fun of(key: String?): UsageRange = entries.firstOrNull { it.key == key } ?: Month
    }
}

/**
 * usage-dashboard.tsx `UsageDashboard`'s state: the range (30d at first), the last payload, the last
 * error, and which range the payload is for. Loading is derived, as on the web: no error and either
 * no payload or a payload for another range. A new payload clears the error; an error keeps the
 * payload ("Showing the last available readings").
 */
@Stable
class UsageDashboardState(range: UsageRange = UsageRange.Month) {
    var range by mutableStateOf(range)
        private set
    var data by mutableStateOf<UsageAnalytics?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var loadedRange by mutableStateOf<UsageRange?>(null)
        private set

    // The view choices live here, not in the phone or the wide layout, so a tab change, a width
    // that switches layouts and a recreated activity (rotation, language) all keep them.
    internal var trendMode by mutableStateOf(TrendMode.Tokens)
    internal var heatLocal by mutableStateOf(false)
    internal var sortCol by mutableIntStateOf(7)
    internal var sortDesc by mutableStateOf(true)

    /** Bumped by Refresh and Try again (the web's `refresh` counter, part of the fetch effect's keys). */
    var refresh by mutableIntStateOf(0)
        private set

    val loading: Boolean get() = error == null && (data == null || loadedRange != range)

    /** A range key: clears the error, then the range's own fetch runs. */
    fun selectRange(next: UsageRange) {
        error = null
        range = next
    }

    /** Refresh / Try again: clears the error and fetches again. */
    fun refreshNow() {
        error = null
        refresh += 1
    }

    /** One answer for [forRange] (only ever the effect's current range; a stale one is never applied). */
    fun onResult(forRange: UsageRange, call: UsageCall<UsageAnalytics>) {
        when (call) {
            is UsageCall.Ok -> {
                data = call.value
                error = null
                loadedRange = forRange
            }
            is UsageCall.Failed -> UsageDashboardModel.errorText(call.failure)?.let { error = it }
        }
    }

    companion object {
        /** The operator's choices only: the readings are fetched again. */
        val Saver: Saver<UsageDashboardState, Any> = listSaver(
            save = { listOf(it.range.key, it.trendMode.key, it.heatLocal, it.sortCol, it.sortDesc) },
            restore = { saved ->
                UsageDashboardState(UsageRange.of(saved[0] as String)).apply {
                    trendMode = TrendMode.entries.firstOrNull { it.key == saved[1] } ?: TrendMode.Tokens
                    heatLocal = saved[2] as Boolean
                    sortCol = saved[3] as Int
                    sortDesc = saved[4] as Boolean
                }
            },
        )
    }
}

/** A state that is saved with the activity and starts over when [inputs] change (another server, a new visit). */
@Composable
fun rememberUsageDashboardState(vararg inputs: Any?): UsageDashboardState =
    rememberSaveable(*inputs, saver = UsageDashboardState.Saver) { UsageDashboardState() }

object UsageDashboardModel {
    /** usage-dashboard.tsx:86: the page polls at the server TTL (USAGE_TTL_MS) while it is shown. */
    const val POLL_MS = 15_000L

    /** T6.8's case: a sign-in gateway answered instead of Tether (nothing of it is shown). */
    val GATEWAY: String get() = tr("A sign-in page answered instead of Tether")

    /** `sinceParam`: the UTC date `days` days before [nowMs] ("" = all time). */
    fun sinceParam(days: Int?, nowMs: Long): String {
        if (days == null || days == 0) return ""
        return Instant.ofEpochMilli(nowMs - days * 86_400_000L).atZone(ZoneOffset.UTC).toLocalDate().toString()
    }

    /**
     * The web's error line for a failed load (`HTTP ${status}` for an answer, the browser's own
     * message for a fetch that never got through). Null = not this screen's answer (another server).
     */
    fun errorText(failure: UsageFailure): String? = when (failure) {
        is UsageFailure.Http -> "HTTP ${failure.code}"
        UsageFailure.Unreachable -> tr("Failed to fetch")
        is UsageFailure.Unusable -> tr("The server's answer could not be read")
        is UsageFailure.Blocked -> GATEWAY
        UsageFailure.SignedOut -> tr("Not signed in to Tether")
        UsageFailure.LocalNetworkBlocked -> ServiceOpenSource.LOCAL_NETWORK
        UsageFailure.OtherServer -> null
    }

    /** The status line under the header (usage-dashboard.tsx:150-152). */
    fun syncState(state: UsageDashboardState, env: UsageEnv): String = when {
        state.error != null -> tr("Update unavailable")
        state.loading -> tr("Scanning transcripts…")
        else -> state.data?.let { tr("Updated {clock} · refreshes automatically", "clock" to UsageFormat.clock(it.generatedAt, env)) }.orEmpty()
    }

    /** The subtitle (usage-dashboard.tsx:140). */
    fun subtitle(data: UsageAnalytics?, short: Boolean = false): String =
        if (data == null) tr("Your agents, measured.") else "${sessionCount(data.totals.sessions, short)} · ${turnCount(data.totals.turns, short)}"

    fun sessionCount(sessions: Double, short: Boolean): String {
        val count = "count" to UsageFormat.whole(sessions)
        // English says "sessions" for one too; other languages have a singular.
        return if (short) trn(pluralOf(sessions), "{count} sess", "{count} sess", count)
        else trn(pluralOf(sessions), "{count} sessions", "{count} sessions", count)
    }

    fun turnCount(turns: Double, short: Boolean): String =
        trn(pluralOf(turns), "{count} turns", "{count} turns", "count" to if (short) UsageFormat.compact(turns) else UsageFormat.whole(turns))

    /** The error banner (usage-dashboard.tsx:154). */
    fun errorBanner(error: String, hasData: Boolean): String =
        if (hasData) tr("Could not update usage. Showing the last available readings. {error}", "error" to error)
        else tr("Could not update usage. {error}", "error" to error)
}
