package com.tether.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.theme.LiquidGlassShapes
import com.tether.app.ui.theme.LocalLiquidGlassPalette
import com.tether.app.ui.theme.LocalLiquidGlassTypography
import com.tether.app.ui.theme.liquidGlassSurface

/**
 * Full-width floating optical Liquid Glass capsule top bar matching Tether Mobile Web.
 * Registers itself as a live optical lens over the nearest [liquidGlassBackdropHost].
 */
@Composable
fun LiquidGlassFloatingTopBar(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp)
            .liquidGlassSurface(
                shape = LiquidGlassShapes.pill,
                elevated = true,
                refractBackdrop = true,
            )
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

/**
 * Floating optical Liquid Glass composer dock for active session screens.
 * Registers itself as a live optical lens over the scrolling transcript backdrop.
 */
@Composable
fun LiquidGlassFloatingComposer(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .liquidGlassSurface(
                shape = LiquidGlassShapes.dialog,
                elevated = true,
                refractBackdrop = true,
            )
            .padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

/**
 * Zero-readback static Crystal Glass card for scrolling lists (Overview, Session transcript,
 * Settings groups, Usage analytics, Scheduled actions).
 */
@Composable
fun LiquidGlassCard(
    modifier: Modifier = Modifier,
    accentTint: Boolean = false,
    attentionTint: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .liquidGlassSurface(
                shape = LiquidGlassShapes.card,
                elevated = false,
                accentTint = accentTint,
                attentionTint = attentionTint,
                refractBackdrop = false,
            )
            .padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

/**
 * Compact smoked-glass or cyan-active pill (swimlane chip, filter pill, status tag).
 */
@Composable
fun LiquidGlassPill(
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val clickableMod = if (onClick != null) {
        Modifier
            .clip(LiquidGlassShapes.pill)
            .clickable(role = Role.Button, onClick = onClick)
    } else {
        Modifier
    }
    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 36.dp)
            .liquidGlassSurface(
                shape = LiquidGlassShapes.pill,
                elevated = false,
                accentTint = selected,
                focused = selected,
                refractBackdrop = false,
            )
            .then(clickableMod)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        content = content,
    )
}

/**
 * Omnio Platinum Action Rule primary CTA pill (solid `#F5F7FA` dark / `#0D1117` light, 44dp+ target).
 */
@Composable
fun LiquidGlassPlatinumButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val palette = LocalLiquidGlassPalette.current
    val type = LocalLiquidGlassTypography.current
    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 44.dp)
            .clip(LiquidGlassShapes.pill)
            .background(if (enabled) palette.ctaPlatinumBg else palette.ctaPlatinumBg.copy(alpha = 0.45f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = palette.ctaPlatinumInk,
            style = type.label,
        )
    }
}

/**
 * Omnio TV Settings parity toggle switch turning Chameleon Mint (`#46ED91`) when enabled.
 */
@Composable
fun LiquidGlassToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val palette = LocalLiquidGlassPalette.current
    val trackColor = if (checked) palette.toggleOnBg else palette.toggleOffBg
    val thumbColor = if (checked) Color.White else palette.inkStrong.copy(alpha = 0.85f)
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 44.dp)
            .semantics { this.contentDescription = contentDescription }
            .clickable(enabled = enabled, role = Role.Switch) { onCheckedChange(!checked) },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .width(48.dp)
                .height(28.dp)
                .clip(LiquidGlassShapes.pill)
                .background(trackColor)
                .padding(3.dp),
            contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(thumbColor),
            )
        }
    }
}

/**
 * Warm-amber crystal glass approval card matching Tether Mobile Web (`08-mobile-session-liquid-glass`).
 */
@Composable
fun LiquidGlassApprovalCard(
    title: String,
    command: String,
    onAllowOnce: () -> Unit,
    onDeny: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalLiquidGlassPalette.current
    val type = LocalLiquidGlassTypography.current
    LiquidGlassCard(
        modifier = modifier,
        attentionTint = true,
        contentPadding = PaddingValues(16.dp),
    ) {
        Text(text = title, color = palette.wait, style = type.title)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(LiquidGlassShapes.input)
                .background(palette.code)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Text(text = command, color = palette.inkStrong, style = type.mono)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(LiquidGlassShapes.pill)
                    .background(palette.wait)
                    .clickable(role = Role.Button, onClick = onAllowOnce),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = tr("Allow once"), color = palette.onWait, style = type.label)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
                    .liquidGlassSurface(shape = LiquidGlassShapes.pill, refractBackdrop = false)
                    .clip(LiquidGlassShapes.pill)
                    .clickable(role = Role.Button, onClick = onDeny),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = tr("Deny"), color = palette.danger, style = type.label)
            }
        }
    }
}
