package com.tether.app.protocol.helpers

import com.tether.app.protocol.i18n.dateFormatter
import com.tether.app.protocol.i18n.DateKind
import com.tether.app.protocol.fold.jsToString
import com.tether.app.protocol.fold.numberToString
import com.tether.app.protocol.fold.strictEquals
import com.tether.app.protocol.fold.truthy
import com.tether.app.protocol.i18n.perLanguage
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn
import com.tether.app.protocol.tree.JsArr
import com.tether.app.protocol.tree.JsBool
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsStr
import com.tether.app.protocol.tree.JsValue
import com.tether.app.protocol.tree.js
import java.time.ZoneId
import java.util.Locale
import kotlin.math.floor
import kotlin.math.max

/**
 * T2.2: faithful port of lib/claude-reset-grants-view.mjs — Claude usage-limit reset grants
 * (issue #194). The one host-locale branch (claimOutcomeCopy's `weeklyResetsAt` sentence) takes a
 * [Locale]/[ZoneId] and renders the en-US shape (corpus-uncovered).
 */
object ClaudeResetGrantsView {

    /** A duration split the way [durationLabel] prints it; a null part is not printed. */
    data class ResetDuration(val days: String?, val hours: String?, val minutes: String?)

    enum class ResetLineKind { Clears, ExpiresUnused, Advisory }

    /** One line of a grant row: the web's sentence ([text]) and, for the two the Android headline rebuilds, its parts. */
    data class ResetLine(
        val kind: ResetLineKind,
        val text: String,
        val windows: List<String> = emptyList(),
        val duration: ResetDuration? = null,
    )

    /** [resetGrantView] before it becomes a JSON object. [resetsLeft] is set only when [status] is the "N resets left" form. */
    data class ResetGrant(
        val tone: String,
        val status: String,
        val resetsLeft: String?,
        val paused: Boolean,
        val lines: List<ResetLine>,
        val next: Boolean,
    )

    // lib/claude-reset-grants-view.mjs:15
    private val WINDOW_LABELS by perLanguage {
        mapOf(
            "five_hour" to "5 h",
            "seven_day" to tr("weekly"),
            "seven_day_overage_included" to tr("weekly"),
            "seven_day_opus" to tr("weekly Opus"),
            "seven_day_sonnet" to tr("weekly Sonnet"),
        )
    }

    // lib/claude-reset-grants-view.mjs:25 — "5 h + weekly"; "" for none.
    fun windowListLabel(windows: JsValue?): String = windowKeys(windows).joinToString(" + ") { WINDOW_LABELS.getValue(it) }

    /** The known windows of [windows], one per printed label. */
    private fun windowKeys(windows: JsValue?): List<String> =
        windows.arrOrEmpty().map { jsToString(it) }.filter { it in WINDOW_LABELS }.distinctBy { WINDOW_LABELS[it] }

    // lib/claude-reset-grants-view.mjs:35 — "45 min", "6 h", "3 d", "2 d 4 h".
    fun durationLabel(ms: Double): String {
        val d = duration(ms)
        return listOfNotNull(d.days?.let { "$it d" }, d.hours?.let { "$it h" }, d.minutes?.let { "$it min" }).joinToString(" ")
    }

    fun duration(ms: Double): ResetDuration {
        val minutes = max(0.0, jsRound(ms / 60_000))
        if (minutes < 60) return ResetDuration(null, null, n(max(1.0, minutes)))
        val hours = jsRound(minutes / 60)
        if (hours < 48) return ResetDuration(null, n(hours), null)
        val days = floor(hours / 24)
        val rest = hours - days * 24
        return ResetDuration(n(days), if (rest > 0 && days < 7) n(rest) else null, null)
    }

    // lib/claude-reset-grants-view.mjs:50 — `{ tone, status, lines, next }` for one grant row.
    fun resetGrantView(grant: JsValue?, summary: JsValue?, nowMs: Double): JsObj {
        val view = resetGrant(grant, summary, nowMs)
        return JsObj.of(
            "tone" to JsStr(view.tone),
            "status" to JsStr(view.status),
            "lines" to jsStrings(view.lines.map { it.text }),
            "next" to js(view.next),
        )
    }

    fun resetGrant(grant: JsValue?, summary: JsValue?, nowMs: Double): ResetGrant {
        val left = grant["resetsLeft"].finite ?: 0.0
        val endsAt = grant["endsAt"].finite
        val expired = endsAt != null && endsAt <= nowMs
        val clears = windowListLabel(grant["clears"])
        val lines = ArrayList<ResetLine>()
        fun advisory(text: String) = lines.add(ResetLine(ResetLineKind.Advisory, text))
        var counted: String? = null
        var paused = false

        var tone = "available"
        val status: String
        if (expired) {
            tone = "expired"
            status = if (left > 0) tr("Expired unused") else tr("Expired")
        } else if (left <= 0) {
            tone = "spent"
            status = tr("Already used")
        } else if (truthy(grant["paused"])) {
            tone = "paused"
            paused = true
            counted = n(left)
            status = trn(form(left), "{n} reset left · paused", "{n} resets left · paused", "n" to n(left))
        } else {
            counted = n(left)
            status = trn(form(left), "{n} reset left", "{n} resets left", "n" to n(left))
        }
        if (clears.isNotEmpty()) lines.add(ResetLine(ResetLineKind.Clears, tr("Clears {clears}", "clears" to clears), windows = windowKeys(grant["clears"])))

        if (tone == "available" || tone == "paused") {
            if (endsAt != null) {
                lines.add(ResetLine(ResetLineKind.ExpiresUnused, tr("Expires unused in {duration}", "duration" to durationLabel(endsAt - nowMs)), duration = duration(endsAt - nowMs)))
            }
            val walled = summary["atLimit"] == JsBool.TRUE
            val exhausted = windowListLabel(summary["exhausted"])
            val weeklyAt = summary["weeklyResetsAt"].finite
            val weekly = if (weeklyAt != null && weeklyAt > nowMs) durationLabel(weeklyAt - nowMs) else null
            if (walled) {
                advisory(
                    when {
                        weekly == null && exhausted.isEmpty() -> tr("At the limit now")
                        weekly == null -> tr("At the limit now ({windows})", "windows" to exhausted)
                        exhausted.isEmpty() -> tr("At the limit now · weekly resets naturally in {weekly}", "weekly" to weekly)
                        else -> tr(
                            "At the limit now ({windows}) · weekly resets naturally in {weekly}",
                            "windows" to exhausted,
                            "weekly" to weekly,
                        )
                    },
                )
            } else if (weekly != null) {
                advisory(tr("Not at a limit · weekly resets naturally in {weekly} — wait unless you need it within {weekly}", "weekly" to weekly))
            } else {
                advisory(tr("Not at a limit"))
            }
            if (truthy(grant["useRequiresLimit"]) && !walled) {
                advisory(tr("Usable only once a limit is hit"))
            } else if (!truthy(grant["usableNow"]) && !truthy(grant["paused"])) {
                advisory(tr("Not usable right now"))
            }
            val cooldownUntil = summary["cooldownUntil"].finite
            if (cooldownUntil != null && cooldownUntil > nowMs) advisory(tr("Cooling down for {duration}", "duration" to durationLabel(cooldownUntil - nowMs)))
        }

        return ResetGrant(tone, status, counted, paused, lines, strictEquals(summary["nextGrantId"], grant["id"]))
    }

    // lib/claude-reset-grants-view.mjs:102 — "1 reset left · expires in 26 d", "All resets used", or null.
    fun resetGrantsHeadline(summary: JsValue?, nowMs: Double): String? {
        val grants = summary["grants"].arrOrEmpty()
        if (grants.isEmpty()) return null
        val live = grants.filter { grant ->
            val endsAt = grant["endsAt"].finite
            jsToNumber(grant["resetsLeft"]) > 0 && !(endsAt != null && endsAt <= nowMs)
        }
        if (live.isEmpty()) return tr("All resets used")
        val left = live.fold(0.0) { sum, grant -> sum + jsToNumber(grant["resetsLeft"]) }
        val soonest = live.mapNotNull { it["endsAt"].finite }.sorted().firstOrNull()
        if (soonest == null || soonest == 0.0) return trn(form(left), "{n} reset left", "{n} resets left", "n" to n(left))
        return trn(
            form(left),
            "{n} reset left · expires in {duration}",
            "{n} resets left · expires in {duration}",
            "n" to n(left),
            "duration" to durationLabel(soonest - nowMs),
        )
    }

    // lib/claude-reset-grants-view.mjs:120
    fun ineligibleReasonLabel(reason: JsValue?): String = when ((reason as? JsStr)?.value) {
        "surface" -> tr("the request was not recognised as Claude Code — Tether could not read this account's resets")
        "cli_version" -> tr("this Claude Code version is too old for limit resets")
        "tier" -> tr("not offered on this plan")
        "tenure" -> tr("not offered to this account yet")
        "no_weekly_limit" -> tr("this plan has no weekly limit to reset")
        "extra_usage" -> tr("not offered while extra usage is on")
        "unavailable" -> tr("limit resets are unavailable right now")
        else -> tr("no limit resets offered to this account")
    }

    // lib/claude-reset-grants-view.mjs:136
    private val CLAIM_WINDOW_NAMES by perLanguage {
        mapOf(
            "five_hour" to tr("5-hour limit"),
            "seven_day" to tr("weekly limit"),
            "seven_day_overage_included" to tr("weekly limit (overage included)"),
            "seven_day_opus" to tr("weekly Opus limit"),
            "seven_day_sonnet" to tr("weekly Sonnet limit"),
        )
    }

    // lib/claude-reset-grants-view.mjs:145 — [{ code, label }] for every window a grant clears.
    fun claimClearsList(clears: JsValue?): JsArr = JsArr.of(
        clears.arrOrEmpty()
            .filter { it is JsStr && CLAIM_WINDOW_NAMES.containsKey(it.value) }
            .map { JsObj.of("code" to it, "label" to JsStr(CLAIM_WINDOW_NAMES.getValue((it as JsStr).value))) },
    )

    // lib/claude-reset-grants-view.mjs:152
    private val CLAIM_REASONS by perLanguage {
        mapOf(
            "paused" to tr("this grant is paused"),
            "expired" to tr("this grant has expired"),
            "unknown_grant" to tr("Anthropic does not know this grant"),
            "not_next_grant" to tr("another grant has to be used first"),
            "grant_id_required" to tr("a grant id is required"),
            "not_limited" to tr("the account is not at a limit"),
            "already_used" to tr("this reset was already used"),
            "cooldown" to tr("resets are cooling down"),
            "stamp_indeterminate" to tr("Anthropic could not confirm the account's limit state"),
            "reset_unconfirmed" to tr("Anthropic could not confirm the reset"),
        )
    }

    // lib/claude-reset-grants-view.mjs:165
    fun claimReasonLabel(reason: JsValue?): String? = (reason as? JsStr)?.let { CLAIM_REASONS[it.value] }

    private fun copy(settled: Boolean, success: Boolean, text: String) =
        JsObj.of("settled" to js(settled), "success" to js(success), "text" to JsStr(text))

    // lib/claude-reset-grants-view.mjs:175 — `{ settled, success, text }` for a claim response.
    fun claimOutcomeCopy(
        response: JsValue?,
        nowMs: Double,
        locale: Locale = Locale.getDefault(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): JsObj {
        val outcome = response["outcome"]
        val resetsLeft = response["resetsLeft"].finite
        val left = if (resetsLeft != null) trn(form(resetsLeft), " {n} reset left.", " {n} resets left.", "n" to n(resetsLeft)) else ""
        val reason = claimReasonLabel(response["reason"])
        val weeklyAt = response["weeklyResetsAt"].finite
        // Host-locale on the web: toLocaleString(undefined, { weekday: "short", month: "short",
        // day: "numeric", hour: "numeric", minute: "2-digit" }) → en-US "Thu, Sep 24, 9:05 AM".
        val weekly = if (weeklyAt != null) {
            val date = jsDate(weeklyAt, zone)
            val text = if (date == null) "Invalid Date" else dateFormatter(DateKind.WeekdayDayMonthTime, "EEE, MMM d, h:mm a", locale).format(date)
            tr(" Your weekly reset day stays {date}.", "date" to text)
        } else {
            ""
        }
        fun retryIn(at: JsValue?): String {
            val ms = at.finite
            return if (ms != null && ms > nowMs) tr(" Try again in {duration}.", "duration" to durationLabel(ms - nowMs)) else ""
        }
        val notSent = response["sent"] == JsBool.FALSE
        return when ((outcome as? JsStr)?.value) {
            "reset" -> {
                val cleared = claimClearsList(response["cleared"]).joinToString(", ") { (it["label"] as JsStr).value }
                copy(
                    true,
                    true,
                    if (cleared.isEmpty()) {
                        tr("Reset applied.{weekly}{left}", "weekly" to weekly, "left" to left)
                    } else {
                        tr("Reset applied — refilled your {cleared}.{weekly}{left}", "cleared" to cleared, "weekly" to weekly, "left" to left)
                    },
                )
            }
            "already_used" -> copy(true, false, tr("Already used — nothing changed just now.{left}", "left" to left))
            "not_limited" -> copy(true, false, tr("Not applied — the account is not at a limit.{left}", "left" to left))
            "cooldown" -> copy(true, false, tr("Not applied — resets are cooling down.{retry}{left}", "retry" to retryIn(response["cooldownUntil"]), "left" to left))
            "ineligible" -> copy(
                true,
                false,
                if (reason == null) {
                    tr("Not applied — not eligible.{left}", "left" to left)
                } else {
                    tr("Not applied — not eligible — {reason}.{left}", "reason" to reason, "left" to left)
                },
            )
            "unavailable" -> copy(
                true,
                false,
                if (reason == null) {
                    tr("Not applied — limit resets are unavailable right now.{left}", "left" to left)
                } else {
                    tr("Not applied — limit resets are unavailable right now — {reason}.{left}", "reason" to reason, "left" to left)
                },
            )
            "rate_limited" -> copy(
                false,
                false,
                if (notSent) {
                    tr("Not sent — Anthropic is rate-limiting this account.{retry}", "retry" to retryIn(response["retryAfter"]))
                } else {
                    tr("Not applied — Anthropic rate-limited the request (429).{retry}", "retry" to retryIn(response["retryAfter"]))
                },
            )
            "token_expired" -> copy(
                false,
                false,
                if (notSent) {
                    tr("Not sent — this account's token has expired. Run any Claude Code command on it, then try again.")
                } else {
                    tr("Not applied — Anthropic refused this account's token (401). Run any Claude Code command on it, then try again.")
                },
            )
            "no_organization" -> copy(true, false, tr("Not sent — this account has no OAuth organization on file, so there is nothing to claim against."))
            "no_cli_version" -> copy(true, false, tr("Not sent — no Claude Code CLI version could be resolved to identify as."))
            "in_flight" -> copy(false, false, tr("A claim for this account is already in progress."))
            "invalid_request" -> copy(true, false, tr("Not sent — the grant id was not valid."))
            "unreachable" -> copy(
                false,
                false,
                tr("No answer from Anthropic — it is unknown whether the reset was applied. Reopen Usage to check before retrying; " +
                    "a retry resends the same request id."),
            )
            else -> copy(
                false,
                false,
                tr("Anthropic answered in a shape Tether does not recognise — it may have acted. Reopen Usage to check before retrying; " +
                    "a retry resends the same request id."),
            )
        }
    }

    private fun n(d: Double) = numberToString(d)

    /** The plural form for a JS count: singular only for exactly 1. The text prints [n] of the count. */
    private fun form(count: Double) = if (count == 1.0) 1 else 2
}
