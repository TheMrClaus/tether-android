package com.tether.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tether.app.ui.components.CssBorder
import com.tether.app.ui.components.SpinningIcon
import com.tether.app.ui.components.cssSurface
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography

internal const val BG_LINE_TAG = "composer-bg-line"
internal const val BG_LINE_MANAGE = "Manage"
internal const val BG_LINE_DESCRIPTION = "Opens Telemetry, where each one has a Stop."

/** Phones only (below 48rem = 768dp, the web's CSS gate); the wide chip is not part of this row. */
@Composable
internal fun isPhoneWidth(): Boolean = LocalConfiguration.current.screenWidthDp < 768

/**
 * R2 (background-work.tsx:206-245, globals.css:11519-11539): "N running in background · Manage" above the well. Rows come from
 * [BackgroundWorkUi] (between turns only, never read-only), so an empty list draws nothing. Press = open Telemetry on its band.
 */
@Composable
internal fun BackgroundWorkLine(work: BackgroundWorkUi, telemetryOpen: Boolean, onOpenBand: () -> Unit) {
    if (work.rows.isEmpty() || !isPhoneWidth()) return
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val words = work.words
    val failed = words.failed > 0
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val shape = RoundedCornerShape(12.dp)
    val style = type.body.copy(fontSize = 12.8.sp, fontWeight = FontWeight(600), color = t.ink)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = t.css.spaceXs)
            .heightIn(min = 44.dp)
            .clip(shape)
            .background(if (pressed) t.graphiteRaised else Color.Transparent, shape)
            .cssSurface(shape, Color.Transparent, CssBorder(1.dp, t.line))
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onOpenBand)
            .semantics(mergeDescendants = true) {
                contentDescription = words.long
                stateDescription = if (telemetryOpen) "Expanded" else "Collapsed"
            }
            .padding(horizontal = 12.dp)
            .testTag(BG_LINE_TAG),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.4.dp),
    ) {
        if (failed) Icon(TetherIcons.TriangleAlert, contentDescription = null, tint = t.ink, modifier = Modifier.size(14.dp))
        else SpinningIcon(TetherIcons.Loader, t.ink, 14.dp)
        Text(words.long, style = style, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(BG_LINE_MANAGE, style = style.copy(color = t.muted), maxLines = 1, modifier = Modifier.clearAndSetSemantics { })
    }
}
