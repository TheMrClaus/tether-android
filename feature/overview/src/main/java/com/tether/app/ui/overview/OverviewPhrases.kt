package com.tether.app.ui.overview

import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn

/** The counted and composed sentences of the overview: one template per case, so a translation words each whole. */
internal object OverviewPhrases {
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
