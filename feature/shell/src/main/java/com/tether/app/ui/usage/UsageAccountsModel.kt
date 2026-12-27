package com.tether.app.ui.usage

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tether.app.client.AntigravityUsage
import com.tether.app.client.ClaudeCredential
import com.tether.app.client.ClaudeSignIn
import com.tether.app.client.ClaudeYearToken
import com.tether.app.client.ClaudeYearTokenText
import com.tether.app.client.AccountWindows
import com.tether.app.client.AccountUsage
import com.tether.app.client.AccountUsageFrames
import com.tether.app.client.AccountWindow
import com.tether.app.client.AccountsUsage
import com.tether.app.client.ClaudeResetGrantsReading
import com.tether.app.protocol.helpers.ClaudeResetGrantsView
import com.tether.app.client.ServiceOpenSource
import com.tether.app.client.UsageCall
import com.tether.app.client.UsageFailure
import com.tether.app.client.UsageSource
import com.tether.app.protocol.ServerMessage
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn
import com.tether.app.protocol.tree.JsCodec
import com.tether.app.ui.statusline.UsageTone
import com.tether.app.ui.statusline.percentReading
import com.tether.app.ui.statusline.usageTone
import com.tether.app.protocol.tree.JsNull
import com.tether.app.protocol.tree.JsValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

/**
 * T9.2: the Accounts dialog's words (components/usage-accounts-dialog.tsx), pure so every branch is
 * tested against the web's copy.
 */
object UsageAccountsModel {
    /** usage-accounts-dialog.tsx:90 (STALE_TTL_MS in lib/claude-plan-usage.mjs). */
    const val USAGE_STALE_MS = 10 * 60 * 1000.0

    /** usage-accounts-dialog.tsx:472: the bounded auto-retry after a failed (non per-card) load. */
    val AUTO_RETRY_DELAYS_MS = listOf(3_000L, 8_000L, 20_000L)

    /** `lastReadingAge`: "4m ago", "3h ago", "2d ago", else the date. */
    fun lastReadingAge(at: Double, now: Double, env: UsageEnv): String {
        val minutes = max(0.0, floor((now - at) / 60_000)).toLong()
        if (minutes == 0L) return tr("0m ago")
        if (minutes < 60) return tr("{minutes}m ago", "minutes" to minutes)
        val hours = minutes / 60
        if (hours < 24) return tr("{hours}h ago", "hours" to hours)
        val days = hours / 24
        if (days < 7) return tr("{days}d ago", "days" to days)
        return UsageFormat.monthDay(at, env)
    }

    /** How urgent a sign-in's end is: [Soon] from 7 days before the earlier date, [Ended] once it is over. */
    enum class SignInTone { Calm, Soon, Ended }

    data class SignInNotice(val text: String, val tone: SignInTone)

    /** The card's sign-in line, counted to `endsFrom` (the earlier of the two end dates); null = the server says nothing. */
    fun signInNotice(signIn: ClaudeSignIn?, now: Double, env: UsageEnv, credential: ClaudeCredential? = null): SignInNotice? {
        if (signIn == null) return null
        if (signIn.ended || now >= signIn.endsBy) {
            // With the one-year token in use the account still works; the token lines say so.
            val text = if (credential == ClaudeCredential.YearToken) tr("Sign-in ended. Sign in again.") else tr("Sign-in ended. Sign in again to use this account.")
            return SignInNotice(text, SignInTone.Ended)
        }
        val from = UsageFormat.monthDay(signIn.endsFrom, env)
        if (now >= signIn.endsFrom) {
            return SignInNotice(tr("Sign-in may end any day now (since {from}, by {by}).", "from" to from, "by" to UsageFormat.monthDay(signIn.endsBy, env)), SignInTone.Soon)
        }
        // Rounded up, so "7 days" is the server's 7-day notice (lib/claude-signin-expiry.ts `signInBand`).
        val days = ceil((signIn.endsFrom - now) / DAY_MS).toLong()
        return SignInNotice(
            trn(pluralOf(days.toDouble()), "Sign-in may end in {n} day, from {from}.", "Sign-in may end in {n} days, from {from}.", "n" to days, "from" to from),
            if (days <= SIGN_IN_SOON_DAYS) SignInTone.Soon else SignInTone.Calm,
        )
    }

    /**
     * The card's token lines: the end date (always, when the account has one) and, for an account that
     * has one, which credential is in use. Empty without a token.
     */
    fun yearTokenLines(token: ClaudeYearToken?, credential: ClaudeCredential?, now: Double, env: UsageEnv): List<SignInNotice> {
        if (token == null) return emptyList()
        val ends = ClaudeYearTokenText.ends(token, now, env.zone)
        val tone = when (ends.tone) {
            ClaudeYearTokenText.Tone.Calm -> SignInTone.Calm
            ClaudeYearTokenText.Tone.Soon -> SignInTone.Soon
            ClaudeYearTokenText.Tone.Ended -> SignInTone.Ended
        }
        return listOfNotNull(SignInNotice(ends.text, tone), ClaudeYearTokenText.inUse(credential)?.let { SignInNotice(it, SignInTone.Calm) })
    }

    private const val DAY_MS = 86_400_000.0
    private const val SIGN_IN_SOON_DAYS = 7L

    /** `durationLabel`: a window with no named meter, by its duration ("1 day", "12 hour", "90 min"). */
    fun durationLabel(minutes: Double): String = when {
        minutes >= 24 * 60 && minutes % (24 * 60) == 0.0 -> countedDays(minutes / (24 * 60))
        minutes >= 60 && minutes % 60 == 0.0 -> countedHours(minutes / 60)
        else -> tr("{count} min", "count" to UsageFormat.js(minutes))
    }

    // English keeps the singular word for every count here ("12 hour"); other languages do not.
    private fun countedDays(days: Double): String = trn(pluralOf(days), "{count} day", "{count} day", "count" to UsageFormat.js(days))

    private fun countedHours(hours: Double): String = trn(pluralOf(hours), "{count} hour", "{count} hour", "count" to UsageFormat.js(hours))

    /** `sourceLabel`: only the Claude values. */
    fun sourceLabel(source: String?): String? = when (source) {
        "session" -> tr("live session")
        "http" -> tr("polled")
        else -> null
    }

    /** The engine chip's word (usage-accounts-dialog.tsx ENGINE_CHIPS). */
    fun engineLabel(key: String): String = when (key) {
        "claude" -> "Claude"
        "codex" -> "Codex"
        "antigravity" -> "Antigravity"
        "deepseek" -> "DeepSeek"
        else -> key
    }

    /** `highestWindowBadge` (usage-accounts-dialog.tsx:150): "89% 5h" only once a window reached the usage tone (>= 75 high, >= 90 critical); no "Healthy". */
    data class WindowBadge(val text: String, val critical: Boolean)

    fun windowBadge(entry: AccountUsage): WindowBadge? {
        val w = entry.windows ?: return null
        val labels = listOf("5h" to w.fiveHour, tr("weekly") to w.weekly, "Fable" to w.fable)
        var best: Pair<String, Int>? = null
        labels.forEach { (label, win) ->
            val pct = percentReading(win?.usedPercent) ?: return@forEach
            if (best == null || pct > best!!.second) best = label to pct
        }
        val (label, pct) = best ?: return null
        return when (usageTone(pct)) {
            UsageTone.None -> null
            UsageTone.High -> WindowBadge("$pct% $label", false)
            UsageTone.Critical -> WindowBadge("$pct% $label", true)
        }
    }

    /** `resetGrantSummary` (claude-reset-grants-view.ts:140): the one-row headline "1 left · Clears 5h+weekly · expires 15d" and the advisory lines. */
    fun grantSummary(grant: ClaudeResetGrantsView.ResetGrant): Pair<String, List<String>> {
        val count = grant.resetsLeft
        val parts = mutableListOf(
            when {
                count == null -> grant.status
                grant.paused -> trn(count.toIntOrNull() ?: 2, "{n} left · paused", "{n} left · paused", "n" to count)
                else -> trn(count.toIntOrNull() ?: 2, "{n} left", "{n} left", "n" to count)
            },
        )
        val advisory = mutableListOf<String>()
        grant.lines.forEach { line ->
            when (line.kind) {
                ClaudeResetGrantsView.ResetLineKind.Clears -> parts += tr("Clears {windows}", "windows" to line.windows.joinToString(" + ", transform = ::shortWindow))
                ClaudeResetGrantsView.ResetLineKind.ExpiresUnused -> parts += tr("expires {duration}", "duration" to line.duration?.let(::shortDuration).orEmpty())
                ClaudeResetGrantsView.ResetLineKind.Advisory -> advisory += line.text
            }
        }
        return parts.joinToString(" · ") to advisory
    }

    private fun shortWindow(key: String): String = when (key) {
        "five_hour" -> "5h"
        "seven_day_opus" -> tr("weekly Opus")
        "seven_day_sonnet" -> tr("weekly Sonnet")
        else -> tr("weekly")
    }

    private fun shortDuration(d: ClaudeResetGrantsView.ResetDuration): String =
        listOfNotNull(
            d.days?.let { tr("{days}d", "days" to it) },
            d.hours?.let { tr("{hours}h", "hours" to it) },
            d.minutes?.let { tr("{minutes}min", "minutes" to it) },
        ).joinToString(" ")

    /** The card's rows: 5 hour, Weekly, Fable, then every other window by its duration. */
    fun rows(entry: AccountUsage): List<Pair<String, AccountWindow>> = rows(entry.windows)

    fun rows(w: AccountWindows?): List<Pair<String, AccountWindow>> = buildList {
        w?.fiveHour?.let { add(tr("5 hour") to it) }
        w?.weekly?.let { add(tr("Weekly") to it) }
        w?.fable?.let { add("Fable" to it) }
        w?.other.orEmpty().forEach { add(durationLabel(it.windowMinutes) to it) }
    }

    /** Issue #166: a plan without a 5-hour window says so (never a fabricated 0% row). */
    fun noFiveHour(entry: AccountUsage): String? {
        val rows = rows(entry)
        val windows = entry.windows
        if (rows.isEmpty() || windows?.fiveHour != null) return null
        return if (windows?.weekly != null && windows.other.isEmpty()) tr("No 5-hour limit on this plan — weekly only.") else tr("No 5-hour limit on this plan.")
    }

    enum class NoteTone { Expired, Throttled, Stale, Fresh }

    /** The card's status line, in the web's priority order (usage-accounts-dialog.tsx:231-254). */
    fun note(entry: AccountUsage, generatedAt: Double, env: UsageEnv): Pair<String, NoteTone>? {
        val at = entry.at?.takeIf { it > 0 }
        val stale = at != null && generatedAt - at > USAGE_STALE_MS
        val label = sourceLabel(entry.source)
        return when {
            entry.tokenExpired -> (
                if (at != null) tr("Token expired — reading frozen at {lastReadingAge}, until this account's CLI next runs", "lastReadingAge" to lastReadingAge(at, generatedAt, env))
                else tr("Token expired — no reading until this account's CLI next runs")
                ) to NoteTone.Expired
            entry.throttledByGuard -> {
                val secs = retrySeconds(entry.retryAfter, generatedAt)
                (
                    if (at != null && stale) tr("Asked Anthropic moments ago — try again in {secs}s; last reading {age}", "secs" to secs, "age" to lastReadingAge(at, generatedAt, env))
                    else if (at != null) tr("Asked Anthropic moments ago — try again in {secs}s", "secs" to secs)
                    else tr("Asked Anthropic moments ago — try again in {secs}s", "secs" to secs)
                    ) to NoteTone.Throttled
            }
            at != null && stale ->
                (
                    if (entry.rateLimited) tr("Rate-limited on refresh — showing last reading as of {age}", "age" to lastReadingAge(at, generatedAt, env))
                    else tr("showing last reading as of {age}", "age" to lastReadingAge(at, generatedAt, env))
                    ) to NoteTone.Stale
            // GH #346 (usage-accounts-dialog.tsx:321-325, accountUsageUpdatedNote): "Updated 3m ago · live session", and " · rate-limited"
            // while the account's 429 cooldown shows; the line appears with a source label or the cooldown mark.
            at != null && (label != null || entry.rateLimited) ->
                listOfNotNull(
                    tr("Updated {age}", "age" to lastReadingAge(at, generatedAt, env)),
                    label,
                    if (entry.rateLimited) tr("rate-limited") else null,
                ).joinToString(" · ") to
                    (if (entry.rateLimited) NoteTone.Stale else NoteTone.Fresh)
            else -> null
        }
    }

    /** The card without rows (usage-accounts-dialog.tsx:291-299). */
    fun emptyText(entry: AccountUsage, generatedAt: Double, fallback: String): String = when {
        entry.tokenExpired -> tr("Token expired and no reading is cached yet — this account will report once its CLI next runs.")
        entry.throttledByGuard -> tr("Just asked Anthropic — try again in {retrySeconds}s.", "retrySeconds" to retrySeconds(entry.retryAfter, generatedAt))
        entry.rateLimited -> tr("Refresh is rate-limited and no reading is cached yet — try again later.")
        else -> fallback
    }

    /** `antigravityMessage` (usage-accounts-dialog.tsx): the card's state line; null for a live reading. */
    fun antigravityMessage(entry: AntigravityUsage): String? = when (entry.source) {
        "signed_out" -> tr("Sign in to Antigravity on the host (agy) to see usage")
        "unavailable" -> when (entry.reason) {
            "api_key" -> tr("Usage limits are not reported for API-key sign-in")
            "agy_version" -> tr("Update agy to see usage")
            else -> tr("No Antigravity usage available right now — confirm agy is signed in, then retry.")
        }
        else -> null
    }

    fun antigravityCredits(entry: AntigravityUsage): String? = entry.credits?.takeIf { it > 0 }?.let { tr("Credits: {credits}", "credits" to UsageFormat.js(it)) }

    /** A held refresh (the web shows it only for a non-zero `retryAfter`). */
    fun antigravityThrottled(entry: AntigravityUsage, generatedAt: Double): String? =
        entry.retryAfter?.takeIf { it != 0.0 }?.let { tr("Asked agy moments ago — try again in {retrySeconds}s", "retrySeconds" to retrySeconds(it, generatedAt)) }

    fun antigravityAge(entry: AntigravityUsage, generatedAt: Double, env: UsageEnv): String? =
        entry.at.takeIf { it > 0 }?.let { tr("Last reading {lastReadingAge}", "lastReadingAge" to lastReadingAge(it, generatedAt, env)) }

    private fun retrySeconds(retryAfter: Double?, generatedAt: Double): Long = max(1.0, ceil(((retryAfter ?: 0.0) - generatedAt) / 1000)).toLong()

    /** `ClaudeResetGrants`' note (usage-accounts-dialog.tsx:144-155). */
    fun grantsNote(reading: ClaudeResetGrantsReading, generatedAt: Double, env: UsageEnv): String? {
        val at = reading.at.takeIf { it > 0 }
        return when {
            reading.tokenExpired -> if (at != null) tr("Token expired — resets as of {lastReadingAge}; this account needs a CLI call to read again", "lastReadingAge" to lastReadingAge(at, generatedAt, env))
            else tr("Token expired — this account needs a CLI call before its resets can be read")
            reading.rateLimited -> if (at != null) tr("Rate-limited — showing resets as of {lastReadingAge}", "lastReadingAge" to lastReadingAge(at, generatedAt, env)) else tr("Rate-limited — resets not read yet")
            reading.unavailable -> tr("Resets not read — no Claude Code CLI version could be resolved to identify as")
            reading.throttledByGuard && at == null -> tr("Resets not read yet — try again in a moment")
            else -> null
        }
    }

    /** `DEEPSEEK_SOURCE_LABELS` / `deepSeekSourceList`. */
    /** usage-accounts-dialog.tsx: the DeepSeek no-key line (the web names dsh, Pi and OpenCode; Reasonix is retired). */
    val DEEPSEEK_NO_KEY: String get() = tr("No DeepSeek API key configured — set DEEPSEEK_API_KEY or configure a key in dsh, Pi or OpenCode.")

    fun deepSeekSources(sources: List<String>): String = sources.joinToString(", ") {
        when (it) {
            "env" -> tr("server env")
            "dsh" -> "dsh"
            "pi" -> "Pi"
            "opencode" -> "OpenCode"
            "reasonix" -> "Reasonix"
            else -> it
        }
    }

    /** A JSON object as the ported view helpers read it. */
    fun js(element: kotlinx.serialization.json.JsonElement?): JsValue = if (element == null) JsNull else JsCodec.fromJson(element)

    /** The Codex fallback when a card has no rows (usage-accounts-dialog.tsx:659-663). */
    fun codexFallback(entry: AccountUsage): String =
        if (entry.source == "unavailable") tr("No Codex usage available right now — confirm Codex is logged in, then retry.") else tr("No rate-limit data reported yet.")

    /** The words for a failed load (the web's: a transport failure, or the server's HTTP error). Null = another server's. */
    fun loadError(failure: UsageFailure): String? = when (failure) {
        UsageFailure.Unreachable -> tr("Could not reach Tether right now.")
        is UsageFailure.Http -> tr("Tether's server answered with an error (HTTP {code}).", "code" to failure.code)
        is UsageFailure.Unusable -> tr("Could not load usage.")
        is UsageFailure.Blocked -> "${UsageDashboardModel.GATEWAY}."
        UsageFailure.SignedOut -> tr("Not signed in to Tether.")
        UsageFailure.LocalNetworkBlocked -> ServiceOpenSource.LOCAL_NETWORK
        UsageFailure.OtherServer -> null
    }
}

/**
 * The Accounts dialog's state (usage-accounts-dialog.tsx `UsageAccountsDialog`). It outlives the
 * dialog, as the web's `<dialog>` does: a reopen shows the last reading while it refetches.
 *
 * [refresh]: no [force] = the plain open (cache-first on the server); "all" = the header Refresh
 * (forces every account); an account id = that card's update key (forces just it, spins only it,
 * never retries on its own). A failed plain or "all" load retries after 3, 8 and 20 s, then stops;
 * a manual refresh or a close cancels a pending retry.
 *
 * AND-USG (GH #346): [data] is the fetched reading with the server's held `account-usage` [frames] merged over it
 * ([AccountUsageFrames.merge]), so the page and the launcher cards move on their own when a newer reading arrives.
 */
@Stable
class UsageAccountsState(
    private val scope: CoroutineScope,
    private val source: () -> UsageSource,
    private val origin: () -> String?,
    private val frames: () -> Map<String, ServerMessage.AccountUsage> = { emptyMap() },
    /** The clock the held readings' expired windows are dropped at (the web's Date.now()). */
    private val clock: () -> Long = System::currentTimeMillis,
) {
    var visible by mutableStateOf(false)
        private set

    /** The last answer of the server's own GET. */
    private var fetched by mutableStateOf<AccountsUsage?>(null)

    val data: AccountsUsage?
        get() = fetched?.let { AccountUsageFrames.merge(it, frames(), clock().toDouble()) }
    var error by mutableStateOf("")
        private set
    var loading by mutableStateOf(false)
        private set
    var retrying by mutableStateOf(false)
        private set
    var refreshingId by mutableStateOf<String?>(null)
        private set

    private var retryJob: Job? = null
    private var retryAttempt = 0

    /** The only way the dialog is shown: it shows and starts a live fetch. */
    fun open() {
        visible = true
        refresh()
    }

    fun close() {
        cancelRetry()
        retryAttempt = 0
        visible = false
    }

    /**
     * W10d-A D8: the launcher's opening asks for a reading only when there is none or it is older than
     * [UsageAccountsModel.USAGE_STALE_MS], and not while one is running. It never shows the dialog (that is [open]).
     */
    fun refreshIfStale(now: Long = System.currentTimeMillis()) {
        val reading = data
        val old = reading == null || now - reading.generatedAt > UsageAccountsModel.USAGE_STALE_MS
        if (!loading && old) refresh()
    }

    private fun cancelRetry() {
        retryJob?.cancel()
        retryJob = null
        retrying = false
    }

    fun refresh(force: String? = null) {
        cancelRetry()
        val perCard = force != null && force != "all"
        if (perCard) refreshingId = force else loading = true
        val asked = origin()
        scope.launch {
            try {
                when (val call = source().accounts(asked, force)) {
                    is UsageCall.Ok -> {
                        fetched = call.value
                        error = ""
                        retryAttempt = 0
                    }
                    is UsageCall.Failed -> {
                        val text = UsageAccountsModel.loadError(call.failure) ?: return@launch
                        error = text
                        if (perCard) return@launch
                        val delays = UsageAccountsModel.AUTO_RETRY_DELAYS_MS
                        if (retryAttempt < delays.size) {
                            val wait = delays[retryAttempt]
                            retryAttempt += 1
                            retrying = true
                            retryJob = scope.launch {
                                delay(wait)
                                refresh()
                            }
                        } else {
                            retrying = false
                        }
                    }
                }
            } finally {
                if (perCard) refreshingId = null else loading = false
            }
        }
    }

    /** Test seam: a payload as if the server had answered (goldens). */
    internal fun seed(payload: AccountsUsage?, error: String = "", retrying: Boolean = false, loading: Boolean = false, refreshingId: String? = null) {
        fetched = payload
        this.error = error
        this.retrying = retrying
        this.loading = loading
        this.refreshingId = refreshingId
        visible = true
    }
}
