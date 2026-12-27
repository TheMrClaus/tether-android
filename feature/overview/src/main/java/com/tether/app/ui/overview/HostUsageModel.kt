package com.tether.app.ui.overview

import com.tether.app.protocol.hostUsageWords
import com.tether.app.protocol.i18n.I18n
import com.tether.app.client.HostMetrics
import com.tether.app.client.HostReading
import com.tether.app.client.LabelText
import com.tether.app.client.OverviewMetricsResult
import com.tether.app.client.OverviewUsage
import com.tether.app.protocol.i18n.perLanguage
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.components.FreshnessCopy
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.roundToLong

/** Why the last fetch of one reading gave no value. */
sealed interface MetricsFault {
    data object SignedOut : MetricsFault
    data object Forbidden : MetricsFault
    data object LocalNetworkBlocked : MetricsFault

    /** T6.8: a sign-in gateway answered instead of Tether. */
    data class Blocked(val code: Int) : MetricsFault

    /** [code]: the HTTP status, or null when the server could not be reached. */
    data class Unavailable(val code: Int?) : MetricsFault
}

/**
 * overview-host.tsx `Reading<T>`: the last value ([data], fetched at [at]), and why the latest
 * fetch failed ([fault]; the value stays, marked stale, as on the web). [origin] is the server the
 * reading is about: see [HostUsageModel.fold].
 */
data class MetricsReading<T>(
    val data: T? = null,
    val fault: MetricsFault? = null,
    val at: Long? = null,
    val origin: String? = null,
)

/**
 * T15.3: components/overview/overview-host.tsx's state and cadence, pure (callers pass `now`).
 */
object HostUsageModel {
    /** overview-host.tsx HOST_POLL_MS: the server samples only while a viewer asked within ~20 s. */
    const val HOST_POLL_MS = 5_000L

    /** overview-host.tsx USAGE_POLL_MS: the usage store's 15 s cache. */
    const val USAGE_POLL_MS = 15_000L

    /** overview-host.tsx STALE_AFTER_MS: a reading older than this is stale whatever the server said. */
    const val STALE_AFTER_MS = 20_000L

    /**
     * overview-host.tsx `useJsonPoll`'s two `setReading`s: a value replaces the reading; a failure
     * keeps the last value and records why. Native additions:
     * - r2: only answers about [current] (the shown server's canonical origin,
     *   `com.tether.app.client.serverOrigin(serverUrl)`) count;
     *   an answer about any other server is ignored outright, even into an empty reading (the
     *   client's adopted server can lag [com.tether.app.client.TetherClient.serverUrl]). An answer
     *   with no origin (signed out, local network blocked: no server was asked) always counts;
     * - an answer about another server than the reading's own starts from nothing, so one server's
     *   numbers never stand beside another's answer;
     * - signed out or refused (401/403): the value is dropped, not kept as stale (a credential the
     *   server no longer accepts shows none of its numbers).
     */
    fun <T> fold(reading: MetricsReading<T>, result: OverviewMetricsResult<T>, at: Long, current: String?): MetricsReading<T> {
        if (result.origin != null && result.origin != current) return reading
        val kept = if (result.origin != reading.origin) MetricsReading() else reading
        return when (result) {
            is OverviewMetricsResult.Ok -> MetricsReading(result.value, null, at, result.origin)
            is OverviewMetricsResult.SignedOut -> MetricsReading(fault = MetricsFault.SignedOut, origin = result.origin)
            is OverviewMetricsResult.Forbidden -> MetricsReading(fault = MetricsFault.Forbidden, origin = result.origin)
            OverviewMetricsResult.LocalNetworkBlocked -> kept.copy(fault = MetricsFault.LocalNetworkBlocked, origin = null)
            is OverviewMetricsResult.Blocked -> kept.copy(fault = MetricsFault.Blocked(result.code), origin = result.origin)
            is OverviewMetricsResult.Unavailable -> kept.copy(fault = MetricsFault.Unavailable(result.code), origin = result.origin)
        }
    }
}

/**
 * T15.3: what the "Host & usage" tile shows, derived from the two readings exactly as
 * overview-host.tsx `HostUsageTile` derives it (labels, formatting, thresholds), plus the native
 * states the web has no words for (blocked by a sign-in page, offline). All server text goes
 * through the label rule here; the reasons are looked up, never drawn.
 */
object HostUsagePresentation {
    val TITLE: String get() = tr("Host & usage")
    val MEASURING: String get() = tr("Measuring…")
    val UNAVAILABLE: String get() = tr("Unavailable")
    val THIS_NODE: String get() = tr("This node")
    val TOKENS_TODAY: String get() = tr("Tokens today")
    val BLOCKED: String get() = tr("Blocked by a sign-in page")
    val BLOCKED_DETAIL: String get() = tr("A sign-in gateway (SSO or a proxy) answered instead of Tether. Exempt /api/overview/ for paired devices.")

    /** overview-host.tsx UNAVAILABLE_TEXT. */
    val UNAVAILABLE_TEXT: Map<String, String> by perLanguage { mapOf(
        "warming_up" to MEASURING,
        "no_interval" to MEASURING,
        "not_sampled" to MEASURING,
        "unsupported" to tr("Not available here"),
        "read_failed" to tr("Could not read"),
        "no_state_dir" to tr("No state volume"),
        "timeout" to tr("Timed out"),
    ) }

    enum class Tone { None, Normal, Warning, Danger }

    /** overview-host.tsx `meterTone` (DESIGN.md: warning at 75 %, danger at 90 %; the figure always shows). */
    fun meterTone(percent: Double): Tone = when {
        percent >= 90 -> Tone.Danger
        percent >= 75 -> Tone.Warning
        else -> Tone.Normal
    }

    /** One `Meter`: [percent] null = no bar (unavailable or loading). */
    /** Which meter it is; [id] is what test tags are built from, never the drawn label. */
    enum class MeterKind(val id: String) { Cpu("CPU"), Memory("Memory"), Disk("Disk") }

    data class Meter(val kind: MeterKind, val label: String, val percent: Double?, val value: String, val unavailable: String?, val compact: String = value) {
        /** The memory meter is drawn in the running ink. */
        val memory: Boolean get() = kind == MeterKind.Memory
        /** `Math.min(100, Math.max(0, percent))`. */
        val clamped: Double? get() = percent?.coerceIn(0.0, 100.0)
        val tone: Tone get() = clamped?.let(::meterTone) ?: Tone.None

        /** `aria-valuetext`. */
        val spoken: String get() = unavailable ?: value
    }

    /** The neutral freshness pill (T13.2's idiom): offline when the link is down, else stale. */
    data class Freshness(val offline: Boolean, val label: String)

    /** The line above the meters: the web's error line, or the native blocked notice. */
    data class Notice(val blocked: Boolean, val text: String, val detail: String? = null)

    data class Tile(
        val scope: String,
        val freshness: Freshness?,
        val notice: Notice?,
        val busy: Boolean,
        val meters: List<Meter>,
        val diskNote: String?,
        val tokensLabel: String,
        val tokensValue: String,
        val usageNote: String,
    )

    /** The age the stale pill names: none for an age that reads as [justNow]. */
    fun staleAge(age: String?, justNow: String = FreshnessCopy.JUST_NOW): String? = age?.takeIf { it != justNow }

    /** overview-host.tsx `hostStale`. */
    fun hostStale(host: MetricsReading<HostMetrics>, now: Long): Boolean {
        val data = host.data ?: return false
        return data.stale || host.fault != null || (host.at != null && now - host.at > HostUsageModel.STALE_AFTER_MS)
    }

    fun tile(host: MetricsReading<HostMetrics>, usage: MetricsReading<OverviewUsage>, now: Long, connected: Boolean): Tile {
        val data = host.data
        val stale = hostStale(host, now)
        val cpu = (data?.cpu as? HostReading.Value)?.value
        val memory = (data?.memory as? HostReading.Value)?.value
        val disk = (data?.disk as? HostReading.Value)?.value
        val loadingText = if (host.fault != null) UNAVAILABLE else MEASURING
        fun reason(reading: HostReading<*>?): String = when {
            data == null -> loadingText
            reading is HostReading.Unavailable -> UNAVAILABLE_TEXT[reading.reason] ?: UNAVAILABLE
            else -> UNAVAILABLE
        }

        val meters = listOf(
            Meter(MeterKind.Cpu, "CPU", cpu?.percent, cpu?.let { "${jsRound(it.percent)}%" }.orEmpty(), if (cpu != null) null else reason(data?.cpu)),
            Meter(
                MeterKind.Memory,
                tr("Memory"),
                memory?.let { it.usedBytes / it.totalBytes * 100 },
                memory?.let { "${gigabytes(it.usedBytes)} / ${gigabytes(it.totalBytes)} GB" }.orEmpty(),
                if (memory != null) null else reason(data?.memory),
                // m03 narrow: "35.4/62.6G" keeps the value on one line so the three tracks share a baseline.
                compact = memory?.let { "${gigabytes(it.usedBytes)}/${gigabytes(it.totalBytes)}G" }.orEmpty(),
            ),
            Meter(
                MeterKind.Disk,
                tr("Disk"),
                disk?.let { it.usedBytes / it.totalBytes * 100 },
                disk?.let { "${jsRound(it.usedBytes / it.totalBytes * 100)}%" }.orEmpty(),
                if (disk != null) null else reason(data?.disk),
            ),
        )

        val blocked = host.fault is MetricsFault.Blocked || usage.fault is MetricsFault.Blocked
        val notice = when {
            blocked -> Notice(blocked = true, text = BLOCKED, detail = BLOCKED_DETAIL)
            host.fault != null && data == null -> Notice(blocked = false, text = tr("Host readings unavailable: {fault}", "fault" to faultText(host.fault)))
            else -> null
        }

        val freshness = if (!stale) null else {
            val age = staleAge(FreshnessCopy.age(host.at, now))
            val words = if (connected) tr("Stale") else tr("Offline")
            Freshness(offline = !connected, label = age?.let { tr("{words} · updated {age}", "words" to words, "age" to it) } ?: words)
        }

        val summary = usage.data
        val today = summary?.tokensToday
        val tokensValue = when {
            usage.fault != null && summary == null -> UNAVAILABLE
            summary == null -> "…"
            today == null -> tr("Not reported")
            else -> tokens(today)
        }
        return Tile(
            scope = data?.scopeLabel?.let { hostUsageWords(LabelText.title(it, LabelText.MAX_LABEL)) }?.takeIf { it.isNotEmpty() } ?: THIS_NODE,
            freshness = freshness,
            notice = notice,
            busy = data == null && host.fault == null,
            meters = meters,
            diskNote = disk?.let { tr("Disk: state volume, {gigabytes} GB free", "gigabytes" to gigabytes(it.availableBytes)) },
            tokensLabel = summary?.label?.let { hostUsageWords(LabelText.title(it, LabelText.MAX_LABEL)) }?.takeIf { it.isNotEmpty() } ?: TOKENS_TODAY,
            tokensValue = tokensValue,
            usageNote = usageNote(summary, usage.at, now),
        )
    }

    /** overview-host.tsx's usage footnote: "UTC day · partial: … · not reported: … · just now". */
    fun usageNote(summary: OverviewUsage?, at: Long?, now: Long): String = buildString {
        append(tr("UTC day"))
        val coverage = summary?.coverage.orEmpty()
        fun names(status: String) = coverage.filter { it.status == status }.map { LabelText.title(it.provider, LabelText.MAX_LABEL) }
        names("partial").takeIf { it.isNotEmpty() }?.let { append(tr(" · partial: ")).append(it.joinToString(", ")) }
        names("not_reported").takeIf { it.isNotEmpty() }?.let { append(tr(" · not reported: ")).append(it.joinToString(", ")) }
        if (at != null && at != 0L) append(" · ").append(OverviewFormat.ago(at, now))
    }

    /** What a failed fetch says (overview-host.tsx: "Signed out" for a 401, else `HTTP <status>`). */
    fun faultText(fault: MetricsFault): String = when (fault) {
        MetricsFault.SignedOut -> tr("Signed out")
        MetricsFault.Forbidden -> "HTTP 403"
        MetricsFault.LocalNetworkBlocked -> tr("Local network access is blocked")
        is MetricsFault.Blocked -> BLOCKED
        is MetricsFault.Unavailable -> when (fault.code) {
            null -> UNAVAILABLE
            in 200..299 -> tr("Unreadable answer")
            else -> "HTTP ${fault.code}"
        }
    }

    private const val GB = 1024.0 * 1024.0 * 1024.0

    /** overview-format.ts `formatGigabytes`: one decimal under 100 GB ("12.6"), whole above. */
    fun gigabytes(bytes: Double): String {
        val value = bytes / GB
        return if (value >= 100) toFixed(value, 0) else I18n.decimalText(toFixed(value, 1))
    }

    /** overview-format.ts `formatTokens`: "912", "48.2K", "1.28M", "3.10B". */
    fun tokens(value: Double): String {
        if (!value.isFinite()) return "—"
        val abs = kotlin.math.abs(value)
        return when {
            abs >= 1e9 -> "${I18n.decimalText(toFixed(value / 1e9, 2))}B"
            abs >= 1e6 -> "${I18n.decimalText(toFixed(value / 1e6, 2))}M"
            abs >= 1e3 -> "${I18n.decimalText(toFixed(value / 1e3, 1))}K"
            else -> jsRound(value).toString()
        }
    }

    /**
     * JavaScript `Number.prototype.toFixed`: the exact binary value, rounded half up, and never
     * locale digits (`String.format` rounds the shortest decimal instead: 1.005 → "1.01" where JS
     * gives "1.00").
     */
    internal fun toFixed(value: Double, digits: Int): String =
        BigDecimal(value).setScale(digits, RoundingMode.HALF_UP).toPlainString()

    /** JavaScript `Math.round`: half toward +∞. */
    internal fun jsRound(value: Double): Long = kotlin.math.floor(value + 0.5).roundToLong()
}
