package com.tether.app.ui.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalDensity
import com.tether.app.ui.text.proseText
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tether.app.protocol.model.TurnBlock
import com.tether.app.protocol.tree.JsObj
import com.tether.app.ui.components.CssBorder
import com.tether.app.ui.components.SpinningIcon
import com.tether.app.ui.components.cssSurface
import com.tether.app.ui.components.maxWidthFraction
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.text.codeDirection
import com.tether.app.ui.text.codeText
import com.tether.app.ui.theme.CssShadow
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography

/*
 * ta-a5jl: the compact activity row. Every tool call and (where it shows) every thinking block is ONE line in the
 * transcript: the kind glyph, a verb, the one-line argument and, unless the call is done, its state; a tap opens the
 * detail sheet (ActivitySheet.kt) that holds everything the expanded card showed. The approval, question, denial,
 * plan / diff / review cards, the `!` command panel and the group header are not rows and stay as they were.
 */

/** What a row asks of the transcript's sheet host: open [key]; [returnKey] is the row a closed sheet hands focus back to. */
@Stable
internal class ActivityOpener(val onOpen: (String) -> Unit) {
    var returnKey: String? by mutableStateOf(null)

    /** L5b: the key of the sheet that is open now (the host's state, read in the caller's composition): a task row shows `aria-expanded`. */
    var openKeyOf: () -> String? = { null }
}

/** The host's [ActivityOpener]; null (previews) = a tap does nothing. */
internal val LocalActivityOpener = staticCompositionLocalOf<ActivityOpener?> { null }

/** The row's kind glyph as the design system's vector (step-row.tsx ICONS). */
internal fun StepGlyph.icon(): ImageVector = when (this) {
    StepGlyph.Terminal -> TetherIcons.Terminal
    StepGlyph.FileText -> TetherIcons.FileText
    StepGlyph.Image -> TetherIcons.Image
    StepGlyph.FilePen -> TetherIcons.FilePen
    StepGlyph.FilePlus -> TetherIcons.FilePlus
    StepGlyph.TextSearch -> TetherIcons.TextSearch
    StepGlyph.FolderSearch -> TetherIcons.FolderSearch
    StepGlyph.Globe -> TetherIcons.Globe
    StepGlyph.Bot -> TetherIcons.Bot
    StepGlyph.Plug -> TetherIcons.Plug
    StepGlyph.ListChecks -> TetherIcons.ListChecks
    StepGlyph.Wrench -> TetherIcons.Wrench
    StepGlyph.Brain -> TetherIcons.Brain
    StepGlyph.Activity -> TetherIcons.Activity
}

/**
 * M2 (chat-view.tsx:4314-4322): what every step row and the step sheet read to build their [StepRowView]: the session's cwd
 * (from the projection), the engine flags and the thinking gate. Provided by the transcript body, so the sheet (outside the
 * list) gets it too; `turnOpen` and `denied` are per block and ride on the item / the target.
 */
internal val LocalStepRowContext = staticCompositionLocalOf { StepRowContext() }

/** The sheet's host key of a transcript Block item: `<turnId>/<blockId>`. */
internal val ChatItem.Block.activityKey: String get() = activityKey(turnId, block.blockId)

/** True for the rows that become an activity row: a tool block, or a thinking block (shown only where it shows today). */
internal val ChatItem.isActivityRow: Boolean
    get() = this is ChatItem.Block && (block.kind == com.tether.app.protocol.model.Vocab.BLOCK_TOOL || block.kind == com.tether.app.protocol.model.Vocab.BLOCK_THINKING)

/** A tool block as a row, and (any state) the media its output and its sub-agent's tool entries produced, right under it (V2: step-row.tsx:130-151). */
@Composable
internal fun ActivityToolRow(raw: JsObj, key: String, nested: Boolean, denied: Boolean = false) {
    val ctx = LocalStepRowContext.current
    val view = remember(raw, ctx, denied) { stepRowView(raw, ctx.copy(denied = denied)) }
    Column {
        ActivityRow(view, key, nested)
        val media = remember(raw) { stepRowMediaItems(raw) }
        if (media.isNotEmpty()) {
            // ta-0jtb: the picture sits bare under its row, as the reference's does: no 1 px rule and none of the card's
            // chrome. The gap above and below is css.spaceSm (the chrome's own vertical padding) and the tile starts at
            // the verb's left edge (the chrome used to add spaceMd to it). The tile budget (MediaLimits.MAX_TILES) is the recorded
            // device-memory deviation: the web draws every item.
            val gap = LocalTetherTokens.current.css.spaceSm
            val limit = remember(media.size) { tileBudget(listOf(media.size)).last() }
            Box(Modifier.fillMaxWidth().padding(start = ActivityVerbInset + if (nested) ActivityNestInset else 0.dp, end = 12.dp, top = gap, bottom = gap)) {
                ToolMediaRow(media, limit = limit, bare = true)
            }
        }
    }
}

/** A thinking block as a row. */
@Composable
internal fun ActivityThinkingRow(block: TurnBlock, key: String, live: Boolean = false, turnOpen: Boolean = false) {
    val ctx = LocalStepRowContext.current
    val view = remember(block.text, block.done, ctx, turnOpen) { thinkingStepView(block, ctx.copy(turnOpen = turnOpen)) }
    Column {
        ActivityRow(view, key, nested = false)
        // R10 (chat-view.tsx:772-778, globals.css:6160-6179): the live window, replaced (not animated) when the reply starts.
        if (live && !block.text.isNullOrEmpty()) LiveThinkingWindow(block.text!!)
    }
}

internal const val THINKING_LIVE_TAG = "thinking-live"

/**
 * `.chat-thinking-live` (globals.css:6160-6179): the newest lines of the reasoning, hanging under the row's verb, plain pre-wrap
 * text clipped to 6em (never a scroller), bottom-anchored so the oldest lines are the ones cut at the top.
 */
@Composable
private fun LiveThinkingWindow(text: String) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val style = TextStyle(fontFamily = type.ui, fontSize = 13.sp, fontWeight = FontWeight.Normal, lineHeight = 1.5.em)
    val maxHeight = with(LocalDensity.current) { (13.sp * 6).toDp() }
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = ActivityVerbInset, end = 12.dp, bottom = 6.dp)
            .heightIn(max = maxHeight)
            .clipToBounds()
            .testTag(THINKING_LIVE_TAG),
        contentAlignment = Alignment.BottomStart,
    ) {
        Text(proseText(text), style = style, color = t.muted, modifier = Modifier.wrapContentHeight(Alignment.Bottom, unbounded = true))
    }
}

private val ActivityGap = 8.dp
private val ActivityGlyphSize = 13.dp
private val ActivityNestInset = 21.dp

/** Where the verb starts: the row's 12 dp inset, the 13 dp glyph and the 8 dp gap. */
internal val ActivityVerbInset = 12.dp + ActivityGlyphSize + ActivityGap
private val ActivityArgMin = 48.dp

/**
 * One row: [kind glyph 13] 8 [verb] 8 [argument: head, tail, meta] 8 [state cluster]. At least 44 dp tall and the
 * full width of its lane (one touch target), padded 12 / 4; the items wrap when the line is full (a larger font, a narrow
 * window), the continuation starting under the verb. A pressed row is `--tint-sm`; keyboard focus is the sheet rows'
 * inset violet ring. It is one accessible node: "<verb> <arg>[ <meta>], <state>", a button, "Show details".
 * ACTROW-a: the argument is code (mono 450 12) or prose (UI 500 13) split into a head (shrinks first) and a tail (kept);
 * the cluster is always shown (step-row.tsx:77-80, studio.css:535-540).
 */
@Composable
internal fun ActivityRow(view: StepRowView, key: String, nested: Boolean, modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val opener = LocalActivityOpener.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val focus = remember { FocusRequester() }
    // A closed sheet hands focus back to the row that opened it.
    val returns = opener?.returnKey == key
    LaunchedEffect(returns) { if (returns) runCatching { focus.requestFocus() } }
    val shape = RoundedCornerShape(t.radiusMd)
    val verbStyle = TextStyle(fontFamily = type.ui, fontSize = 13.12.sp, fontWeight = FontWeight(600), lineHeight = 1.45.em)
    val label = view.label
    // studio.css:536-539: done faint, running --running, error (and denied) --danger, interrupted muted.
    val stateInk = when (view.state) {
        ToolState.Done -> t.faint
        ToolState.Running -> t.running
        ToolState.Error -> t.danger
        ToolState.Interrupted -> t.muted
    }
    Box(modifier.fillMaxWidth()) {
        Layout(
            content = {
                Icon(view.glyph.icon(), contentDescription = null, tint = t.muted, modifier = Modifier.layoutId("glyph").size(ActivityGlyphSize).testTag("activity-row-glyph"))
                Text(view.verb, style = verbStyle, color = t.muted, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip, modifier = Modifier.layoutId("verb").testTag("activity-row-verb"))
                if (view.head.isNotEmpty() || view.tail.isNotEmpty() || view.meta.isNotEmpty()) {
                    StepArgCell(view, Modifier.layoutId("arg"))
                }
                Row(Modifier.layoutId("state").testTag("activity-row-cluster"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.8.dp)) {
                    StepStateGlyphView(view, stateInk)
                    Text(
                        view.words,
                        style = TextStyle(fontFamily = type.ui, fontSize = 11.52.sp, fontWeight = FontWeight(600), lineHeight = 1.em),
                        color = stateInk,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.testTag("activity-row-status"),
                    )
                }
            },
            modifier = Modifier
                .maxWidthFraction(cardFraction(nested))
                .fillMaxWidth()
                .testTag("activity-row")
                .focusRequester(focus)
                .clickable(interaction, indication = null, role = Role.Button, onClickLabel = "Show details") { opener?.onOpen?.invoke(key) }
                .clearAndSetSemantics { contentDescription = label }
                .heightIn(min = 44.dp)
                .cssSurface(
                    shape,
                    if (pressed) t.tintSm else Color.Transparent,
                    shadows = if (focused) listOf(CssShadow(true, 0.dp, 0.dp, 0.dp, 1.dp, t.violetStrong)) else emptyList(),
                )
                .padding(start = 12.dp + if (nested) ActivityNestInset else 0.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
            measurePolicy = activityRowPolicy,
        )
    }
}

/**
 * `.step-row-arg` (studio.css:529-534): head, tail and meta on one baseline. Code is mono 450 12 / 1.25, prose UI 500 13 / 1.25.
 * The meta never shrinks and is measured first, then the tail (natural width, cut only when it alone overflows), then the head,
 * which takes what is left and ellipsizes first.
 */
@Composable
private fun StepArgCell(view: StepRowView, modifier: Modifier) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val style = if (view.prose) {
        TextStyle(fontFamily = type.ui, fontSize = 13.sp, fontWeight = FontWeight(500), lineHeight = 1.25.em)
    } else {
        TextStyle(fontFamily = type.mono, fontSize = 12.sp, fontWeight = FontWeight(450), lineHeight = 1.25.em, textDirection = codeDirection)
    }
    @Composable fun shown(text: String) = if (view.prose) proseText(text) else codeText(text)
    Layout(
        content = {
            Text(shown(view.head), style = style, color = t.muted, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, modifier = Modifier.layoutId("head").testTag("activity-row-head"))
            if (view.tail.isNotEmpty()) {
                Text(shown(view.tail), style = style, color = t.muted, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, modifier = Modifier.layoutId("tail").testTag("activity-row-tail"))
            }
            if (view.meta.isNotEmpty()) {
                Text(view.meta, style = style, color = t.faint, maxLines = 1, softWrap = false, modifier = Modifier.layoutId("meta").testTag("activity-row-meta"))
            }
        },
        modifier = modifier.testTag("activity-row-arg"),
        measurePolicy = remember(view.meta.isNotEmpty()) { StepArgPolicy(view.meta.isNotEmpty()) },
    )
}

private class StepArgPolicy(private val hasMeta: Boolean) : androidx.compose.ui.layout.MeasurePolicy {
    private val MetaGap = 8.dp

    override fun androidx.compose.ui.layout.MeasureScope.measure(measurables: List<androidx.compose.ui.layout.Measurable>, constraints: Constraints): androidx.compose.ui.layout.MeasureResult {
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else Constraints.Infinity
        val gap = MetaGap.roundToPx()
        val meta = measurables.firstOrNull { it.layoutId == "meta" }?.measure(Constraints(maxWidth = width))
        val metaSpace = if (meta != null) meta.width + gap else 0
        val tailRoom = if (width == Constraints.Infinity) Constraints.Infinity else (width - metaSpace).coerceAtLeast(0)
        val tail = measurables.firstOrNull { it.layoutId == "tail" }?.measure(Constraints(maxWidth = tailRoom))
        val headRoom = if (width == Constraints.Infinity) Constraints.Infinity else (tailRoom - (tail?.width ?: 0)).coerceAtLeast(0)
        val head = measurables.first { it.layoutId == "head" }.measure(Constraints(maxWidth = headRoom))
        val placed = listOfNotNull(head, tail, meta)
        val total = head.width + (tail?.width ?: 0) + metaSpace
        val baseline = placed.maxOf { it[androidx.compose.ui.layout.FirstBaseline].takeIf { b -> b != androidx.compose.ui.layout.AlignmentLine.Unspecified } ?: it.height }
        val height = placed.maxOf { baseline - (it[androidx.compose.ui.layout.FirstBaseline].takeIf { b -> b != androidx.compose.ui.layout.AlignmentLine.Unspecified } ?: it.height) + it.height }
        return layout(total, height) {
            fun y(p: Placeable) = baseline - (p[androidx.compose.ui.layout.FirstBaseline].takeIf { b -> b != androidx.compose.ui.layout.AlignmentLine.Unspecified } ?: p.height)
            head.placeRelative(0, y(head))
            tail?.placeRelative(head.width, y(tail))
            meta?.placeRelative(head.width + (tail?.width ?: 0) + gap, y(meta))
        }
    }

    override fun androidx.compose.ui.layout.IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<androidx.compose.ui.layout.IntrinsicMeasurable>, height: Int): Int {
        val gap = MetaGap.roundToPx()
        return measurables.sumOf { it.maxIntrinsicWidth(height) } + if (hasMeta) gap else 0
    }

    override fun androidx.compose.ui.layout.IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<androidx.compose.ui.layout.IntrinsicMeasurable>, height: Int): Int = 0

    override fun androidx.compose.ui.layout.IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<androidx.compose.ui.layout.IntrinsicMeasurable>, width: Int): Int =
        measurables.maxOf { it.maxIntrinsicHeight(Constraints.Infinity) }

    override fun androidx.compose.ui.layout.IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<androidx.compose.ui.layout.IntrinsicMeasurable>, width: Int): Int =
        measurables.maxOf { it.minIntrinsicHeight(Constraints.Infinity) }
}

/** The state glyph (12 dp): the spinner while running (static under reduced motion), the alert, ban or stop, else the check. */
@Composable
private fun StepStateGlyphView(view: StepRowView, tint: Color) {
    val size = 12.dp
    when (view.stateGlyph) {
        StepStateGlyph.Loader -> SpinningIcon(TetherIcons.Loader, tint = tint, size = size, modifier = Modifier.testTag("activity-state-running"))
        StepStateGlyph.AlertTriangle -> Icon(TetherIcons.TriangleAlert, contentDescription = null, tint = tint, modifier = Modifier.size(size).testTag("activity-state-error"))
        StepStateGlyph.Ban -> Icon(TetherIcons.Ban, contentDescription = null, tint = tint, modifier = Modifier.size(size).testTag("activity-state-denied"))
        StepStateGlyph.CircleStop -> Icon(TetherIcons.CircleStop, contentDescription = null, tint = tint, modifier = Modifier.size(size).testTag("activity-state-interrupted"))
        StepStateGlyph.Check -> Icon(TetherIcons.Check, contentDescription = null, tint = tint, modifier = Modifier.size(size).testTag("activity-state-done"))
    }
}

/**
 * The row's flex-wrap: glyph and verb are never shrunk (they never wrap); the argument never gets under 48 dp and takes
 * the rest of its line; the state cluster is at its natural width. A break goes before the first item that cannot meet its
 * minimum, and a continuation line starts at the verb's x. The block of lines is centred in the row, every item centred
 * on its line (a single line sits in the middle of the 44 dp row, the kind glyph on line 1).
 */
internal val activityRowPolicy = activityRowPolicyOf(0)

/** [activityRowPolicy] whose argument never gets under [extraArgMin] px either (L5b: a task row's meta and an ellipsis; never under 48 dp). */
internal fun activityRowPolicyOf(extraArgMin: Int) = androidx.compose.ui.layout.MeasurePolicy { measurables, constraints ->
    val gap = ActivityGap.roundToPx()
    val width = if (constraints.hasBoundedWidth) constraints.maxWidth else constraints.minWidth
    val argMin = maxOf(ActivityArgMin.roundToPx(), extraArgMin)
    val glyph = measurables.first { it.layoutId == "glyph" }.measure(Constraints())
    val indent = glyph.width + gap
    val verb = measurables.first { it.layoutId == "verb" }.measure(Constraints(maxWidth = (width - indent).coerceAtLeast(0)))
    val argM = measurables.firstOrNull { it.layoutId == "arg" }
    val stateM = measurables.firstOrNull { it.layoutId == "state" }
    val state = stateM?.measure(Constraints(maxWidth = (width - indent).coerceAtLeast(0)))

    class Item(val placeable: Placeable, var x: Int, val line: Int)
    val items = ArrayList<Item>()
    items.add(Item(glyph, 0, 0))
    items.add(Item(verb, indent, 0))
    var line = 0
    var x = indent + verb.width
    var argPlaceable: Placeable? = null
    var statePlaceable: Item? = null
    if (argM != null) {
        if (x + gap + argMin > width) {
            line++
            x = indent - gap
        }
        val argX = x + gap
        val natural = argM.maxIntrinsicWidth(Constraints.Infinity)
        val clusterFits = state != null && argX + argMin + gap + state.width <= width
        val room = (width - argX - if (clusterFits) gap + state!!.width else 0).coerceAtLeast(0)
        argPlaceable = argM.measure(Constraints.fixedWidth(minOf(natural, room).coerceAtLeast(0)))
        items.add(Item(argPlaceable, argX, line))
        if (state != null) {
            if (clusterFits) {
                statePlaceable = Item(state, width - state.width, line)
            } else {
                line++
                statePlaceable = Item(state, indent, line)
            }
        }
    } else if (state != null) {
        statePlaceable = if (x + gap + state.width <= width) {
            Item(state, width - state.width, line)
        } else {
            line++
            Item(state, indent, line)
        }
    }
    statePlaceable?.let { items.add(it) }

    val lineHeights = IntArray(line + 1)
    items.forEach { lineHeights[it.line] = maxOf(lineHeights[it.line], it.placeable.height) }
    val content = lineHeights.sum()
    val height = maxOf(constraints.minHeight, content).coerceAtMost(constraints.maxHeight)
    layout(width, height) {
        val top = (height - content) / 2
        val lineTop = IntArray(lineHeights.size)
        var acc = top
        lineHeights.forEachIndexed { i, h ->
            lineTop[i] = acc
            acc += h
        }
        items.forEach { item ->
            item.placeable.placeRelative(item.x, lineTop[item.line] + (lineHeights[item.line] - item.placeable.height) / 2)
        }
    }
}
