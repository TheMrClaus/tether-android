package com.tether.app.ui.office

import com.tether.app.protocol.accountLabelText
import com.tether.app.protocol.office.DrawOp
import com.tether.app.protocol.office.OfficeBackgroundRow
import com.tether.app.protocol.office.OfficeHit
import com.tether.app.protocol.office.backgroundMoreCount
import com.tether.app.protocol.office.backgroundRows
import com.tether.app.protocol.office.hitLabels
import com.tether.app.protocol.office.officeWalkHits
import com.tether.app.protocol.office.LabelCharacter
import com.tether.app.protocol.office.LabelRoom
import com.tether.app.protocol.office.LabelSize
import com.tether.app.protocol.office.LeadsNotDrawn
import com.tether.app.protocol.office.OFFICE_PALETTE_COLOURS
import com.tether.app.protocol.office.OFFICE_NEUTRAL_COLOURS
import com.tether.app.protocol.office.OFFICE_SCALE
import com.tether.app.protocol.office.OfficeAccount
import com.tether.app.protocol.office.OfficeCard
import com.tether.app.protocol.office.OfficeCatalogEntry
import com.tether.app.protocol.office.OfficeChip
import com.tether.app.protocol.office.OfficeCollator
import com.tether.app.protocol.office.OfficeDurations
import com.tether.app.protocol.office.OfficeEntry
import com.tether.app.protocol.office.OfficePlacedCharacter
import com.tether.app.protocol.office.OfficeStripRow
import com.tether.app.protocol.office.OfficeTiming
import com.tether.app.protocol.office.OfficeViewInput
import com.tether.app.protocol.office.OfficeViewRoom
import com.tether.app.protocol.office.OfficeWalkFlags
import com.tether.app.protocol.office.PanRoom
import com.tether.app.protocol.office.officePanTarget
import com.tether.app.protocol.office.OfficeWalkState
import com.tether.app.protocol.office.PlacedLabel
import com.tether.app.protocol.office.SpriteSet
import com.tether.app.protocol.office.StripRoom
import com.tether.app.protocol.office.UrlQuery
import com.tether.app.protocol.office.WalkOpts
import com.tether.app.protocol.office.WalkStateRoom
import com.tether.app.protocol.office.accountName
import com.tether.app.protocol.office.activeHarness
import com.tether.app.protocol.office.blockedPills
import com.tether.app.protocol.office.buildOfficeView
import com.tether.app.protocol.office.buildRoomFrame
import com.tether.app.protocol.office.dimAlpha
import com.tether.app.protocol.office.engineOpts
import com.tether.app.protocol.office.engineSeconds
import com.tether.app.protocol.office.foldedLabels
import com.tether.app.protocol.office.harnessChips
import com.tether.app.protocol.office.leadsNotDrawnLabel
import com.tether.app.protocol.office.officeBackHref
import com.tether.app.protocol.office.officeChips
import com.tether.app.protocol.office.officeCueRecord
import com.tether.app.protocol.office.officeEngineRoom
import com.tether.app.protocol.office.officeEntry
import com.tether.app.protocol.office.officeLabels
import com.tether.app.protocol.office.officeLeadCue
import com.tether.app.protocol.office.officeStrip
import com.tether.app.protocol.office.officeWalkState
import com.tether.app.protocol.office.officeWorkspaceBack
import com.tether.app.protocol.office.officeWorkspaceEntry
import com.tether.app.protocol.office.officeWorkspaceParams
import com.tether.app.protocol.office.officeZoom
import com.tether.app.protocol.office.placeLabels
import com.tether.app.protocol.office.roomAt
import com.tether.app.protocol.office.scopeRooms
import com.tether.app.protocol.office.workspaceChips
import com.tether.app.protocol.office.ChipChar
import com.tether.app.protocol.office.ChipRoom

/** A provider as the Office reads it (ov.tsx:145, 307). */
data class OfficeProvider(val id: String, val label: String, val available: Boolean)

/** One pill's text (office-view.tsx:393-405): a plain time, or in the workspace view the account's stripe + tag + time. */
data class PillSpec(val charId: String, val text: String, val tag: String? = null, val stripe: String? = null)

/** A lead's background work as its popover shows it (office-popover.tsx:19-23): the rows and the count beyond them. */
data class OfficeBackground(val rows: List<OfficeBackgroundRow>, val more: Int)

/** What the Office page draws of one room (office-view.tsx:716-830). The canvas is drawn STILL: [ops] is the one frame, [pills] are placed by [placePills]. */
class OfficeRoomUi(
    val key: String,
    val label: String,
    val harness: String,
    val plateName: String,
    val where: String,
    val nameplate: String,
    val swatch: String,
    /** The harness office the plate opens (the whole office only); null for the plain plates. */
    val entry: OfficeEntry?,
    val workspacePlate: Boolean,
    val canvasW: Int,
    val canvasH: Int,
    val ops: List<DrawOp>,
    val pills: List<PillSpec>,
    val labelRoom: LabelRoom,
    val foot: LeadsNotDrawn?,
    val scale: Int,
    /** One hit per drawn character at the walked tiles (office-view.tsx:466-471), in canvas px at [scale]. */
    val hits: List<OfficeHit> = emptyList(),
    /** The workspace view's room key a tap marks (`ws=`); null outside it. */
    val workspaceKey: String? = null,
    /** A lead's background work by character id (office-view.tsx:498). */
    val background: Map<String, OfficeBackground> = emptyMap(),
    /** The room at server time t, walked (office-view.tsx:539-541); null in a still scene. The pills follow it each frame (tsx:545-562). */
    val live: ((Double) -> LiveRoomFrame)? = null,
)

/** One animated frame of a room: its draw ops and the walked room the pills are placed on. */
class LiveRoomFrame(val ops: List<DrawOp>, val labelRoom: LabelRoom)

class OfficeScene(
    val harnessLabel: String?,
    val workspaceView: Boolean,
    val fixedView: Boolean,
    val scale: Int,
    val chips: List<OfficeChip>,
    val workspaceEntry: OfficeEntry?,
    val strip: List<OfficeStripRow>,
    val keyRow: List<OfficeAccount>,
    val rooms: List<OfficeRoomUi>,
    val notAllShown: String?,
    val backHref: String,
    val roomsLabel: String,
    /** The room the first view pans to (ov.tsx:687-698), when one is named. */
    val panKey: String?,
    /** The server time this scene was built at (the frame loop's base). */
    val nowMs: Double = 0.0,
    /** The one drop timer (tsx:362-368): when a finished lead's walk-out ends, the host rebuilds at that time. Null under still. */
    val nextDropAt: Double? = null,
    /** The room the first view pans to (officePanTarget: `from`/`ws=`, else a waiting lead, an attention lead, the first room). */
    val panTarget: String? = null,
    /** The room whose plate entry takes focus after the first pan (tsx:697): `from`, never in the workspace view. */
    val focusKey: String? = null,
)

class OfficeSceneInput(
    val cards: List<OfficeCard>,
    val totalCards: Int,
    val catalog: List<OfficeCatalogEntry>,
    val providers: List<OfficeProvider>,
    val pinned: List<String>,
    val search: String,
    val dark: Boolean,
    val nowMs: Double,
    /** The canvas's `--scene-dim` as a CSS colour string. */
    val dim: String,
    val collator: OfficeCollator,
    /** Reduced motion or the app not started (tsx:262-263 `officeStill`): one still frame per change. */
    val still: Boolean = true,
)

fun leadLast(characters: List<OfficePlacedCharacter>, pills: List<PillSpec>): List<PillSpec> {
    val leads = characters.filter { it.c.role == "lead" }.map { it.c.id }.toSet()
    return pills.sortedBy { if (it.charId in leads) 1 else 0 }
}

/** `splitPlate` (office-view.tsx:43): a plate's name and its " · where". */
fun splitPlate(label: String): Pair<String, String> {
    val at = label.indexOf(" · ")
    return if (at < 0) label to "" else label.substring(0, at) to label.substring(at)
}

/** The model of the Office page between feeds: the walk reducer's state and the workspace view's frozen order (office-view.tsx:289-305, 340-360). */
class OfficeSceneModel {
    private var walk: OfficeWalkState? = null
    private var workspaceKeys: List<String>? = null
    private var nextDropAt: Double? = null

    fun build(inp: OfficeSceneInput, sprites: SpriteSet): OfficeScene {
        val q = UrlQuery(inp.search)
        val harnessParam = q.get("harness")
        val fromParam = q.get("from")
        val ws = officeWorkspaceParams(inp.search)
        val workspaceView = ws.workspace
        val usable = inp.providers.filter { it.available }
        fun make(scale: Int, grouped: Boolean) = buildOfficeView(
            OfficeViewInput(
                cards = inp.cards, catalog = inp.catalog, harnessIds = usable.map { it.id }, now = inp.nowMs, totalCards = inp.totalCards,
                scale = scale, dark = inp.dark, durations = OfficeDurations, workspaceGroup = grouped,
                previousWorkspaceKeys = if (grouped && workspaceView) workspaceKeys else null, collator = inp.collator,
            ),
        )
        val firstView = make(OFFICE_SCALE, workspaceView)
        val workspaceRooms = if (workspaceView || harnessParam != null) 0 else make(OFFICE_SCALE, true).rooms.size
        workspaceKeys = if (workspaceView) firstView.workspaceKeys else null
        val result = officeWalkState(
            walk, inp.cards, firstView.rooms.map { WalkStateRoom(it.key, it.built, it.state) }, inp.nowMs,
            OfficeWalkFlags(incomplete = inp.totalCards > inp.cards.size, still = inp.still),
        )
        walk = result.state
        nextDropAt = if (inp.still) null else result.nextDropAt
        val entries = result.entries.associateBy { it.key }

        val harness = if (workspaceView) null else activeHarness(firstView.rooms.map { it.harness }, harnessParam)
        val harnessLabel = harness?.let { h -> inp.providers.firstOrNull { it.id == h }?.label ?: h }
        val fixedView = harness != null || workspaceView
        val scale = officeZoom(inp.search, fixedView)
        val view = if (scale == OFFICE_SCALE) firstView else make(scale, workspaceView)
        val scoped = scopeRooms(view.rooms, { it.harness }, harness)
        val timing = OfficeTiming(inp.nowMs, OfficeDurations)
        val marks = view.accounts?.associate { a -> a.key to (a.tag to (OFFICE_PALETTE_COLOURS[a.colour]?.main ?: OFFICE_NEUTRAL_COLOURS.main)) }

        val labels = hitLabels(view.rooms.map { it.key to accountLabelText(it.label) }, view.accounts?.map { it.key to accountLabelText(it.label) })
        val rooms = scoped.mapNotNull { r ->
            val entry = entries[r.key] ?: return@mapNotNull null
            val walked = roomAt(entry.room, entry.facts, inp.nowMs, WalkOpts(still = true))
            val leadCue = officeLeadCue(officeCueRecord(fitAll = false, phone = true, scale = scale), scale)
            val opts = engineOpts(view.colours, inp.dim, still = true, leadCue = leadCue).copy(dimAlpha = dimAlpha(entry.dimSince, inp.nowMs, true))
            val frame = buildRoomFrame(officeEngineRoom(r.engine, walked, inp.dark), sprites, engineSeconds(inp.nowMs), opts)
            val px = r.canvasW / r.built.layout.cols
            val liveOf: ((Double) -> LiveRoomFrame)? = if (inp.still) null else { t ->
                val w = roomAt(entry.room, entry.facts, t, WalkOpts(still = false))
                val o = engineOpts(view.colours, inp.dim, still = false, leadCue = leadCue).copy(dimAlpha = dimAlpha(entry.dimSince, t, false))
                val f = buildRoomFrame(officeEngineRoom(r.engine, w, inp.dark), sprites, engineSeconds(t), o)
                LiveRoomFrame(f.ops, LabelRoom(
                    // canvasForLayout(room, entry.room.layout) (office-view.tsx:548-550): the entry room's layout, not the walked one.
                    (entry.room.layout.cols * px).toDouble(), (entry.room.layout.rows * px).toDouble(),
                    w.characters.map { LabelCharacter(it.src.id, it.src.role, it.src.parent, it.pose, it.tile, listOf(it.offset.first.toDouble(), it.offset.second.toDouble())) }, f.ops,
                ))
            }
            val times = officeLabels(r.built.characters, timing)
            val pills = if (marks == null) {
                leadLast(r.built.characters, times.map { PillSpec(it.charId, it.text) })
            } else {
                val timeOf = times.associate { it.charId to it.text }
                leadLast(
                    r.built.characters,
                    r.built.characters.filter { it.tile != null }.map { p ->
                        val mark = p.c.account?.let { marks[it] }
                        PillSpec(p.c.id, timeOf[p.c.id] ?: "", mark?.first ?: "", mark?.second)
                    },
                )
            }
            val labelRoom = LabelRoom(
                (walked.layout.cols * px).toDouble(), (walked.layout.rows * px).toDouble(),
                walked.characters.map { LabelCharacter(it.src.id, it.src.role, it.src.parent, it.pose, it.tile, listOf(it.offset.first.toDouble(), it.offset.second.toDouble())) },
                frame.ops,
            )
            val harnessName = inp.providers.firstOrNull { it.id == r.harness }?.label ?: r.harness
            val (name, where) = if (workspaceView) splitPlate(r.label) else accountName(r.key, r.label, r.harness, inp.providers.firstOrNull { it.id == r.harness }?.label) to ""
            OfficeRoomUi(
                key = r.key, label = r.label, harness = r.harness, plateName = name, where = where, nameplate = r.nameplate, swatch = r.swatch,
                entry = if (harness != null || workspaceView) null else officeEntry(inp.search, r.harness, harnessName, r.key, view.rooms.count { it.harness == r.harness }),
                workspacePlate = workspaceView, canvasW = (walked.layout.cols * px), canvasH = (walked.layout.rows * px),
                ops = frame.ops, pills = pills, labelRoom = labelRoom, live = liveOf,
                foot = leadsNotDrawnLabel(r.built.room.counts.leadsCounted, scale.toDouble()), scale = scale,
                hits = officeWalkHits(r, entry, inp.nowMs, scale, labels, timing),
                workspaceKey = if (workspaceView) (r.workspaceKey ?: "") else null,
                background = r.built.characters.filter { it.c.role == "lead" }.mapNotNull { p ->
                    inp.cards.firstOrNull { it.sessionId == p.c.id }?.let { card -> p.c.id to OfficeBackground(backgroundRows(card, inp.nowMs), backgroundMoreCount(card)) }
                }.toMap(),
            )
        }

        val chipRooms = scoped.map { r ->
            ChipRoom(
                accountLabelText(r.label), r.state, r.built.characters.map { ChipChar(it.c.role, it.c.status, it.c.title) },
                r.built.room.extraRunning, r.built.room.counts.leadsCounted, if (workspaceView) (r.workspaceKey ?: "") else null,
            )
        }
        val chips = if (workspaceView) workspaceChips(chipRooms, inp.pinned) else if (harnessLabel == null) officeChips(chipRooms) else harnessChips(chipRooms, harnessLabel)
        val drawn = scoped.flatMap { r -> r.built.characters.filter { it.tile != null && it.c.account != null }.map { it.c.account } }.toSet()
        val keyRow = if (workspaceView) view.accounts.orEmpty().filter { it.key in drawn } else emptyList()
        return OfficeScene(
            harnessLabel = harnessLabel, workspaceView = workspaceView, fixedView = fixedView, scale = scale, chips = chips,
            workspaceEntry = if (workspaceView || harnessLabel != null) null else officeWorkspaceEntry(inp.search, workspaceRooms),
            strip = officeStrip(scoped.map { StripRoom(it.key, accountLabelText(it.label), it.harness, it.swatch, it.nameplate, it.state) }, fixedView, inp.providers.map { it.id to it.label }),
            keyRow = keyRow, rooms = rooms, notAllShown = view.notAllShown,
            backHref = if (workspaceView) officeWorkspaceBack(inp.search) else officeBackHref(inp.search, scoped.firstOrNull()?.key),
            roomsLabel = if (workspaceView) "Rooms, one per workspace" else "Rooms, one per account",
            panKey = if (workspaceView) ws.ws?.let { "ws:$it" } else fromParam,
            nowMs = inp.nowMs, nextDropAt = nextDropAt,
            focusKey = if (workspaceView) null else fromParam,
            panTarget = officePanTarget(scoped.map { r -> PanRoom(r.key, r.built.characters.map { it.c.role to it.c.status }) }, if (workspaceView) ws.ws?.let { "ws:$it" } else fromParam),
        )
    }
}

/** The pills of a room placed on its walked tiles (office-view.tsx:545-562): position in canvas px, folded at 1x, blocked ones marked. */
class PlacedPill(val spec: PillSpec, val x: Double, val y: Double, val folded: Boolean, val blocked: Boolean)

const val PILL_H = 14.0

fun placePills(room: OfficeRoomUi, widths: Map<String, Double>): List<PlacedPill> = placePills(room.labelRoom, room.pills, room.scale, widths)

fun placePills(labelRoom: LabelRoom, pills: List<PillSpec>, scale: Int, widths: Map<String, Double>): List<PlacedPill> {
    val sizes = pills.map { LabelSize(it.charId, widths[it.charId] ?: 24.0, PILL_H) }
    val placed: List<PlacedLabel> = placeLabels(labelRoom, sizes, scale.toDouble())
    val folded = foldedLabels(labelRoom, sizes, scale.toDouble()).toSet()
    val blocked = blockedPills(placed).map { it.charId }.toSet()
    val at = placed.associateBy { it.charId }
    return pills.mapNotNull { spec -> at[spec.charId]?.let { PlacedPill(spec, it.x, it.y, spec.charId in folded, spec.charId in blocked) } }
}
