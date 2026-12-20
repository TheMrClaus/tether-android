package com.tether.app.ui.office

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.tether.app.protocol.office.OfficeHit
import com.tether.app.protocol.office.clampPopover
import com.tether.app.ui.components.CssBorder
import com.tether.app.ui.components.cssSurface
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import com.tether.app.ui.theme.liquidGlassSurface
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import com.tether.app.protocol.office.Rect4
import com.tether.app.protocol.office.popoverFollow
import kotlin.math.roundToInt

/** `office-view.ts:182` in window pixels: the hit's centre, 8 dp under it (above when it would pass the bottom), 8 dp inside the window (office-popover.tsx:63-75). */
internal fun placePopover(anchor: IntRect, window: IntSize, content: IntSize, density: Float): IntOffset {
    val d = density.toDouble()
    val p = clampPopover(anchor.center.x / d, anchor.center.y / d, content.width / d, content.height / d, window.width / d, window.height / d)
    return IntOffset((p.left * d).roundToInt(), (p.top * d).roundToInt())
}

/** The last placement handed to the popup window (read by the placement test; the popup's own window offsets its semantics bounds). */
internal object OfficePopoverProbe { @Volatile var last: IntOffset? = null; @Volatile var anchor: IntRect? = null }

private class PopoverPlacement(private val density: Float) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize) =
        placePopover(anchorBounds, windowSize, popupContentSize, density).also { OfficePopoverProbe.last = it; OfficePopoverProbe.anchor = anchorBounds }
}

/** One hit button (office-view.tsx:794-808): transparent, at the hit rect, named by the hit, a 2 px violet inset outline when selected (css:654-657). */
@Composable
internal fun OfficeHitButton(roomKey: String, hit: OfficeHit, selected: Boolean, onTap: () -> Unit, visibleArea: () -> Rect4? = { null }, onClose: () -> Unit = {}, popover: @Composable () -> Unit) {
    val t = LocalTetherTokens.current
    Box(
        Modifier.offset(hit.x.dp, hit.y.dp).size(hit.w.dp, hit.h.dp)
            // The popover follows its hit while the hit overlaps the visible area and closes once it has left it (office-popover.tsx:70-96, popoverFollow).
            .onGloballyPositioned { c ->
                if (selected && c.isAttached) {
                    val area = visibleArea()
                    val at = c.positionInWindow()
                    if (area != null && popoverFollow(Rect4(at.x.toDouble(), at.y.toDouble(), (at.x + c.size.width).toDouble(), (at.y + c.size.height).toDouble()), area) == "close") onClose()
                }
            }
            .let { if (selected) it.border(2.dp, t.violet) else it }
            .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onTap)
            .clearAndSetSemantics { contentDescription = hit.name; role = Role.Button; this.selected = selected; testTag = OfficeTags.hit(roomKey, hit.charId) },
    ) { if (selected) popover() }
}

/**
 * The phone popover (office-popover.tsx:111-123, css:411-484, 693-709): a non-modal dialog named by the title; it takes no focus and is not closed on blur
 * (`focusable = false`, so the window never gets Back: the Office's own BackHandler closes it first).
 */
@Composable
internal fun OfficePhonePopover(lines: List<String>, background: OfficeBackground?, onOpenSession: () -> Unit) {
    val density = LocalDensity.current.density
    Popup(popupPositionProvider = remember(density) { PopoverPlacement(density) }, properties = PopupProperties(focusable = false)) {
        val t = LocalTetherTokens.current
        val type = LocalTetherTypography.current
        val shape = RoundedCornerShape(t.radiusMd)
        val body = officeText(type.ui, 0.75f, 400, 1.3f)
        Column(
            Modifier.widthIn(max = 256.dp).width(IntrinsicSize.Max)
                .semantics { paneTitle = lines[0] }.testTag(OfficeTags.Popover)
                .background(t.graphite, shape)
                .liquidGlassSurface(shape, overlay = true)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(lines[0], color = t.white, style = officeText(type.ui, 0.75f, 650, 1.3f), modifier = Modifier.testTag(OfficeTags.PopoverTitle))
            for (line in lines.drop(1)) Text(line, color = t.ink, style = body)
            if (background != null && background.rows.isNotEmpty()) {
                Column(
                    Modifier.fillMaxWidth().padding(top = 4.dp).drawBehind { drawLine(t.line, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx()) }.padding(top = 6.dp).testTag(OfficeTags.PopoverBackground),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text("Background work", color = t.white, style = officeText(type.ui, 0.75f, 650, 1.3f))
                    for (row in background.rows) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                            Text(
                                buildAnnotatedString {
                                    append(row.text)
                                    if (row.kindWord.isNotEmpty()) withStyle(SpanStyle(color = t.muted)) { append(" · ${row.kindWord}") }
                                },
                                color = t.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, style = body, modifier = Modifier.weight(1f),
                            )
                            row.time?.let { Text(it, color = t.white, maxLines = 1, style = body.copy(fontWeight = FontWeight(700), fontFeatureSettings = "tnum")) }
                        }
                    }
                    if (background.more > 0) Text("+${background.more} more", color = t.muted, style = body)
                }
            }
            Box(
                Modifier.padding(top = 6.dp).fillMaxWidth().heightIn(min = 44.dp)
                    .cssSurface(shape, t.mineral, CssBorder(1.dp, t.line))
                    .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onOpenSession)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) { Text("Open session", color = t.white, maxLines = 1, style = officeText(type.ui, 0.8125f, 400, 1.3f)) }
        }
    }
}
