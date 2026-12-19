package com.tether.app.protocol.office

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// 1:1 port of lib/office-engine.ts (andpar-ref 83ac0ea5): one room, or one compact stand-in, as an ordered list of draw operations in native
// pixels. Pure: no clock (the time is an argument), no random, no I/O. `paint` (replaying the ops on a canvas) is the UI's painter (L8b).

private const val T = 16
private val SEATED = setOf("seated_typing", "seated_reading", "hand_raised", "seated_still")
private val POSE_ROW = mapOf(
    "seated_typing" to "seated_typing", "seated_reading" to "seated_reading", "hand_raised" to "hand_raised", "idle" to "idle",
    "walk_down" to "walk_down", "walk_up" to "walk_up", "walk_left" to "walk_left", "walk_right" to "walk_right", "seated_still" to "seated_typing",
)

class TileSheet(val src: String, val frame: List<Int>, val names: List<String>)

private val GROUND = TileSheet("ground", listOf(16, 16), listOf("floor_a", "floor_b", "wall_upper", "wall_lower", "door_upper", "door_lower"))
private val WALL = TileSheet("wall-items", listOf(16, 16), listOf("window", "board_l", "board_r", "clock"))
private val FURN = TileSheet("furniture", listOf(16, 32), listOf("desk_lead", "desk_sub", "chair", "plant", "cooler", "bookshelf"))
private val ICONS = TileSheet(
    "icons", listOf(16, 16),
    listOf(
        "wait_approval", "wait_question", "att_rate_limit", "att_auth", "att_error", "att_outcome_unknown",
        "att_interrupted", "sub_done", "sub_stopped", "idle_zzz", "task_paper", "coffee", "away_card", "path_dot",
        "wait_approval_dark", "wait_question_dark",
        "mark_claude", "mark_codex", "mark_opencode", "mark_reasonix", "mark_pi", "mark_gemini", "mark_acp", "mark_dsh", "mark_antigravity",
        "mark_fallback",
    ),
)

/** The `icons` sheet's cell names in frame order. */
val ICON_CELL_NAMES: List<String> = ICONS.names
val GROUND_CELL_NAMES: List<String> = GROUND.names

/** PLT2 (O-35): a harness mark is the 10 x 10 window at (3, 3) of its 16 x 16 `icons` cell. */
const val HARNESS_MARK_SIZE = 10
const val HARNESS_MARK_INSET = 3

@Serializable
data class HarnessMark(val name: String, val cell: Int)

fun harnessMark(harness: String): HarnessMark {
    val own = if (harness == "fallback") -1 else ICONS.names.indexOf("mark_$harness")
    return if (own >= 0) HarnessMark("mark_$harness", own) else HarnessMark("mark_fallback", ICONS.names.indexOf("mark_fallback"))
}

/** One draw operation. `colour` is null for the plain image. */
@Serializable
sealed class DrawOp {
    @Serializable @SerialName("drawImage")
    data class DrawImage(val src: String, val colour: String? = null, val sx: Int, val sy: Int, val sw: Int, val sh: Int, val dx: Int, val dy: Int, val dw: Int, val dh: Int) : DrawOp()

    @Serializable @SerialName("fillRect")
    data class FillRect(val x: Int, val y: Int, val w: Int, val h: Int, val fillStyle: String) : DrawOp()

    @Serializable @SerialName("globalAlpha")
    data class GlobalAlpha(val value: Double) : DrawOp()
}

@Serializable
data class SpriteRow(val name: String, val row: Int, val frames: Int, val fps: Double)

@Serializable
class AlphaPlane(val width: Int, val height: Int, val data: IntArray)

@Serializable
data class SpriteSheet(val frame: List<Int>, val rows: List<SpriteRow>, val alpha: AlphaPlane? = null)

@Serializable
data class SpriteSet(val harnessIds: List<String>, val fallbackSprite: String, val sheets: Map<String, SpriteSheet>)

@Serializable
data class EngineCharacter(
    val id: String,
    val role: String? = null,
    val harness: String,
    val account: String? = null,
    val pose: String,
    val pod: String? = null,
    val tile: Tile,
    val icon: String? = null,
    val facing: String? = null,
    val path: List<Tile>? = null,
    /** Native pixels from `tile` toward the next tile; default [0, 0]. */
    val offset: List<Double>? = null,
    /** 0 to 1, for this character only; default 1. */
    val alpha: Double? = null,
)

@Serializable
data class EngineNamedTile(val name: String, val tile: Tile)

@Serializable
data class EngineDeskRow(val x: Int, val y: Int, val kinds: List<String>, val pod: String? = null)

@Serializable
data class EnginePod(val leadId: String, val lead: Tile)

@Serializable
data class EngineLayout(
    val cols: Int,
    val rows: Int,
    val door: Tile,
    val wallItems: List<EngineNamedTile>,
    val props: List<EngineNamedTile>,
    val deskRows: List<EngineDeskRow>,
    val pods: List<EnginePod>,
)

@Serializable
data class EngineSign(val kind: String)

@Serializable
data class PaperAt(val x: Int, val y: Int)

@Serializable
data class EngineRoom(
    val profileId: String? = null,
    /** The wall trim's palette id; null (a workspace room) draws the plain `wall_lower`. */
    val colour: String? = null,
    val state: String? = null,
    val sign: EngineSign? = null,
    val characters: List<EngineCharacter>,
    val layout: EngineLayout? = null,
    val papers: List<PaperAt>? = null,
)

@Serializable
data class EngineOpts(
    val still: Boolean,
    val leadCue: Boolean,
    val leadRim: String? = null,
    val dim: String? = null,
    val dimAlpha: Double? = null,
    val colours: Map<String, String>? = null,
)

@Serializable
data class Frame(val w: Int, val h: Int, val ops: List<DrawOp>)

/** An idle or empty room, or one with no sessions. */
fun isDimState(state: String?): Boolean = state == "idle" || state == "empty" || state == "no sessions"

const val DIM_FADE_MS = 200.0

/** The dim's alpha at `t` (ms) for a dim that began at `t0` (ms). Reduced motion or no start time: 1. */
fun dimAlpha(t0: Double?, t: Double, still: Boolean): Double {
    if (still || t0 == null) return 1.0
    return minOf(1.0, maxOf(0.0, (t - t0) / DIM_FADE_MS))
}

/** True only when the policy asks for the outline and the drawn scale is 1. A missing policy or field throws. */
fun leadCueOn(policy: OfficePolicy?, scale: Int): Boolean {
    if (policy == null) throw IllegalArgumentException("office policy is required")
    val cue = policy.leadCueAtScale1
    if (cue != "outline" && cue != "none") throw IllegalArgumentException("office policy leadCueAtScale1 is required")
    return cue == "outline" && scale == 1
}

private fun sheetOf(sprites: SpriteSet, harness: String): SpriteSheet {
    val key = if (harness in sprites.harnessIds) harness else sprites.fallbackSprite
    return sprites.sheets[key] ?: throw IllegalArgumentException("missing sprite sheet $key")
}

private fun rowOf(sheet: SpriteSheet, pose: String): SpriteRow {
    val want = POSE_ROW[pose]
    return sheet.rows.firstOrNull { it.name == want } ?: sheet.rows.firstOrNull { it.name == "idle" }
        ?: throw IllegalArgumentException("sprite sheet has no row for $pose")
}

/** `(floor(t * fps) + phase) % frames`; still: `phase` (0 for `seated_still`). `t` is in seconds. */
fun frameIndex(row: SpriteRow, pose: String, phase: Int, t: Double, still: Boolean): Int {
    if (pose == "seated_still") return 0
    val n = if (still) phase.toDouble() else Math.floor(t * row.fps) + phase
    return (n % row.frames.toDouble()).toInt()
}

/** The mock's `phase`: `(id.length * 3 + tile x) % 4`. */
fun phaseOf(id: String, tileX: Int): Int = (id.length * 3 + tileX) % 4

private fun tileOp(ops: MutableList<DrawOp>, sheet: TileSheet, name: String, dx: Int, dy: Int, colour: String?) {
    val i = sheet.names.indexOf(name)
    if (i < 0) throw IllegalArgumentException("missing frame $name")
    val fw = sheet.frame[0]
    val fh = sheet.frame[1]
    ops.add(DrawOp.DrawImage(sheet.src, colour, i * fw, 0, fw, fh, dx, dy, fw, fh))
}

private fun rimPixels(sheet: SpriteSheet, sx: Int, sy: Int, fw: Int, fh: Int): List<Pair<Int, Int>> {
    val al = sheet.alpha ?: throw IllegalArgumentException("the lead outline needs the sheet's alpha plane")
    fun op(i: Int, j: Int): Boolean = i >= 0 && j >= 0 && i < fw && j < fh && (al.data.getOrElse((sy + j) * al.width + sx + i) { 0 }) > 0
    var top = 0
    while (top < fh) {
        var any = false
        for (i in 0 until fw) if (op(i, top)) any = true
        if (any) break
        top++
    }
    val px = ArrayList<Pair<Int, Int>>()
    for (j in top..fh) for (i in -1..fw) if (!op(i, j) && (op(i - 1, j) || op(i + 1, j) || op(i, j - 1) || op(i, j + 1))) px.add(i to j)
    return px
}

/** One character figure (the rim first when [rim], then the sheet frame) at dx, dy. */
fun charOps(
    ops: MutableList<DrawOp>, sprites: SpriteSet, o: EngineOpts, t: Double,
    c: EngineCharacter, colour: String?, pose: String, phase: Int, dx: Int, dy: Int, rim: Boolean,
) {
    val sheet = sheetOf(sprites, c.harness)
    val row = rowOf(sheet, pose)
    val fw = sheet.frame.getOrNull(0) ?: T
    val fh = sheet.frame.getOrNull(1) ?: 24
    val f = frameIndex(row, pose, phase, t, o.still)
    if (rim) {
        val rimColour = o.leadRim ?: throw IllegalArgumentException("the lead outline needs opts.leadRim")
        for ((i, j) in rimPixels(sheet, f * fw, row.row * fh, fw, fh)) ops.add(DrawOp.FillRect(dx + i, dy + j, 1, 1, rimColour))
    }
    val key = if (c.harness in sprites.harnessIds) c.harness else sprites.fallbackSprite
    ops.add(DrawOp.DrawImage("chars/$key", colour, f * fw, row.row * fh, fw, fh, dx, dy, fw, fh))
}

private fun colourOf(c: EngineCharacter, room: EngineRoom, o: EngineOpts): String? {
    val own = if (c.account == null) null else o.colours?.get(c.account)
    return own ?: room.colour
}

private fun dimOf(o: EngineOpts): String = o.dim ?: throw IllegalArgumentException("an idle or empty room needs opts.dim")

private fun iconOps(ops: MutableList<DrawOp>, c: EngineCharacter, dx: Int, dy: Int, seated: Boolean, standin: Boolean) {
    val icon = c.icon
    if (icon == null || icon == "") return
    if (icon == "coffee") tileOp(ops, ICONS, "coffee", dx + 9, dy + 9, null)
    else if (standin) tileOp(ops, ICONS, icon, dx + 4, maxOf(0, dy - 10), null)
    else tileOp(ops, ICONS, icon, dx + (if (seated) 4 else 5), dy - (if (seated) 10 else 13), null)
}

private fun foot(tx: Int, ty: Int, h: Int) = (tx * T) to ((ty + 1) * T - h)

private fun px(v: Double?): Int = v?.toInt() ?: 0

/** One room as draw operations, in the draw order of the mock (S 7). `t` is in seconds. */
fun buildRoomFrame(room: EngineRoom, sprites: SpriteSet, t: Double, opts: EngineOpts): Frame {
    val layout = room.layout ?: throw IllegalArgumentException("a room frame needs room.layout")
    val ops = ArrayList<DrawOp>()
    val chs = room.characters
    fun atOwnSeat(c: EngineCharacter) = c.role == "lead" && c.pose !in SEATED && layout.pods.any { it.leadId == c.id && it.lead.x == c.tile.x && it.lead.y == c.tile.y }
    for (y in 0 until layout.rows) {
        for (x in 0 until layout.cols) {
            val door = x == layout.door.x
            val name = if (y == 0) (if (door) "door_upper" else "wall_upper") else if (y == 1) (if (door) "door_lower" else "wall_lower") else if ((x + y) % 2 != 0) "floor_b" else "floor_a"
            tileOp(ops, GROUND, name, x * T, y * T, if (name == "wall_lower") room.colour else null)
        }
    }
    for (w in layout.wallItems) tileOp(ops, WALL, w.name, w.tile.x * T, w.tile.y * T + 5, null)
    room.sign?.let { tileOp(ops, ICONS, "att_" + it.kind, layout.door.x * T, 6, null) }
    for (c in chs) {
        val path = c.path ?: continue
        val at = path.indexOfFirst { it.x == c.tile.x && it.y == c.tile.y }
        for (p in path.drop(at + 1)) tileOp(ops, ICONS, "path_dot", p.x * T, p.y * T, null)
    }
    fun drawChar(c: EngineCharacter) {
        val (fx, fy) = foot(c.tile.x, c.tile.y, 24)
        val dx = fx + px(c.offset?.getOrNull(0))
        val dy = fy + px(c.offset?.getOrNull(1))
        val faded = c.alpha != null && c.alpha != 1.0
        if (faded) ops.add(DrawOp.GlobalAlpha(c.alpha ?: 1.0))
        charOps(ops, sprites, opts, t, c, colourOf(c, room, opts), c.pose, phaseOf(c.id, c.tile.x), dx, dy, opts.leadCue && c.role == "lead")
        if (faded) ops.add(DrawOp.GlobalAlpha(1.0))
    }
    val draws = ArrayList<Pair<Double, () -> Unit>>()
    for (pr in layout.props) {
        draws.add(pr.tile.y.toDouble() to { val (fx, fy) = foot(pr.tile.x, pr.tile.y, 32); tileOp(ops, FURN, pr.name, fx, fy, null) })
    }
    for (d in layout.deskRows) {
        draws.add(
            (d.y + 1).toDouble() to {
                val seats = (0..2).map { k -> (d.x + k) to d.y }
                for (s in seats) { val (fx, fy) = foot(s.first, s.second, 32); tileOp(ops, FURN, "chair", fx, fy, null) }
                seats.forEachIndexed { k, s ->
                    val (fx, fy) = foot(s.first, s.second + 1, 32)
                    tileOp(ops, FURN, if (d.kinds.getOrNull(k) == "lead") "desk_lead" else "desk_sub", fx, fy, null)
                }
                val owner = if (!d.pod.isNullOrEmpty() && d.kinds.getOrNull(1) == "lead") chs.firstOrNull { it.role == "lead" && it.pod == d.pod } else null
                if (owner != null && owner.pose !in SEATED && !atOwnSeat(owner)) tileOp(ops, ICONS, "away_card", (d.x + 1) * T, (d.y + 1) * T - 12, null)
                for (c in chs) {
                    if ((c.pose in SEATED || atOwnSeat(c)) && seats.any { it.first == c.tile.x && it.second == c.tile.y }) drawChar(c)
                }
            },
        )
    }
    for (c in chs) if (c.pose !in SEATED && !atOwnSeat(c)) draws.add((c.tile.y + 0.6 + (c.offset?.getOrNull(1) ?: 0.0) / T) to { drawChar(c) })
    draws.sortedBy { it.first }.forEach { it.second() }
    val w = layout.cols * T
    val h = layout.rows * T
    if (isDimState(room.state)) {
        val dim = dimOf(opts)
        val fading = opts.dimAlpha != null && opts.dimAlpha != 1.0
        if (fading) ops.add(DrawOp.GlobalAlpha(opts.dimAlpha ?: 1.0))
        ops.add(DrawOp.FillRect(0, 2 * T, w, h - 2 * T, dim))
        ops.add(DrawOp.FillRect(0, 0, w, 2 * T, dim))
        if (fading) ops.add(DrawOp.GlobalAlpha(1.0))
    }
    for (c in chs) {
        val (fx, fy) = foot(c.tile.x, c.tile.y, 24)
        val faded = c.alpha != null && c.alpha != 1.0 && !c.icon.isNullOrEmpty()
        if (faded) ops.add(DrawOp.GlobalAlpha(c.alpha ?: 1.0))
        iconOps(ops, c, fx + px(c.offset?.getOrNull(0)), fy + px(c.offset?.getOrNull(1)), c.pose in SEATED, false)
        if (faded) ops.add(DrawOp.GlobalAlpha(1.0))
    }
    for (p in room.papers ?: emptyList()) tileOp(ops, ICONS, "task_paper", p.x, p.y, null)
    return Frame(w, h, ops)
}

/** The compact stand-in of one account: a trim row and desk rows, 8 a row, every character in order. */
fun buildStandinFrame(room: EngineRoom, sprites: SpriteSet, t: Double, opts: EngineOpts): Frame {
    val ops = ArrayList<DrawOp>()
    val chs = room.characters
    val rows = 1 + 2 * maxOf(1, Math.ceil(chs.size / 8.0).toInt())
    val w = 8 * T
    val h = rows * T
    for (x in 0 until 8) {
        tileOp(ops, GROUND, "wall_lower", x * T, 0, room.colour)
        for (y in 1 until rows) tileOp(ops, GROUND, if ((x + y) % 2 != 0) "floor_b" else "floor_a", x * T, y * T, null)
    }
    chs.forEachIndexed { i, c ->
        val tx = i % 8
        val ty = 1 + 2 * (i / 8)
        val seated = c.pose in SEATED
        if (seated) {
            tileOp(ops, FURN, "chair", tx * T, ty * T - 16, null)
            tileOp(ops, FURN, if (c.role == "lead") "desk_lead" else "desk_sub", tx * T, ty * T, null)
        }
        charOps(ops, sprites, opts, t, c, colourOf(c, room, opts), if (seated) c.pose else "idle", phaseOf(c.id, tx), tx * T, (ty + 1) * T - 24, opts.leadCue && c.role == "lead")
    }
    if (isDimState(room.state)) {
        val fading = opts.dimAlpha != null && opts.dimAlpha != 1.0
        if (fading) ops.add(DrawOp.GlobalAlpha(opts.dimAlpha ?: 1.0))
        ops.add(DrawOp.FillRect(0, 0, w, h, dimOf(opts)))
        if (fading) ops.add(DrawOp.GlobalAlpha(1.0))
    }
    chs.forEachIndexed { i, c ->
        val tx = i % 8
        val ty = 1 + 2 * (i / 8)
        iconOps(ops, c, tx * T, (ty + 1) * T - 24, false, true)
    }
    return Frame(w, h, ops)
}
