package com.tether.app.ui.draft.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tether.app.client.SelectControl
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
@OptIn(ExperimentalLayoutApi::class)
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
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "Effort",
            color = t.muted,
            style = type.body.copy(fontFamily = type.mono, fontSize = 11.sp, fontWeight = FontWeight(650), letterSpacing = 0.08.em),
            modifier = Modifier.clearAndSetSemantics { },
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
                    .semantics(mergeDescendants = true) { contentDescription = "Effort. $noneHint" }
                    .testTag(LauncherEffortTags.None),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(noneHint.orEmpty(), color = t.muted, style = type.body.copy(fontSize = 13.sp), modifier = Modifier.clearAndSetSemantics { })
            }
        } else {
            FlowRow(
                Modifier
                    .fillMaxWidth()
                    .background(t.graphiteRaised, RoundedCornerShape(8.dp))
                    .border(1.dp, t.line, RoundedCornerShape(8.dp))
                    .padding(2.dp)
                    .selectableGroup()
                    .semantics { contentDescription = "Effort" }
                    .testTag(LauncherEffortTags.Group),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                for (o in effort.options) {
                    EffortSegment(o.label, selected = o.value == effort.value, tag = LauncherEffortTags.segment(o.value.ifEmpty { "default" }), onClick = { onSelect(o.value) })
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun androidx.compose.foundation.layout.FlowRowScope.EffortSegment(label: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val focused by source.collectIsFocusedAsState()
    val shape = RoundedCornerShape(6.dp)
    val base = type.body.copy(fontSize = 13.sp, textAlign = TextAlign.Center)
    Box(
        Modifier
            .weight(1f)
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
        Text(label, style = base.copy(fontWeight = FontWeight(600)), color = t.ink, softWrap = false, maxLines = 1, modifier = Modifier.alpha(0f).clearAndSetSemantics { testTag = LauncherEffortTags.Reserve })
        Text(label, style = base.copy(fontWeight = if (selected) FontWeight(600) else FontWeight.Normal), color = if (selected) t.accent else t.ink, softWrap = false, maxLines = 1)
    }
}
