package com.tether.app.protocol.office

import com.tether.app.protocol.i18n.tr
import kotlinx.serialization.Serializable

// Port of lib/office-view.ts (andpar-ref 83ac0ea5): the Office view's pure half. The overview cards and the provider catalog in, the view model out.
// Pure: no clock (`now` is an argument), no I/O. The URL half is OfficeRoute.kt, the duration formatters OfficeDurations.kt.
// Not ported (desktop-only, never wired on a phone): legend*, planOffice*, pickFit.

/** A placed pill label (office-view.ts:1093): room px at scale 1; [free] is false when no candidate spot was free (D74 e). */
@Serializable
data class PlacedLabel(val charId: String, val x: Double, val y: Double, val w: Double, val h: Double, val spot: String, val free: Boolean)

/** office-view.ts:19: THE shipped policy record: no shipped view draws at scale 1, ten rooms per full view, no lead cue. */
val OFFICE_POLICY = OfficePolicy(fullViewMinScale = 2, roomsPerFullView = 10.0, leadCueAtScale1 = "none")

/** office-view.ts:23: FIT ALL's record. */
val FIT_ALL_POLICY = OfficePolicy(fullViewMinScale = 1, roomsPerFullView = 40.0, leadCueAtScale1 = "outline")

const val OFFICE_ACTIVE_WITHIN_MS = 12 * 3_600_000.0
const val OFFICE_IDLE_CUTOFF_MS = OFFICE_ACTIVE_WITHIN_MS
const val OFFICE_PAGE_SIZE = 200
const val OFFICE_SCALE = 2

data class OfficeColour(val main: String, val shade: String)

/** office-view.ts:34: the fixed ten-colour account palette, id to main / shade. */
val OFFICE_PALETTE_COLOURS: Map<String, OfficeColour> = linkedMapOf(
    "coral" to OfficeColour("#e2694f", "#b34a35"),
    "orange" to OfficeColour("#ee9a35", "#c07422"),
    "mustard" to OfficeColour("#d8bf38", "#a8921f"),
    "lime" to OfficeColour("#86c043", "#61922b"),
    "emerald" to OfficeColour("#2fa36b", "#217a4f"),
    "teal" to OfficeColour("#27a6a0", "#1b7a76"),
    "grape" to OfficeColour("#b15ec9", "#8a43a0"),
    "magenta" to OfficeColour("#d457a6", "#a33d7e"),
    "rose" to OfficeColour("#ee8fa8", "#c2667f"),
    "brown" to OfficeColour("#a8703f", "#7f522b"),
)

/** office-view.ts:48: the workspace room's wall trim and swatch. */
val OFFICE_NEUTRAL_COLOURS = OfficeColour("#b8bcc6", "#8a8f9c")
const val OFFICE_LEAD_RIM = "#dfe4ec"

/** office-view.ts:54 */
fun officeStill(reducedMotion: Boolean, pageHidden: Boolean) = reducedMotion || pageHidden

/** office-view.ts:59: the waiting bubble follows the theme. */
fun themedIcon(icon: String?, dark: Boolean): String? =
    if (!dark) icon else if (icon == "wait_approval" || icon == "wait_question") "${icon}_dark" else icon

@Serializable
data class OfficeHit(val charId: String, val sessionId: String, val name: String, val lines: List<String>, val x: Double, val y: Double, val w: Double, val h: Double)

data class OfficeViewRoom(
    val key: String,
    val order: Int,
    val label: String,
    val harness: String,
    val state: String,
    val colour: String,
    val swatch: String,
    val nameplate: String,
    val built: OfficeBuiltRoom,
    val engine: EngineRoom,
    val canvasW: Int,
    val canvasH: Int,
    val hits: List<OfficeHit>,
    val workspaceKey: String? = null,
)

data class OfficeView(
    val rooms: List<OfficeViewRoom>,
    val notAllShown: String?,
    val orphans: Int,
    val colours: Map<String, String>,
    val accounts: List<OfficeAccount>? = null,
    val workspaceKeys: List<String>? = null,
)

/** office-view.ts:132: N counts what is DRAWN in the room. */
fun nameplateText(state: String, characters: List<OfficeCharacter>): String {
    fun n(status: String) = characters.count { it.status == status }
    return when (state) {
        "no sessions" -> tr("No sessions")
        "waiting" -> "${n("waiting")} waiting on you"
        "attention" -> "${n("attention")} needs attention"
        "working" -> if (n("running") > 0) "${n("running")} working" else "Working"
        else -> "Idle"
    }
}

/** office-view.ts:147: the time base of a name or a label. */
class OfficeTiming(val now: Double, val durations: DurationFormats = OfficeDurations)

/** office-view.ts:154 (D74 a): the start a RUNNING character's time counts from. */
fun officeTimeStart(c: OfficeCharacter): Double? {
    if (c.status != "running") return null
    return if (c.role == "lead" || c.source == "delegate") c.turnStartedAt else c.startedAt
}

private fun statusText(c: OfficeCharacter, timing: OfficeTiming?): String {
    if (timing == null) return c.status
    val start = officeTimeStart(c) ?: return c.status
    return "${c.status}, ${if (c.role == "lead" || c.source == "delegate") "working" else "running"} for ${timing.durations.describeDuration(maxOf(0.0, timing.now - start))}"
}

/** office-view.ts:167: [title, Lead/Subagent, harness, status, "Account: X"]. */
fun popoverLines(c: OfficeCharacter, accountLabel: String, timing: OfficeTiming? = null): List<String> =
    listOf(c.title, if (c.role == "lead") "Lead" else "Subagent", c.harness, statusText(c, timing), "Account: $accountLabel")

/** office-view.ts:172: the popover's lines joined with " · ". */
fun hitName(c: OfficeCharacter, accountLabel: String, timing: OfficeTiming? = null) = popoverLines(c, accountLabel, timing).joinToString(" · ")

data class PopoverAnchor(val charId: String, val x: Double, val y: Double)

/** office-view.ts:177 */
fun popoverAnchors(hits: List<OfficeHit>) = hits.map { PopoverAnchor(it.charId, it.x + it.w / 2, it.y + it.h / 2) }

data class PopoverPlace(val left: Double, val top: Double)

/** office-view.ts:182: centred on [cx], 8 px under [cy], flipped above when it would pass the bottom, clamped 8 px inside. */
fun clampPopover(cx: Double, cy: Double, w: Double, h: Double, vw: Double, vh: Double): PopoverPlace {
    val margin = 8.0
    val gap = 8.0
    val below = cy + gap
    val top = if (below + h > vh - margin) cy - gap - h else below
    val left = cx - w / 2
    return PopoverPlace(maxOf(margin, minOf(left, vw - w - margin)), maxOf(margin, minOf(top, vh - h - margin)))
}

/** office-view.ts:195: "place" while the hit still overlaps the visible area, else "close". */
fun popoverFollow(hit: Rect4, area: Rect4): String = if (hit.right > area.left && hit.left < area.right && hit.bottom > area.top && hit.top < area.bottom) "place" else "close"

@Serializable
data class Rect4(val left: Double, val top: Double, val right: Double, val bottom: Double)

@Serializable
data class ChipChar(val role: String, val status: String, val title: String)

@Serializable
data class ChipRoom(
    val label: String,
    val state: String,
    val characters: List<ChipChar> = emptyList(),
    val extraRunning: Int? = null,
    val leadsCounted: Int? = null,
    val workspaceKey: String? = null,
)

@Serializable
data class OfficeChip(val id: String, val text: String)

/** office-view.ts:218 */
fun leadsNotDrawnTag(n: Int): String? = if (n > 0) "+${count(n, "lead")} idle >12 h not drawn" else null

data class LeadsNotDrawn(val visible: String, val full: String)

/** office-view.ts:223 */
fun leadsNotDrawnLabel(n: Int, scale: Double): LeadsNotDrawn? {
    val full = leadsNotDrawnTag(n) ?: return null
    return LeadsNotDrawn(if (scale <= 1) tr("+{n} not drawn", "n" to n) else full, full)
}

/** office-view.ts:229: the summary chips, counted over EVERY room. */
fun officeChips(rooms: List<ChipRoom>): List<OfficeChip> {
    val leads = rooms.flatMap { r -> r.characters.filter { it.role == "lead" } }
    val waiting = leads.filter { it.status == "waiting" }
    val attention = leads.count { it.status == "attention" }
    val idle = rooms.filter { it.state == "idle" }.map { it.label }
    val none = rooms.filter { it.state == "empty" || it.state == "no sessions" }.map { it.label }
    val quiet = listOf(
        if (idle.isNotEmpty() || none.isEmpty()) "${idle.size} Idle${if (idle.isNotEmpty()) ": ${idle.joinToString(", ")}" else ""}" else "",
        if (none.isNotEmpty()) tr("{count} No sessions: {rooms}", "count" to none.size, "rooms" to none.joinToString(", ")) else "",
    ).filter { it != "" }
    val drawn = rooms.sumOf { r -> r.characters.count { it.role != "lead" } }
    val notDrawn = rooms.sumOf { it.extraRunning ?: 0 }
    val leadsCounted = rooms.sumOf { it.leadsCounted ?: 0 }
    return listOf(
        OfficeChip("accounts", count(rooms.size, "account")),
        OfficeChip("leads", "${count(leads.count { it.status == "running" }, "lead")} working${if (leadsCounted > 0) " · +$leadsCounted idle >12 h not drawn" else ""}"),
        OfficeChip("waiting", "${waiting.size} waiting on you${if (waiting.isNotEmpty()) ": ${waiting.joinToString(", ") { it.title }}" else ""}"),
        OfficeChip("attention", "$attention ${if (attention == 1) "needs" else "need"} attention"),
        OfficeChip("quiet", quiet.joinToString(" · ")),
        OfficeChip("subagents", "${count(drawn + notDrawn, "subagent")}${if (notDrawn > 0) " ($notDrawn not drawn)" else ""}"),
    )
}

/** office-view.ts:467 */
fun harnessChips(rooms: List<ChipRoom>, harnessLabel: String): List<OfficeChip> {
    val prefix = "$harnessLabel · "
    val chips = officeChips(rooms.map { r -> r.copy(label = if (r.label.startsWith(prefix)) r.label.substring(prefix.length) else r.label) }).toMutableList()
    if (rooms.isNotEmpty() && rooms.all { it.state == "empty" || it.state == "no sessions" }) chips.add(OfficeChip("none", "No sessions in any $harnessLabel account"))
    return chips
}

/** office-view.ts:480: [pinned] is the server's raw list (null = the setting is not known: no pinned chip). */
fun workspaceChips(rooms: List<ChipRoom>, pinned: List<Any?>?): List<OfficeChip> {
    val chips = officeChips(rooms).map { if (it.id == "accounts") OfficeChip("accounts", count(rooms.size, "workspace")) else it }.toMutableList()
    if (pinned == null) return chips
    val roomKeys = rooms.map { it.workspaceKey ?: "" }.distinct()
    val empty = normalizeWorkspaceRoots(pinned).filter { it !in roomKeys }
    if (empty.isEmpty()) return chips
    val plates = workspacePlates(roomKeys + empty)
    chips.add(OfficeChip("pinned", "Pinned, no sessions: ${empty.joinToString(", ") { plates[it] ?: it }}"))
    return chips
}

// ---- hits ----

/** The shape `roomHitList` reads of a built room. */
class HitRoom(val label: String, val state: String, val order: Int, val layout: FitLayout?, val characters: List<OfficePlacedCharacter>)

private fun hitsOf(rects: List<HitRect>, room: HitRoom, labels: Map<String, String>, timing: OfficeTiming?): List<OfficeHit> {
    val byId = room.characters.associateBy { it.c.id }
    val out = ArrayList<OfficeHit>()
    for (r in rects) {
        val c = (byId[r.charId] ?: continue).c
        val opensOwn = c.role == "lead" || c.source == "delegate"
        val accountLabel = c.account?.let { labels[it] } ?: room.label
        out.add(OfficeHit(c.id, if (opensOwn) c.id else (c.parent ?: c.id), hitName(c, accountLabel, timing), popoverLines(c, accountLabel, timing), r.x, r.y, r.w, r.h))
    }
    return out
}

private fun fitRoom(key: String, room: HitRoom, withLayout: Boolean) = FitRoom(
    key, room.state, room.order,
    room.characters.map { FitCharacter(it.c.id, it.c.role, it.c.pose, it.tile, it.pod) },
    if (withLayout) room.layout else null,
)

/** office-view.ts:272 */
fun roomHitList(key: String, room: HitRoom, scale: Int, labels: Map<String, String> = emptyMap(), timing: OfficeTiming? = null) =
    hitsOf(roomHits(fitRoom(key, room, true), scale), room, labels, timing)

/** office-view.ts:277 */
fun standinHitList(key: String, room: HitRoom, scale: Int, labels: Map<String, String> = emptyMap(), timing: OfficeTiming? = null) =
    hitsOf(standinHits(fitRoom(key, room, false), scale), room, labels, timing)

// ---- engine input ----

fun OfficeLayout.toFit() = FitLayout(cols, rows, pods.map { FitPod(it.leadId, it.lead) }, deskRows.map { FitDeskRow(it.x, it.y) })

fun OfficeLayout.toEngine() = EngineLayout(
    cols, rows, door, wallItems.map { EngineNamedTile(it.name, it.tile) }, props.map { EngineNamedTile(it.name, it.tile) },
    deskRows.map { EngineDeskRow(it.x, it.y, it.kinds, it.pod) }, pods.map { EnginePod(it.leadId, it.lead) },
)

/** office-view.ts:288: the engine's character; a ready lead without `readySince` is drawn `idle_zzz`, never the coffee. */
private fun engineCharacter(
    c: OfficeCharacter, tile: Tile, pod: String?, pose: String, icon0: String?, dark: Boolean,
    motion: Triple<List<Double>, Double, Pair<String?, List<Tile>?>>? = null,
): EngineCharacter {
    val icon = themedIcon(if (c.role == "lead" && c.status == "ready" && c.readySince == null && icon0 == "coffee") "idle_zzz" else icon0, dark)
    return EngineCharacter(
        id = c.id, role = c.role, harness = c.harness, pose = pose, tile = tile, account = c.account, pod = pod, icon = icon,
        offset = motion?.first, alpha = motion?.second, facing = motion?.third?.first, path = motion?.third?.second,
    )
}

private fun engineCharacters(room: OfficeBuiltRoom, dark: Boolean): List<EngineCharacter> =
    room.characters.mapNotNull { p -> p.tile?.let { engineCharacter(p.c, it, p.pod, p.c.pose, p.c.icon, dark) } }

/**
 * office-view.ts:304 (M-4): a walked room as the engine's input. The walked character carries the whole placed character (`src`, harness, account, pod
 * and the rest), the walk's own tile, offset, alpha, pose, icon, facing and path replace theirs.
 */
fun officeEngineRoom(view: EngineRoom, walked: WalkedRoom, dark: Boolean): EngineRoom {
    val characters = walked.characters.map { w ->
        val p = w.src.toPlaced()
        engineCharacter(p.c, w.tile, p.pod, w.pose, w.icon, dark, Triple(listOf(w.offset.first.toDouble(), w.offset.second.toDouble()), w.alpha, w.facing to w.path))
    }
    return view.copy(characters = characters, layout = walked.layout.toEngine(), papers = walked.papers.map { PaperAt(it.x, it.y) })
}

/**
 * office-view.ts:1019 (M-4 / M-7): the hit list at the walk's settled tiles: each character's tile is read from the STILL `roomAt` at [tMs]; a character the
 * still room does not draw keeps the model's tile.
 */
fun officeWalkHits(view: OfficeViewRoom, entry: OfficeWalkEntry, tMs: Double, scale: Int, labels: Map<String, String> = emptyMap(), timing: OfficeTiming? = null): List<OfficeHit> {
    val still = roomAt(entry.room, entry.facts, tMs, WalkOpts(true))
    val tiles = still.characters.associate { it.src.id to it.tile }
    val characters = view.built.characters.map { p -> tiles[p.c.id]?.let { p.copy(tile = it) } ?: p }
    return roomHitList(view.key, HitRoom(view.label, view.state, view.order, still.layout.toFit(), characters), scale, labels, timing)
}

/** office-view.ts:310 */
fun engineSeconds(tMs: Double) = tMs / 1000

/** office-view.ts:315 */
fun engineOpts(colours: Map<String, String>, dim: String, still: Boolean, leadCue: Boolean = false) = EngineOpts(still, leadCue, OFFICE_LEAD_RIM, dim, null, colours)

class OfficeViewInput(
    val cards: List<OfficeCard>,
    val catalog: List<OfficeCatalogEntry>,
    val harnessIds: List<String>,
    val now: Double,
    val totalCards: Int,
    val scale: Int = OFFICE_SCALE,
    val dark: Boolean = false,
    /** With the formatters a running character's name carries its time; without, no name does. */
    val durations: DurationFormats? = null,
    /** True: the workspace view (a room per workspace). */
    val workspaceGroup: Boolean = false,
    val previousWorkspaceKeys: List<String>? = null,
    val collator: OfficeCollator,
)

/** office-view.ts:319 */
fun buildOfficeView(input: OfficeViewInput): OfficeView {
    val modelInput = OfficeModelInput(input.cards, input.catalog, input.harnessIds, input.now, OFFICE_IDLE_CUTOFF_MS, input.totalCards, if (input.workspaceGroup) input.previousWorkspaceKeys else null)
    val workspace = if (input.workspaceGroup) buildWorkspaceScene(modelInput, input.collator) else null
    val scene = workspace ?: buildOfficeScene(modelInput)
    val colours = LinkedHashMap<String, String>()
    val labels = LinkedHashMap<String, String>()
    if (workspace == null) {
        for (model in scene.rooms) if (model.profileId != null) labels[model.profileId] = model.label
    } else {
        for (a in workspace.accounts!!) { colours[a.key] = a.colour; labels[a.key] = a.label }
    }
    val timing = input.durations?.let { OfficeTiming(input.now, it) }
    val rooms = scene.rooms.map { model ->
        val key = model.profileId ?: "harness:${model.harness}"
        val neutral = model.colour == OFFICE_WORKSPACE_COLOUR
        if (!neutral) colours[key] = model.colour
        val built = buildRoom(model)
        val hits = roomHitList(key, HitRoom(model.label, model.state, model.order, built.layout.toFit(), built.characters), input.scale, labels, timing)
        OfficeViewRoom(
            key, model.order, model.label, model.harness, model.state, model.colour,
            swatch = if (neutral) OFFICE_NEUTRAL_COLOURS.main else (OFFICE_PALETTE_COLOURS[model.colour]?.main ?: "#888888"),
            nameplate = nameplateText(model.state, model.characters),
            built = built,
            engine = EngineRoom(key, if (neutral) null else model.colour, model.state, null, engineCharacters(built, input.dark), built.layout.toEngine()),
            canvasW = built.layout.cols * 16, canvasH = built.layout.rows * 16,
            hits = hits, workspaceKey = model.workspaceKey,
        )
    }
    return OfficeView(
        rooms,
        if (scene.incomplete) tr("Not all sessions are shown: {shown} of {total}.", "shown" to input.cards.size, "total" to input.totalCards) else null,
        scene.orphans.size, colours,
        workspace?.accounts, if (workspace == null) null else rooms.mapNotNull { it.workspaceKey },
    )
}

// ---- scope ----

/** office-view.ts:396 */
fun activeHarness(harnesses: List<String>, harness: String?): String? = if (harness != null && harness in harnesses) harness else null

/** office-view.ts:401: the rooms of one harness (an unknown id or null gives every room). */
fun <R> scopeRooms(rooms: List<R>, harnessOf: (R) -> String, harness: String?): List<R> {
    val id = activeHarness(rooms.map(harnessOf), harness) ?: return rooms.toList()
    return rooms.filter { harnessOf(it) == id }
}

/** office-view.ts:602 */
fun locateRoom(first: List<String>, below: List<String>, key: String) = if (key in first) "first" else if (key in below) "below" else "none"

/** office-view.ts:613 */
fun overflowHeading(states: List<String>): String? {
    if (states.isEmpty()) return null
    var working = 0; var idle = 0; var none = 0
    for (s in states) if (s == "empty" || s == "no sessions") none++ else if (s == "idle") idle++ else working++
    val parts = listOf(
        if (working > 0) "$working working" else "", if (idle > 0) "$idle Idle" else "", if (none > 0) tr("{none} No sessions", "none" to none) else "",
    ).filter { it != "" }
    return "${states.size} more room${if (states.size == 1) "" else "s"} · ${parts.joinToString(", ")}"
}

// ---- geometry ----

@Serializable
data class Rect(val x: Double, val y: Double, val w: Double, val h: Double)

@Serializable
data class Point(val x: Double, val y: Double)

@Serializable
data class RoomBox(val w: Double, val h: Double)

/** office-view.ts:773: strict intersection. */
fun rectsOverlap(a: Rect, b: Rect) = a.x < b.x + b.w && b.x < a.x + a.w && a.y < b.y + b.h && b.y < a.y + a.h

/** office-view.ts:630 */
fun packedHeight(boxes: List<RoomBox>, width: Double, gap: Double): Double {
    var height = 0.0; var rowW = 0.0; var rowH = 0.0
    for (b in boxes) {
        if (rowH > 0 && rowW + gap + b.w > width) { height += rowH + gap; rowW = 0.0; rowH = 0.0 }
        rowW += (if (rowW > 0) gap else 0.0) + b.w
        rowH = maxOf(rowH, b.h)
    }
    return height + rowH
}

/** office-view.ts:651 */
fun fitHeight(rooms: List<RoomBox>, standins: List<RoomBox>, width: Double, gap: Double) =
    packedHeight(rooms, width, gap) + (if (standins.isNotEmpty()) gap + packedHeight(standins, width, gap) else 0.0)

/** office-view.ts:429 */
fun rescaleBox(box: RoomBox, canvas: RoomBox, from: Double, to: Double, plateExtra: Double = 0.0) = RoomBox(
    box.w + canvas.w * (to - from),
    box.h + canvas.h * (to - from) + plateExtra * ((if (to == 1.0) 1 else 0) - (if (from == 1.0) 1 else 0)),
)

/** office-view.ts:434 */
fun candidateGap(scale: Int) = gapOf(scale)

/** office-view.ts:439 */
fun restoreStandinBox(box: RoomBox, canvasH: Double, standinH: Double, measuredScale: Double) = RoomBox(box.w, box.h + (canvasH - standinH) * measuredScale)

/** office-view.ts:703: +1 past x1.25 of the base, -1 below x0.8, else 0 (both bounds strict). */
fun pinchStep(baseDistance: Double, distance: Double): Int {
    if (!(baseDistance > 0)) return 0
    val ratio = distance / baseDistance
    if (ratio > 1.25) return 1
    return if (ratio < 0.8) -1 else 0
}

@Serializable
data class ZoomCard(val key: String, val x: Double, val y: Double, val w: Double, val h: Double)

data class ZoomAnchor(val key: String, val fx: Double, val fy: Double)

private fun clampTo(n: Double, max: Double) = maxOf(0.0, minOf(max, n))
private fun fractionOf(offset: Double, size: Double) = if (size > 0) maxOf(0.0, minOf(1.0, offset / size)) else 0.0

/** office-view.ts:719: the card holding the point, else the nearest by distance to its rectangle (the first on a tie). */
fun zoomAnchor(cards: List<ZoomCard>, point: Point): ZoomAnchor? {
    var best: ZoomCard? = null
    var bestD = Double.POSITIVE_INFINITY
    for (c in cards) {
        val dx = maxOf(c.x - point.x, 0.0, point.x - (c.x + c.w))
        val dy = maxOf(c.y - point.y, 0.0, point.y - (c.y + c.h))
        val d = Math.hypot(dx, dy)
        if (d < bestD) { best = c; bestD = d }
    }
    return best?.let { ZoomAnchor(it.key, fractionOf(point.x - it.x, it.w), fractionOf(point.y - it.y, it.h)) }
}

data class Scroll(val left: Double, val top: Double)

/** office-view.ts:735 */
fun anchoredScroll(card: Rect, fx: Double, fy: Double, pointInViewport: Point, maxLeft: Double, maxTop: Double) =
    Scroll(clampTo(card.x + fx * card.w - pointInViewport.x, maxLeft), clampTo(card.y + fy * card.h - pointInViewport.y, maxTop))

/** office-view.ts:740: a card panned to its top-left 8 px inside the viewport's. */
fun panScroll(x: Double, y: Double, maxLeft: Double, maxTop: Double) = Scroll(clampTo(x - 8, maxLeft), clampTo(y - 8, maxTop))

class PanRoom(val key: String, val characters: List<Pair<String, String>>)

/** office-view.ts:745: `from`, else the first room with a waiting lead, else an attention lead, else the first room. */
fun officePanTarget(rooms: List<PanRoom>, from: String?): String? {
    if (from != null && rooms.any { it.key == from }) return from
    fun withLead(status: String) = rooms.firstOrNull { r -> r.characters.any { it.first == "lead" && it.second == status } }
    return (withLead("waiting") ?: withLead("attention") ?: rooms.firstOrNull())?.key
}

data class OfficeStripRow(val key: String, val text: String, val swatch: String, val state: String, val kind: String)

class StripRoom(val key: String, val label: String, val harness: String, val swatch: String, val nameplate: String, val state: String)

/** office-view.ts:756: one row per room; in a harness view the label loses its "<harness label> · " prefix. */
fun officeStrip(rooms: List<StripRoom>, harnessView: Boolean, providers: List<Pair<String, String>>): List<OfficeStripRow> = rooms.map { r ->
    val prefix = "${providers.firstOrNull { it.first == r.harness }?.second ?: r.harness} · "
    val kind = if (r.state == "no sessions") "idle" else r.state
    OfficeStripRow(r.key, if (harnessView && r.label.startsWith(prefix)) r.label.substring(prefix.length) else r.label, r.swatch, r.nameplate, kind)
}

/** office-view.ts:768: the opener tap region on the phone, in the room STAGE's coordinates. */
fun openerTapRect(scale: Int, plateHeight: Double) = Rect(0.0, -plateHeight, (cardWidth(scale) - 2).toDouble(), maxOf(44.0, plateHeight + 12))

/** office-view.ts:778 */
fun phoneHitTap(selected: String?, hit: String) = if (selected == hit) "open" else "select"

// ---- clock and time ----

data class OfficeClock(val generatedAt: Double?, val offset: Double)

/** office-view.ts:795: the offset is taken only when `generatedAt` CHANGES, at that snapshot's arrival time. */
fun officeClockOffset(prev: OfficeClock?, generatedAt: Double?, receivedAt: Double): OfficeClock {
    if (generatedAt == null || !generatedAt.isFinite() || !receivedAt.isFinite()) return prev ?: OfficeClock(null, 0.0)
    if (prev != null && prev.generatedAt == generatedAt) return prev
    return OfficeClock(generatedAt, generatedAt - receivedAt)
}

/** office-view.ts:802 */
fun officeServerNow(browserNow: Double, clock: OfficeClock?) = browserNow + (clock?.offset ?: 0.0)

/** office-view.ts:1381 */
fun officeBuildTime(hasData: Boolean, t: Double?): Double? = if (hasData) t else null

/** office-view.ts:1387: only the `t` taken for THIS feed. */
fun <D> officeWalkTime(data: D?, timingData: D?, t: Double?): Double? = if (data != null && t != null && timingData == data) t else null

// ---- cue, readout ----

/** office-view.ts:1216 */
fun officeLeadCue(policy: OfficePolicy, scale: Int) = leadCueOn(policy, scale)

/** office-view.ts:1221 */
fun officeCueRecord(fitAll: Boolean, phone: Boolean, scale: Int) = if (fitAll || (phone && scale == 1)) FIT_ALL_POLICY else OFFICE_POLICY

data class ScaleReadout(val text: String, val name: String)

/** office-view.ts:1226 */
fun scaleReadout(scale: Int) = ScaleReadout("Scale $scale×", "Scale ${scale}x")

// ---- background work ----

data class OfficeBackgroundRow(val kind: String, val text: String, val kindWord: String, val time: String? = null)

/** office-view.ts:1197 */
fun backgroundRows(card: OfficeCard, now: Double, durations: DurationFormats = OfficeDurations): List<OfficeBackgroundRow> =
    (card.backgroundWork ?: emptyList()).map { w ->
        if (w.kind == "terminals") {
            val n = w.count ?: 1
            OfficeBackgroundRow(w.kind, "$n ${if (n == 1) "terminal" else "terminals"}", "")
        } else {
            OfficeBackgroundRow(w.kind, w.label, if (w.kind == "task") tr("Background task") else tr("Spawned agent"), w.startedAt?.let { durations.formatDuration(maxOf(0.0, now - it)) })
        }
    }

/** office-view.ts:1208 */
fun backgroundMoreCount(card: OfficeCard): Int {
    val total = card.backgroundWorkTotal ?: return 0
    return maxOf(0, total - (card.backgroundWork ?: emptyList()).size)
}

// ---- pill labels ----

data class OfficeLabel(val charId: String, val text: String, val ms: Double)

/** office-view.ts:1048: the running-time label of each drawn character that has a start. */
fun officeLabels(characters: List<OfficePlacedCharacter>, timing: OfficeTiming): List<OfficeLabel> {
    val out = ArrayList<OfficeLabel>()
    for (p in characters) {
        if (p.tile == null) continue
        val start = officeTimeStart(p.c) ?: continue
        val ms = maxOf(0.0, timing.now - start)
        out.add(OfficeLabel(p.c.id, timing.durations.formatDuration(ms), ms))
    }
    return out
}

private val ICONS_NOT_COUNTED = setOf("path_dot", "away_card", "coffee")
private const val LABEL_TILE = 16.0
private const val LABEL_HEAD_ROWS = 12.0
const val OFFICE_LABEL_GAP = 1.0
const val OFFICE_LABEL_SLIDE = 16

@Serializable
data class LabelCharacter(val id: String, val role: String? = null, val parent: String? = null, val pose: String, val tile: Tile, val offset: List<Double>? = null)

class LabelRoom(val w: Double, val h: Double, val characters: List<LabelCharacter>, val ops: List<DrawOp>)

@Serializable
data class LabelSize(val charId: String, val w: Double, val h: Double)

/** office-view.ts:1110: the rectangles of the icons that count (the path dot, the away card and the coffee do not). */
fun officeIconRects(ops: List<DrawOp>): List<Rect> {
    val out = ArrayList<Rect>()
    for (op in ops) {
        if (op !is DrawOp.DrawImage || op.src != "icons") continue
        val i = if (op.sw > 0 && op.sx % op.sw == 0) op.sx / op.sw else -1
        val name = ICON_CELL_NAMES.getOrNull(i) ?: continue
        if (name in ICONS_NOT_COUNTED) continue
        out.add(Rect(op.dx.toDouble(), op.dy.toDouble(), op.dw.toDouble(), op.dh.toDouble()))
    }
    return out
}

/** office-view.ts:1122 */
fun officeHeadRect(tile: Tile, offset: List<Double>?) = Rect(
    tile.x * LABEL_TILE + (offset?.getOrNull(0) ?: 0.0), (tile.y + 1) * LABEL_TILE - 24 + (offset?.getOrNull(1) ?: 0.0), LABEL_TILE, LABEL_HEAD_ROWS,
)

private fun layoutLabels(room: LabelRoom, labels: List<LabelSize>, scale: Double): List<PlacedLabel> {
    if (!(scale > 0)) return emptyList()
    val sizes = labels.associateBy { it.charId }
    val heads = room.characters.map { officeHeadRect(it.tile, it.offset) }
    val icons = officeIconRects(room.ops)
    val leads = room.characters.filter { it.role == "lead" }
    val ordered = leads.flatMap { l -> listOf(l) + room.characters.filter { it.parent == l.id } } +
        room.characters.filter { it.role != "lead" && leads.none { l -> l.id == it.parent } }
    val placed = ArrayList<Rect>()
    val out = ArrayList<PlacedLabel>()
    for (c in ordered) {
        val size = sizes[c.id] ?: continue
        val w = size.w / scale
        val h = size.h / scale
        val head = officeHeadRect(c.tile, c.offset)
        val cx = head.x + head.w / 2
        val feetY = head.y + 24 + 1
        val deskY = (c.tile.y + 1) * LABEL_TILE + 1
        val headY = head.y - 1 - h
        val base: List<Triple<String, Double, Double>> =
            if (c.pose in SEATED_POSES) listOf(Triple("desk", cx - w / 2, deskY), Triple("head", cx - w / 2, headY))
            else listOf(Triple("head", cx - w / 2, headY), Triple("feet", cx - w / 2, feetY))
        val slid = base.flatMap { (n, x, y) ->
            (0 until OFFICE_LABEL_SLIDE).flatMap { i -> listOf(Triple("$n+${i + 1}", x + i + 1, y), Triple("$n-${i + 1}", x - i - 1, y)) }
        }
        val spots = (base + slid).map { (n, x, y) -> n to Rect(maxOf(0.0, minOf(room.w - w, x)), maxOf(0.0, minOf(room.h - h, y)), w, h) }
        fun blocked(r: Rect) = heads.any { rectsOverlap(r, it) } || icons.any { rectsOverlap(r, it) } ||
            placed.any { o -> rectsOverlap(r, Rect(o.x - OFFICE_LABEL_GAP, o.y - OFFICE_LABEL_GAP, o.w + 2 * OFFICE_LABEL_GAP, o.h + 2 * OFFICE_LABEL_GAP)) }
        val found = spots.firstOrNull { !blocked(it.second) }
        val taken = found ?: spots.firstOrNull() ?: continue
        placed.add(taken.second)
        out.add(PlacedLabel(c.id, taken.second.x, taken.second.y, taken.second.w, taken.second.h, taken.first, found != null))
    }
    return out
}

/** office-view.ts:1133: at 2x and up every pill is placed (blocked ones flagged); at 1x only the free ones. */
fun placeLabels(room: LabelRoom, labels: List<LabelSize>, scale: Double): List<PlacedLabel> {
    val all = layoutLabels(room, labels, scale)
    return if (scale >= 2) all else all.filter { it.free }
}

/** office-view.ts:1139: at 1x the ids of the pills with no free spot (they fold into the "+N" tag). */
fun foldedLabels(room: LabelRoom, labels: List<LabelSize>, scale: Double): List<String> =
    if (scale >= 2) emptyList() else layoutLabels(room, labels, scale).filter { !it.free }.map { it.charId }
