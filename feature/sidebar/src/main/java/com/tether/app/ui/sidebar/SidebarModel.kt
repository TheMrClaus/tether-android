package com.tether.app.ui.sidebar

import com.tether.app.protocol.helpers.SessionListHome
import com.tether.app.protocol.fold.truthy
import com.tether.app.protocol.helpers.Format
import com.tether.app.protocol.helpers.JsCollator
import com.tether.app.protocol.helpers.NewSinceDivider
import com.tether.app.protocol.helpers.NewSinceTracker
import com.tether.app.protocol.helpers.SessionDisplayRule
import com.tether.app.protocol.helpers.SidebarOrder
import com.tether.app.protocol.helpers.SidebarWorkspaces
import com.tether.app.protocol.helpers.get
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.model.HistorySession
import com.tether.app.protocol.SearchHit
import com.tether.app.client.SearchResults
import com.tether.app.protocol.tree.JsNum
import com.tether.app.protocol.tree.JsArr
import com.tether.app.protocol.tree.JsCodec
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsStr
import com.tether.app.protocol.tree.JsValue
import com.tether.app.protocol.tree.js
import com.tether.app.client.Handover
import com.tether.app.ui.prefs.SidebarSort
import kotlinx.serialization.json.Json
import java.util.Locale
import com.tether.app.protocol.helpers.SessionSidebar as Web
import kotlin.math.max

/**
 * One sidebar row: the web's `SidebarSession` ([js], what the verified helpers in
 * protocol.helpers read) plus the typed session / history it was built from.
 */
data class SidebarEntry(
    val js: JsObj,
    val live: AgentSession?,
    val history: HistorySession?,
    /**
     * ta-ozn2.3 (#273): "Handed off to <successor name>" ("another session" if unlisted) for a handed-off source's
     * glyph and merged row description; null for any other row. Built here, the row composable only reads it.
     */
    val handedOffDescription: String? = null,
) {
    val key: String get() = (js["key"] as JsStr).value
    val workspace: String? get() = (js["workspace"] as? JsStr)?.value
    val unread: Boolean get() = truthy(js["unread"])

    /** v194: the server's unseen turn count, when it still holds on this device. */
    val unseenTurns: Int? get() = (js["unseenTurns"] as? JsNum)?.value?.toInt()

    /** T5.3: the content-search context window when the row surfaced by a full-text hit. */
    val snippet: String? get() = (js["snippet"] as? JsStr)?.value?.takeIf { it.isNotEmpty() }

    /** T5.3: the hit's bounded occurrence count (0 when not a hit). */
    val matchCount: Int get() = (js["matchCount"] as? JsNum)?.value?.toInt() ?: 0
}

/** Live `waiting` / `active` counts per workspace block (dashboard.tsx:897-910); `active` includes sub-agents still working. */
data class WorkspaceActivity(val waiting: Int, val active: Int)

/**
 * T5.1: the dashboard.tsx derivations that feed `<SessionSidebar>` (dashboard.tsx:564-910), built
 * on the verified helpers (lib/sidebar-order.mjs, lib/sidebar-workspaces.mjs ports). Pure.
 */
object SidebarModel {

    /** Encodes defaults (`mode: "headless"` must reach the helpers) and omits nulls (JS `undefined`). */
    private val SidebarJson = Json {
        encodeDefaults = true
        explicitNulls = false
    }

    fun liveJs(session: AgentSession): JsObj =
        JsCodec.fromJson(SidebarJson.encodeToJsonElement(AgentSession.serializer(), session)) as JsObj

    fun historyJs(history: HistorySession): JsObj =
        JsCodec.fromJson(SidebarJson.encodeToJsonElement(HistorySession.serializer(), history)) as JsObj

    private fun roots(workspaces: List<String>): JsArr = JsArr.of(workspaces.map { JsStr(it) })

    /** lib/sidebar-workspaces.mjs:81 — the deepest listed workspace containing [cwd]. */
    fun workspaceGroupFor(cwd: String, workspaces: List<String>): String? =
        SidebarWorkspaces.workspaceGroupFor(JsStr(cwd), roots(workspaces))

    /** dashboard.tsx:564 — `showEndedSessions || status !== "exited"`. */
    fun visibleSessions(sessions: List<AgentSession>, showEnded: Boolean): List<AgentSession> =
        sessions.filter { showEnded || it.status != "exited" }

    /** dashboard.tsx:349 + 368: the kept list (server wins once it has one), then the current one. */
    fun pinnedWorkspaces(serverPinned: List<String>?, localPinned: List<String>): List<String> =
        SidebarWorkspaces.effectivePinnedWorkspaces(
            serverPinned?.let { list -> JsArr.of(list.map { JsStr(it) }) },
            JsArr.of(localPinned.map { JsStr(it) }),
        )

    fun sidebarWorkspaces(pinned: List<String>, current: String?): List<String> =
        SidebarWorkspaces.sidebarWorkspaceList(JsArr.of(pinned.map { JsStr(it) }), current?.let(::JsStr))

    /**
     * dashboard.tsx:567-649 — every block's rows: live sessions deduped per native chat, linked to
     * their discovered history, digest/unread from the merged lastSeen, sorted by recency, then
     * the server's explicit order.
     */
    fun sidebarSessions(
        visible: List<AgentSession>,
        historiesByCwd: Map<String, List<HistorySession>>,
        workspaces: List<String>,
        lastSeen: Map<String, Long>,
        sessionOrders: Map<String, List<String>>,
        sort: SidebarSort,
        activeId: String?,
        openingHistoryId: String?,
        collator: JsCollator,
        pendingSessionId: String? = null,
        /** Every session, hidden ones too: a chat's list home is read from all its records (W126). */
        all: List<AgentSession> = visible,
    ): List<SidebarEntry> {
        val rows = ArrayList<SidebarEntry>()
        for ((workspace, liveRows, histories) in SessionListHome.placeSidebarRows(workspaces, visible, all, historiesByCwd)) {
            rows += buildBlock(workspace, liveRows, histories, lastSeen, sessionOrders[workspace].orEmpty(), sort, activeId, openingHistoryId, pendingSessionId, collator)
        }
        return rows.map { entry -> entry.live?.let { Handover.handedOffDescription(it, visible) }?.let { entry.copy(handedOffDescription = it) } ?: entry }
    }

    /** One history row's open / seen / unread flags (dashboard.tsx:969 historyRowFlags); shared by the rows and the new-since capture. */
    class RowFlags(val lastSeenAt: Long, val isOpen: Boolean, val handedOver: Boolean, val unread: Boolean, val unseenTurns: Int? = null)

    fun rowFlags(
        history: HistorySession,
        live: AgentSession?,
        lastSeen: Map<String, Long>,
        activeId: String?,
        openingHistoryId: String?,
        pendingSessionId: String?,
    ): RowFlags {
        val lastSeenAt = max(lastSeen[history.historyId] ?: 0L, history.lastSeenAt ?: 0L)
        val isOpen = history.historyId == openingHistoryId ||
            (live != null && (live.id == activeId || live.id == pendingSessionId))
        // ta-hkk7.2: a handed-over session (live `handedOffTo`) is never unread and carries no digest, whatever its
        // status; only standalone sessions and the latest of a chain are. Live-linked rows only (history has no handedOffTo).
        val handedOver = !live?.handedOffTo.isNullOrEmpty()
        // A live row that finished while another was open reads unread before discovery catches up. w105: a live row
        // compares against its last MESSAGE (turn start), not updatedAt (handover-unread.ts historyRowFlags).
        val unread = NewSinceDivider.historyRowUnread(
            handedOff = handedOver, isOpen = isOpen, liveStatus = live?.status, hasLive = live != null,
            lastSeenAt = lastSeenAt, liveLastMessageAt = live?.lastMessageAt, liveUpdatedAt = live?.updatedAt,
            historyUpdatedAt = history.updatedAt,
        )
        // v194: the server's count holds only while this device's mark is not newer than the one it was counted against.
        val unseenTurns = history.unseenTurns?.takeIf { it > 0 && !handedOver && !isOpen && lastSeenAt <= (history.lastSeenAt ?: 0L) }
        return RowFlags(lastSeenAt, isOpen, handedOver, unread, unseenTurns)
    }

    /** dashboard.tsx:578 — one row per native chat, keeping the most recently active one. */
    private fun dedupeLive(liveRows: List<AgentSession>): List<AgentSession> {
        val deduped = LinkedHashMap<String, AgentSession>()
        for (session in liveRows) {
            val chatKey = session.resumeTargetNativeId?.takeIf { it.isNotEmpty() }
                ?: session.nativeSessionId?.takeIf { it.isNotEmpty() }
                ?: "id:${session.id}"
            val kept = deduped[chatKey]
            if (kept == null || session.updatedAt > kept.updatedAt) deduped[chatKey] = session
        }
        return deduped.values.toList()
    }

    /** Every discovered row's [NewSinceRow] by historyId, from the same flags as the sidebar's New pill. */
    fun newSinceRows(
        visible: List<AgentSession>,
        historiesByCwd: Map<String, List<HistorySession>>,
        lastSeen: Map<String, Long>,
        activeId: String?,
        openingHistoryId: String?,
        pendingSessionId: String?,
    ): Map<String, NewSinceTracker.Entry> {
        val liveByHistory = HashMap<String, AgentSession>()
        for (session in dedupeLive(visible)) session.historyId?.takeIf { it.isNotEmpty() }?.let { liveByHistory[it] = session }
        val out = HashMap<String, NewSinceTracker.Entry>()
        for (history in historiesByCwd.values.flatten()) {
            val live = liveByHistory[history.historyId]
            val flags = rowFlags(history, live, lastSeen, activeId, openingHistoryId, pendingSessionId)
            out[history.historyId] = NewSinceTracker.Entry(
                NewSinceDivider.RowAtOpen(history.historyId, flags.unread, flags.lastSeenAt, SidebarOrder.linkedStamp(live?.lastMessageAt, history.updatedAt)),
                flags.isOpen,
                NewSinceDivider.HistoryLike(history.historyId, history.updatedAt, history.lastSeenAt),
            )
        }
        return out
    }

    private fun buildBlock(
        workspace: String,
        liveRows: List<AgentSession>,
        histories: List<HistorySession>,
        lastSeen: Map<String, Long>,
        order: List<String>,
        sort: SidebarSort,
        activeId: String?,
        openingHistoryId: String?,
        pendingSessionId: String?,
        collator: JsCollator,
    ): List<SidebarEntry> {
        val uniqueLive = dedupeLive(liveRows)
        val linkedLive = HashSet<String>()
        val liveByHistory = LinkedHashMap<String, AgentSession>()
        for (session in uniqueLive) session.historyId?.takeIf { it.isNotEmpty() }?.let { liveByHistory[it] = session }

        val entries = ArrayList<SidebarEntry>()
        for (history in histories) {
            val live = liveByHistory[history.historyId]
            if (live != null) linkedLive += live.id
            val flags = rowFlags(history, live, lastSeen, activeId, openingHistoryId, pendingSessionId)
            val handedOver = flags.handedOver
            val lastSeenAt = flags.lastSeenAt
            val isOpen = flags.isOpen
            // The "changed while away" digest only on a not-open row still unseen locally.
            val digest = history.digest?.takeIf { !handedOver && !isOpen && lastSeenAt < history.updatedAt }
            val unread = flags.unread
            val historyJs = historyJs(history)
            val js = JsObj.of(
                "key" to js("history:${history.historyId}"),
                "workspace" to js(workspace),
                "createdAt" to js(history.createdAt ?: history.updatedAt),
                "updatedAt" to js(SidebarOrder.linkedStamp(live?.updatedAt, history.updatedAt)),
                "lastMessageAt" to js(SidebarOrder.linkedStamp(live?.lastMessageAt, history.updatedAt)),
                "live" to live?.let(::liveJs),
                "history" to historyJs,
                "digest" to digest?.let { historyJs["digest"] },
                "unread" to js(unread),
                "unseenTurns" to flags.unseenTurns?.let(::js),
            )
            entries += SidebarEntry(js, live, history)
        }
        for (live in uniqueLive) {
            if (live.id in linkedLive) continue
            val js = JsObj.of(
                "key" to js("live:${live.id}"),
                "workspace" to js(workspace),
                "createdAt" to js(live.startedAt),
                "updatedAt" to js(live.updatedAt),
                "lastMessageAt" to live.lastMessageAt?.let(::js),
                "live" to liveJs(live),
            )
            entries += SidebarEntry(js, live, null)
        }
        val byKey = entries.associateBy { it.key }
        val byRecency = SidebarOrder.sortSidebarEntries(JsArr.of(entries.map { it.js }), js(sort.id), collator) { Web.sidebarSessionName(it) }
        val ordered = SidebarOrder.applySidebarOrder(byRecency, if (order.isEmpty()) JsArr.EMPTY else JsArr.of(order.map { JsStr(it) }))
        return ordered.map { byKey.getValue((it["key"] as JsStr).value) }
    }

    /**
     * dashboard.tsx:846-893 — the harness narrowing, the instant title filter, and (T5.3) the
     * debounced workspace content search merged in: a row already listed keeps its place and
     * gains the hit's snippet; a hit outside the listed rows (beyond the discovery cap) becomes a
     * history-only row under the block that owns its folder, sorted among the other extras. The
     * hits count only while [hits] answers the query typed now (a reply for the previous query
     * would flash stale rows). Rows keep their per-block order: the filter only removes.
     */
    fun filteredSessions(
        rows: List<SidebarEntry>,
        query: String,
        harness: String?,
        hits: SearchResults = SearchResults(),
        workspaces: List<String> = emptyList(),
        currentWorkspace: String? = null,
        sort: SidebarSort = SidebarSort.Created,
        collator: JsCollator? = null,
        /** W126: every session, so a hit of a listed chat lands in its list home's block. */
        sessions: List<AgentSession> = emptyList(),
        /** GH #350: chats listed under "Archived", so a text hit of one is not also a history row. */
        archivedHistoryIds: Set<String> = emptySet(),
    ): List<SidebarEntry> {
        val byHarness = if (harness != null) rows.filter { (it.live?.provider ?: it.history?.provider) == harness } else rows
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) return byHarness
        val contentHits = if (hits.query.trim().lowercase(Locale.ROOT) == q) hits.hits else emptyList()
        val hitByHistory = contentHits.associateBy { it.historyId }
        val homes = SessionListHome.homes(sessions)
        val merged = ArrayList<SidebarEntry>()
        val seen = HashSet<String>()
        for (entry in byHarness) {
            val name = (entry.live?.name?.takeIf { it.isNotEmpty() } ?: entry.history?.name ?: "").lowercase(Locale.ROOT)
            // A listed session's history is often not discovered (its folder is not watched), so its hit maps to the live row.
            val historyId = entry.history?.historyId
                ?: entry.live?.takeIf { !it.listCwd.isNullOrEmpty() || entry.workspace == SessionListHome.OTHER_WORKSPACE }?.historyId
            val hit = historyId?.let(hitByHistory::get)
            if (name.contains(q) || hit != null) {
                merged += if (hit != null) entry.withSnippet(hit) else entry
                historyId?.let { seen += it }
            }
        }
        val extra = ArrayList<SidebarEntry>()
        for (hit in contentHits) {
            if (hit.historyId in seen || hit.historyId in archivedHistoryIds) continue
            // Still gated by the harness filter: another harness's hit must not leak back in.
            if (harness != null && hit.provider != harness) continue
            val history = hit.toHistory()
            val js = JsObj.of(
                "key" to js("history:${hit.historyId}"),
                "workspace" to (workspaceGroupFor(homes.byHistoryId[hit.historyId] ?: hit.cwd, workspaces) ?: currentWorkspace)?.let(::js),
                "createdAt" to js(hit.createdAt ?: hit.updatedAt),
                "updatedAt" to js(hit.updatedAt),
                "history" to historyJs(history),
            )
            extra += SidebarEntry(js, null, history).withSnippet(hit)
        }
        if (extra.isEmpty() || collator == null) return merged + extra
        val byKey = extra.associateBy { it.key }
        val sorted = SidebarOrder.sortSidebarEntries(JsArr.of(extra.map { it.js }), js(sort.id), collator)
        return merged + sorted.map { byKey.getValue((it["key"] as JsStr).value) }
    }

    /** dashboard.tsx:866 — `{ ...entry, snippet: hit.snippet, matchCount: hit.matchCount }`. */
    private fun SidebarEntry.withSnippet(hit: SearchHit): SidebarEntry =
        copy(js = js.with("snippet" to js(hit.snippet), "matchCount" to js(hit.matchCount)))

    /** dashboard.tsx:897-910 — from the FULL session list, so a folded block still flags "needs you". */
    fun projectActivity(sessions: List<AgentSession>, workspaces: List<String>, now: Long = System.currentTimeMillis()): Map<String, WorkspaceActivity> {
        val out = LinkedHashMap<String, WorkspaceActivity>()
        val homes = SessionListHome.homes(sessions)
        for (session in sessions) {
            if (session.status == "exited") continue
            val workspace = workspaceGroupFor(homes.of(session), workspaces) ?: SessionListHome.OTHER_WORKSPACE
            val entry = out[workspace] ?: WorkspaceActivity(0, 0)
            out[workspace] = when (SessionDisplayRule.of(session, now).state) {
                SessionDisplayRule.State.Waiting -> entry.copy(waiting = entry.waiting + 1)
                SessionDisplayRule.State.Active, SessionDisplayRule.State.Background -> entry.copy(active = entry.active + 1)
                else -> entry
            }
        }
        return out
    }

    /** session-sidebar.tsx:171 — never throws for a live row missing updatedAt. */
    fun rowUpdatedAt(entry: SidebarEntry): Long =
        entry.live?.updatedAt ?: entry.history?.updatedAt ?: entry.live?.startedAt ?: 0L

    /** session-sidebar.tsx:1146 — the real folder of a row that is not its block's own: below it, or elsewhere (W126). */
    fun rowLocation(entry: SidebarEntry, workspace: String, workspaceRoot: String = ""): String? {
        val cwd = entry.live?.cwd?.takeIf { it.isNotEmpty() } ?: entry.history?.cwd ?: ""
        if (cwd.isEmpty() || cwd == workspace) return null
        return Format.compactPath(cwd, if (cwd.startsWith("$workspace/")) workspace else workspaceRoot)
    }
}
