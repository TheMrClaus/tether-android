package com.tether.app.ui.overview

import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn
import com.tether.app.protocol.model.OverviewActivity
import com.tether.app.protocol.serverSentence
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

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
            "rate_limit" -> tr("Rate limit reached")
            else -> return record.text
        }
        return OverviewPresentation.capped(line.replace(WHITESPACE, " ").trim(), ACTIVITY_CHARS)
    }

    /** lib/overview-model.ts OVERVIEW_LIMITS.activityChars. */
    private const val ACTIVITY_CHARS = 160
    private val WHITESPACE = Regex("\\s+")

    // The counts line: English words are the same at every count, other languages agree with the number.
    fun running(n: Int): String = trn(n, "{n} running", "{n} running")

    fun waiting(n: Int): String = trn(n, "{n} waiting for you", "{n} waiting for you")

    fun ready(n: Int): String = trn(n, "{n} ready", "{n} ready")

    fun activeWorkspaces(n: Int): String = trn(n, "{n} active workspace", "{n} active workspaces")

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
