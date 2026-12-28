package com.tether.app.ui.overview

import com.tether.app.protocol.i18n.I18n
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn
import com.tether.app.protocol.model.OverviewActivity
import com.tether.app.protocol.model.OverviewCard
import com.tether.app.protocol.model.OverviewExcerpt
import com.tether.app.protocol.serverSentence
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.text.NumberFormat
import java.util.Locale

/** The counted and composed sentences of the overview: one template per case, so a translation words each whole. */
internal object OverviewPhrases {
    /**
     * A Recent activity line in the reader's language (the web's components/overview/overview-text.ts). The
     * record's `phrase.code` picks the sentence; without a known code, `text` is drawn as sent. `text` is never
     * parsed. A field sent as "" is present. A rebuilt line is cut where the server cuts `text`.
     */
    fun activity(record: OverviewActivity): String {
        val phrase = record.phrase as? JsonObject ?: return record.text
        fun field(key: String) = (phrase[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val name = field("name")?.let { serverSentence(it) }
        val detail = field("detail")
        val line = when (field("code")) {
            "approval_requested" -> when {
                name != null && detail != null -> tr("Approval requested: {name} — {detail}", "name" to name, "detail" to detail)
                name != null -> tr("Approval requested: {name}", "name" to name)
                detail != null -> tr("Approval requested: tool — {detail}", "detail" to detail)
                else -> tr("Approval requested: tool")
            }
            "question" -> if (detail != null) tr("Question: {detail}", "detail" to detail) else tr("Question: input requested")
            "tool_error" -> if (name != null) tr("{name} reported an error", "name" to name) else tr("Tool reported an error")
            "turn_completed" -> if (detail != null) tr("Completed: {detail}", "detail" to detail) else tr("Turn completed")
            "account_signed_out" -> tr("Account signed out")
            "usage_limit" -> tr("Usage limit reached")
            "turn_failed" -> if (detail != null) tr("Turn failed: {detail}", "detail" to serverSentence(detail)) else tr("Turn failed")
            "restart_unknown" -> tr("Outcome unknown — an engine restart ended the turn")
            "outcome_unknown" -> tr("Outcome unknown — the server restarted mid-turn")
            "process_stopped_unknown" -> tr("Outcome unknown — the agent process stopped")
            "rate_limit" -> tr("Rate limit reached")
            else -> return record.text
        }
        return serverCut(line, ACTIVITY_CHARS)
    }

    // The card and pending rows carry no code, so only the server's fixed sentences are matched, by the row's
    // kind (the web's pendingSummary / attentionText / excerptText). Anything else is drawn as it came. Draw
    // time only: the record keeps what arrived, and every comparison reads that.

    /** A pending request's one-line summary: an approval's name or the question's own words. */
    fun pendingSummary(kind: String, summary: String): String = when {
        kind == "approval" -> if (summary == TOOL_APPROVAL) tr("Tool approval") else serverSentence(summary)
        summary == "Question for you" -> tr("Question for you")
        else -> summary
    }

    /** The card's attention label (lib/session-activity.ts attentionFor, buildOverviewCard). */
    fun attention(kind: String, label: String): String = when (label) {
        "Question waiting for your answer" -> tr("Question waiting for your answer")
        "Account signed out — log in again from Settings" -> tr("Account signed out — log in again from Settings")
        "Rate limit reached — choose how to continue" -> tr("Rate limit reached — choose how to continue")
        "Rate limited — continues automatically at reset" -> tr("Rate limited — continues automatically at reset")
        "Rate limit reached" -> tr("Rate limit reached")
        "Usage limit reached" -> tr("Usage limit reached")
        "Outcome unknown — an engine restart ended the turn" -> tr("Outcome unknown — an engine restart ended the turn")
        "Outcome unknown — the server restarted mid-turn" -> tr("Outcome unknown — the server restarted mid-turn")
        "Outcome unknown — the agent process stopped" -> tr("Outcome unknown — the agent process stopped")
        "Interrupted by the watchdog" -> tr("Interrupted by the watchdog")
        "Interrupted by shutdown" -> tr("Interrupted by shutdown")
        "Turn failed" -> tr("Turn failed")
        else -> when {
            kind == "approval" && label.startsWith(APPROVAL_NEEDED) -> serverCut(
                tr("Approval needed: {name}", "name" to pendingSummary(kind, label.removePrefix(APPROVAL_NEEDED))),
                OverviewPresentation.LABEL_CHARS,
            )
            kind == "error" && label.startsWith(TURN_FAILED) -> serverCut(
                tr("Turn failed: {detail}", "detail" to serverSentence(label.removePrefix(TURN_FAILED))),
                OverviewPresentation.LABEL_CHARS,
            )
            else -> label
        }
    }

    /** The card's excerpt line (lib/overview-model.ts excerptFor). */
    fun excerpt(card: OverviewCard, excerpt: OverviewExcerpt): String {
        val text = excerpt.text
        return when (excerpt.kind) {
            "request" -> {
                val first = card.pending.firstOrNull() ?: return text
                if (first.kind == "question") return pendingSummary(first.kind, text)
                if (!text.startsWith(APPROVE)) return text
                val rest = text.removePrefix(APPROVE)
                // The name ends where the pending row's does; a line cut inside the name stays as it came.
                val request = if (rest.startsWith(first.summary)) {
                    pendingSummary(first.kind, first.summary) + rest.removePrefix(first.summary)
                } else {
                    rest
                }
                // The server's own "Tool approval" is one whole sentence: its words would read doubled after "Approve".
                val line = if (first.summary == TOOL_APPROVAL && rest.startsWith(TOOL_APPROVAL)) {
                    tr("Approve Tool approval{detail}", "detail" to rest.removePrefix(TOOL_APPROVAL))
                } else {
                    tr("Approve {request}", "request" to request)
                }
                serverCut(line, OverviewPresentation.EXCERPT_CHARS)
            }
            "error" -> if (card.status == "ready" && text.startsWith(LAST_TURN_FAILED)) {
                tr("Last turn failed: {detail}", "detail" to serverSentence(text.removePrefix(LAST_TURN_FAILED)))
            } else {
                serverSentence(text)
            }
            "tool" -> if (text == "Tool") tr("Tool") else serverSentence(text)
            else -> text
        }
    }

    // The server's prefixes, matched as sent.
    private const val APPROVAL_NEEDED = "Approval needed: "
    private const val TURN_FAILED = "Turn failed: "
    private const val APPROVE = "Approve "
    private const val TOOL_APPROVAL = "Tool approval"
    private const val LAST_TURN_FAILED = "Last turn failed: "

    /** A rebuilt line, folded and cut where the server's capText cuts the line it replaces. */
    private fun serverCut(line: String, max: Int): String =
        OverviewPresentation.capped(line.replace(WHITESPACE, " ").trim(), max)

    /** lib/overview-model.ts OVERVIEW_LIMITS.activityChars. */
    private const val ACTIVITY_CHARS = 160
    private val WHITESPACE = Regex("\\s+")

    // The counts line: English words are the same at every count, other languages agree with the number.
    fun running(n: Int): String = trn(n, "{n} running", "{n} running")

    fun waiting(n: Int): String = trn(n, "{n} waiting for you", "{n} waiting for you")

    fun ready(n: Int): String = trn(n, "{n} ready", "{n} ready")

    fun activeWorkspaces(n: Int): String = trn(n, "{n} active workspace", "{n} active workspaces", "n" to whole(n))

    /** A whole count as the other counts are written: bare in English, grouped in Portuguese (1.500). */
    private fun whole(n: Int): String {
        val locale = I18n.locale(Locale.US)
        return if (locale == Locale.US) n.toString() else NumberFormat.getIntegerInstance(locale).format(n)
    }

    fun sessionsReady(n: Int): String = trn(n, "{n} session is ready.", "{n} sessions are ready.")

    fun newRequests(n: Int): String = trn(n, "{n} new request needs your attention.", "{n} new requests need your attention.")

    fun newRequest(approval: Boolean, title: String, summary: String): String =
        if (approval) {
            tr("New approval request from {title}: {summary}", "title" to title, "summary" to summary)
        } else {
            tr("New question from {title}: {summary}", "title" to title, "summary" to summary)
        }

    fun needsAttention(n: Int): String = trn(n, "Needs your attention: {n} request", "Needs your attention: {n} requests")

    fun panelRequests(title: String, n: Int): String = trn(n, "{title}, {n} request", "{title}, {n} requests", "title" to title)

    fun moreRequests(n: Int): String =
        trn(n, "{n} more request — open their sessions from the cards.", "{n} more requests — open their sessions from the cards.")

    fun outsideRequests(n: Int): String =
        trn(n, "{n} request waiting outside these filters — show all", "{n} requests waiting outside these filters — show all")

    fun waitingInBanner(n: Int): String = trn(
        n,
        "{n} waiting session is in the banner above, ready to review.",
        "{n} waiting sessions are in the banner above, ready to review.",
    )

    fun agentRuns(n: Int): String = trn(n, "{n} agent run in progress", "{n} agent runs in progress")

    fun reconnecting(from: String?): String =
        if (from != null) {
            tr("Reconnecting — showing the last update from {time}. Nothing here is live until the link returns.", "time" to from)
        } else {
            tr("Reconnecting — showing the last update. Nothing here is live until the link returns.")
        }

    /** The wait chip, spoken. */
    fun waitSpoken(approval: Boolean, duration: String): String =
        if (approval) tr("Waiting for you, waiting {duration}", "duration" to duration) else tr("Question, waiting {duration}", "duration" to duration)

    /** A card's elapsed time, spoken: the verb by status, as [OverviewPresentation.durationVerb]. */
    fun durationSpoken(status: String, duration: String): String = when (status) {
        "running" -> tr("working for {duration}", "duration" to duration)
        "waiting" -> tr("waiting for {duration}", "duration" to duration)
        else -> tr("in this state for {duration}", "duration" to duration)
    }

    fun branch(name: String): String = tr("branch {branch}", "branch" to name)

    fun pageLine(first: Int, last: Int, total: Int, page: Int, pageCount: Int): String = tr(
        "{first}–{last} of {total} · page {page} of {pageCount}",
        "first" to first, "last" to last, "total" to total, "page" to page, "pageCount" to pageCount,
    )
}
