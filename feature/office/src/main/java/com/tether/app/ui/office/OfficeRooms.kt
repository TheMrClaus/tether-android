package com.tether.app.ui.office

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.zIndex
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import com.tether.app.protocol.accountLabelText
import com.tether.app.protocol.office.OfficeHit
import com.tether.app.protocol.office.Point
import com.tether.app.protocol.office.Rect
import com.tether.app.protocol.office.Rect4
import com.tether.app.protocol.office.ZoomAnchor
import com.tether.app.protocol.office.ZoomCard
import com.tether.app.protocol.office.anchoredScroll
import com.tether.app.protocol.office.officeScopeKey
import com.tether.app.protocol.office.officeScrollReset
import com.tether.app.protocol.office.officeZoomStep
import com.tether.app.protocol.office.zoomAnchor
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.State
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.layout.positionInWindow
import com.tether.app.protocol.office.phoneHitTap
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tether.app.protocol.office.OFFICE_NEUTRAL_COLOURS
import com.tether.app.protocol.office.OFFICE_PALETTE_COLOURS
import com.tether.app.protocol.office.cardWidth
import com.tether.app.protocol.office.fitGrid
import com.tether.app.protocol.office.gapOf
import com.tether.app.protocol.office.harnessMark
import com.tether.app.protocol.office.panScroll
import com.tether.app.ui.components.CssBorder
import com.tether.app.ui.components.cssSurface
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

internal fun stripStateColour(kind: String, faint: Color, wait: Color, warning: Color, muted: Color): Color = when (kind) { "idle" -> faint; "waiting" -> wait; "attention" -> warning; else -> muted }

private fun hex(c: String) = parseCssColour(c)

/** `tightGt` (office-view.tsx:196): the ">" of " >12 h" is pulled in by 0.14em. */
fun tightGt(text: String): AnnotatedString = buildAnnotatedString {
    val parts = text.split(" >")
    append(parts[0])
    for (i in 1 until parts.size) {
        withStyle(SpanStyle(letterSpacing = (-0.14).em)) { append(" ") }
        append(">")
        append(parts[i])
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun androidx.compose.foundation.layout.ColumnScope.OfficeBody(
    scene: OfficeScene, art: OfficeArt, onOpenHarness: (String, String) -> Unit, onOpenWorkspaces: (String) -> Unit,
    onZoom: (Int) -> Unit, onOpenSession: (String) -> Unit, onMarkWorkspace: (String) -> Unit,
    open: Pair<String, String>?, setOpen: (Pair<String, String>?) -> Unit, still: Boolean,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    OfficeChips(scene, onOpenWorkspaces)
    if (scene.keyRow.isNotEmpty()) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            for (a in scene.keyRow) Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(3.dp).height(14.dp).clip(RoundedCornerShape(2.dp)).background(hex(OFFICE_PALETTE_COLOURS[a.colour]?.main ?: OFFICE_NEUTRAL_COLOURS.main)))
                Text(a.tag, color = t.ink, maxLines = 1, style = officeText(type.ui, 0.8125f, 700))
                Text(accountLabelText(a.label), color = t.ink, maxLines = 1, style = officeText(type.ui, 0.8125f, 400))
            }
        }
    }
    val roomKeys = scene.rooms.map { it.key }
    val focusers = remember(roomKeys) { roomKeys.associateWith { androidx.compose.ui.focus.FocusRequester() } }
    val hs = rememberScrollState()
    val vs = rememberScrollState()
    val coords = remember { HashMap<String, androidx.compose.ui.layout.LayoutCoordinates>() }
    val gridCoords = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    // office-view.tsx:740: the card's top-left in the viewport's content (the grid plus its 8 padding), in css px = dp, then panScroll.
    val pan = { key: String ->
        val card = coords[key]
        val grid = gridCoords[0]
        if (card != null && grid != null && card.isAttached && grid.isAttached) {
            val off = grid.localPositionOf(card, Offset.Zero)
            val d = density.density.toDouble()
            val to = panScroll(off.x / d + 8, off.y / d + 8, hs.maxValue / d, vs.maxValue / d)
            scope.launch { hs.scrollTo((to.left * d).roundToInt()); vs.scrollTo((to.top * d).roundToInt()) }
        }
    }
    OfficeStrip(scene, pan)
    // The selected hit (office-view.tsx:266 `open`): one popover at a time. Back closes it before the view steps back (owner ruling): composed only while open,
    // so it registers after the shell's own handler and wins.
    if (open != null) androidx.activity.compose.BackHandler { setOpen(null) }
    val tapHit = { room: OfficeRoomUi, hit: OfficeHit ->
        if (phoneHitTap(open?.let { "${it.first}\u0000${it.second}" }, "${room.key}\u0000${hit.charId}") == "open") {
            // openSession (office-view.tsx:760): the workspace view marks `ws=` first.
            if (scene.workspaceView) onMarkWorkspace(room.workspaceKey ?: "")
            onOpenSession(hit.sessionId)
        } else {
            setOpen(room.key to hit.charId)
        }
    }
    val liveNow = rememberOfficeFrameTime(scene, still)
    val vpCoords = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
    val dpx = density.density.toDouble()
    // The cards in CONTENT coordinates (the scroll box, 8 dp padding included), in css px = dp (office-view.tsx:76-81 cardRects).
    fun cardRects(): List<ZoomCard> {
        val vp = vpCoords[0] ?: return emptyList()
        if (!vp.isAttached) return emptyList()
        return coords.mapNotNull { (k, c) ->
            if (!c.isAttached) null else vp.localPositionOf(c, Offset.Zero).let { o -> ZoomCard(k, (o.x + hs.value) / dpx, (o.y + vs.value) / dpx, c.size.width / dpx, c.size.height / dpx) }
        }
    }
    // A zoom step (tsx:657-669): the anchor is the card under the point (the viewport's centre for a button, the fingers' midpoint for a pinch), read before the redraw;
    // once the redraw is laid out at the new scale the scroll is the anchored one (tsx:670-678, P-6).
    var pending by remember { mutableStateOf<ZoomPending?>(null) }
    fun stepZoom(next: Int, at: Offset?) {
        val vp = vpCoords[0] ?: return onZoom(next)
        val point = if (at == null) Point(vp.size.width / 2.0 / dpx, vp.size.height / 2.0 / dpx) else Point(at.x / dpx, at.y / dpx)
        val anchor = zoomAnchor(cardRects(), Point(point.x + hs.value / dpx, point.y + vs.value / dpx))
        pending = anchor?.let { ZoomPending(it, point, next) }
        onZoom(next)
    }
    val applyPending = { key: String ->
        val p = pending
        if (p != null && p.anchor.key == key && p.scale == scene.scale) {
            pending = null
            val card = cardRects().firstOrNull { it.key == key }
            if (card != null) {
                val to = anchoredScroll(Rect(card.x, card.y, card.w, card.h), p.anchor.fx, p.anchor.fy, p.point, hs.maxValue / dpx, vs.maxValue / dpx)
                scope.launch { hs.scrollTo((to.left * dpx).roundToInt()); vs.scrollTo((to.top * dpx).roundToInt()) }
            }
        }
    }
    // The first view (tsx:686-698, A4.2): once per mount of the phone viewport (a scope change mounts it afresh, tsx:908), after the plan settled; the scroll starts at 0,0.
    val scopeKey = officeScopeKey(scene.harnessLabel, scene.workspaceView)
    var shownScope by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(scopeKey) {
        if (officeScrollReset(shownScope, scopeKey)) { hs.scrollTo(0); vs.scrollTo(0) }
        shownScope = scopeKey
        val target = scene.panTarget ?: return@LaunchedEffect
        // Frames until the target card and the grid are laid out (a snapshot flow would sleep until some later frame wrote state).
        var frames = 0
        while ((coords[target]?.isAttached != true || gridCoords[0]?.isAttached != true) && frames++ < 120) withFrameNanos { }
        if (frames <= 120) {
            pan(target)
            // The plate entry of the `from` room takes focus (tsx:697 focus({focusVisible})), once the pan is in.
            scene.focusKey?.let { k -> withFrameNanos { }; runCatching { focusers[k]?.requestFocus() } }
        }
    }
    val visibleArea = {
        val vp = vpCoords[0]
        if (vp == null || !vp.isAttached) null else vp.positionInWindow().let { Rect4(it.x.toDouble(), it.y.toDouble(), (it.x + vp.size.width).toDouble(), (it.y + vp.size.height).toDouble()) }
    }
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        // A tap in the viewport that is not on a hit or the popover closes it (office-view.tsx:914-918); a drag pans and closes nothing.
        Box(
            Modifier.fillMaxSize().testTag(OfficeTags.Viewport).onGloballyPositioned { vpCoords[0] = it }
                .officePinch { step, mid -> val next = officeZoomStep(scene.scale, if (step > 0) "in" else "out", scene.fixedView); if (next != scene.scale) stepZoom(next, mid) }
                .pointerInput(open != null) { if (open != null) detectTapGestures { setOpen(null) } }.verticalScroll(vs).horizontalScroll(hs),
        ) {
            // `.viewport`: padding 8 8 (8+44+10) 8 (the zoom group's room); W = the box less its padding.
            val width = (this@BoxWithConstraints.maxWidth - 16.dp).value.toInt()
            val grid = fitGrid(scene.rooms.size, scene.scale, width, scene.fixedView, width)
            Column(Modifier.padding(start = 8.dp, top = 8.dp, end = 8.dp, bottom = 62.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(
                    Modifier.semantics { contentDescription = scene.roomsLabel }.onGloballyPositioned { gridCoords[0] = it },
                    verticalArrangement = Arrangement.spacedBy(gapOf(scene.scale).dp),
                ) {
                    for (row in scene.rooms.chunked(grid.columns.coerceAtLeast(1))) {
                        Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(gapOf(scene.scale).dp)) {
                            for (room in row) {
                                OfficeRoomCard(
                                    room, art, onOpenHarness, focusers.getValue(room.key),
                                    Modifier.onGloballyPositioned { coords[room.key] = it; applyPending(room.key) },
                                    selected = open?.takeIf { it.first == room.key }?.second, liveNow = liveNow,
                                    visibleArea = visibleArea, onClosePopover = { setOpen(null) },
                                    onHit = { tapHit(room, it) }, onOpenSession = { hit -> if (scene.workspaceView) onMarkWorkspace(room.workspaceKey ?: ""); onOpenSession(hit.sessionId) },
                                )
                            }
                        }
                    }
                }
                if (scene.notAllShown != null) Text(scene.notAllShown, color = t.muted, style = officeText(type.ui, 0.875f, 400))
            }
        }
        // `.zoomGroup`: bottom-right 10 / 10 over the viewport, outside its scroll.
        OfficeZoomGroup(scene.scale, scene.fixedView, { stepZoom(it, null) }, Modifier.align(Alignment.BottomEnd).padding(end = 10.dp, bottom = 10.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OfficeChips(scene: OfficeScene, onOpenWorkspaces: (String) -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val chipStyle = officeText(type.ui, 0.8125f, 400, 1.25f / 0.8125f)
    val chip: @Composable (OfficeChipItem, Modifier) -> Unit = { c, m ->
        // The box takes the line's height (stretch); the text stays at its top (padding 0.3125rem 0.75rem).
        Box(m.semantics { contentDescription = c.text; testTag = "office-chip-${c.id}" }.officeSurface(RoundedCornerShape(t.radiusMd))) {
            Text(tightGt(c.text), color = t.ink, style = chipStyle, modifier = Modifier.testTag("office-chip-text-${c.id}").padding(horizontal = 13.dp, vertical = 6.dp))
        }
    }
    val items = scene.chips.map { OfficeChipItem(it.id, it.text) }
    if (scene.workspaceView) {
        // `.chipsScroll`: one sideways row, no wrap.
        Row(Modifier.horizontalScroll(rememberScrollState()).testTag(OfficeTags.Chips), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            for (c in items) chip(c, Modifier)
        }
        return
    }
    StretchFlow(Modifier.fillMaxWidth().testTag(OfficeTags.Chips), 8.dp) {
        for (c in items) chip(c, Modifier)
        val entry = scene.workspaceEntry
        if (entry != null) {
            Row(
                Modifier.heightIn(min = 44.dp)
                    .cssSurface(RoundedCornerShape(t.radiusMd), Color.Transparent, CssBorder(1.dp, t.line))
                    .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button) { onOpenWorkspaces(entry.href) }
                    .clearAndSetSemantics { contentDescription = entry.name; role = Role.Button; testTag = OfficeTags.WorkspacesEntry }
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                val ink = t.ink
                Canvas(Modifier.size(16.dp)) {
                    val u = size.width / 16f
                    val p = Path().apply {
                        moveTo(1.5f * u, 3.5f * u); relativeLineTo(4.2f * u, 0f); relativeLineTo(1.3f * u, 1.5f * u); relativeLineTo(7.5f * u, 0f); relativeLineTo(0f, 7.5f * u); relativeLineTo(-13f * u, 0f); close()
                    }
                    drawPath(p, ink, style = Stroke(1.25f * u, join = StrokeJoin.Round))
                }
                Text(entry.label, color = ink, maxLines = 1, style = chipStyle)
            }
        }
    }
}

/** A wrapping row (gap `gap`) whose items stretch to their line's tallest, like a flex-wrap row with the default align-items (css:226-233). */
@Composable
internal fun StretchFlow(modifier: Modifier, gap: Dp, content: @Composable () -> Unit) {
    Layout(content, modifier) { measurables, constraints ->
        val g = gap.roundToPx()
        val avail = constraints.maxWidth
        val sizes = measurables.map { m ->
            val w = m.maxIntrinsicWidth(Int.MAX_VALUE).coerceAtMost(avail)
            w to m.maxIntrinsicHeight(w)
        }
        val lines = ArrayList<MutableList<Int>>()
        var used = 0
        for (i in measurables.indices) {
            val w = sizes[i].first
            if (lines.isEmpty() || used + g + w > avail) { lines.add(mutableListOf(i)); used = w } else { lines.last().add(i); used += g + w }
        }
        val placeables = arrayOfNulls<androidx.compose.ui.layout.Placeable>(measurables.size)
        var y = 0
        val ys = IntArray(lines.size)
        for ((li, line) in lines.withIndex()) {
            val h = line.maxOf { sizes[it].second }
            ys[li] = y
            for (i in line) placeables[i] = measurables[i].measure(Constraints.fixed(sizes[i].first, h))
            y += h + g
        }
        val total = if (lines.isEmpty()) 0 else y - g
        layout(avail, total) {
            for ((li, line) in lines.withIndex()) {
                var x = 0
                for (i in line) { placeables[i]!!.place(x, ys[li]); x += placeables[i]!!.width + g }
            }
        }
    }
}

/** A zoom step waiting for its redraw: the anchor card and fractions, the point in the viewport (dp) and the scale the redraw is at. */
private class ZoomPending(val anchor: ZoomAnchor, val point: Point, val scale: Int)

private data class OfficeChipItem(val id: String, val text: String)

@Composable
private fun OfficeStrip(scene: OfficeScene, pan: (String) -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Row(Modifier.horizontalScroll(rememberScrollState()).semantics { contentDescription = "Jump to a room" }.testTag(OfficeTags.Strip), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (r in scene.strip) {
            val stateColour = stripStateColour(r.kind, t.faint, t.css.wait, t.warning, t.muted)
            val stateWeight = if (r.kind == "waiting" || r.kind == "attention") 720 else 620
            Row(
                Modifier.heightIn(min = 44.dp).widthIn(min = 44.dp)
                    .officeSurface(RoundedCornerShape(t.radiusMd))
                    .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button) { pan(r.key) }
                    .clearAndSetSemantics { contentDescription = "${r.text}, ${r.state}"; role = Role.Button; testTag = OfficeTags.stripItem(r.key) }
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(12.dp).clip(CircleShape).background(hex(r.swatch)))
                Text(r.text, color = t.white, maxLines = 1, style = officeText(type.ui, 0.8125f, 720))
                Text(r.state, color = stateColour, maxLines = 1, style = officeText(type.ui, 0.8125f, stateWeight), modifier = Modifier.padding(start = 2.dp))
            }
        }
    }
}

@Composable
private fun OfficeRoomCard(
    room: OfficeRoomUi, art: OfficeArt, onOpenHarness: (String, String) -> Unit, focusRequester: androidx.compose.ui.focus.FocusRequester, modifier: Modifier,
    selected: String?, liveNow: State<Double>?, visibleArea: () -> Rect4?, onClosePopover: () -> Unit, onHit: (OfficeHit) -> Unit, onOpenSession: (OfficeHit) -> Unit,
) {
    val t = LocalTetherTokens.current
    val shape = RoundedCornerShape(t.radiusMd)
    var plateH by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val entry = room.entry
    // The tag is on the outer box so its bounds are the whole card (canvas x scale + 2, the border included, css:716).
    Box(modifier.width((room.canvasW * room.scale + 2).dp).fillMaxHeight().testTag(OfficeTags.room(room.key)).officeSurface(shape).clip(shape).padding(1.dp)) {
        if (entry != null && plateH > 0) {
            // Composed BEFORE the Column so Tab reaches the plate before the characters (web order: renderPlate, then the stage buttons, office-view.tsx:776-800);
            // zIndex keeps it (and the ring/label) painted and hit-tested above the stage like before.
            // `[data-entry]::after` (css:638-646): the tap area is max(44, plate + 12) high from the plate's top, so it grows over the stage top.
            val tapH = with(density) { maxOf(44.dp, plateH.toDp() + 12.dp) }
            // ONE tab stop like the web's single <a data-entry>: the focusable is the stop (it takes focus in touch mode too, like the browser's focus(); a clickable
            // alone would not). Key events go to the focused node and its ancestors only, so Enter / NumPadEnter / D-pad centre are handled by the onKeyEvent ABOVE
            // the focusable (the link's Enter, office-view.tsx:741-756; the clickable below, canFocus = false, serves touch and TalkBack).
            // A link does not activate on Space (no keydown handler there), so Space opens nothing.
            val src = remember { MutableInteractionSource() }
            val focused by src.collectIsFocusedAsState()
            Box(
                Modifier.zIndex(1f).align(Alignment.TopStart).fillMaxWidth().height(tapH).testTag(OfficeTags.plateTap(room.key)).focusRequester(focusRequester)
                    .onKeyEvent {
                        when (it.key) {
                            Key.Enter, Key.NumPadEnter, Key.DirectionCenter -> { if (it.type == KeyEventType.KeyDown) onOpenHarness(entry.href, room.key); true }
                            Key.Spacebar -> true
                            else -> false
                        }
                    }
                    .focusable(interactionSource = src)
                    .focusProperties { canFocus = false }
                    .clickable(src, indication = null, role = Role.Button) { onOpenHarness(entry.href, room.key) }
                    .clearAndSetSemantics { contentDescription = entry.name; role = Role.Button; testTag = OfficeTags.plateTap(room.key) },
            )
            if (focused) {
                // `.plateLink:focus-visible` (office.module.css:97-100): inset 2px violet ring on the plate; `.entryLabel` (css:102-117) under it at left 0.625rem.
                val plateDp = with(density) { plateH.toDp() }
                Box(Modifier.zIndex(1f).align(Alignment.TopStart).fillMaxWidth().height(plateDp).border(2.dp, t.violet).testTag(OfficeTags.PlateRing))
                val type = LocalTetherTypography.current
                Text(
                    entry.label, color = t.white, maxLines = 1, style = officeText(type.ui, 0.75f, 400, 1.4f),
                    modifier = Modifier.zIndex(1f).align(Alignment.TopStart).offset(x = 10.dp, y = plateDp).clip(shape).background(t.graphite)
                        .padding(horizontal = 8.dp, vertical = 2.dp).testTag(OfficeTags.EntryLabel),
                )
            }
        }
        Column(Modifier.fillMaxSize()) {
            OfficePlate(room, art, Modifier.onSizeChanged { plateH = it.height })
            OfficeStage(room, art, selected, liveNow, visibleArea, onClosePopover, onHit, onOpenSession)
            val foot = room.foot
            if (foot != null) {
                val type = LocalTetherTypography.current
                Row(Modifier.fillMaxWidth().drawBehind { drawLine(t.line, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx()) }.padding(start = 9.6.dp, end = 9.6.dp, top = 4.8.dp, bottom = 5.6.dp)) {
                    Text(
                        tightGt(foot.visible), color = t.muted, maxLines = 1, overflow = TextOverflow.Ellipsis, style = officeText(type.ui, 0.72f, 650, 1.2f),
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(t.slate).padding(horizontal = 6.4.dp, vertical = 1.6.dp)
                            .semantics { contentDescription = foot.full }.testTag(OfficeTags.Foot),
                    )
                }
            }
        }
    }
}

@Composable
private fun OfficePlate(room: OfficeRoomUi, art: OfficeArt, modifier: Modifier) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val entry = room.entry
    val link = entry != null
    val oneX = room.scale == 1
    val rule = Modifier.drawBehind { drawLine(t.line, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }
    val base = modifier.fillMaxWidth().heightIn(min = if (link) 44.dp else 32.dp).then(rule).testTag(OfficeTags.plate(room.key))
    val semantics = when {
        entry != null -> Modifier.clearAndSetSemantics { }
        room.workspacePlate -> Modifier.clearAndSetSemantics { contentDescription = "${room.label} (workspace): ${room.nameplate}" }
        else -> Modifier
    }
    val label: @Composable (Modifier) -> Unit = { m ->
        val text = buildAnnotatedString {
            append(room.plateName)
            if (room.where.isNotEmpty()) withStyle(SpanStyle(color = t.muted, fontWeight = FontWeight(620))) { append(room.where) }
        }
        Text(text, color = t.white, maxLines = 1, overflow = TextOverflow.Ellipsis, style = officeText(type.ui, 0.875f, 650), modifier = m.testTag(OfficeTags.plateName(room.key)))
    }
    val head: @Composable (Modifier) -> Unit = { m ->
        Row(m, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(12.dp).clip(CircleShape).background(hex(room.swatch)))
            if (!room.workspacePlate) PlateMark(art, room.harness)
            label(Modifier.weight(1f, fill = !oneX))
            if (!oneX) Text(room.nameplate, color = t.muted, maxLines = 1, style = officeText(type.ui, 0.8125f, 400))
        }
    }
    Box(base.then(semantics)) {
        if (oneX) {
            // At 1x the state wraps under the name (`flex: 1 0 100%`, margin-right -1.25rem).
            Column(Modifier.padding(start = 10.dp, end = if (link) 10.dp else 0.dp, top = 8.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                head(Modifier.fillMaxWidth().padding(end = if (link) 20.dp else 10.dp))
                Text(room.nameplate, color = t.muted, maxLines = 1, overflow = TextOverflow.Ellipsis, style = officeText(type.ui, 0.8125f, 400), modifier = Modifier.fillMaxWidth().testTag("office-plate-state-${room.key}"))
            }
        } else {
            head(Modifier.padding(start = 10.dp, end = if (link) 30.dp else 10.dp, top = 8.dp, bottom = 8.dp).align(Alignment.CenterStart).fillMaxWidth())
        }
        if (link) {
            Text("›", color = t.muted, style = officeText(type.ui, 1.125f, 400, 1f), modifier = Modifier.align(if (oneX) Alignment.TopEnd else Alignment.CenterEnd).padding(end = 10.dp, top = if (oneX) 8.5.dp else 0.dp))
        }
    }
}

/** PLT2 (O-35): the 10 x 10 harness mark from the `icons` sheet, -2px right margin. */
@Composable
private fun PlateMark(art: OfficeArt, harness: String) {
    val mark = harnessMark(harness)
    val image = remember(art, mark) { art.image("icons", null) }
    Canvas(Modifier.layout { m, _ -> val s = 10.dp.roundToPx(); val p = m.measure(Constraints.fixed(s, s)); layout(s - 2.dp.roundToPx(), s) { p.place(0, 0) } }.semantics { contentDescription = "" }.testTag("office-mark-${mark.name}")) {
        drawImage(image, IntOffset(mark.cell * 16 + 3, 3), IntSize(10, 10), IntOffset.Zero, IntSize(size.width.roundToInt(), size.height.roundToInt()), filterQuality = FilterQuality.None)
    }
}

@Composable
private fun OfficeStage(room: OfficeRoomUi, art: OfficeArt, selected: String?, liveNow: State<Double>?, visibleArea: () -> Rect4?, onClosePopover: () -> Unit, onHit: (OfficeHit) -> Unit, onOpenSession: (OfficeHit) -> Unit) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val type = LocalTetherTypography.current
    val pillStyle = TextStyle(fontFamily = type.ui, fontSize = 10.sp, fontWeight = FontWeight(700), fontFeatureSettings = "tnum")
    val widths = remember(room, density.density) {
        room.pills.associate { p ->
            fun w(s: String) = measurer.measure(s, pillStyle, maxLines = 1).size.width / density.density.toDouble()
            val tag = p.tag
            p.charId to if (tag == null) 6.0 + w(p.text) else 6.0 + (if (p.stripe != null) 6.0 else 0.0) + w(tag) + (if (p.text.isEmpty()) 0.0 else 4.0 + w(p.text))
        }
    }
    Box(Modifier.size((room.canvasW * room.scale).dp, (room.canvasH * room.scale).dp)) {
        OfficeLiveLayer(room, art, widths, pillStyle, liveNow)
        // One button per drawn character at its hit rect (office-view.tsx:794-808), after the pills.
        for (hit in room.hits) {
            OfficeHitButton(room.key, hit, selected == hit.charId, onTap = { onHit(hit) }, visibleArea = visibleArea, onClose = onClosePopover) {
                OfficePhonePopover(hit.lines, room.background[hit.charId], onOpenSession = { onOpenSession(hit) })
            }
        }
    }
}

/**
 * The canvas and the pills of one room (office-view.tsx:516-578). Still: the one frame of the scene. Moving: [liveNow] is the ONE frame loop's server time; this layer is
 * the only part of the stage that recomposes per frame (the web paints canvases and moves pills by transform, without React state).
 */
@Composable
private fun OfficeLiveLayer(room: OfficeRoomUi, art: OfficeArt, widths: Map<String, Double>, pillStyle: TextStyle, liveNow: State<Double>?) {
    val density = LocalDensity.current
    val t = LocalTetherTokens.current
    val live = room.live
    val tNow = liveNow?.value
    val frame = if (live != null && tNow != null) live(tNow) else null
    val ops = frame?.ops ?: room.ops
    val placed = if (frame != null) placePills(frame.labelRoom, room.pills, room.scale, widths) else remember(room, widths) { placePills(room, widths) }
    Canvas(Modifier.fillMaxSize()) { paintOps(ops, art, room.scale * density.density) }
        for (p in placed) {
            Row(
                Modifier.offset((p.x * room.scale).dp, (p.y * room.scale).dp).height(14.dp)
                    .let { if (p.folded) it.size(0.dp) else it }
                    .clip(RoundedCornerShape(4.dp)).background(t.white).padding(horizontal = 3.dp)
                    .testTag(OfficeTags.pill(room.key, p.spec.charId)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!p.folded) {
                    val tag = p.spec.tag
                    if (tag == null) {
                        Text(p.spec.text, color = t.graphite, maxLines = 1, softWrap = false, style = pillStyle)
                    } else {
                        if (p.spec.stripe != null) Box(Modifier.width(3.dp).height(14.dp).clip(RoundedCornerShape(2.dp)).background(hex(p.spec.stripe)))
                        if (p.spec.stripe != null) Spacer(Modifier.width(3.dp))
                        Text(tag, color = t.graphite, maxLines = 1, softWrap = false, style = pillStyle)
                        if (p.spec.text.isNotEmpty()) Text(p.spec.text, color = t.graphite, maxLines = 1, softWrap = false, style = pillStyle, modifier = Modifier.padding(start = 4.dp))
                    }
                }
            }
        }
}
