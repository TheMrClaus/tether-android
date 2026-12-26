package com.tether.app.ui.office

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.tether.app.protocol.office.officeZoomControls
import com.tether.app.protocol.office.officeZoomStep
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import com.tether.app.ui.theme.VisualStyle

/**
 * The zoom group (office-view.tsx:932-936, css:659-690): "−", "+" and "Fit", 44 x 44, gap 0.5rem. A disabled button is --muted and does nothing but stays
 * focusable (aria-disabled); "Fit" is pressed (violet border) at 1x. A step is [onZoom] with the next zoom (the route REPLACE, never a new entry).
 */
@Composable
internal fun OfficeZoomGroup(zoom: Int, fixedView: Boolean, onZoom: (Int) -> Unit, modifier: Modifier = Modifier) {
    val c = officeZoomControls(zoom, fixedView)
    fun step(action: String) { val next = officeZoomStep(zoom, action, fixedView); if (next != zoom) onZoom(next) }
    Row(modifier.testTag(OfficeTags.ZoomGroup).semantics { contentDescription = "Zoom" }, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ZoomButton("−", "Zoom out", "Zoom out", c.outDisabled, false) { step("out") }
        ZoomButton("+", "Zoom in", "Zoom in", c.inDisabled, false) { step("in") }
        ZoomButton("Fit", "Fit", "Fit", c.fitDisabled, c.fitPressed, pressable = true) { step("fit") }
    }
}

@Composable
internal fun ZoomButton(glyph: String, id: String, name: String, disabled: Boolean, pressed: Boolean, pressable: Boolean = false, onClick: () -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val shape = RoundedCornerShape(t.radiusMd)
    Box(
        Modifier.size(44.dp)
            .officeSurface(shape, overlay = true, edge = if (pressed) t.violet else null)
            .let { if (pressed && t.style != VisualStyle.Classic) it.border(1.dp, t.violet, shape) else it }
            // aria-disabled: still reachable, announced disabled, no action.
            .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button) { if (!disabled) onClick() }
            .clearAndSetSemantics {
                contentDescription = name; role = Role.Button; testTag = "office-zoom-$id"
                if (disabled) disabled()
                if (pressable) toggleableState = if (pressed) ToggleableState.On else ToggleableState.Off
            },
        contentAlignment = Alignment.Center,
    ) { Text(glyph, color = if (disabled) t.muted else t.white, maxLines = 1, style = officeText(type.ui, 0.875f, 650)) }
}
