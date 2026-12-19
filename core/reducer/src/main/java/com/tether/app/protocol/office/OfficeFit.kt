package com.tether.app.protocol.office

import kotlinx.serialization.Serializable

// 1:1 port of lib/office-fit.ts (andpar-ref 83ac0ea5): the number-only parts of the fit (grid, give-way order, hit rectangles). Pure.

const val OFFICE_TILE = 16
private const val ROOM_COLS = 8
private const val PHONE_MAX_WIDTH = 767
private const val GRID_SIDE_CHROME = 86
private val HARNESS_SCALES = intArrayOf(4, 3, 2)
internal val SEATED_POSES = setOf("seated_typing", "seated_reading", "hand_raised", "seated_still")

/** The owner's answer wired in by the view; a null field is the web's `undefined` (a required argument, EB1). */
@Serializable
data class OfficePolicy(val fullViewMinScale: Int? = null, val roomsPerFullView: Double? = null, val leadCueAtScale1: String? = null)

@Serializable
data class FitPod(val leadId: String, val lead: Tile)

@Serializable
data class FitDeskRow(val x: Int, val y: Int)

@Serializable
data class FitLayout(val cols: Int, val rows: Int, val pods: List<FitPod> = emptyList(), val deskRows: List<FitDeskRow> = emptyList())

@Serializable
data class FitCharacter(val id: String, val role: String, val pose: String, val tile: Tile? = null, val pod: String? = null)

@Serializable
data class FitRoom(val profileId: String, val state: String, val order: Int, val characters: List<FitCharacter> = emptyList(), val layout: FitLayout? = null)

@Serializable
data class FitScene(val rooms: List<FitRoom>)

@Serializable
data class FitGrid(val columns: Int, val cardWidth: Int, val gap: Int)

@Serializable
data class FitGrids(val rooms: FitGrid, val standins: FitGrid)

@Serializable
data class FitCandidate(val scale: Int, val standins: List<String>, val overflow: List<String>, val leadCue: Boolean)

@Serializable
data class HitRect(val charId: String, val x: Double, val y: Double, val w: Double, val h: Double)

private fun invalidPolicy(what: String) = IllegalArgumentException("office-fit: invalid policy: $what")

private fun checkPolicy(p: OfficePolicy?, fields: List<String>) {
    if (p == null) throw invalidPolicy("the policy record is required")
    for (f in fields) {
        val missing = when (f) { "fullViewMinScale" -> p.fullViewMinScale == null; "roomsPerFullView" -> p.roomsPerFullView == null; else -> p.leadCueAtScale1 == null }
        if (missing) throw invalidPolicy("$f is required")
    }
    if ("fullViewMinScale" in fields && p.fullViewMinScale != 1 && p.fullViewMinScale != 2) throw invalidPolicy("fullViewMinScale must be 1 or 2")
    val per = p.roomsPerFullView
    if ("roomsPerFullView" in fields && !(per != null && per == Math.floor(per) && per >= 1)) throw invalidPolicy("roomsPerFullView must be an integer >= 1")
    if ("leadCueAtScale1" in fields && p.leadCueAtScale1 != "outline" && p.leadCueAtScale1 != "none") throw invalidPolicy("leadCueAtScale1 must be \"outline\" or \"none\"")
}

fun cardWidth(scale: Int): Int = ROOM_COLS * OFFICE_TILE * scale + 2

fun gapOf(scale: Int): Int = if (scale == 1) 6 else 16

/** One grid: columns, card width and gap (M:437-442). `count` 0 gives the empty grid. `innerWidth` defaults to the viewport width. */
fun fitGrid(count: Int, scale: Int, viewportWidth: Int, harnessView: Boolean, innerWidth: Int = viewportWidth): FitGrid {
    if (count <= 0) return FitGrid(0, 0, 0)
    val gap = gapOf(scale)
    val cw = cardWidth(scale)
    val phone = viewportWidth <= PHONE_MAX_WIDTH
    val maxCols = if (phone) {
        if (harnessView) 1
        else if (scale == 1) maxOf(1, minOf(5, count, Math.floorDiv(innerWidth + gap, cw + gap)))
        else minOf(5, maxOf(1, count))
    } else maxOf(1, Math.floorDiv(viewportWidth - GRID_SIDE_CHROME + gap, cw + gap))
    val columns = if (phone) maxCols else Math.ceil(count / maxOf(1, Math.ceil(count / maxCols.toDouble()).toInt()).toDouble()).toInt()
    return FitGrid(maxOf(1, columns), cw, gap)
}

fun fitGrids(roomCount: Int, standinCount: Int, scale: Int, viewportWidth: Int, harnessView: Boolean) =
    FitGrids(fitGrid(roomCount, scale, viewportWidth, harnessView), fitGrid(standinCount, scale, viewportWidth, harnessView))

private fun rank(room: FitRoom): Int = if (room.state == "empty" || room.state == "no sessions") 0 else if (room.state == "idle") 1 else 2

/** A2 step 2: no sessions first, then idle, then working rooms with the fewest agents; ties last account first. */
fun giveWayOrder(scene: FitScene): List<String> =
    scene.rooms.sortedWith { a, b ->
        val c1 = rank(a) - rank(b)
        if (c1 != 0) return@sortedWith c1
        val c2 = if (rank(a) == 2) a.characters.size - b.characters.size else 0
        if (c2 != 0) return@sortedWith c2
        b.order - a.order
    }.map { it.profileId }

/** FIT ALL's room order (D35, H-5). */
fun fitAllOrder(scene: FitScene, firstScreen: Int = 10): List<String> {
    val byOrder = scene.rooms.sortedBy { it.order }.map { it.profileId }
    val gone = giveWayOrder(scene).take(maxOf(0, scene.rooms.size - firstScreen)).toSet()
    return byOrder.filter { it !in gone } + byOrder.filter { it in gone }
}

fun standinRows(room: FitRoom): Int = 1 + 2 * maxOf(1, Math.ceil(room.characters.size / ROOM_COLS.toDouble()).toInt())

fun standinCanvasHeight(room: FitRoom): Int = standinRows(room) * OFFICE_TILE

/** The hit rectangle of a character drawn with its feet cell at native (x, y), on a canvas of native size (M:506-518). */
fun hitRect(charId: String, x: Double, y: Double, scale: Int, canvasW: Double, canvasH: Double): HitRect {
    val cwid = canvasW * scale
    val chgt = canvasH * scale
    val w = minOf(cwid, maxOf(44.0, 16.0 * scale))
    val h = minOf(chgt, maxOf(48.0, 24.0 * scale))
    val cx = (x + 8) * scale
    val cy = (y + 12) * scale
    return HitRect(charId, maxOf(0.0, minOf(cwid - w, cx - w / 2)), maxOf(0.0, minOf(chgt - h, cy - h / 2)), w, h)
}

/** Hit rectangles of a drawn room, in the mock's draw order, each at the character's own tile. */
fun roomHits(room: FitRoom, scale: Int): List<HitRect> {
    val layout = room.layout ?: return emptyList()
    val canvasW = (layout.cols * OFFICE_TILE).toDouble()
    val canvasH = (layout.rows * OFFICE_TILE).toDouble()
    class Placed(val c: FitCharacter, val tx: Int, val ty: Int)
    val placed = room.characters.mapNotNull { c -> c.tile?.let { Placed(c, it.x, it.y) } }
    fun atOwnSeat(c: FitCharacter, tx: Int, ty: Int) =
        c.role == "lead" && c.pose !in SEATED_POSES && layout.pods.any { it.leadId == c.id && it.lead.x == tx && it.lead.y == ty }
    val seen = LinkedHashMap<String, HitRect>()
    fun draw(c: FitCharacter, tx: Int, ty: Int) {
        if (!seen.containsKey(c.id)) seen[c.id] = hitRect(c.id, (tx * OFFICE_TILE).toDouble(), ((ty + 1) * OFFICE_TILE - 24).toDouble(), scale, canvasW, canvasH)
    }
    val draws = ArrayList<Pair<Double, () -> Unit>>()
    for (d in layout.deskRows) {
        draws.add(
            (d.y + 1).toDouble() to {
                for (p in placed) {
                    if ((p.c.pose in SEATED_POSES || atOwnSeat(p.c, p.tx, p.ty)) && p.ty == d.y && p.tx >= d.x && p.tx < d.x + 3) draw(p.c, p.tx, p.ty)
                }
            },
        )
    }
    for (p in placed) if (p.c.pose !in SEATED_POSES && !atOwnSeat(p.c, p.tx, p.ty)) draws.add((p.ty + 0.6) to { draw(p.c, p.tx, p.ty) })
    draws.sortedBy { it.first }.forEach { it.second() }
    return seen.values.toList()
}

/** Hit rectangles of a compact stand-in: agent i at column i % 8, row 1 + 2 * floor(i / 8). */
fun standinHits(room: FitRoom, scale: Int): List<HitRect> {
    val canvasW = (ROOM_COLS * OFFICE_TILE).toDouble()
    val canvasH = standinCanvasHeight(room).toDouble()
    return room.characters.mapIndexed { i, c ->
        val tx = i % ROOM_COLS
        val ty = 1 + 2 * (i / ROOM_COLS)
        hitRect(c.id, (tx * OFFICE_TILE).toDouble(), ((ty + 1) * OFFICE_TILE - 24).toDouble(), scale, canvasW, canvasH)
    }
}

/** The candidates the view tries, in order, until the measured page fits (M:490-497). [kind] is "full" or "harness". */
fun fitCandidates(scene: FitScene, kind: String, policy: OfficePolicy?): List<FitCandidate> {
    if (kind != "full" && kind != "harness") throw IllegalArgumentException("office-fit: unknown view kind: $kind")
    val harness = kind == "harness"
    checkPolicy(policy, if (harness) listOf("roomsPerFullView", "leadCueAtScale1") else listOf("fullViewMinScale", "roomsPerFullView", "leadCueAtScale1"))
    val p = policy!!
    val per = p.roomsPerFullView!!.toInt()
    val order = giveWayOrder(scene)
    val n = order.size
    val leadCue = p.leadCueAtScale1 == "outline"
    val out = ArrayList<FitCandidate>()
    if (harness) {
        for (s in HARNESS_SCALES) out.add(FitCandidate(s, emptyList(), emptyList(), false))
        for (k in maxOf(1, n - per)..n) out.add(FitCandidate(2, emptyList(), order.take(k), false))
        return out
    }
    val base = maxOf(0, n - per)
    val overflow0 = order.take(base)
    out.add(FitCandidate(2, emptyList(), overflow0, false))
    if (p.fullViewMinScale == 2) {
        for (k in base + 1..n) out.add(FitCandidate(2, emptyList(), order.take(k), false))
        return out
    }
    out.add(FitCandidate(1, emptyList(), overflow0, leadCue))
    for (k in base + 1..n) out.add(FitCandidate(1, order.subList(base, k), overflow0, leadCue))
    return out
}
