package com.tether.app.protocol.office

import kotlinx.serialization.Serializable

// 1:1 port of lib/office-model.ts (andpar-ref 83ac0ea5): the Overview cards in, one scene out. PURE: no I/O, no clock (`now` is an argument).
// Times are Double (the web's JS numbers). Statuses and kinds stay strings, as on the wire.

@Serializable
data class OfficeCardSubagent(
    val id: String,
    val kind: String,
    val label: String,
    val status: String,
    val activity: String? = null,
    val provider: String? = null,
    val startedAt: Double? = null,
    val endedAt: Double? = null,
)

@Serializable
data class OfficeBackgroundWork(val kind: String, val label: String, val startedAt: Double? = null, val count: Int? = null)

@Serializable
data class OfficeKind(val kind: String)

@Serializable
data class OfficeCardWorkspace(val key: String, val label: String)

@Serializable
data class OfficeCard(
    val sessionId: String,
    val title: String,
    val provider: String,
    val profileId: String? = null,
    val providerLabel: String? = null,
    val status: String,
    val statusSince: Double? = null,
    val turnStartedAt: Double? = null,
    val startedAt: Double? = null,
    val lastActivityAt: Double? = null,
    val excerpt: OfficeKind? = null,
    val attention: OfficeKind? = null,
    val pending: List<OfficeKind>? = null,
    val parentSessionId: String? = null,
    val subagents: List<OfficeCardSubagent>? = null,
    val subagentsRunning: Int? = null,
    val backgroundWork: List<OfficeBackgroundWork>? = null,
    val backgroundWorkTotal: Int? = null,
    val workspace: OfficeCardWorkspace? = null,
)

@Serializable
data class OfficeCatalogEntry(val provider: String, val label: String, val profileId: String? = null, val order: Double? = null)

@Serializable
data class OfficeCharacter(
    val id: String,
    val role: String,
    val parent: String? = null,
    val harness: String,
    val account: String? = null,
    val title: String,
    val status: String,
    val pose: String,
    val icon: String? = null,
    val attention: String? = null,
    val excerpt: String? = null,
    val source: String? = null,
    val readySince: Double? = null,
    val startedAt: Double? = null,
    val endedAt: Double? = null,
    val turnStartedAt: Double? = null,
    val extraRunning: Int? = null,
)

@Serializable
data class OfficeRoomCounts(
    val leadsWaiting: Int = 0,
    val leadsAttention: Int = 0,
    val leadsRunning: Int = 0,
    val leadsReady: Int = 0,
    val leadsCounted: Int = 0,
    val subagentsRunning: Int = 0,
    val subagentsWaiting: Int = 0,
    val subagentsAttention: Int = 0,
)

@Serializable
data class OfficeRoom(
    val profileId: String? = null,
    val label: String,
    val harness: String,
    /** waiting | attention | working | idle | no sessions. */
    val state: String,
    val counts: OfficeRoomCounts,
    val colour: String,
    val order: Int,
    val extraRunning: Int,
    val characters: List<OfficeCharacter>,
    val workspaceKey: String? = null,
)

@Serializable
data class OfficeAccount(val key: String, val label: String, val harness: String, val colour: String, val order: Int, val tag: String)

@Serializable
data class OfficeOrphan(val id: String, val parent: String, val title: String)

@Serializable
data class OfficeScene(
    val rooms: List<OfficeRoom>,
    val orphans: List<OfficeOrphan>,
    val extraRunning: Int,
    val incomplete: Boolean,
    /** Workspace scene only. */
    val accounts: List<OfficeAccount>? = null,
)

data class OfficeModelInput(
    val cards: List<OfficeCard>,
    val catalog: List<OfficeCatalogEntry>,
    val harnessIds: List<String>,
    val now: Double,
    val idleCutoffMs: Double,
    val totalCards: Int,
    val previousWorkspaceKeys: List<String>? = null,
)

val OFFICE_PALETTE: List<String> = listOf("coral", "orange", "mustard", "lime", "emerald", "teal", "grape", "magenta", "rose", "brown")

/** A ready lead carries the coffee icon up to this long (inclusive), then `idle_zzz`. */
const val OFFICE_COFFEE_MS = 3_600_000.0
const val OFFICE_WORKSPACE_COLOUR = "neutral"
const val OFFICE_WORKSPACE_HARNESS = "workspace"

/** FNV-1a 32 over the UTF-8 bytes; returned as the unsigned value in a Long (JS `>>> 0`). */
fun fnv1a32(text: String): Long {
    var h = 0x811c9dc5.toInt()
    for (b in text.toByteArray(Charsets.UTF_8)) {
        h = h xor (b.toInt() and 0xff)
        h *= 0x01000193
    }
    return h.toLong() and 0xffffffffL
}

/** keys in account order: start at fnv1a32(key) % 10, step +1 on a clash with an earlier account; past 10 accounts colours repeat. */
fun assignOfficeColours(keys: List<String>): List<String> {
    val n = OFFICE_PALETTE.size
    val taken = HashSet<Int>()
    return keys.map { key ->
        var i = (fnv1a32(key) % n).toInt()
        if (taken.size < n) while (taken.contains(i)) i = (i + 1) % n
        taken.add(i)
        OFFICE_PALETTE[i]
    }
}

private data class Row(val pose: String, val icon: String? = null)

private fun turnStartOf(card: OfficeCard): Double? = if (card.status == "running") (card.turnStartedAt ?: card.statusSince) else null

private fun leadRow(card: OfficeCard, idleMs: Double, readyMs: Double?): Row = when (card.status) {
    "running" -> when (card.excerpt?.kind) {
        "tool" -> Row("seated_reading")
        "task" -> Row("seated_typing", "task_paper")
        else -> Row("seated_typing")
    }
    "waiting" -> when (card.pending?.firstOrNull()?.kind ?: card.attention?.kind) {
        "approval" -> Row("hand_raised", "wait_approval")
        "question" -> Row("hand_raised", "wait_question")
        else -> Row("hand_raised")
    }
    "attention" -> {
        val kind = card.attention?.kind
        if (kind == "rate_limit" || kind == "auth" || kind == "outcome_unknown" || kind == "interrupted" || kind == "error") Row("seated_still", "att_$kind")
        else Row("seated_still")
    }
    else -> Row("idle", if ((readyMs ?: idleMs) <= OFFICE_COFFEE_MS) "coffee" else "idle_zzz")
}

private fun entryRow(e: OfficeCardSubagent): Row = when (e.status) {
    "running" -> Row(if (!e.activity.isNullOrEmpty()) "seated_reading" else "seated_typing")
    "done" -> Row("seated_still", "sub_done")
    "error" -> Row("seated_still", "att_error")
    else -> Row("seated_still", "sub_stopped")
}

private val LIVE = setOf("waiting", "attention", "running")

private class RoomDraft(
    val profileId: String?,
    val label: String,
    val harness: String,
    val hasEntry: Boolean,
    val cards: MutableList<OfficeCard> = mutableListOf(),
    val tier: Int = 0,
    val order: Double? = null,
)

private class Prepared(
    val drafts: List<RoomDraft>,
    val colours: List<String>,
    val leads: List<OfficeCard>,
    val childrenOf: Map<String, List<OfficeCard>>,
    val orphans: List<OfficeOrphan>,
    val roomOf: (OfficeCard) -> RoomDraft,
)

private fun prepareScene(input: OfficeModelInput): Prepared {
    val drafts = ArrayList<RoomDraft>()
    val byProfile = HashMap<String, RoomDraft>()
    val defaultByHarness = HashMap<String, RoomDraft>()
    fun add(d: RoomDraft): RoomDraft {
        drafts.add(d)
        if (d.profileId != null) byProfile[d.profileId] = d
        else if (!defaultByHarness.containsKey(d.harness)) defaultByHarness[d.harness] = d
        return d
    }
    for (e in input.catalog) add(RoomDraft(e.profileId, e.label, e.provider, true, order = e.order))
    for (id in input.harnessIds) if (input.catalog.none { it.provider == id }) add(RoomDraft(null, id, id, false))
    val roomOf = { card: OfficeCard ->
        // JS truthiness: an empty profileId is "no profile".
        if (!card.profileId.isNullOrEmpty()) {
            byProfile[card.profileId] ?: add(RoomDraft(card.profileId, card.providerLabel ?: card.profileId, card.provider, false, tier = 1))
        } else {
            defaultByHarness[card.provider] ?: add(RoomDraft(null, card.providerLabel ?: card.provider, card.provider, false, tier = 1))
        }
    }
    val leads = input.cards.filter { it.parentSessionId.isNullOrEmpty() }
    val leadIds = leads.map { it.sessionId }.toSet()
    val childrenOf = LinkedHashMap<String, MutableList<OfficeCard>>()
    val orphans = ArrayList<OfficeOrphan>()
    for (card in input.cards) {
        val parent = card.parentSessionId
        if (parent.isNullOrEmpty()) continue
        if (parent !in leadIds) {
            orphans.add(OfficeOrphan(card.sessionId, parent, card.title))
            continue
        }
        childrenOf.getOrPut(parent) { mutableListOf() }.add(card)
    }
    for (lead in leads) roomOf(lead).cards.add(lead)
    fun providerIndex(d: RoomDraft): Int {
        val i = input.harnessIds.indexOf(d.harness)
        return if (i < 0) input.harnessIds.size else i
    }
    val seq = drafts.withIndex().associate { it.value to it.index }
    val sorted = drafts.sortedWith { a, b ->
        val c1 = providerIndex(a) - providerIndex(b)
        if (c1 != 0) return@sortedWith c1
        val c2 = a.tier - b.tier
        if (c2 != 0) return@sortedWith c2
        val c3 = (if (a.order == null) 1 else 0) - (if (b.order == null) 1 else 0)
        if (c3 != 0) return@sortedWith c3
        val c4 = (a.order ?: 0.0).compareTo(b.order ?: 0.0)
        if (c4 != 0) return@sortedWith c4
        (seq[a] ?: 0) - (seq[b] ?: 0)
    }
    val colours = assignOfficeColours(sorted.map { it.profileId ?: it.harness })
    return Prepared(sorted, colours, leads, childrenOf, orphans, roomOf)
}

private class RoomAcc {
    var counts = OfficeRoomCounts()
    val characters = ArrayList<OfficeCharacter>()
    var roomExtra = 0
    var sessions = 0
}

private fun drawLead(lead: OfficeCard, harness: String, account: String?, now: Double, idleCutoffMs: Double, childrenOf: Map<String, List<OfficeCard>>, acc: RoomAcc) {
    if (lead.status == "ended") return
    acc.sessions += 1
    val entries = lead.subagents ?: emptyList()
    val listedRunning = entries.count { it.status == "running" }
    val children = childrenOf[lead.sessionId] ?: emptyList()
    val live = listedRunning > 0 || (lead.subagentsRunning ?: 0) > 0 || children.any { it.status in LIVE }
    val clock = lead.lastActivityAt ?: lead.startedAt
    val idleMs = if (clock == null) Double.POSITIVE_INFINITY else now - clock
    if (lead.status == "ready" && idleMs > idleCutoffMs && !live) {
        acc.counts = acc.counts.copy(leadsCounted = acc.counts.leadsCounted + 1)
        return
    }
    var c = acc.counts
    c = when (lead.status) {
        "waiting" -> c.copy(leadsWaiting = c.leadsWaiting + 1)
        "attention" -> c.copy(leadsAttention = c.leadsAttention + 1)
        "running" -> c.copy(leadsRunning = c.leadsRunning + 1)
        else -> c.copy(leadsReady = c.leadsReady + 1)
    }
    val extra = if (lead.subagentsRunning != null) maxOf(0, lead.subagentsRunning - listedRunning) else 0
    acc.roomExtra += extra
    val row = leadRow(lead, idleMs, if (lead.status == "ready" && lead.statusSince != null) now - lead.statusSince else null)
    acc.characters.add(
        OfficeCharacter(
            id = lead.sessionId, role = "lead", harness = harness, account = account, title = lead.title, status = lead.status,
            pose = row.pose, icon = row.icon,
            attention = if (lead.status == "waiting") (lead.pending?.firstOrNull()?.kind ?: lead.attention?.kind) else lead.attention?.kind,
            excerpt = lead.excerpt?.kind, turnStartedAt = turnStartOf(lead),
            readySince = if (lead.status == "ready") lead.statusSince else null, extraRunning = if (extra > 0) extra else null,
        ),
    )
    c = c.copy(subagentsRunning = c.subagentsRunning + (if (lead.subagentsRunning != null) maxOf(lead.subagentsRunning, listedRunning) else listedRunning))
    for (entry in entries) {
        val r = entryRow(entry)
        acc.characters.add(
            OfficeCharacter(
                id = "${lead.sessionId}:${entry.id}", role = "subagent", parent = lead.sessionId, harness = harness, account = account, title = entry.label,
                status = entry.status, pose = r.pose, icon = r.icon, source = entry.kind, startedAt = entry.startedAt, endedAt = entry.endedAt,
            ),
        )
    }
    for (child in children) {
        val status: String
        val r: Row
        if (child.status in LIVE) {
            status = child.status
            r = leadRow(child, 0.0, null)
            c = when (child.status) {
                "running" -> c.copy(subagentsRunning = c.subagentsRunning + 1)
                "waiting" -> c.copy(subagentsWaiting = c.subagentsWaiting + 1)
                else -> c.copy(subagentsAttention = c.subagentsAttention + 1)
            }
        } else if (child.excerpt?.kind == "error" && child.status == "ended") {
            status = "error"
            r = Row("seated_still", "att_error")
        } else {
            status = "done"
            r = Row("seated_still", "sub_done")
        }
        acc.characters.add(
            OfficeCharacter(
                id = child.sessionId, role = "subagent", parent = lead.sessionId, harness = harness, account = account, title = child.title,
                status = status, pose = r.pose, icon = r.icon, source = "delegate",
                attention = if (child.status == "waiting") (child.pending?.firstOrNull()?.kind ?: child.attention?.kind) else child.attention?.kind,
                startedAt = child.startedAt, endedAt = if (child.status == "ended") child.statusSince else null, turnStartedAt = turnStartOf(child),
            ),
        )
    }
    acc.counts = c
}

private fun roomStateOf(acc: RoomAcc): String {
    val c = acc.counts
    return when {
        acc.sessions == 0 -> "no sessions"
        c.leadsWaiting + c.subagentsWaiting > 0 -> "waiting"
        c.leadsAttention + c.subagentsAttention > 0 -> "attention"
        c.leadsRunning + c.subagentsRunning > 0 -> "working"
        else -> "idle"
    }
}

fun buildOfficeScene(input: OfficeModelInput): OfficeScene {
    val p = prepareScene(input)
    var sceneExtra = 0
    val rooms = p.drafts.mapIndexed { order, draft ->
        val acc = RoomAcc()
        for (lead in draft.cards) drawLead(lead, draft.harness, draft.profileId, input.now, input.idleCutoffMs, p.childrenOf, acc)
        sceneExtra += acc.roomExtra
        OfficeRoom(draft.profileId, draft.label, draft.harness, roomStateOf(acc), acc.counts, p.colours.getOrNull(order) ?: "coral", order, acc.roomExtra, acc.characters)
    }
    return OfficeScene(rooms, p.orphans, sceneExtra, input.totalCards > input.cards.size)
}

/** V1g: the rooms are workspaces; every account of the office is listed in `accounts` (account order). */
fun buildWorkspaceScene(input: OfficeModelInput, collator: OfficeCollator): OfficeScene {
    val p = prepareScene(input)
    fun accountKey(d: RoomDraft) = d.profileId ?: "harness:${d.harness}"
    val colourOfKey = p.drafts.withIndex().associate { accountKey(it.value) to (p.colours.getOrNull(it.index) ?: "coral") }
    val groups = LinkedHashMap<String, MutableList<OfficeCard>>()
    for (lead in p.leads) groups.getOrPut(lead.workspace?.key ?: "") { mutableListOf() }.add(lead)
    val drawn = ArrayList<Pair<String, RoomAcc>>()
    for ((key, group) in groups) {
        val acc = RoomAcc()
        for (lead in group) {
            val draft = p.roomOf(lead)
            drawLead(lead, draft.harness, accountKey(draft), input.now, input.idleCutoffMs, p.childrenOf, acc)
        }
        if (acc.characters.isNotEmpty()) drawn.add(key to acc)
    }
    val plates = workspacePlates(drawn.map { it.first })
    val order = workspaceOrder(
        input.previousWorkspaceKeys,
        drawn.map { (key, acc) ->
            WorkspaceOrderRoom(key, plates[key] ?: "", acc.counts.leadsWaiting + acc.counts.leadsAttention + acc.counts.leadsRunning > 0, acc.characters.size)
        },
        collator,
    )
    val byKey = drawn.toMap()
    var sceneExtra = 0
    val rooms = ArrayList<OfficeRoom>()
    order.forEachIndexed { index, key ->
        val acc = byKey[key] ?: return@forEachIndexed
        sceneExtra += acc.roomExtra
        rooms.add(
            OfficeRoom("ws:$key", plates[key] ?: "", OFFICE_WORKSPACE_HARNESS, roomStateOf(acc), acc.counts, OFFICE_WORKSPACE_COLOUR, index, acc.roomExtra, acc.characters, key),
        )
    }
    val tags = accountTags(p.drafts.map { OfficeAccountRef(accountKey(it), it.label, it.harness) })
    val accounts = p.drafts.mapIndexed { i, d ->
        OfficeAccount(accountKey(d), d.label, d.harness, colourOfKey[accountKey(d)] ?: p.colours.getOrNull(i) ?: "coral", i, tags[accountKey(d)] ?: "")
    }
    return OfficeScene(rooms, p.orphans, sceneExtra, input.totalCards > input.cards.size, accounts)
}
