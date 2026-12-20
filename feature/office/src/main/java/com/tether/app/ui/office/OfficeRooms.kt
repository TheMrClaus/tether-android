package com.tether.app.ui.office

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
internal fun androidx.compose.foundation.layout.ColumnScope.OfficeBody(scene: OfficeScene, art: OfficeArt, onOpenHarness: (String, String) -> Unit, onOpenWorkspaces: (String) -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    OfficeChips(scene, onOpenWorkspaces)
    if (scene.keyRow.isNotEmpty()) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            for (a in scene.keyRow) Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(3.dp).height(14.dp).clip(RoundedCornerShape(2.dp)).background(hex(OFFICE_PALETTE_COLOURS[a.colour]?.main ?: OFFICE_NEUTRAL_COLOURS.main)))
                Text(a.tag, color = t.ink, maxLines = 1, style = officeText(type.ui, 0.8125f, 700))
                Text(a.label, color = t.ink, maxLines = 1, style = officeText(type.ui, 0.8125f, 400))
            }
        }
    }
    val hs = rememberScrollState()
    val vs = rememberScrollState()
    val rects = remember { HashMap<String, androidx.compose.ui.geometry.Rect>() }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var gridOrigin = remember { arrayOf(Offset.Zero) }
    val pan = { key: String ->
        val card = rects[key]
        if (card != null) {
            val to = panScroll(card.left.toDouble(), card.top.toDouble(), hs.maxValue.toDouble(), vs.maxValue.toDouble())
            scope.launch { hs.scrollTo(to.left.roundToInt()); vs.scrollTo(to.top.roundToInt()) }
        }
    }
    OfficeStrip(scene, pan)
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        Box(Modifier.fillMaxSize().testTag(OfficeTags.Viewport).verticalScroll(vs).horizontalScroll(hs)) {
            // `.viewport`: padding 8 8 (8+44+10) 8 (the zoom group's room); W = the box less its padding.
            val width = (this@BoxWithConstraints.maxWidth - 16.dp).value.toInt()
            val grid = fitGrid(scene.rooms.size, scene.scale, width, scene.fixedView, width)
            Column(Modifier.padding(start = 8.dp, top = 8.dp, end = 8.dp, bottom = 62.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(
                    Modifier.semantics { contentDescription = scene.roomsLabel }.onGloballyPositioned { gridOrigin[0] = it.boundsInRoot().topLeft },
                    verticalArrangement = Arrangement.spacedBy(gapOf(scene.scale).dp),
                ) {
                    for (row in scene.rooms.chunked(grid.columns.coerceAtLeast(1))) {
                        Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(gapOf(scene.scale).dp)) {
                            for (room in row) {
                                OfficeRoomCard(
                                    room, art, onOpenHarness,
                                    Modifier.onGloballyPositioned { c ->
                                        val b = c.boundsInRoot()
                                        rects[room.key] = androidx.compose.ui.geometry.Rect(b.left - gridOrigin[0].x + with(density) { 8.dp.toPx() }, b.top - gridOrigin[0].y + with(density) { 8.dp.toPx() }, b.right, b.bottom)
                                    },
                                )
                            }
                        }
                    }
                }
                if (scene.notAllShown != null) Text(scene.notAllShown, color = t.muted, style = officeText(type.ui, 0.875f, 400))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OfficeChips(scene: OfficeScene, onOpenWorkspaces: (String) -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val chipStyle = officeText(type.ui, 0.8125f, 400, 1.25f / 0.8125f)
    val chip: @Composable (OfficeChipItem, Modifier) -> Unit = { c, m ->
        Text(
            tightGt(c.text), color = t.ink, style = chipStyle,
            modifier = m.cssSurface(RoundedCornerShape(t.radiusMd), t.graphite, CssBorder(1.dp, t.line)).padding(horizontal = 12.dp, vertical = 5.dp)
                .semantics { contentDescription = c.text; testTag = "office-chip-${c.id}" },
        )
    }
    val items = scene.chips.map { OfficeChipItem(it.id, it.text) }
    if (scene.workspaceView) {
        // `.chipsScroll`: one sideways row, no wrap.
        Row(Modifier.horizontalScroll(rememberScrollState()).testTag(OfficeTags.Chips), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            for (c in items) chip(c, Modifier)
        }
        return
    }
    FlowRow(Modifier.fillMaxWidth().testTag(OfficeTags.Chips), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // The row stretches every item to its line's tallest: next to the 44 px Workspaces entry a chip is 44 high, its text at the top (css:557-561, 772-786).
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
                    .cssSurface(RoundedCornerShape(t.radiusMd), t.graphite, CssBorder(1.dp, t.line))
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
private fun OfficeRoomCard(room: OfficeRoomUi, art: OfficeArt, onOpenHarness: (String, String) -> Unit, modifier: Modifier) {
    val t = LocalTetherTokens.current
    val shape = RoundedCornerShape(t.radiusMd)
    Column(
        modifier.width((room.canvasW * room.scale + 2).dp).fillMaxHeight().cssSurface(shape, t.graphite, CssBorder(1.dp, t.line)).clip(shape)
            .padding(1.dp).testTag(OfficeTags.room(room.key)),
    ) {
        OfficePlate(room, art, onOpenHarness)
        OfficeStage(room, art)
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

@Composable
private fun OfficePlate(room: OfficeRoomUi, art: OfficeArt, onOpenHarness: (String, String) -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val entry = room.entry
    val link = entry != null
    val oneX = room.scale == 1
    val rule = Modifier.drawBehind { drawLine(t.line, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }
    val base = Modifier.fillMaxWidth().heightIn(min = if (link) 44.dp else 32.dp).then(rule).testTag(OfficeTags.plate(room.key))
    val semantics = when {
        entry != null -> Modifier.clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button) { onOpenHarness(entry.href, room.key) }
            .clearAndSetSemantics { contentDescription = entry.name; role = Role.Button }
        room.workspacePlate -> Modifier.clearAndSetSemantics { contentDescription = "${room.label} (workspace): ${room.nameplate}" }
        else -> Modifier
    }
    val label: @Composable (Modifier) -> Unit = { m ->
        val text = buildAnnotatedString {
            append(room.plateName)
            if (room.where.isNotEmpty()) withStyle(SpanStyle(color = t.muted, fontWeight = FontWeight(620))) { append(room.where) }
        }
        Text(text, color = t.white, maxLines = 1, overflow = TextOverflow.Ellipsis, style = officeText(type.ui, 0.875f, 650), modifier = m)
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
    Canvas(Modifier.size(10.dp).padding(end = 0.dp).offset(x = 0.dp).semantics { contentDescription = "" }.testTag("office-mark-${mark.name}")) {
        drawImage(image, IntOffset(mark.cell * 16 + 3, 3), IntSize(10, 10), IntOffset.Zero, IntSize(size.width.roundToInt(), size.height.roundToInt()), filterQuality = FilterQuality.None)
    }
    Spacer(Modifier.width(0.dp))
}

@Composable
private fun OfficeStage(room: OfficeRoomUi, art: OfficeArt) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val type = LocalTetherTypography.current
    val t = LocalTetherTokens.current
    val pillStyle = TextStyle(fontFamily = type.ui, fontSize = 10.sp, fontWeight = FontWeight(700), fontFeatureSettings = "tnum")
    val widths = remember(room, density.density) {
        room.pills.associate { p ->
            fun w(s: String) = measurer.measure(s, pillStyle, maxLines = 1).size.width / density.density.toDouble()
            val tag = p.tag
            p.charId to if (tag == null) 6.0 + w(p.text) else 6.0 + (if (p.stripe != null) 6.0 else 0.0) + w(tag) + (if (p.text.isEmpty()) 0.0 else 4.0 + w(p.text))
        }
    }
    val placed = remember(room, widths) { placePills(room, widths) }
    val dim = t.css.sceneDim
    Box(Modifier.size((room.canvasW * room.scale).dp, (room.canvasH * room.scale).dp)) {
        Canvas(Modifier.fillMaxSize()) { paintOps(room.ops, art, room.scale * density.density) }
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
}
