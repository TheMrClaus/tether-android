package com.tether.app.protocol.office

// office-view.ts:760-1017 (andpar-ref 83ac0ea5): M-2, the reducer between feeds. PURE: the times are arguments. Maps keep insertion order as the web's Map does.

/** What the reducer keeps of a card between feeds (office-view.ts:776). */
data class CardAge(val lastActivityAt: Double?, val startedAt: Double?, val running: Boolean)

data class LeftReady(val t: Double, val readySince: Double)
data class RetainedLead(val key: String, val t: Double)
data class DimMark(val on: Boolean, val since: Double?)

/** office-view.ts:786: the reducer's state between feeds. Opaque to the caller: pass what the last call returned. */
data class OfficeWalkState(
    val cards: Map<String, String>,
    val ages: Map<String, CardAge>,
    val rooms: Map<String, WalkRoom>,
    val leftReady: Map<String, LeftReady>,
    val layoutChange: Map<String, WalkLayoutChange>,
    val retained: Map<String, RetainedLead>,
    val dim: Map<String, DimMark>,
)

/** office-view.ts:808 */
data class OfficeWalkEntry(val key: String, val room: WalkRoom, val facts: WalkFacts, val dimSince: Double? = null)

/** office-view.ts:822: the feed is incomplete (no retention starts), the reduced-motion flag (no retention at all). */
data class OfficeWalkFlags(val incomplete: Boolean = false, val still: Boolean = false)

/** The room the reducer takes: its key, the model's built room and its state. */
class WalkStateRoom(val key: String, val built: OfficeBuiltRoom, val state: String?)

data class OfficeWalkResult(val entries: List<OfficeWalkEntry>, val state: OfficeWalkState, val nextDropAt: Double?)

private fun agedOut(status: String, age: CardAge?, serverT: Double): Boolean {
    if (status != "ready" || age == null || age.running) return false
    return (age.lastActivityAt ?: age.startedAt ?: 0.0) < serverT - OFFICE_ACTIVE_WITHIN_MS
}

/** buildRoom over the merged characters; a character the new layout seats nowhere keeps the tile and pod it had (the web's `{ ...c }`). */
private fun rebuild(head: OfficeRoom, merged: List<WalkCharacter>): WalkRoom {
    val built = buildRoom(head.copy(characters = merged.map { it.toPlaced().c }))
    val chars = built.characters.mapIndexed { i, p ->
        val m = merged[i]
        p.copy(tile = p.tile ?: m.tile, pod = p.pod ?: m.pod).toWalk().copy(path = m.path, facing = m.facing)
    }
    return WalkRoom(chars, built.layout, built.room)
}

private class Assembled(
    val entries: List<OfficeWalkEntry>, val outRooms: Map<String, WalkRoom>, val layoutChange: Map<String, WalkLayoutChange>, val ids: Map<String, Set<String>>,
)

/** office-view.ts:866 (M-2; V1e3a): see the web's doc comment. */
fun officeWalkState(prev: OfficeWalkState?, cards: List<OfficeCard>, rooms: List<WalkStateRoom>, serverT: Double, flags: OfficeWalkFlags = OfficeWalkFlags()): OfficeWalkResult {
    val status = LinkedHashMap<String, String>()
    val since = HashMap<String, Double?>()
    val ages = LinkedHashMap<String, CardAge>()
    for (c in cards) status[c.sessionId] = c.status
    for (c in cards) since[c.sessionId] = c.statusSince
    for (c in cards) ages[c.sessionId] = CardAge(c.lastActivityAt, c.startedAt, (c.subagentsRunning ?: 0) > 0 || (c.subagents ?: emptyList()).any { it.status == "running" })
    val leftReady = LinkedHashMap<String, LeftReady>()
    val roomKeys = rooms.map { it.key }.toSet()
    val retained = LinkedHashMap<String, RetainedLead>()
    if (prev != null) {
        for ((id, now) in status) {
            if (now == "ready") continue
            val kept = prev.leftReady[id]
            if (kept != null) { leftReady[id] = kept; continue }
            if (prev.cards[id] != "ready") continue
            var readySince: Double? = null
            for (r in prev.rooms.values) for (c in r.characters) if (c.id == id && c.role == "lead") readySince = readySince ?: c.readySince
            if (readySince != null) leftReady[id] = LeftReady(since[id] ?: serverT, readySince)
        }
        if (!flags.still) {
            for ((id, r) in prev.retained) if (!status.containsKey(id) && r.key in roomKeys) retained[id] = r
            if (!flags.incomplete) {
                for ((id, was) in prev.cards) {
                    if (status.containsKey(id) || retained.containsKey(id) || was == "ended" || agedOut(was, prev.ages[id], serverT)) continue
                    for ((key, room) in prev.rooms) {
                        if (key in roomKeys && room.characters.any { it.id == id && it.role == "lead" }) retained[id] = RetainedLead(key, serverT)
                    }
                }
            }
            for (id in retained.keys) prev.leftReady[id]?.let { leftReady[id] = it }
        }
    }

    fun assemble(): Assembled {
        val layoutChange = LinkedHashMap<String, WalkLayoutChange>()
        val entries = ArrayList<OfficeWalkEntry>()
        val outRooms = LinkedHashMap<String, WalkRoom>()
        val ids = LinkedHashMap<String, Set<String>>()
        for (r in rooms) {
            val key = r.key
            val built = r.built
            val characters = built.characters.map { p ->
                val l = if (p.c.role == "lead" && p.c.readySince == null) leftReady[p.c.id] else null
                if (l == null) p.toWalk() else p.toWalk().copy(readySince = l.readySince)
            }
            val before = prev?.rooms?.get(key)
            val mine = retained.filter { it.value.key == key }
            var room = WalkRoom(characters, built.layout, built.room)
            var leadEnded: Map<String, Double>? = null
            if (mine.isNotEmpty() && before != null) {
                val keep = HashSet<String>()
                for (id in mine.keys) {
                    val own = LinkedHashSet<String>()
                    own.add(id)
                    for (c in before.characters) if (c.role == "subagent" && c.parent == id) own.add(c.id)
                    ids[id] = own
                    keep.addAll(own)
                }
                val live = characters.associateBy { it.id }
                val merged = ArrayList<WalkCharacter>()
                for (c in before.characters) {
                    val l = live[c.id]
                    if (l != null) merged.add(l) else if (c.id in keep) merged.add(c)
                }
                val placed = merged.map { it.id }.toSet()
                for (c in characters) if (c.id !in placed) merged.add(c)
                room = rebuild(built.room, merged)
                leadEnded = mine.mapValues { it.value.t }
            }
            val left = LinkedHashMap<String, Double>()
            for (p in built.characters) {
                val l = if (p.c.role == "lead") leftReady[p.c.id] else null
                if (l != null) left[p.c.id] = l.t
            }
            for (id in mine.keys) leftReady[id]?.let { left[id] = it.t }
            var change: WalkLayoutChange? = null
            if (prev != null && before != null) {
                change = if (before.layout != room.layout) WalkLayoutChange(serverT, before) else prev.layoutChange[key]
                if (change != null) layoutChange[key] = change
            }
            outRooms[key] = room
            entries.add(OfficeWalkEntry(key, room, WalkFacts(leadEnded, left.takeIf { it.isNotEmpty() }, change)))
        }
        return Assembled(entries, outRooms, layoutChange, ids)
    }

    val endOf = LinkedHashMap<String, Double>()
    var asm = assemble()
    while (true) {
        endOf.clear()
        val dropped = ArrayList<String>()
        for ((id, r) in retained) {
            val entry = asm.entries.firstOrNull { it.key == r.key }
            val end = if (entry == null) Double.NEGATIVE_INFINITY else retainedEnd(entry.room, entry.facts, asm.ids[id] ?: setOf(id))
            if (end <= serverT) dropped.add(id) else endOf[id] = end
        }
        if (dropped.isEmpty()) break
        for (id in dropped) { retained.remove(id); leftReady.remove(id) }
        asm = assemble()
    }
    val dim = LinkedHashMap<String, DimMark>()
    val entries = ArrayList(asm.entries)
    rooms.forEachIndexed { i, r ->
        val on = isDimState(r.state)
        val was = prev?.dim?.get(r.key)
        var sinceT: Double? = null
        if (prev != null && on) {
            if (was?.on == true) sinceT = was.since
            else {
                var last: Double? = null
                for ((id, rl) in retained) if (rl.key == r.key) last = maxOf(last ?: Double.NEGATIVE_INFINITY, endOf[id] ?: Double.NEGATIVE_INFINITY)
                sinceT = last ?: serverT
            }
        }
        dim[r.key] = DimMark(on, sinceT)
        if (i < entries.size && sinceT != null) entries[i] = entries[i].copy(dimSince = sinceT)
    }
    val nextDropAt = if (endOf.isEmpty()) null else endOf.values.min()
    return OfficeWalkResult(entries, OfficeWalkState(status, ages, asm.outRooms, leftReady, asm.layoutChange, retained, dim), nextDropAt)
}
