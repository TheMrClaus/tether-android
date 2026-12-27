package com.tether.app.ui.draft.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.invisibleToUser
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tether.app.client.SelectControl
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.components.focusRing
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import com.tether.app.ui.theme.TetherDimens

/** Test tags of the launcher's Effort control (W10d-A spec section 5). */
object LauncherEffortTags {
    const val Group = "launcher-effort"
    const val None = "launcher-effort-none"
    fun segment(value: String) = "launcher-effort-$value"

    /** The invisible 600-weight copy of a label that reserves its width. */
    const val Reserve = "launcher-effort-reserve"
}

/**
 * W10d-A spec section 5: the Effort row of the Model panel. [effort] is the model's real list from
 * `DraftSessionOptionsModel` (never a fixed Low/Med/High/Max); [noneHint] is the #292 hint of a model
 * known to have no effort. Both null = absent: nothing is drawn. A level is a radio in one group,
 * selected = `accentWash` + `accent` text at 600 weight (never colour alone: the radio state is
 * announced); each segment reserves its 600-weight width so a pick never reflows the row.
 */
@Composable
fun SegmentedEffort(
    effort: SelectControl?,
    noneHint: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (effort == null && noneHint == null) return
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val sink = LocalLabelStyleSink.current
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            // `.lnc-block-label` is uppercase (components/launcher/segmented-effort.tsx:26), like "2 · MODEL".
            tr("Effort").uppercase(),
            style = launcherLabelStyle(),
            onTextLayout = { sink?.invoke("effort", it.layoutInput.style) },
            modifier = Modifier.semantics { invisibleToUser() },
        )
        if (effort == null) {
            // #292: present but not clickable; focusable through its description, so TalkBack reads it.
            Box(
                Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = TetherDimens.touchTargetDp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(t.slate)
                    .padding(horizontal = 12.dp)
                    .semantics(mergeDescendants = true) { contentDescription = tr("Effort. {noneHint}", "noneHint" to noneHint) }
                    .testTag(LauncherEffortTags.None),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(noneHint.orEmpty(), color = t.muted, style = type.body.copy(fontSize = 13.sp), modifier = Modifier.clearAndSetSemantics { })
            }
        } else {
            EffortWell(
                Modifier
                    .fillMaxWidth()
                    .background(t.graphiteRaised, RoundedCornerShape(8.dp))
                    .border(1.dp, t.line, RoundedCornerShape(8.dp))
                    .padding(2.dp)
                    .selectableGroup()
                    .semantics { contentDescription = tr("Effort") }
                    .testTag(LauncherEffortTags.Group),
            ) {
                for (o in effort.options) {
                    EffortSegment(o.label, selected = o.value == effort.value, tag = LauncherEffortTags.segment(o.value.ifEmpty { "default" }), onClick = { onSelect(o.value) })
                }
            }
        }
    }
}

@Composable
private fun EffortSegment(label: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val focused by source.collectIsFocusedAsState()
    val shape = RoundedCornerShape(6.dp)
    val base = type.body.copy(fontSize = 13.sp, textAlign = TextAlign.Center)
    Box(
        Modifier
            .defaultMinSize(minWidth = 56.dp, minHeight = TetherDimens.touchTargetDp)
            // Spec section 3: focus = 2dp accent outline, 2dp offset; outside the clip so it is not cut.
            .focusRing(focused, shape, t.accent)
            .clip(shape)
            .background(if (selected) t.accentWash else if (pressed) t.pressShade else androidx.compose.ui.graphics.Color.Transparent)
            .selectable(selected = selected, interactionSource = source, indication = null, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 10.dp)
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        // The 600-weight width is reserved by an invisible copy, so the selected segment never grows.
        Text(label, style = base.copy(fontWeight = FontWeight(600)), color = t.ink, softWrap = true, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.alpha(0f).clearAndSetSemantics { testTag = LauncherEffortTags.Reserve })
        Text(label, style = base.copy(fontWeight = if (selected) FontWeight(600) else FontWeight.Normal), color = if (selected) t.accent else t.ink, softWrap = true, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

private const val MinSegmentDp = 56
private val SegmentGapDp = 2.dp

/**
 * Row packing on each segment's natural width ([naturals], px, already >= the 56dp floor and clamped to
 * the well): greedy first (a row takes segments while they fit with [gap]) to find the row count r, then
 * the same r rows balanced to ceil(n/r) / floor(n/r) segments, the earlier rows taking the larger count,
 * so a lone "Max" never sits on its own row. If a balanced row's naturals do not fit, the greedy split
 * stands. Returns the segment count of each row.
 */
internal fun effortRows(naturals: List<Int>, gap: Int, width: Int): List<Int> {
    val greedy = greedyRows(naturals, gap, width)
    val r = greedy.size
    if (r < 2) return greedy
    val n = naturals.size
    val balanced = List(r) { n / r + if (it < n % r) 1 else 0 }
    var i = 0
    for (count in balanced) {
        val row = naturals.subList(i, i + count)
        if (row.sum() + gap * (count - 1) > width) return greedy
        i += count
    }
    return balanced
}

internal fun greedyRows(naturals: List<Int>, gap: Int, width: Int): List<Int> {
    val rows = mutableListOf<Int>()
    var count = 0
    var used = 0
    for (n in naturals) {
        val next = if (count == 0) n else used + gap + n
        if (count > 0 && next > width) { rows += count; count = 0; used = 0 }
        used = if (count == 0) n else used + gap + n
        count++
    }
    if (count > 0) rows += count
    return rows
}

/**
 * The widths of one row of [naturals] filling [avail] px (gaps already taken out): equal shares when
 * they cover every natural width; otherwise each = max(natural, a common level L) with L set so the row
 * ends exactly at the well's end. Whole pixels; the remainder goes to the last segment.
 */
internal fun effortRowWidths(naturals: List<Int>, avail: Int): List<Int> {
    val n = naturals.size
    val sorted = naturals.sorted()
    val suffix = IntArray(n + 1)
    for (i in n - 1 downTo 0) suffix[i] = suffix[i + 1] + sorted[i]
    var level = avail.toFloat() / n
    for (j in 1..n) { // the j smallest sit at the level
        val l = (avail - suffix[j]).toFloat() / j
        if (l >= sorted[j - 1] && (j == n || l <= sorted[j])) { level = l; break }
    }
    val out = naturals.map { maxOf(it, kotlin.math.floor(level).toInt()) }.toMutableList()
    out[n - 1] += avail - out.sum()
    return out
}

/** A plain Layout for the Effort well: rows of [effortRows], each filled by [effortRowWidths]. */
@Composable
private fun EffortWell(modifier: Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { measurables, constraints ->
        val gap = SegmentGapDp.roundToPx()
        val width = constraints.maxWidth
        val floor = MinSegmentDp.dp.roundToPx()
        // a natural width never exceeds the well: a longer label wraps inside its segment
        val naturals = measurables.map { maxOf(it.maxIntrinsicWidth(Constraints.Infinity), floor).coerceAtMost(width) }
        val rows = effortRows(naturals, gap, width)
        val placed = mutableListOf<List<androidx.compose.ui.layout.Placeable>>()
        var i = 0
        for (count in rows) {
            val widths = effortRowWidths(naturals.subList(i, i + count), width - gap * (count - 1))
            val h = measurables.subList(i, i + count).mapIndexed { k, m -> m.minIntrinsicHeight(widths[k]) }.max()
            placed += measurables.subList(i, i + count).mapIndexed { k, m -> m.measure(Constraints.fixed(widths[k], h)) }
            i += count
        }
        val height = placed.sumOf { r -> r.maxOf { it.height } } + gap * (placed.size - 1).coerceAtLeast(0)
        layout(width, height.coerceIn(constraints.minHeight, constraints.maxHeight.coerceAtLeast(constraints.minHeight))) {
            var y = 0
            for (row in placed) {
                var x = 0
                for (p in row) { p.placeRelative(x, y); x += p.width + gap }
                y += row.maxOf { it.height } + gap
            }
        }
    }
}
