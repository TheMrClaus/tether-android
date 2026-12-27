package com.tether.app.ui.draft.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.icons.ProviderTile
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tether.app.client.SelectControl
import com.tether.app.ui.components.focusRing
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import com.tether.app.ui.theme.TetherDimens

/** Test tags of the launcher's frame blocks (W10d-A). */
object LauncherBlockTags {
    const val Head = "launcher-block-head"
    const val ModelPanel = "launcher-model-panel"
    const val ModelTrigger = "launcher-model-trigger"
    const val ModelLogo = "launcher-model-logo"
    const val EffortPanel = "launcher-effort-panel"
    const val StripPlaceholder = "launcher-strip-placeholder"
}

/**
 * A block's label row (spec section 2, p56-notes): the label at the start and the optional [caption] at the end on one
 * baseline when label + 8dp + caption fit one line; otherwise the caption on its own line under the label, end-aligned,
 * 2dp below. Neither is ever ellipsized (no maxLines): the label wraps when it is wider than the row. Min height 20dp.
 */
@Composable
internal fun LauncherBlockHead(label: String, modifier: Modifier = Modifier, caption: (@Composable () -> Unit)? = null) {
    val sink = LocalLabelStyleSink.current
    Layout(
        content = {
            Text(label.uppercase(), style = launcherLabelStyle(), onTextLayout = { sink?.invoke("block", it.layoutInput.style) }, modifier = Modifier.semantics { heading() }.testTag(LauncherBlockTags.Head))
            if (caption != null) caption()
        },
        modifier = modifier.fillMaxWidth(),
    ) { measurables, constraints ->
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else Int.MAX_VALUE / 4
        val gap = 8.dp.roundToPx()
        val stacked = 2.dp.roundToPx()
        val minH = 20.dp.roundToPx()
        val labelM = measurables[0]
        val capM = measurables.getOrNull(1)
        val outW = if (constraints.hasBoundedWidth) constraints.maxWidth else width
        if (capM == null) {
            val l = labelM.measure(Constraints(maxWidth = width))
            return@Layout layout(outW, maxOf(minH, l.height)) { l.placeRelative(0, 0) }
        }
        val lw = labelM.maxIntrinsicWidth(Int.MAX_VALUE)
        val cw = capM.maxIntrinsicWidth(Int.MAX_VALUE)
        if (lw + gap + cw <= width) {
            val l = labelM.measure(Constraints(maxWidth = lw))
            val c = capM.measure(Constraints(maxWidth = cw))
            val lb = l[FirstBaseline]
            val cb = c[FirstBaseline]
            val top = if (lb != androidx.compose.ui.layout.AlignmentLine.Unspecified && cb != androidx.compose.ui.layout.AlignmentLine.Unspecified) maxOf(lb, cb) else 0
            val ly = if (lb != androidx.compose.ui.layout.AlignmentLine.Unspecified) top - lb else 0
            val cy = if (cb != androidx.compose.ui.layout.AlignmentLine.Unspecified) top - cb else 0
            layout(outW, maxOf(minH, ly + l.height, cy + c.height)) {
                l.placeRelative(0, ly)
                c.placeRelative(outW - c.width, cy)
            }
        } else {
            val l = labelM.measure(Constraints(maxWidth = width))
            val c = capM.measure(Constraints(maxWidth = width))
            layout(outW, maxOf(minH, l.height + stacked + c.height)) {
                l.placeRelative(0, 0)
                c.placeRelative(outW - c.width, l.height + stacked)
            }
        }
    }
}

/**
 * The strip's slot while the catalog is not in (T-I): a 44dp skeleton row with the strip's own 4dp room above and below, so the
 * block is the height the loaded strip is (no layout jump when the tiles arrive).
 */
@Composable
internal fun HarnessStripPlaceholder(modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    Box(modifier.fillMaxWidth().testTag(LauncherBlockTags.StripPlaceholder).padding(vertical = 4.dp)) {
        Box(Modifier.fillMaxWidth().height(TetherDimens.touchTargetDp).background(t.slate, RoundedCornerShape(t.css.rMd)))
    }
}

/**
 * Spec section 5: one panel of the picked model and its Effort. The label row reads "N · Model" with the account's catalog as its
 * caption; the trigger row (min 44, the whole row taps) opens the model browser scoped to the account; Effort is [SegmentedEffort].
 */
@Composable
internal fun LauncherModelPanel(
    number: Int,
    accountLabel: String,
    modelLabel: String,
    open: Boolean,
    onOpenBrowser: () -> Unit,
    effort: SelectControl?,
    noneHint: String?,
    onEffort: (String) -> Unit,
    modifier: Modifier = Modifier,
    triggerTag: String = LauncherBlockTags.ModelTrigger,
    /** The tablet's layout (spec section 2): the Model panel and the Effort panel side by side, 4 : 3, 16dp apart. */
    sideBySide: Boolean = false,
    /** The picked harness' provider id: its logo leads the chip (draft-composer.tsx:477 ModelSelector chip). */
    provider: String? = null,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    // `--r-md` (launcher-frame.css:50-54).
    val shape = RoundedCornerShape(t.css.rMd)
    val hasEffort = effort != null || noneHint != null
    val split = sideBySide && hasEffort
    val panel = Modifier.background(t.graphite, shape).border(1.dp, t.line, shape).padding(12.dp)
    val effortPanel: @Composable () -> Unit = { SegmentedEffort(effort, noneHint, onEffort) }
    Row(
        modifier.fillMaxWidth().then(if (split) Modifier.height(IntrinsicSize.Max) else Modifier),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(16.dp),
    ) {
    Column(
        Modifier
            .weight(if (split) 4f else 1f)
            .then(if (split) Modifier.fillMaxHeight() else Modifier)
            // The tag is the panel's own bounds (outside its padding), what the colour and ring-room tests measure.
            .testTag(LauncherBlockTags.ModelPanel)
            .then(panel),
    ) {
        LauncherBlockHead(tr("{number} · Model", "number" to number), caption = {
            Text(tr("{account} catalog", "account" to accountLabel), style = launcherLabelStyle(), modifier = Modifier.clearAndSetSemantics { })
        })
        Spacer(Modifier.height(6.dp))
        val source = remember { MutableInteractionSource() }
        val focused by source.collectIsFocusedAsState()
        val tshape = RoundedCornerShape(8.dp)
        Row(
            Modifier
                .fillMaxWidth()
                // `.launcher-model-chip` (app/launcher-frame.css:55-71): borderless, transparent, min 2rem; the 44dp target stays.
                .defaultMinSize(minHeight = TetherDimens.touchTargetDp)
                .focusRing(focused, tshape, t.accent)
                .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onOpenBrowser)
                .semantics {
                    contentDescription = tr("Choose provider and model, {modelLabel}", "modelLabel" to modelLabel)
                    stateDescription = if (open) tr("Expanded") else tr("Collapsed")
                }
                .testTag(triggerTag)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
        ) {
            if (provider != null) ProviderTile(
                provider = provider,
                modifier = Modifier.size(18.dp).testTag(LauncherBlockTags.ModelLogo),
                fallback = provider.take(1).uppercase(),
                shape = RoundedCornerShape(5.dp),
                background = t.slate,
                color = t.white,
                markSize = 12.dp,
                letterSize = 9.sp,
            )
            Text(
                modelLabel,
                color = t.white,
                style = type.body.copy(fontFamily = type.mono, fontSize = 14.sp, fontWeight = FontWeight(600)),
                modifier = Modifier.weight(1f).clearAndSetSemantics { },
            )
            Icon(TetherIcons.ChevronDown, contentDescription = null, tint = t.muted, modifier = Modifier.size(16.dp))
        }
        if (hasEffort && !split) {
            Spacer(Modifier.height(8.dp))
            effortPanel()
        }
    }
    if (split) {
        Column(Modifier.weight(3f).fillMaxHeight().testTag(LauncherBlockTags.EffortPanel).then(panel)) { effortPanel() }
    }
    }
}
