package com.tether.app.protocol.office

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

// 1:1 port of lib/office-room.ts (room layout rule A1.1): where pods, desks and characters sit in one room. Pure: no clock, no random, no I/O.

/** A tile `[x, y]`; serialises as the web's two-element array. */
@Serializable(with = TileSerializer::class)
data class Tile(val x: Int, val y: Int)

object TileSerializer : KSerializer<Tile> {
    private val list = ListSerializer(Int.serializer())
    override val descriptor: SerialDescriptor = list.descriptor
    override fun deserialize(decoder: Decoder): Tile = list.deserialize(decoder).let { Tile(it[0], it[1]) }
    override fun serialize(encoder: Encoder, value: Tile) = list.serialize(encoder, listOf(value.x, value.y))
}

@Serializable
data class OfficeDeskRow(val x: Int, val y: Int, val kinds: List<String>, val pod: String? = null)

@Serializable
data class OfficePod(val id: String, val leadId: String, val lead: Tile, val subs: List<Tile>, val collect: Tile)

@Serializable
data class OfficeNamedTile(val name: String, val tile: Tile)

@Serializable
data class OfficeLayout(
    val rule: String,
    val cols: Int,
    val rows: Int,
    val wallRows: Int,
    val units: Int,
    val door: Tile,
    val entry: Tile,
    val wallItems: List<OfficeNamedTile>,
    val props: List<OfficeNamedTile>,
    val deskRows: List<OfficeDeskRow>,
    val pods: List<OfficePod>,
    val breakSpots: List<Tile>,
    val blocking: List<Tile>,
)

/** A character with its seat: [tile] and [pod] are absent when the layout seats none. */
@Serializable
data class OfficePlacedCharacter(val c: OfficeCharacter, val tile: Tile? = null, val pod: String? = null)

data class OfficeBuiltRoom(val room: OfficeRoom, val characters: List<OfficePlacedCharacter>, val layout: OfficeLayout)

private const val COLS = 8
private const val WALL_ROWS = 2
private const val LANE_ROW = 2
private const val FIRST_DESK_ROW = 3
private val POD_X = intArrayOf(0, 4)
private const val MAX_BREAK_SPOTS = 6
private const val POD_IDS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"

private fun podId(index: Int): String {
    val letter = POD_IDS[index % POD_IDS.length]
    val round = index / POD_IDS.length
    return if (round == 0) "$letter" else "$letter${round + 1}"
}

private class PodPlan(val id: String, val lead: OfficeCharacter, val subs: List<OfficeCharacter>, val column: Int, val depth: Int, val row: Int)

fun buildRoom(room: OfficeRoom): OfficeBuiltRoom {
    val leads = room.characters.filter { it.role == "lead" }
    val plans = ArrayList<PodPlan>()
    val used = intArrayOf(0, 0)
    leads.forEachIndexed { index, lead ->
        val subs = room.characters.filter { it.role == "subagent" && it.parent == lead.id }
        val depth = maxOf(1, Math.ceil((1 + subs.size) / 3.0).toInt())
        val column = if (used[1] < used[0]) 1 else 0
        plans.add(PodPlan(podId(index), lead, subs, column, depth, used[column]))
        used[column] += depth
    }
    val units = maxOf(1, used[0], used[1])
    val rows = maxOf(8, 4 + 2 * units)
    val lastRow = rows - 1
    fun rowY(u: Int) = FIRST_DESK_ROW + 2 * u

    val deskRows = ArrayList<OfficeDeskRow>()
    val blocking = ArrayList<Tile>()
    for (column in 0 until 2) {
        val x = POD_X[column]
        for (u in 0 until units) {
            val plan = plans.firstOrNull { it.column == column && u >= it.row && u < it.row + it.depth }
            val first = plan == null || u == plan.row
            deskRows.add(OfficeDeskRow(x, rowY(u), if (first) listOf("sub", "lead", "sub") else listOf("sub", "sub", "sub"), plan?.id))
            for (dx in 0 until 3) blocking.add(Tile(x + dx, rowY(u) + 1))
        }
    }
    blocking.add(Tile(0, lastRow))
    blocking.add(Tile(COLS - 1, lastRow))

    val pods = ArrayList<OfficePod>()
    val tiles = HashMap<String, Tile>()
    val podOf = HashMap<String, String>()
    for (plan in plans) {
        val x = POD_X[plan.column]
        val y = rowY(plan.row)
        val subs = ArrayList<Tile>()
        subs.add(Tile(x, y)); subs.add(Tile(x + 2, y))
        for (u in 1 until plan.depth) {
            subs.add(Tile(x, rowY(plan.row + u))); subs.add(Tile(x + 1, rowY(plan.row + u))); subs.add(Tile(x + 2, rowY(plan.row + u)))
        }
        val lead = Tile(x + 1, y)
        val seats = subs.take(plan.subs.size)
        plan.subs.forEachIndexed { i, sub -> seats.getOrNull(i)?.let { tiles[sub.id] = it } }
        podOf[plan.lead.id] = plan.id
        tiles[plan.lead.id] = lead
        val below = plan.depth == 1 && plan.row == units - 1
        val bottom = y + 1
        val collect = if (below) Tile(x + 1, bottom + 1) else Tile(if (plan.column == 0) 3 else COLS - 1, bottom)
        pods.add(OfficePod(plan.id, plan.lead.id, lead, subs, collect))
    }

    val breakSpots = (1..MAX_BREAK_SPOTS).map { Tile(it, lastRow) }
    val standing = ArrayList<Tile>(breakSpots)
    for (x in 0..6) standing.add(Tile(x, LANE_ROW))
    var stood = 0
    for (plan in plans) {
        if (plan.lead.status != "ready") continue
        if (stood < standing.size) tiles[plan.lead.id] = standing[stood]
        stood++
    }

    val characters = room.characters.map { c -> OfficePlacedCharacter(c, tiles[c.id], podOf[c.id]) }
    return OfficeBuiltRoom(
        room, characters,
        OfficeLayout(
            "A1", COLS, rows, WALL_ROWS, units, Tile(COLS - 1, 0), Tile(COLS - 1, LANE_ROW),
            listOf(
                OfficeNamedTile("window", Tile(1, 0)), OfficeNamedTile("board_l", Tile(3, 0)), OfficeNamedTile("board_r", Tile(4, 0)),
                OfficeNamedTile("window", Tile(5, 0)), OfficeNamedTile("clock", Tile(6, 0)),
            ),
            listOf(OfficeNamedTile("bookshelf", Tile(0, 1)), OfficeNamedTile("cooler", Tile(0, lastRow)), OfficeNamedTile("plant", Tile(COLS - 1, lastRow))),
            deskRows, pods, breakSpots, blocking,
        ),
    )
}
