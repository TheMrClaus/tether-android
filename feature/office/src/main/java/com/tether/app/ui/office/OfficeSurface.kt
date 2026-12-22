package com.tether.app.ui.office

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.tether.app.ui.components.CssBorder
import com.tether.app.ui.components.cssSurface
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.VisualStyle
import com.tether.app.ui.theme.liquidGlassSurface

/**
 * The face of an Office card, chip, strip key, zoom key or popover: glass, or in classic office.module.css's own
 * `1px --line` on `--graphite` (v0.2.40 :47 room, :235 chip, :411 popover, :536 strip, :669 zoom). [edge] replaces the line (a pressed key).
 */
@Composable
internal fun Modifier.officeSurface(shape: Shape, overlay: Boolean = false, edge: Color? = null): Modifier {
    val t = LocalTetherTokens.current
    return if (t.style == VisualStyle.Classic) cssSurface(shape, t.graphite, CssBorder(1.dp, edge ?: t.line)) else liquidGlassSurface(shape, overlay = overlay)
}
