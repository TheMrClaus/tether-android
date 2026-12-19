package com.tether.app.protocol.office

import kotlinx.serialization.Serializable
import java.util.Collections
import java.util.IdentityHashMap
import java.util.PriorityQueue
import java.util.WeakHashMap

// 1:1 port of lib/office-walk.ts (andpar-ref 83ac0ea5; virtual-office addendum C): the walk code. Pure: no clock, no random, no I/O.
// `walkGraph`/`route` are C1 to C3; `roomAt` turns a room, the times the model does not carry (`facts`) and a time `t` (ms) into the room the engine draws.

private fun key(t: Tile): String = "${t.x},${t.y}"
private fun keyOf(x: Int, y: Int): String = "$x,$y"
private fun tileOf(x: Int, y: Int) = Tile(x, y)
private fun <T> nth(a: List<T>, i: Int): T = a.getOrNull(i) ?: throw IllegalStateException("office-walk: index out of range")
private const val INF = Double.POSITIVE_INFINITY

class WalkGraph(val floor: Set<String>, val flags: Map<String, IntArray>)

private val graphs: MutableMap<OfficeLayout, WalkGraph> = Collections.synchronizedMap(WeakHashMap())

/** C1, from `layout` alone: G0, and each tile's cost flags [1 if any pod's seat, 1 if on no lane, 1 if a standing place]. */
fun walkGraph(layout: OfficeLayout): WalkGraph = graphs.getOrPut(layout) {
    val blocked = layout.blocking.map(::key).toHashSet()
    val seats = HashSet<String>()
    for (p in layout.pods) { seats.add(key(p.lead)); for (s in p.subs) seats.add(key(s)) }
    val lanes = HashSet<String>()
    for (x in 0 until layout.cols) lanes.add(keyOf(x, layout.wallRows))
    for (c in intArrayOf(3, 7)) for (y in layout.wallRows until layout.rows) lanes.add(keyOf(c, y))
    if (layout.units == 1) for (y in intArrayOf(5, 6)) for (x in 0 until layout.cols) lanes.add(keyOf(x, y))
    val stand = layout.breakSpots.map(::key).toHashSet()
    for (x in 0..6) stand.add(keyOf(x, layout.wallRows))
    val floor = LinkedHashSet<String>()
    val flags = LinkedHashMap<String, IntArray>()
    for (y in layout.wallRows until layout.rows) for (x in 0 until layout.cols) {
        val k = keyOf(x, y)
        if (k in blocked) continue
        floor.add(k)
        flags[k] = intArrayOf(if (k in seats) 1 else 0, if (k in lanes) 0 else 1, if (k in stand) 1 else 0)
    }
    WalkGraph(floor, flags)
}

private const val W1 = 1_000_000_000L
private const val W2 = 1_000_000L
private const val W3 = 1_000L
private fun stepWeight(g: WalkGraph, k: String, end: String): Long {
    if (k == end) return 1
    val f = g.flags[k] ?: return 1
    return f[0] * W1 + f[1] * W2 + f[2] * W3 + 1
}

/** The route's cost (k1, k2, k3, k4); its own two end tiles are not counted in k1 to k3. */
fun routeCost(layout: OfficeLayout, path: List<Tile>): List<Int> {
    val g = walkGraph(layout)
    val k = intArrayOf(0, 0, 0, maxOf(0, path.size - 1))
    for (t in path.drop(1).dropLast(1)) {
        val f = g.flags[key(t)] ?: continue
        k[0] += f[0]; k[1] += f[1]; k[2] += f[2]
    }
    return k.toList()
}

private val ORDER = listOf(Tile(0, -1), Tile(1, 0), Tile(0, 1), Tile(-1, 0)) // C3: after "straight on", clockwise from up

private val bests: MutableMap<OfficeLayout, HashMap<String, Map<String, Long>>> = Collections.synchronizedMap(WeakHashMap())

private fun bestTo(layout: OfficeLayout, end: String): Map<String, Long> {
    val perEnd = bests.getOrPut(layout) { HashMap() }
    perEnd[end]?.let { return it }
    val g = walkGraph(layout)
    val best = HashMap<String, Long>()
    best[end] = 0
    val heap = PriorityQueue<Pair<Long, String>>(compareBy { it.first })
    heap.add(0L to end)
    while (heap.isNotEmpty()) {
        val (d, m) = heap.poll()
        if (d > (best[m] ?: Long.MAX_VALUE)) continue
        val w = if (m == end) 0L else stepWeight(g, m, end) - 1
        val (mx, my) = m.split(",").map { it.toInt() }
        for (o in ORDER) {
            val n = keyOf(mx + o.x, my + o.y)
            if (n !in g.floor) continue
            val nd = d + w + 1
            if (nd < (best[n] ?: Long.MAX_VALUE)) { best[n] = nd; heap.add(nd to n) }
        }
    }
    perEnd[end] = best
    return best
}

/** C2 + C3: the one route from `from` to `to` over G0 (both ends included), or null when there is none. */
fun route(layout: OfficeLayout, from: Tile, to: Tile): List<Tile>? {
    val g = walkGraph(layout)
    val end = key(to)
    val best = bestTo(layout, end)
    if (best[key(from)] == null || key(from) !in g.floor) return null
    val path = ArrayList<Tile>()
    path.add(from)
    var cx = from.x
    var cy = from.y
    var heading = -1
    while (keyOf(cx, cy) != end) {
        val here = best[keyOf(cx, cy)] ?: 0L
        val keep = ArrayList<Int>()
        ORDER.forEachIndexed { si, o ->
            val n = keyOf(cx + o.x, cy + o.y)
            val b = best[n]
            if (b != null && stepWeight(g, n, end) + b == here) keep.add(si)
        }
        val pick = if (keep.contains(heading)) heading else keep.firstOrNull() ?: return null
        cx += ORDER[pick].x
        cy += ORDER[pick].y
        path.add(tileOf(cx, cy))
        heading = pick
    }
    return path
}

/** The direction of a step from `a` to `b` (C5's "facing"): the axis with the larger difference, a tie goes horizontal. */
fun facingOf(a: Tile, b: Tile): String? {
    val dx = b.x - a.x
    val dy = b.y - a.y
    if (dx == 0 && dy == 0) return null
    if (kotlin.math.abs(dx) >= kotlin.math.abs(dy)) return if (dx > 0) "right" else "left"
    return if (dy > 0) "down" else "up"
}

const val WALK_STEP_MS = 500.0
const val WALK_FADE_MS = 200.0
const val WALK_HOLD_MS = 600.0
const val WALK_HOP_MS = 300.0
const val WALK_SIT_MS = 140.0
const val WALK_DONE_HOLD_MS = 1000.0
const val WALK_ERROR_HOLD_MS = 2000.0
const val WALK_STOPPED_HOLD_MS = 1000.0
const val WALK_STAND_MS = 10_000.0
const val WALK_COFFEE_MS = 3_600_000.0
const val WALK_CAP = 3
private const val PX = 16

@Serializable
data class WalkFacts(
    val leadEnded: Map<String, Double>? = null,
    val leftReady: Map<String, Double>? = null,
    val layoutChange: WalkLayoutChange? = null,
)

@Serializable
data class WalkLayoutChange(val t: Double, val before: WalkRoom)

@Serializable
data class WalkOpts(val still: Boolean)

/** The fields of a character the walk reads or writes; every other field of the web's character passes through untouched. */
@Serializable
data class WalkCharacter(
    val id: String,
    val role: String,
    val parent: String? = null,
    val status: String = "",
    val pose: String,
    val icon: String? = null,
    val readySince: Double? = null,
    val startedAt: Double? = null,
    val endedAt: Double? = null,
    val tile: Tile? = null,
    val path: List<Tile>? = null,
    val facing: String? = null,
    // The rest of the placed character (office-walk.ts spreads `...c`): carried untouched so a walked room hands the engine the whole character
    // and the reducer's rebuild keeps it (ta: L8b-core2). Absent from the walk-only vectors.
    val harness: String? = null,
    val account: String? = null,
    val title: String? = null,
    val attention: String? = null,
    val excerpt: String? = null,
    val source: String? = null,
    val turnStartedAt: Double? = null,
    val extraRunning: Int? = null,
    val pod: String? = null,
)

/** The walk input room: its placed characters and layout, and (not serialized) the room's own head (label, state, counts ...) the web's `{ ...built }` spread carries. */
@Serializable
data class WalkRoom(val characters: List<WalkCharacter>, val layout: OfficeLayout, @kotlinx.serialization.Transient val head: OfficeRoom? = null)

fun OfficePlacedCharacter.toWalk() = WalkCharacter(
    c.id, c.role, c.parent, c.status, c.pose, c.icon, c.readySince, c.startedAt, c.endedAt, tile, null, null,
    c.harness, c.account, c.title, c.attention, c.excerpt, c.source, c.turnStartedAt, c.extraRunning, pod,
)

fun WalkCharacter.toPlaced() = OfficePlacedCharacter(
    OfficeCharacter(
        id, role, parent, harness ?: "", account, title ?: "", status, pose, icon, attention, excerpt, source, readySince, startedAt, endedAt,
        turnStartedAt, extraRunning,
    ),
    tile, pod,
)

/** A drawn character: [index] is its place in the room's `characters`; the rest replaces the character's tile/offset/alpha/pose/facing/icon/path. */
data class WalkedCharacter(
    val index: Int, val src: WalkCharacter, val tile: Tile, val offset: Pair<Int, Int>, val alpha: Double, val pose: String,
    val facing: String?, val icon: String?, val path: List<Tile>?,
)

data class WalkPaper(val x: Int, val y: Int)
data class WalkedRoom(val layout: OfficeLayout, val characters: List<WalkedCharacter>, val papers: List<WalkPaper>)

private enum class Kind(val web: String) { FadeIn("fade-in"), Walk("walk"), Hold("hold"), Sit("sit"), Rest("rest"), FadeOut("fade-out") }
private data class Hop(val kind: String, val from: Pair<Int, Int>, val to: Pair<Int, Int>)
private data class Arrive(val pose: String, val facing: String?)
private data class Seg(
    val kind: Kind, val t0: Double, val t1: Double, val tile: Tile, val pose: String,
    val route: List<Tile>? = null, val facing: String? = null, val icon: String? = null, val arrive: Arrive? = null, val dots: Boolean = false,
    val hop: Hop? = null, val zzzAt: Double? = null, val dest: String? = null, val uncapped: Boolean = false, val stage: String? = null,
)

private class Cx(val layout: OfficeLayout, val entry: Tile, val collect: Tile, val leadSeat: Tile, val seat: Tile)

private fun go(layout: OfficeLayout, a: Tile, b: Tile): List<Tile> = route(layout, a, b) ?: listOf(a)
private fun <T> lastOf(r: List<T>): T = nth(r, r.size - 1)
private fun lastFacing(r: List<Tile>, fallback: String): String = if (r.size > 1) (facingOf(nth(r, r.size - 2), lastOf(r)) ?: fallback) else fallback
private fun same(a: Tile, b: Tile) = a.x == b.x && a.y == b.y

private fun walkSeg(t0: Double, r: List<Tile>, pose: String, icon: String?, arrive: Arrive, dots: Boolean = false): Seg =
    Seg(Kind.Walk, t0, t0 + WALK_STEP_MS * (r.size - 1), nth(r, 0), pose, route = r, arrive = arrive, dots = dots, icon = icon)

private fun staticSeg(kind: Kind, t0: Double, t1: Double, tile: Tile, pose: String, facing: String? = null, icon: String? = null, hop: Hop? = null): Seg =
    Seg(kind, t0, t1, tile, pose, facing = facing, icon = icon, hop = hop)

private fun iconSpot(tile: Tile, seated: Boolean): Pair<Int, Int> = (tile.x * PX + (if (seated) 4 else 5)) to ((tile.y + 1) * PX - 24 - (if (seated) 10 else 13))

private fun hopOf(cx: Cx, kind: String): Hop {
    val lead = iconSpot(cx.leadSeat, true)
    val sub = iconSpot(cx.collect, false)
    return if (kind == "in") Hop(kind, lead, sub) else Hop(kind, sub, lead)
}

private fun workPose(pose: String) = if (pose.startsWith("seated_") && pose != "seated_still") pose else "seated_typing"

private fun arrivalSegs(cx: Cx, s: Double, pose: String): List<Seg> {
    val facingLead = facingOf(cx.collect, cx.leadSeat) ?: "down"
    val r2 = go(cx.layout, cx.entry, cx.collect)
    val r4 = go(cx.layout, cx.collect, cx.seat)
    val f1 = if (r2.size > 1) (facingOf(nth(r2, 0), nth(r2, 1)) ?: facingLead) else facingLead
    val segs = ArrayList<Seg>()
    segs.add(staticSeg(Kind.FadeIn, s, s + WALK_FADE_MS, cx.entry, "walk_$f1", facing = f1))
    var t = s + WALK_FADE_MS
    if (r2.size > 1) {
        val w = walkSeg(t, r2, "walk", null, Arrive("idle", facingLead), true)
        segs.add(w); t = w.t1
    }
    segs.add(staticSeg(Kind.Hold, t, t + WALK_HOLD_MS, cx.collect, "idle", facing = facingLead, icon = "task_paper", hop = hopOf(cx, "in")))
    t += WALK_HOLD_MS
    if (r4.size > 1) {
        val w = walkSeg(t, r4, "walk", "task_paper", Arrive(workPose(pose), null))
        segs.add(w); t = w.t1
    }
    val f4 = lastFacing(r4, facingLead)
    segs.add(staticSeg(Kind.Sit, t, t + WALK_SIT_MS, cx.seat, "walk_$f4", facing = f4, icon = "task_paper"))
    t += WALK_SIT_MS
    segs.add(staticSeg(Kind.Rest, t, INF, cx.seat, workPose(pose)))
    return segs
}

private class Cut(val segs: List<Seg>, val eff: Double, val tile: Tile, val facing: String?, val icon: String?, val hadPaper: Boolean)

// A status that arrives mid-walk takes effect at the next tile; in a hold, a fade or a sit, at its end (S:168).
private fun cut(all: List<Seg>, at: Double): Cut {
    val x = maxOf(at, nth(all, 0).t0)
    for (i in all.indices) {
        val s = nth(all, i)
        if (x >= s.t1 && i < all.size - 1) continue
        if (s.kind == Kind.Walk && s.route != null) {
            val r = s.route
            val n = r.size - 1
            val idx = Math.ceil((x - s.t0) / WALK_STEP_MS).toInt()
            val paper = s.icon == "task_paper"
            if (idx >= n) return Cut(all.subList(0, i + 1), s.t1, lastOf(r), lastFacing(r, "down"), s.icon, paper)
            val f = facingOf(nth(r, idx), nth(r, idx + 1)) ?: "down"
            val tile = nth(r, idx)
            val eff = s.t0 + WALK_STEP_MS * idx
            if (idx == 0) return Cut(all.subList(0, i), eff, tile, f, s.icon, paper)
            val part = r.subList(0, idx + 1)
            val kept = s.copy(route = part, t1 = eff, arrive = Arrive("idle", lastFacing(part, f)))
            return Cut(all.subList(0, i) + kept, eff, tile, lastFacing(part, f), s.icon, paper)
        }
        if (s.kind == Kind.Rest) {
            val kept = s.copy(t1 = x)
            return Cut(all.subList(0, i) + kept, x, s.tile, s.facing, s.icon, false)
        }
        val icon = if (s.kind == Kind.Hold && s.hop?.kind == "in") "task_paper" else s.icon
        return Cut(all.subList(0, i + 1), s.t1, s.tile, s.facing, icon, icon == "task_paper" || s.hop != null)
    }
    throw IllegalStateException("office-walk: a track needs a last segment")
}

private val ENDED_ICON = mapOf("done" to "sub_done", "error" to "att_error", "stopped" to "sub_stopped")

private fun endedSegs(cx: Cx, c: Cut, kind: String): List<Seg> {
    val icon = ENDED_ICON.getValue(kind)
    val facingLead = facingOf(cx.collect, cx.leadSeat) ?: "down"
    val seated = same(c.tile, cx.seat)
    val hold = when (kind) { "done" -> WALK_DONE_HOLD_MS; "error" -> WALK_ERROR_HOLD_MS; else -> WALK_STOPPED_HOLD_MS }
    val here = if (same(c.tile, cx.collect)) facingLead else (c.facing ?: facingLead)
    val first = (if (seated) staticSeg(Kind.Hold, c.eff, c.eff + hold, c.tile, "seated_still", icon = icon)
    else staticSeg(Kind.Hold, c.eff, c.eff + hold, c.tile, "idle", facing = here, icon = icon)).copy(stage = "first")
    return listOf(first) + endedTail(cx, c.eff + hold, c.tile, kind, seated, c.hadPaper)
}

private fun endedTail(cx: Cx, t0: Double, tile: Tile, kind: String, seated: Boolean, hadPaper: Boolean): List<Seg> {
    val icon = ENDED_ICON.getValue(kind)
    val facingLead = facingOf(cx.collect, cx.leadSeat) ?: "down"
    val out = ArrayList<Seg>()
    var t = t0
    if (kind != "done") {
        if (seated) out.add(staticSeg(Kind.Rest, t, INF, cx.seat, "seated_still", icon = icon)) else out.addAll(backSegs(cx, tile, t, icon))
        return out
    }
    if (!same(tile, cx.collect)) {
        val r = go(cx.layout, tile, cx.collect)
        val w = walkSeg(t, r, "walk", icon, Arrive("idle", facingLead)).copy(dest = "collect")
        out.add(w); t = w.t1
    }
    val second = staticSeg(Kind.Hold, t, t + WALK_HOLD_MS, cx.collect, "idle", facing = facingLead, icon = icon, hop = if (hadPaper || seated) hopOf(cx, "back") else null).copy(stage = "collect")
    out.add(second)
    return out + backSegs(cx, cx.collect, t + WALK_HOLD_MS, icon)
}

private fun backSegs(cx: Cx, from: Tile, t: Double, icon: String): List<Seg> {
    val facingLead = facingOf(cx.collect, cx.leadSeat) ?: "down"
    val out = ArrayList<Seg>()
    val r = go(cx.layout, from, cx.seat)
    var u = t
    if (r.size > 1) {
        val w = walkSeg(u, r, "walk", icon, Arrive("seated_still", null)).copy(dest = "seat")
        out.add(w); u = w.t1
    }
    val f = lastFacing(r, facingLead)
    out.add(staticSeg(Kind.Sit, u, u + WALK_SIT_MS, cx.seat, "walk_$f", facing = f, icon = icon))
    out.add(staticSeg(Kind.Rest, u + WALK_SIT_MS, INF, cx.seat, "seated_still", icon = icon))
    return out
}

private fun exitSegs(cx: Cx, c: Cut): List<Seg> {
    val r = go(cx.layout, c.tile, cx.entry)
    val out = ArrayList<Seg>()
    var t = c.eff
    val f = if (r.size > 1) lastFacing(r, "left") else (c.facing ?: "left")
    if (r.size > 1) {
        val w = walkSeg(t, r, "walk", c.icon, Arrive("walk_$f", f)).copy(dest = "entry")
        out.add(w); t = w.t1
    }
    out.add(staticSeg(Kind.FadeOut, t, t + WALK_FADE_MS, cx.entry, "walk_$f", facing = f, icon = c.icon))
    return out
}

/** V1e3a (A-4): how long a walker at `tile` takes to leave: its walk to the door (`layout.entry`) plus the fade-out, ms. */
fun exitDuration(layout: OfficeLayout, tile: Tile): Double {
    val segs = exitSegs(Cx(layout, layout.entry, tile, tile, tile), Cut(emptyList(), 0.0, tile, null, null, false))
    return nth(segs, segs.size - 1).t1
}

private class LeadPlan(
    val readySince: Double, val standup: Double, val resume: Double?, val ended: Double?, val seat: Tile, val pose: String, val icon: String?,
    val placeAt: (Double) -> Tile,
)

private class Plan(
    val segs: List<Seg>, val workFrom: Double, val endedAt: Double?, val leadEnded: Double?, val kind: String?, val pose: String, val icon: String?, val seat: Tile,
    val lead: LeadPlan? = null,
) {
    fun with(segs: List<Seg> = this.segs, seat: Tile = this.seat, leadEnded: Double? = this.leadEnded) = Plan(segs, workFrom, endedAt, leadEnded, kind, pose, icon, seat, lead)
}

private class SubIn(val c: WalkCharacter, val cx: Cx?, val leadEnded: Double?)

private fun isEnded(s: String) = s == "done" || s == "error" || s == "stopped"
private fun endedOf(c: WalkCharacter): String? = if (isEnded(c.status)) c.status else if (c.endedAt != null) "done" else null

private fun planOf(s: SubIn): Plan {
    val c = s.c
    val cx = s.cx
    val leadEnded = s.leadEnded
    if (cx == null || c.startedAt == null) {
        val t = c.tile ?: Tile(0, 0)
        val seg = staticSeg(Kind.Rest, -INF, INF, t, c.pose, icon = c.icon)
        return withExit(Plan(listOf(seg), -INF, null, leadEnded, null, c.pose, c.icon, t), cx)
    }
    val ended = endedOf(c)
    if (ended != null && c.endedAt == null) {
        val icon = ENDED_ICON.getValue(ended)
        val seg = staticSeg(Kind.Rest, -INF, INF, cx.seat, "seated_still", icon = icon)
        return withExit(Plan(listOf(seg), -INF, -INF, leadEnded, ended, workPose(c.pose), icon, cx.seat), cx)
    }
    var segs = arrivalSegs(cx, c.startedAt, c.pose)
    var workFrom = nth(segs, segs.size - 1).t0
    if (ended != null && c.endedAt != null) {
        val k = cut(segs, c.endedAt)
        if (k.eff < workFrom) workFrom = INF
        segs = k.segs + endedSegs(cx, k, ended)
    }
    return withExit(Plan(segs, workFrom, c.endedAt, leadEnded, ended, workPose(c.pose), null, cx.seat), cx)
}

private fun withExit(p: Plan, cx: Cx?): Plan {
    if (p.leadEnded == null || cx == null) return p
    if (p.leadEnded <= nth(p.segs, 0).t0) return p.with(segs = emptyList())
    val k = cut(p.segs, p.leadEnded)
    return p.with(segs = k.segs + exitSegs(cx, k))
}

private class State(
    var tile: Tile, var offset: Pair<Int, Int>, var pose: String, var facing: String? = null, var icon: String? = null, var alpha: Double,
    var path: List<Tile>? = null, var paper: WalkPaper? = null,
)

private fun lerp(a: Double, b: Double, p: Double) = a + (b - a) * p

private fun sample(seg: Seg, t: Double, skipped: Boolean): State {
    val u = t - seg.t0
    fun base(alpha: Double = 1.0): State = State(seg.tile, 0 to 0, seg.pose, facing = seg.facing, alpha = alpha)
    if (seg.kind == Kind.FadeIn) return base(minOf(1.0, maxOf(0.0, u / WALK_FADE_MS)))
    if (seg.kind == Kind.FadeOut) return base(minOf(1.0, maxOf(0.0, 1 - u / WALK_FADE_MS))).also { if (seg.icon != null) it.icon = seg.icon }
    if (seg.kind == Kind.Walk && seg.route != null) {
        val r = seg.route
        if (skipped) {
            return State(lastOf(r), 0 to 0, seg.arrive?.pose ?: "idle", facing = seg.arrive?.facing, icon = seg.icon, alpha = 1.0)
        }
        val i = minOf(Math.floor(u / WALK_STEP_MS).toInt(), r.size - 2)
        val a = nth(r, i)
        val b = nth(r, i + 1)
        val px = Math.floor(((u - WALK_STEP_MS * i) * PX) / WALK_STEP_MS).toInt()
        val f = facingOf(a, b) ?: "down"
        return State(a, ((b.x - a.x) * px) to ((b.y - a.y) * px), "walk_$f", facing = f, icon = seg.icon, alpha = 1.0, path = if (seg.dots) r.map { tileOf(it.x, it.y) } else null)
    }
    val st = base()
    if (seg.icon != null) st.icon = seg.icon
    if (seg.kind == Kind.Hold && seg.hop != null) {
        val air = u < WALK_HOP_MS
        if (air) {
            val p = u / WALK_HOP_MS
            st.paper = WalkPaper(
                Math.floor(lerp(seg.hop.from.first.toDouble(), seg.hop.to.first.toDouble(), p) + 0.5).toInt(),
                Math.floor(lerp(seg.hop.from.second.toDouble(), seg.hop.to.second.toDouble(), p) - 32 * p * (1 - p) + 0.5).toInt(),
            )
        }
        if (seg.hop.kind == "in" && air) st.icon = null
    }
    return st
}

private fun stateIcon(c: WalkCharacter): String? = if (c.status == "ready") null else c.icon
private fun statePose(c: WalkCharacter): String = if (c.status == "ready") "seated_typing" else c.pose

private class Geo(val layout: OfficeLayout, val places: List<Tile>, val seat: Tile, val cx: Cx)

private fun onFloor(layout: OfficeLayout, t: Tile) = key(t) in walkGraph(layout).floor

private fun segAt(segs: List<Seg>, t: Double): Seg? = segs.firstOrNull { it.t0 <= t && t < it.t1 }
private fun indexOfId(segs: List<Seg>, s: Seg): Int = segs.indexOfFirst { it === s }

private fun leadPlans(room: WalkRoom, facts: WalkFacts, change: WalkLayoutChange?): Map<String, Plan> {
    val out = LinkedHashMap<String, Plan>()
    val layout = room.layout
    val queue = room.characters.mapIndexed { i, c -> i to c }
        .filter { (_, c) -> c.role == "lead" && c.readySince != null && layout.pods.any { it.leadId == c.id } }
        .sortedWith { a, b -> val d = (a.second.readySince ?: 0.0).compareTo(b.second.readySince ?: 0.0); if (d != 0) d else a.first.compareTo(b.first) }
    fun placesOf(l: OfficeLayout): List<Tile> = l.breakSpots + (0..6).map { tileOf(it, l.wallRows) }
    val leaves = queue.map { (_, c) -> minOf(facts.leftReady?.get(c.id) ?: INF, facts.leadEnded?.get(c.id) ?: INF) }
    queue.forEachIndexed { qi, (_, c) ->
        fun geoOf(rm: WalkRoom): Geo? {
            val pod = rm.layout.pods.firstOrNull { it.leadId == c.id } ?: return null
            return Geo(rm.layout, placesOf(rm.layout), pod.lead, Cx(rm.layout, rm.layout.entry, pod.collect, pod.lead, pod.lead))
        }
        val gNew = geoOf(room)
        if (gNew == null || c.readySince == null) return@forEachIndexed
        val gOld = if (change == null) null else geoOf(change.before)
        val tc = change?.t ?: INF
        fun geoAt(e: Double): Geo = if (gOld != null && e <= tc) gOld else gNew
        val seat = gNew.seat
        val standup = c.readySince + WALK_STAND_MS
        val zzzAt = c.readySince + WALK_COFFEE_MS
        val resume = facts.leftReady?.get(c.id)
        val ended = facts.leadEnded?.get(c.id)
        val own = leaves[qi]
        fun index(at: Double): Int = leaves.subList(0, qi).count { it > at }
        fun placeIn(g: Geo, at: Double): Tile = g.places.getOrNull(index(at)) ?: g.seat
        fun placeAt(at: Double): Tile = placeIn(geoAt(at), at)
        fun rest(t0: Double, tile: Tile, icon: String?): Seg {
            val s = staticSeg(Kind.Rest, t0, INF, tile, "idle", icon = icon)
            return if (icon == "coffee") s.copy(zzzAt = zzzAt) else s
        }
        fun stand(t0: Double, from: Tile, to: Tile, g: Geo = geoAt(t0)): List<Seg> {
            val r = if (same(from, to)) listOf(from) else go(g.layout, from, to)
            val segs = ArrayList<Seg>()
            var u = t0
            if (r.size > 1) {
                val w = walkSeg(u, r, "walk", "coffee", Arrive("idle", lastFacing(r, "down"))).copy(zzzAt = zzzAt, dest = "place")
                segs.add(w); u = w.t1
            }
            segs.add(rest(u, to, "coffee"))
            return segs
        }
        var crossed = gOld == null
        fun cross(all: List<Seg>): List<Seg> {
            val cur = segAt(all, tc)
            if (cur == null || gOld == null) return all
            val i = indexOfId(all, cur)
            fun at(tile: Tile, from: Double): Seg = cur.copy(t0 = from, tile = tile)
            if (cur.kind == Kind.Walk && cur.route != null && cur.dest != null) {
                val to = when (cur.dest) { "place" -> placeIn(gNew, tc); "seat" -> gNew.seat; else -> gNew.layout.entry }
                return all.subList(0, i) + crossWalk(all.subList(i, all.size), tc, gNew.layout, to)
            }
            fun retarget(tile: Tile) = all.subList(i + 1, all.size).map { s -> if (same(s.tile, cur.tile)) s.copy(tile = tile) else s }
            if (cur.kind == Kind.Sit || (cur.kind == Kind.Rest && !(cur.pose == "idle" && cur.icon == "coffee"))) {
                return all.subList(0, i) + cur.copy(t1 = tc) + at(gNew.seat, tc) + retarget(gNew.seat)
            }
            if (cur.kind == Kind.Rest) {
                val to = placeIn(gNew, tc)
                if (same(cur.tile, to)) return all
                val head = all.subList(0, i) + cur.copy(t1 = tc)
                return if (onFloor(gNew.layout, cur.tile)) head + stand(tc, cur.tile, to, gNew) else head + rest(tc, to, "coffee")
            }
            return all
        }
        fun upTo(e: Double, all: List<Seg>): List<Seg> {
            if (crossed || e <= tc) return all
            crossed = true
            return cross(all)
        }
        var segs: List<Seg> = listOf(staticSeg(Kind.Rest, -INF, INF, geoAt(-INF).seat, "seated_still"))
        if (!(own <= standup)) {
            segs = upTo(standup, segs)
            val k0 = cut(segs, standup)
            segs = k0.segs + stand(standup, k0.tile, placeAt(standup), geoAt(standup))
            val moves = leaves.subList(0, qi).filter { it > standup && it < own }.distinct().sorted()
            for (e in moves) {
                segs = upTo(e, segs)
                val k = cut(segs, e)
                val to = placeAt(e)
                if (same(k.tile, to)) continue
                segs = k.segs + stand(k.eff, k.tile, to, geoAt(e))
            }
        }
        val backPose = statePose(c)
        val backIcon = stateIcon(c)
        val back = if (resume != null && (ended == null || resume < ended)) resume else null
        if (back != null) {
            segs = upTo(back, segs)
            if (back <= standup) {
                val g = geoAt(back)
                val before = if (tc < back && gOld != null) listOf(staticSeg(Kind.Rest, -INF, tc, gOld.seat, "seated_still"), staticSeg(Kind.Rest, tc, back, gNew.seat, "seated_still"))
                else listOf(staticSeg(Kind.Rest, -INF, back, g.seat, "seated_still"))
                segs = before + staticSeg(Kind.Rest, back, INF, g.seat, backPose, icon = backIcon)
            } else {
                val k = cut(segs, back)
                val g = geoAt(back)
                val r = go(g.layout, k.tile, g.seat)
                val tail = ArrayList<Seg>()
                var u = k.eff
                if (r.size > 1) {
                    val w = walkSeg(u, r, "walk", backIcon, Arrive(backPose, null)).copy(dest = "seat")
                    tail.add(w); u = w.t1
                }
                val f = lastFacing(r, "down")
                tail.add(staticSeg(Kind.Sit, u, u + WALK_SIT_MS, g.seat, "walk_$f", facing = f, icon = backIcon))
                tail.add(staticSeg(Kind.Rest, u + WALK_SIT_MS, INF, g.seat, backPose, icon = backIcon))
                segs = k.segs + tail
            }
        }
        if (ended != null) {
            segs = upTo(ended, segs)
            if (ended <= nth(segs, 0).t0) segs = emptyList()
            else {
                val k = cut(segs, ended)
                val kk = Cut(k.segs, k.eff, k.tile, k.facing, null, k.hadPaper)
                segs = k.segs + exitSegs(geoAt(ended).cx, kk)
            }
        }
        segs = upTo(INF, segs)
        val lead = LeadPlan(c.readySince, standup, back, ended, seat, backPose, backIcon) { at -> placeIn(gNew, at) }
        out[c.id] = Plan(segs, -INF, null, ended, null, backPose, backIcon, seat, lead)
    }
    for (c in room.characters) {
        if (c.role != "lead" || c.readySince != null) continue
        val ended = facts.leadEnded?.get(c.id)
        val pod = layout.pods.firstOrNull { it.leadId == c.id }
        if (ended == null || pod == null) continue
        val cx = Cx(layout, layout.entry, pod.collect, pod.lead, pod.lead)
        val seated = staticSeg(Kind.Rest, -INF, INF, pod.lead, c.pose)
        val k = cut(listOf(seated), ended)
        val segs = k.segs + exitSegs(cx, Cut(k.segs, k.eff, k.tile, k.facing, null, k.hadPaper)).map { g -> if (g.kind == Kind.Walk) g.copy(uncapped = true) else g }
        out[c.id] = Plan(segs, -INF, null, ended, null, c.pose, null, pod.lead)
    }
    return out
}

private fun leadStill(p: LeadPlan, t: Double): State? {
    if (p.ended != null && t >= p.ended) return null
    fun at(tile: Tile, pose: String, icon: String?) = State(tile, 0 to 0, pose, icon = icon, alpha = 1.0)
    if (p.resume != null && t >= p.resume) return at(p.seat, p.pose, p.icon)
    if (t < p.standup) return at(p.seat, "seated_still", null)
    return at(p.placeAt(t), "idle", if (t >= p.readySince + WALK_COFFEE_MS) "idle_zzz" else "coffee")
}

private fun toSeat(cx: Cx, t0: Double, from: Tile, pose: String, icon: String?): List<Seg> {
    val r = go(cx.layout, from, cx.seat)
    val out = ArrayList<Seg>()
    var u = t0
    if (r.size > 1) {
        val w = walkSeg(u, r, "walk", icon, Arrive(workPose(pose), null))
        out.add(w); u = w.t1
    }
    val f = lastFacing(r, "down")
    out.add(staticSeg(Kind.Sit, u, u + WALK_SIT_MS, cx.seat, "walk_$f", facing = f, icon = icon))
    out.add(staticSeg(Kind.Rest, u + WALK_SIT_MS, INF, cx.seat, workPose(pose)))
    return out
}

private fun crossWalk(all: List<Seg>, tc: Double, layout: OfficeLayout, dest: Tile): List<Seg> {
    val cur = nth(all, 0)
    val k = cut(listOf(cur), tc)
    val here = k.tile
    val oldEnd = if (cur.route == null) here else lastOf(cur.route)
    val mid: List<Seg>
    val end: Double
    var face: String? = null
    if (onFloor(layout, here)) {
        val r = go(layout, here, dest)
        end = k.eff + WALK_STEP_MS * (r.size - 1)
        face = lastFacing(r, "down")
        val ca = cur.arrive
        val arrive = if (ca == null) null else ca.copy(
            facing = if (ca.facing != null) face else ca.facing,
            pose = if (ca.pose.startsWith("walk_")) "walk_$face" else ca.pose,
        )
        mid = if (r.size > 1) listOf(cur.copy(t0 = k.eff, t1 = end, tile = here, route = r, arrive = arrive ?: cur.arrive)) else emptyList()
    } else {
        end = cur.t1
        val skip = staticSeg(Kind.Walk, k.eff, cur.t1, dest, cur.arrive?.pose ?: "idle", facing = cur.arrive?.facing, icon = cur.icon).copy(zzzAt = cur.zzzAt)
        mid = listOf(skip)
    }
    val delta = end - cur.t1
    val after = all.drop(1).map { s ->
        var o = s.copy(t0 = s.t0 + delta, t1 = s.t1 + delta)
        if (s.kind == Kind.FadeOut || s.kind == Kind.Sit) {
            o = o.copy(tile = dest)
            if (face != null) o = o.copy(pose = "walk_$face", facing = face)
        } else if (same(s.tile, oldEnd)) o = o.copy(tile = dest)
        o
    }
    return k.segs + mid + after
}

private fun acrossPlan(c: WalkCharacter, ncx: Cx?, change: WalkLayoutChange, beforeSeats: Map<String, Tile>, leadEnded: Double?): Plan? {
    val tc = change.t
    if (ncx == null || c.startedAt == null || c.startedAt >= tc || (leadEnded != null && leadEnded <= tc)) return null
    val ended = endedOf(c)
    if (ended != null && (c.endedAt == null || c.endedAt <= tc)) return null
    val was = change.before.characters.firstOrNull { it.id == c.id }
    val pod = change.before.layout.pods.firstOrNull { it.leadId == c.parent }
    val seat = beforeSeats[c.id]
    if (was == null || pod == null || seat == null) return null
    val bcx = Cx(change.before.layout, change.before.layout.entry, pod.collect, pod.lead, seat)
    val before = arrivalSegs(bcx, c.startedAt, c.pose)
    val cur = before.firstOrNull { it.t0 <= tc && tc < it.t1 }
    val facingLead = facingOf(ncx.collect, ncx.leadSeat) ?: "down"
    var segs: List<Seg>
    if (cur == null) {
        val last = nth(before, before.size - 1)
        segs = before.dropLast(1) + last.copy(t1 = tc) + staticSeg(Kind.Rest, tc, INF, ncx.seat, workPose(c.pose))
    } else if (cur.kind == Kind.Sit) {
        val f = cur.facing ?: "down"
        segs = before.subList(0, indexOfId(before, cur)) + staticSeg(Kind.Sit, cur.t0, cur.t1, ncx.seat, "walk_$f", facing = f, icon = "task_paper") + staticSeg(Kind.Rest, cur.t1, INF, ncx.seat, workPose(c.pose))
    } else {
        val k = cut(before, tc)
        val here = k.tile
        val fits = onFloor(ncx.layout, here)
        fun collectTail(t0: Double, from: Tile): List<Seg> {
            val r2 = go(ncx.layout, from, ncx.collect)
            val out = ArrayList<Seg>()
            var u = t0
            if (r2.size > 1) {
                val w = walkSeg(u, r2, "walk", null, Arrive("idle", facingLead), true)
                out.add(w); u = w.t1
            }
            out.add(staticSeg(Kind.Hold, u, u + WALK_HOLD_MS, ncx.collect, "idle", facing = facingLead, icon = "task_paper", hop = hopOf(ncx, "in")))
            return out + toSeat(ncx, u + WALK_HOLD_MS, ncx.collect, c.pose, "task_paper")
        }
        if (cur.kind == Kind.FadeIn) segs = k.segs.dropLast(1) + nth(k.segs, k.segs.size - 1).copy(tile = ncx.entry) + collectTail(k.eff, ncx.entry)
        else if (cur.kind == Kind.Hold) {
            val h = nth(k.segs, k.segs.size - 1)
            val tile = if (fits) h.tile else ncx.collect
            segs = k.segs.dropLast(1) + h.copy(tile = tile) + toSeat(ncx, k.eff, tile, c.pose, "task_paper")
        } else if (cur.icon == null) {
            val skip = listOf(staticSeg(Kind.Walk, k.eff, cur.t1, ncx.collect, "idle", facing = facingLead))
            segs = if (fits) k.segs + collectTail(k.eff, here) else k.segs + skip + collectTail(cur.t1, ncx.collect)
        } else {
            val skip = listOf(staticSeg(Kind.Hold, k.eff, cur.t1, ncx.seat, workPose(c.pose), icon = "task_paper"))
            segs = if (fits) k.segs + toSeat(ncx, k.eff, here, c.pose, "task_paper") else k.segs + skip + toSeat(ncx, cur.t1, ncx.seat, c.pose, "task_paper")
        }
    }
    var workFrom = nth(segs, segs.size - 1).t0
    if (ended != null && c.endedAt != null) {
        val k = cut(segs, c.endedAt)
        if (k.eff < workFrom) workFrom = INF
        segs = k.segs + endedSegs(ncx, k, ended)
    }
    return withExit(Plan(segs, workFrom, c.endedAt, leadEnded, ended, workPose(c.pose), null, ncx.seat), ncx)
}

private fun endedAcross(c: WalkCharacter, ncx: Cx?, change: WalkLayoutChange, beforeSeats: Map<String, Tile>, leadEnded: Double?): Plan? {
    val tc = change.t
    val kind = endedOf(c)
    if (ncx == null || kind == null || c.startedAt == null || c.endedAt == null || c.endedAt > tc || c.startedAt >= tc) return null
    if (leadEnded != null && leadEnded <= tc) return null
    val pod = change.before.layout.pods.firstOrNull { it.leadId == c.parent }
    val seat = beforeSeats[c.id]
    if (pod == null || seat == null) return null
    val old = planOf(SubIn(c, Cx(change.before.layout, change.before.layout.entry, pod.collect, pod.lead, seat), null))
    var cur = segAt(old.segs, tc) ?: return null
    var i = indexOfId(old.segs, cur)
    var head = old.segs.subList(0, i)
    val nx = old.segs.getOrNull(i + 1)
    if (cur.kind == Kind.Walk && cur.route != null && cur.dest == null && nx != null && nx.kind == Kind.Hold && nx.stage == "first") {
        head = old.segs.subList(0, i + 1)
        cur = nx
        i += 1
    }
    val icon = ENDED_ICON.getValue(kind)
    val rest = old.segs.subList(i, old.segs.size)
    val segs: List<Seg>
    if (cur.kind == Kind.Walk && cur.route != null && cur.dest == "seat") segs = old.segs.subList(0, i) + crossWalk(rest, tc, ncx.layout, ncx.seat)
    else if (cur.kind == Kind.Walk && cur.route != null && cur.dest == "collect") {
        val x = crossWalk(rest.take(2), tc, ncx.layout, ncx.collect).map { s -> if (s.stage == "collect" && s.hop != null) s.copy(hop = hopOf(ncx, "back")) else s }
        segs = old.segs.subList(0, i) + x + backSegs(ncx, ncx.collect, nth(x, x.size - 1).t1, icon)
    } else if (cur.kind == Kind.Hold && cur.stage == "first") {
        val tile = if (same(cur.tile, seat)) ncx.seat else if (onFloor(ncx.layout, cur.tile)) cur.tile else ncx.collect
        val seated = same(tile, ncx.seat)
        val hadPaper = old.segs.any { it.stage == "collect" && it.hop != null }
        val h = cur.copy(tile = tile, pose = if (seated) "seated_still" else "idle")
        segs = head + h + endedTail(ncx, cur.t1, tile, kind, seated, hadPaper)
    } else if (cur.kind == Kind.Hold && cur.stage == "collect") {
        val tile = if (onFloor(ncx.layout, cur.tile)) cur.tile else ncx.collect
        segs = old.segs.subList(0, i) + cur.copy(tile = tile, hop = if (cur.hop != null) hopOf(ncx, "back") else cur.hop) + backSegs(ncx, tile, cur.t1, icon)
    } else if (cur.kind == Kind.Rest) segs = old.segs.subList(0, i) + cur.copy(t1 = tc) + cur.copy(t0 = tc, tile = ncx.seat)
    else if (cur.kind == Kind.Sit) segs = old.segs.subList(0, i) + cur.copy(tile = ncx.seat) + old.segs.subList(i + 1, old.segs.size).map { it.copy(tile = ncx.seat) }
    else return null
    return withExit(old.with(segs = segs, seat = ncx.seat, leadEnded = leadEnded), ncx)
}

private fun leavingPlan(c: WalkCharacter, ncx: Cx?, change: WalkLayoutChange, beforeSeats: Map<String, Tile>, leadEnded: Double?): Plan? {
    val tc = change.t
    if (ncx == null || leadEnded == null || leadEnded > tc || c.startedAt == null || c.startedAt >= tc) return null
    val pod = change.before.layout.pods.firstOrNull { it.leadId == c.parent }
    val seat = beforeSeats[c.id]
    if (pod == null || seat == null) return null
    val old = planOf(SubIn(c, Cx(change.before.layout, change.before.layout.entry, pod.collect, pod.lead, seat), leadEnded))
    val cur = segAt(old.segs, tc) ?: return old
    val i = indexOfId(old.segs, cur)
    val nxt = old.segs.getOrNull(i + 1)
    if ((cur.kind == Kind.Hold || cur.kind == Kind.Sit) && nxt != null && (nxt.dest == "entry" || nxt.kind == Kind.FadeOut)) {
        val tile = if (cur.kind == Kind.Sit || same(cur.tile, seat)) ncx.seat else if (onFloor(ncx.layout, cur.tile)) cur.tile else ncx.collect
        val icon = if (cur.kind == Kind.Hold && cur.hop?.kind == "in") "task_paper" else cur.icon
        val held = cur.copy(tile = tile, hop = if (cur.hop != null) hopOf(ncx, cur.hop.kind) else cur.hop)
        return old.with(segs = old.segs.subList(0, i) + held + exitSegs(ncx, Cut(emptyList(), cur.t1, tile, cur.facing, icon, false)))
    }
    if (cur.kind != Kind.Walk || cur.route == null || cur.dest != "entry") return old
    return old.with(segs = old.segs.subList(0, i) + crossWalk(old.segs.subList(i, old.segs.size), tc, ncx.layout, ncx.layout.entry))
}

private fun seatsOf(room: WalkRoom): Map<String, Tile> {
    val seats = HashMap<String, Tile>()
    for (pod in room.layout.pods) {
        val mine = room.characters.mapIndexed { i, c -> i to c }.filter { (_, c) -> c.role == "subagent" && c.parent == pod.leadId }
        val held = HashSet<String>()
        for ((_, c) in mine) if (c.startedAt == null && c.tile != null) held.add(key(c.tile))
        val started = mine.filter { (_, c) -> c.startedAt != null }
            .sortedWith { a, b -> val d = (a.second.startedAt ?: 0.0).compareTo(b.second.startedAt ?: 0.0); if (d != 0) d else a.first.compareTo(b.first) }
        for ((_, c) in started) {
            val seat = pod.subs.firstOrNull { key(it) !in held } ?: pod.subs.lastOrNull() ?: pod.lead
            held.add(key(seat))
            seats[c.id] = seat
        }
    }
    return seats
}

private fun plansOf(room: WalkRoom, facts: WalkFacts): Map<String, Plan> {
    val change = facts.layoutChange
    val layout = room.layout
    val seats = seatsOf(room)
    val beforeSeats = if (change == null) null else seatsOf(change.before)
    val plans = LinkedHashMap<String, Plan>()
    for (c in room.characters) {
        if (c.role != "subagent") continue
        val pod = layout.pods.firstOrNull { it.leadId == c.parent }
        val place = seats[c.id] ?: c.tile
        val cx = if (pod == null || place == null) null else Cx(layout, layout.entry, pod.collect, pod.lead, place)
        val ended = if (c.parent == null) null else facts.leadEnded?.get(c.parent)
        val across = if (change == null || beforeSeats == null) null
        else (acrossPlan(c, cx, change, beforeSeats, ended) ?: endedAcross(c, cx, change, beforeSeats, ended) ?: leavingPlan(c, cx, change, beforeSeats, ended))
        plans[c.id] = across ?: planOf(SubIn(c, cx, ended))
    }
    for ((id, p) in leadPlans(room, facts, change)) plans[id] = p
    return plans
}

/** V1e3a (Rev 1 B1): the first `t` (ms) at which `roomAt` draws none of `ids` in `room` under `facts` (-Infinity when none counts). PURE. */
fun retainedEnd(room: WalkRoom, facts: WalkFacts, ids: Set<String>): Double {
    val plans = plansOf(room, facts)
    var end = -INF
    for (id in ids) {
        val segs = plans[id]?.segs
        if (segs == null || segs.isEmpty()) continue
        val last = nth(segs, segs.size - 1).t1
        if (last.isFinite()) end = maxOf(end, last)
    }
    return end
}

/** The room at time `t` (ms): every drawn character where addendum C puts it, and the papers in the air. */
fun roomAt(room: WalkRoom, facts: WalkFacts, t: Double, opts: WalkOpts): WalkedRoom {
    val change = facts.layoutChange
    if (change != null && t < change.t) {
        val was = roomAt(change.before, facts.copy(layoutChange = null), t, opts)
        return WalkedRoom(change.before.layout, was.characters, was.papers)
    }
    val plans = plansOf(room, facts)
    val skipped: MutableSet<Seg> = Collections.newSetFromMap(IdentityHashMap())
    if (!opts.still) {
        val walks = ArrayList<Pair<Seg, Int>>()
        room.characters.forEachIndexed { i, c ->
            for (seg in plans[c.id]?.segs ?: emptyList()) if (seg.kind == Kind.Walk && seg.route != null && seg.route.size > 1 && !seg.uncapped) walks.add(seg to i)
        }
        walks.sortWith { a, b -> val d = a.first.t0.compareTo(b.first.t0); if (d != 0) d else a.second.compareTo(b.second) }
        var active = ArrayList<Double>()
        for ((seg, _) in walks) {
            active = ArrayList(active.filter { it > seg.t0 })
            if (active.size >= WALK_CAP) skipped.add(seg) else active.add(seg.t1)
        }
    }
    val characters = ArrayList<WalkedCharacter>()
    val papers = ArrayList<WalkPaper>()
    room.characters.forEachIndexed { index, c ->
        val plan = plans[c.id]
        var st: State?
        if (plan == null) {
            if (c.tile == null) return@forEachIndexed
            st = State(c.tile, 0 to 0, c.pose, facing = c.facing, icon = c.icon, alpha = 1.0)
        } else if (opts.still) {
            st = if (plan.lead == null) stillState(plan, t) else leadStill(plan.lead, t)
        } else {
            val seg = segAt(plan.segs, t)
            st = if (seg == null) null else sample(seg, t, seg in skipped)
            if (st != null && seg?.zzzAt != null && t >= seg.zzzAt && st.icon == "coffee") st.icon = "idle_zzz"
        }
        if (st == null) return@forEachIndexed
        st.paper?.let { papers.add(it) }
        characters.add(WalkedCharacter(index, c, st.tile, st.offset, st.alpha, st.pose, st.facing, st.icon, st.path))
    }
    return WalkedRoom(room.layout, characters, papers)
}

private fun stillState(p: Plan, t: Double): State? {
    val first = p.segs.firstOrNull()
    if (first == null || t < first.t0) return null
    if (p.leadEnded != null && t >= p.leadEnded) return null
    fun at(pose: String, icon: String?) = State(p.seat, 0 to 0, pose, icon = icon, alpha = 1.0)
    if (p.endedAt != null && t >= p.endedAt && p.kind != null) return at("seated_still", ENDED_ICON.getValue(p.kind))
    if (t >= p.workFrom) return at(p.pose, p.icon)
    return at("seated_typing", null)
}
