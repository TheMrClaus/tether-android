package com.tether.app.ui.overview

import com.tether.app.client.ConsentGuard
import com.tether.app.client.LabelText
import com.tether.app.client.TextCut
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.model.OverviewCard
import com.tether.app.protocol.model.OverviewConsoleItem
import com.tether.app.protocol.model.OverviewCounts
import com.tether.app.protocol.model.OverviewFacets
import com.tether.app.protocol.model.OverviewPending
import com.tether.app.protocol.model.OverviewPendingPanel
import com.tether.app.protocol.overview.OverviewClient
import com.tether.app.protocol.overview.OverviewClientState
import com.tether.app.protocol.overview.OverviewPhase
import com.tether.app.protocol.overview.OverviewSubscription
import com.tether.app.protocol.tree.JsObj

/**
 * T15.2: the Overview's pure presentation rules — components/overview/overview.tsx (status tabs,
 * the subscription, counts, empty states, the arrival announcement), overview-card.tsx (the
 * status label / tone / clock of a card) and dashboard.tsx `reviewRequest` (is the request still
 * pending once its session is on screen). No Compose, no clock reads: unit-tested on the JVM.
 */

/** overview.tsx:26-33 STATUS_TABS; `statuses == null` = the server's operational default. */
enum class StatusTab(val key: String, val statuses: List<String>?) {
    Active("active", null),
    Waiting("waiting", listOf("waiting")),
    Running("running", listOf("running")),
    Attention("attention", listOf("attention")),
    Ready("ready", listOf("ready"));

    val label: String get() = when (this) {
        Active -> tr("Active")
        Waiting -> tr("Waiting")
        Running -> tr("Running")
        Attention -> tr("Needs attention")
        Ready -> tr("Ready")
    }
}

/** overview.tsx:35-40 OverviewFilterChoice. */
data class OverviewChoice(
    val workspace: String? = null,
    val provider: String? = null,
    val status: StatusTab = StatusTab.Active,
) {
    /** overview.tsx:130 — a workspace or provider scope is in force. */
    val filtered: Boolean get() = workspace != null || provider != null
}

/** Each status carries words and a glyph of its own; colour only reinforces (overview-card.tsx:9). */
enum class CardTone { Running, Waiting, Attention, Danger, Ready, Ended }

enum class StatusGlyph { Running, Waiting, RateLimit, Auth, OutcomeUnknown, Interrupted, Failed, NeedsAttention, Ready, Ended }

data class CardStatus(val label: String, val tone: CardTone, val glyph: StatusGlyph, val detail: String? = null)

/** The Overview hand-offs: the Dashboard's existing handlers (overview.tsx:77-95 props). */
data class OverviewActions(
    val onOpenSession: (String) -> Unit = {},
    val onReviewRequest: (sessionId: String, requestId: String) -> Unit = { _, _ -> },
    val onNewSession: () -> Unit = {},
    val onOpenEventLog: () -> Unit = {},
    /** #258: the Client IP question's writes (one `set-server-settings` patch each), bound to the origin that drew the item; false = not sent. */
    val onUpdateServerSettings: (kotlinx.serialization.json.JsonObject) -> Boolean = { false },
    /** #258: "See how to fix it" opens Settings at Server & integrations, the Client IP row in view. */
    val onOpenClientIpSettings: () -> Unit = {},
)

object OverviewPresentation {

    /** overview.tsx:64 subscriptionFor, bounded (T15.1 [OverviewClient.subscription]). */
    fun subscriptionFor(choice: OverviewChoice, page: Int): OverviewSubscription =
        OverviewClient.subscription(choice.workspace, choice.provider, choice.status.statuses, page)

    /** overview-card.tsx:10-18 ATTENTION. */
    private fun attention(kind: String?): Pair<String, StatusGlyph>? = when (kind) {
        "approval", "question" -> tr("Waiting for you") to StatusGlyph.Waiting
        "rate_limit" -> tr("Rate limited") to StatusGlyph.RateLimit
        "auth" -> tr("Signed out") to StatusGlyph.Auth
        "outcome_unknown" -> tr("Outcome unknown") to StatusGlyph.OutcomeUnknown
        "interrupted" -> tr("Interrupted") to StatusGlyph.Interrupted
        "error" -> tr("Turn failed") to StatusGlyph.Failed
        else -> null
    }

    /** overview-card.tsx:20 cardStatus. */
    fun cardStatus(card: OverviewCard): CardStatus = when (card.status) {
        "running" -> CardStatus(tr("Running"), CardTone.Running, StatusGlyph.Running)
        "waiting" -> CardStatus(tr("Waiting for you"), CardTone.Waiting, StatusGlyph.Waiting, card.attention?.label)
        "attention" -> {
            val meta = attention(card.attention?.kind)
            CardStatus(
                label = meta?.first ?: tr("Needs attention"),
                tone = if (card.attention?.kind == "error") CardTone.Danger else CardTone.Attention,
                glyph = meta?.second ?: StatusGlyph.NeedsAttention,
                detail = card.attention?.label,
            )
        }
        "ready" -> CardStatus(tr("Ready"), CardTone.Ready, StatusGlyph.Ready)
        else -> CardStatus(tr("Ended"), CardTone.Ended, StatusGlyph.Ended)
    }

    /** overview-card.tsx:44 — when the CURRENT state began (running: the open turn; waiting: time waiting). */
    fun stateSince(card: OverviewCard): Long? =
        if (card.status == "running") card.turnStartedAt ?: card.statusSince else card.statusSince

    /** overview-card.tsx:49. */
    fun durationVerb(card: OverviewCard): String = when (card.status) {
        "running" -> tr("working for")
        "waiting" -> tr("waiting for")
        else -> tr("in this state for")
    }

    /**
     * overview.tsx E8: a waiting card is left out when every one of its pending requests is listed in the banner
     * (key = session + request id); a card the banner's item cap cut stays.
     */
    fun cardsWithoutBannerCovered(cards: List<OverviewCard>, banner: com.tether.app.protocol.model.OverviewPendingPanel?): List<OverviewCard> {
        val listed = banner?.items.orEmpty().mapTo(HashSet()) { com.tether.app.protocol.overview.OverviewClient.pendingKey(it) }
        return cards.filterNot { card ->
            card.status == "waiting" && card.pending.isNotEmpty() &&
                card.pending.all { listed.contains(com.tether.app.protocol.overview.OverviewClient.pendingKey(it)) }
        }
    }

    /** overview-card.tsx:65 — only a waiting card reviews; its oldest pending request. */
    fun reviewTarget(card: OverviewCard): OverviewPending? = if (card.status == "waiting") card.pending.firstOrNull() else null

    /** overview-card.tsx:69 — the excerpt repeats the status detail only when it adds something. */
    fun shownExcerpt(card: OverviewCard, status: CardStatus = cardStatus(card)) =
        card.excerpt?.takeIf { it.text.isNotEmpty() && it.text != status.detail }

    /** overview.tsx:178 tabCount; null before the first snapshot. */
    fun tabCount(counts: OverviewCounts?, tab: StatusTab): Int? {
        counts ?: return null
        return when (tab) {
            StatusTab.Active -> counts.running + counts.waiting + counts.attention
            StatusTab.Waiting -> counts.waiting
            StatusTab.Running -> counts.running
            StatusTab.Attention -> counts.attention
            StatusTab.Ready -> counts.ready
        }
    }

    /** overview.tsx:184 — not live (the link, or the feed) reads as offline once data is shown. */
    fun offline(state: OverviewClientState, connected: Boolean): Boolean = !connected || state.phase == OverviewPhase.Offline

    /** overview.tsx:185. */
    fun live(state: OverviewClientState, connected: Boolean): Boolean = state.phase == OverviewPhase.Live && connected

    /** overview.tsx:186 — the node has no managed session at all (not just none in this filter). */
    fun noSessionsAtAll(facets: OverviewFacets?): Boolean = facets != null && facets.workspaces.isEmpty()

    /** One unit of the counts line: [waiting] is true for the "waiting for you" unit only while its count is above 0 (amber, bold). */
    data class CountPart(val text: String, val waiting: Boolean = false)

    /**
     * overview.tsx:224-239 — the counts line as units, each unbreakable: "N running", "N waiting for you",
     * "N ready" and, from 768dp ([wide]) only, "N active workspace(s)". Before data, what we wait for.
     */
    fun countsParts(counts: OverviewCounts?, offline: Boolean, wide: Boolean = false): List<CountPart> =
        if (counts == null) {
            listOf(CountPart(if (offline) tr("Waiting for the secure link…") else tr("Loading sessions…")))
        } else {
            buildList {
                add(CountPart(tr("{count} running", "count" to counts.running)))
                add(CountPart(tr("{count} waiting for you", "count" to counts.waiting), waiting = counts.waiting > 0))
                add(CountPart(tr("{count} ready", "count" to counts.ready)))
                if (wide) add(CountPart(OverviewFormat.plural(counts.workspaces, "active workspace")))
            }
        }

    /** overview.tsx:291-302 — an empty filtered page: its heading, hint and the ways out. */
    data class EmptyPage(val title: String, val hint: String, val showAll: Boolean, val showReady: Boolean, val showActive: Boolean)

    fun emptyPage(choice: OverviewChoice, counts: OverviewCounts?): EmptyPage {
        val ready = counts != null && choice.status != StatusTab.Ready && counts.ready > 0
        val hint = buildString {
            if (choice.filtered) append(tr("Other workspaces or providers have sessions."))
            if (ready) append(" ${OverviewFormat.plural(counts!!.ready, "session")} ${if (counts.ready == 1) "is" else "are"} ready.")
        }.trim()
        return EmptyPage(
            title = when {
                choice.filtered -> tr("No sessions match these filters")
                choice.status == StatusTab.Active -> tr("Nothing is running or waiting")
                else -> tr("No sessions in this state")
            },
            hint = hint,
            showAll = choice.filtered,
            showReady = ready,
            showActive = choice.status != StatusTab.Active,
        )
    }

    /** overview.tsx:189-190 — "first–last of total" on the shown page. */
    fun pageRange(page: Int, shown: Int, total: Int, pageSize: Int = OverviewClient.PAGE_SIZE): Pair<Int, Int> {
        val first = if (total > 0) page * pageSize + 1 else 0
        val last = minOf(total, page * pageSize + shown)
        return first to last
    }

    /**
     * overview.tsx:137-148 — announce only requests that ARRIVE while the operator is here: never
     * the first snapshot, never ordinary stream updates. Null = nothing new to say.
     */
    fun announcement(previousKeys: Set<String>?, items: List<OverviewPending>, consoleItems: List<OverviewConsoleItem> = emptyList()): String? {
        val fresh = OverviewClient.newPendingItems(previousKeys, items)
        val sessionText = when {
            fresh.isEmpty() -> ""
            // r2: spoken from the values the panel draws (never the raw server text), bounded.
            fresh.size == 1 -> LabelText.clean(
                "New ${if (fresh[0].kind == "approval") "approval request" else "question"} from ${title(fresh[0].title)}: ${requestSummary(fresh[0])}",
                ANNOUNCEMENT_CHARS,
            )
            else -> tr("{size} new requests need your attention.", "size" to fresh.size)
        }
        // overview.tsx:137-163: console items (#258) are announced on ARRIVAL only, never on the first snapshot.
        val consoleText = if (previousKeys == null) "" else consoleItems.filter { consoleKey(it) !in previousKeys }.joinToString(" ") {
            if (it.kind == "client_ip_ask") tr("Sign-in limits need your answer.") else tr("Sign-in limits are shared: your proxy isn't sending visitor addresses.")
        }
        return listOf(sessionText, consoleText).filter { it.isNotEmpty() }.joinToString(" ").ifEmpty { null }
    }

    /** overview.tsx:151: a console item's key in the arrival set. */
    fun consoleKey(item: OverviewConsoleItem): String = "console\u0000${item.id}"

    /** The arrival set after a panel: its session keys plus its console keys. */
    fun panelKeys(panel: OverviewPendingPanel): Set<String> =
        panel.items.mapTo(HashSet()) { OverviewClient.pendingKey(it) }.also { keys -> panel.consoleItems.mapTo(keys) { consoleKey(it) } }

    // ---- server/agent text as the Overview draws it (T6.4 L5, ta-28i) ------------------------

    /** lib/overview-model.mjs OVERVIEW_LIMITS.titleChars: the server caps titles here too. */
    const val TITLE_CHARS = 160

    /** The longest announcement: a bounded title and a bounded summary, with the words around them. */
    const val ANNOUNCEMENT_CHARS = TITLE_CHARS + LabelText.MAX_HINT + 40

    /** A session title: the label rule, an all-invisible title spelled out (ta-28i), the web's bound. */
    fun title(text: String?): String = LabelText.title(text, TITLE_CHARS)

    /** A one-line server label (a provider's name). */
    fun label(text: String?): String = LabelText.label(text)

    /** Server/agent prose on one surface line (a summary, a status detail, an activity line). */
    fun prose(text: String?): String = LabelText.clean(text, LabelText.MAX_HINT)

    /**
     * T15.2 r2 (security review L1): OVERVIEW_LIMITS detailChars / excerptChars / labelChars, the
     * server's own caps, re-applied to the text the code rule draws in full (a request's detail, a
     * tool excerpt, a workspace name, a branch) BEFORE the rule runs, so an oversized frame costs
     * no more than a bounded one. The prose and label rules already stop at their bound.
     */
    const val DETAIL_CHARS = 200
    const val EXCERPT_CHARS = 160
    const val LABEL_CHARS = 120

    /** overview-model.mjs capText's cut (no whitespace folding: code shows what it holds), at a cluster boundary. */
    fun capped(text: String, max: Int): String =
        if (text.length <= max) text else TextCut.cut(text, max - 1).trimEnd() + "…"

    /** overview-panels.tsx — a pending request's summary as the panel draws it. */
    fun requestSummary(item: OverviewPending): String =
        prose(item.summary).ifEmpty { if (item.kind == "approval") tr("Tool approval") else tr("A question") }

    /**
     * overview-panels.tsx:41 `item.createdAt ? Math.max(0, now - item.createdAt) : undefined`: a
     * falsy (0 or absent) createdAt is unknown; a future one is 0. The difference is taken without
     * wrapping, as the web's doubles never wrap.
     */
    fun requestAge(createdAt: Long?, now: Long): Long? {
        if (createdAt == null || createdAt == 0L) return null
        return elapsed(createdAt, now)
    }

    /** `Math.max(0, now - since)`, saturated instead of wrapping. */
    fun elapsed(since: Long, now: Long): Long {
        val delta = now - since
        // Overflow only when the signs of now and since differ and the result's sign is not now's.
        if (((now xor since) and (now xor delta)) < 0) return if (now >= 0) Long.MAX_VALUE else 0L
        return maxOf(0L, delta)
    }

    // ---- dashboard.tsx:1392-1443 reviewRequest: the hand-off's outcome ----------------------

    val REVIEW_RESOLVED: String get() = tr("That request was already answered or withdrawn. Here is the session it came from.")
    val REVIEW_NOT_FOUND: String get() = tr("Couldn't find that request in the session. It may already have been answered.")

    /** dashboard.tsx:1431 — how long the hand-off waits for the session's projection. */
    const val REVIEW_WAIT_MS = 8_000L

    /**
     * dashboard.tsx:1406-1409: once the session's projection is on screen, is the request still
     * pending in its OPEN turn (where the existing approval UI draws it)? Null = no projection yet.
     */
    fun reviewStillPending(tree: JsObj?, requestId: String): Boolean? {
        tree ?: return null
        return ConsentGuard.pendingApproval(tree, requestId) != null || ConsentGuard.pendingQuestion(tree, requestId) != null
    }
}
