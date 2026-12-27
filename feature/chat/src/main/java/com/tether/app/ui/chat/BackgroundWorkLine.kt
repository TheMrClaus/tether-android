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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.components.CssBorder
import com.tether.app.ui.components.SpinningIcon
import com.tether.app.ui.components.TetherLayoutClass
import com.tether.app.ui.components.cssSurface
import com.tether.app.ui.components.currentLayoutClass
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography

internal const val BG_LINE_TAG = "composer-bg-line"
internal const val BG_CHIP_TAG = "composer-bg-chip"
internal val BG_LINE_MANAGE: String get() = tr("Manage")
internal val BG_LINE_DESCRIPTION: String get() = tr("Opens Telemetry, where each one has a Stop.")

/**
 * Below 48rem = 768dp, the web's CSS gate (globals.css:11604-11607): the line there, [BackgroundWorkChip] from there up. The same width
 * the composer's own phone footer reads ([composerMetrics]), so the line, the chip and the footer they sit in cannot disagree.
 */
@Composable
internal fun isPhoneWidth(): Boolean = currentLayoutClass() == TetherLayoutClass.Phone

/** `@container (max-width: 36rem)` (globals.css:11597-11600): at or below this container width the chip says the compact words. */
internal val BG_CHIP_COMPACT_MAX = 576.dp

/** Whether the wide chip is on screen: a row to show and a window of 48rem or more. */
@Composable
internal fun showsBackgroundWorkChip(work: BackgroundWorkUi): Boolean = work.rows.isNotEmpty() && !isPhoneWidth()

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
                stateDescription = if (telemetryOpen) tr("Expanded") else tr("Collapsed")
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

/**
 * ta-jfbi (background-work.tsx:208-238 `variant="chip"`, globals.css:11590-11604): the same entry from 48rem up, one bordered chip in the
 * composer footer before the end group (chat-view.tsx:5833), or above the "Handed off to" notice (:4970). [containerWidth] is the box
 * the 36rem container query reads: the toolbar's content (`.chat-composer-toolbar`, globals.css:10703); null = no container, the long
 * words. Same press and spoken words as the line, no "Manage".
 */
@Composable
internal fun BackgroundWorkChip(work: BackgroundWorkUi, telemetryOpen: Boolean, containerWidth: Dp?, onOpenBand: () -> Unit) {
    if (!showsBackgroundWorkChip(work)) return
    val t = LocalTetherTokens.current
    val words = work.words
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val shape = RoundedCornerShape(8.dp)
    Row(
        Modifier
            .heightIn(min = 44.dp)
            .clip(shape)
            .background(if (pressed) t.graphiteRaised else Color.Transparent, shape)
            .cssSurface(shape, Color.Transparent, CssBorder(1.dp, t.lineStrong))
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onOpenBand)
            .semantics(mergeDescendants = true) {
                contentDescription = words.long
                stateDescription = if (telemetryOpen) tr("Expanded") else tr("Collapsed")
            }
            // The web's 0.625rem padding is inside its 1px border.
            .padding(horizontal = 11.dp)
            .testTag(BG_CHIP_TAG),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.4.dp),
    ) {
        if (words.failed > 0) Icon(TetherIcons.TriangleAlert, contentDescription = null, tint = t.ink, modifier = Modifier.size(12.dp))
        else SpinningIcon(TetherIcons.Loader, t.ink, 12.dp)
        Text(
            if (containerWidth != null && containerWidth <= BG_CHIP_COMPACT_MAX) words.compact else words.long,
            style = LocalTetherTypography.current.body.copy(fontSize = 12.sp, fontWeight = FontWeight(600), color = t.ink),
            maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
        )
    }
}
