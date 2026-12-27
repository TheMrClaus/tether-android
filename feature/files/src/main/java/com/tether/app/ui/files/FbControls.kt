package com.tether.app.ui.files

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.components.cssSurface
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import com.tether.app.ui.components.CssBorder

/** A text role of the Files browser in the web UI face (Archivo): [size] sp, [weight]. */
@Composable
internal fun fbText(size: Float, weight: Int = 400, lineHeight: Float? = null, tracking: Float = 0f, mono: Boolean = false): TextStyle {
    val type = LocalTetherTypography.current
    return TextStyle(
        fontFamily = if (mono) type.mono else type.ui,
        fontSize = size.sp,
        fontWeight = FontWeight(weight),
        letterSpacing = androidx.compose.ui.unit.TextUnit(tracking, androidx.compose.ui.unit.TextUnitType.Em),
        lineHeight = lineHeight?.let { (it * size).sp } ?: androidx.compose.ui.unit.TextUnit.Unspecified,
    )
}

/** `.file-browser-button` (globals.css 2638-2660): min-height 44, 1 dp border, r-sm; [primary] is the accent key. */
@Composable
internal fun FbButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    primary: Boolean = false,
    contentDescription: String? = null,
    spinner: Boolean = false,
) {
    val t = LocalTetherTokens.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val shape = RoundedCornerShape(t.css.rSm)
    val ink = when {
        primary -> t.accentInk
        enabled -> t.css.inkStrong
        else -> t.css.inkFaint
    }
    val bg = when {
        primary -> if (pressed && enabled) t.accentHover else t.accent
        pressed && enabled -> t.css.bgSubtle
        else -> t.css.bgRaised
    }
    val edge = when {
        primary -> if (pressed && enabled) t.accentHover else t.accent
        pressed && enabled -> t.css.borderStrong
        else -> t.css.border
    }
    Row(
        modifier
            .heightIn(min = 44.dp)
            .graphicsLayer { alpha = if (primary && !enabled) 0.7f else 1f }
            .clip(shape)
            .background(bg)
            .border(1.dp, edge, shape)
            .semantics { if (contentDescription != null) this.contentDescription = contentDescription }
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (spinner) com.tether.app.ui.components.Spinner(16.dp, ink)
        else if (icon != null) Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(16.dp))
        Text(label, color = ink, style = fbText(13f, if (primary) 600 else 550), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** `.file-browser-icon-button` (globals.css 2662-2681): a 44 dp square, 1 dp border, [radius] corners, glyph ink-muted. */
@Composable
internal fun FbIconKey(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    radius: Dp = LocalTetherTokens.current.css.rMd,
    iconSize: Dp = 18.dp,
    selected: Boolean? = null,
    onBounds: ((Rect) -> Unit)? = null,
) {
    val t = LocalTetherTokens.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val shape = RoundedCornerShape(radius)
    Box(
        modifier
            .size(44.dp)
            .then(if (onBounds != null) Modifier.onGloballyPositioned { onBounds(it.boundsInWindow()) } else Modifier)
            .clip(shape)
            .background(if (pressed) t.css.bgSubtle else t.css.bgRaised)
            .border(1.dp, t.css.border, shape)
            .semantics {
                this.contentDescription = contentDescription
                if (selected != null) {
                    this.selected = selected
                    stateDescription = if (selected) tr("On") else tr("Off")
                }
            }
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = if (pressed) t.css.inkStrong else t.css.inkMuted, modifier = Modifier.size(iconSize))
    }
}

/**
 * An anchored popup inside the browser window (not a dialog): below [anchor] with a 4 dp gap, its right edge on the anchor's
 * right edge, 8 dp inside the window, flipped above when it does not fit below and fits above (D3-24). A tap outside [onDismiss].
 */
@Composable
internal fun AnchoredMenu(anchor: Rect?, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val t = LocalTetherTokens.current
    Layout(
        content = {
            Box(Modifier.fillMaxSize().tapToDismiss(onDismiss))
            Box(
                Modifier
                    .swallowTaps()
                    .cssSurface(RoundedCornerShape(t.css.rMd), t.css.bgPanel, CssBorder(1.dp, t.css.borderStrong), t.css.shadowMenu),
            ) { content() }
        },
        modifier = Modifier.fillMaxSize(),
    ) { measurables, constraints ->
        val full = constraints.copy(minWidth = 0, minHeight = 0)
        val scrim = measurables[0].measure(constraints)
        val menu = measurables[1].measure(full)
        val margin = 8.dp.roundToPx()
        val gap = 4.dp.roundToPx()
        val right = anchor?.right?.toInt() ?: (constraints.maxWidth - margin)
        val bottom = anchor?.bottom?.toInt() ?: (constraints.maxHeight / 3)
        val top = anchor?.top?.toInt() ?: bottom
        val x = (right - menu.width).coerceIn(margin, maxOf(margin, constraints.maxWidth - menu.width - margin))
        val below = bottom + gap
        val fitsBelow = below + menu.height <= constraints.maxHeight - margin
        val above = top - gap - menu.height
        val y = when {
            fitsBelow -> below
            above >= margin -> above
            else -> (constraints.maxHeight - margin - menu.height).coerceAtLeast(margin)
        }
        layout(constraints.maxWidth, constraints.maxHeight) {
            scrim.place(0, 0)
            menu.place(IntOffset(x, y))
        }
    }
}

/** One `.file-browser-menu` item: min 32 dp tall (the 48 dp touch floor is the platform's), icon 16, pressed bg-subtle. */
@Composable
internal fun FbMenuItem(label: String, icon: ImageVector?, onClick: () -> Unit, danger: Boolean = false, trailing: ImageVector? = null) {
    val t = LocalTetherTokens.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val ink = if (danger) t.danger else t.css.inkStrong
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 32.dp)
            .clip(RoundedCornerShape(t.css.rSm))
            .background(if (pressed) (if (danger) t.css.dangerBg else t.css.bgSubtle) else Color.Transparent)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = if (danger) t.danger else t.css.inkMuted, modifier = Modifier.size(16.dp))
        Text(label, color = ink, style = fbText(13f, if (danger) 550 else 500), maxLines = 1, modifier = Modifier.weight(1f))
        if (trailing != null) Icon(trailing, contentDescription = null, tint = t.css.inkMuted, modifier = Modifier.size(16.dp))
    }
}
