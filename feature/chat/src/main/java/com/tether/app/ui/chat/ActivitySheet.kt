package com.tether.app.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.serverToolLabel
import com.tether.app.ui.components.SheetHeader
import com.tether.app.ui.components.SpinningIcon
import com.tether.app.ui.icons.TetherIcons
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tether.app.ui.components.TetherLayoutClass
import com.tether.app.ui.components.TetherSheet
import com.tether.app.ui.components.TetherSheetSurface
import com.tether.app.ui.components.currentLayoutClass
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography

/*
 * ta-a5jl: the detail sheet a tap on an activity row opens. Its body is the SAME renderer the transcript drew before the
 * rows existed (the generic card, the engines' rich cards, the thinking text), at the sheet's full width and on the
 * sheet's own clamp, so nothing the expanded card showed is lost: the head, the input and its diffs, the sub-agent thread
 * with its paging, the interrupted evidence, the pictures, the output with "Show more", the copy keys.
 */

/**
 * The sheet for [target] (resolved live by the host from the projection, so streaming output, a run ending and
 * sub-agent paging update in place). The web's step sheet (L5b Q2/Q3): the verb and its mono argument over a state line; a
 * phone docks it (max 88%), from 48rem it is the right-edge panel `min(40rem, 100vw - 4rem)`.
 */
@Composable
internal fun ActivitySheet(target: ActivityTarget, flags: ToolRenderFlags, onDismiss: () -> Unit) {
    val ctx = LocalStepRowContext.current
    val head = remember(target, ctx) { stepHeadOf(target, ctx) }
    TetherSheet(
        onDismiss = onDismiss,
        title = head.verb,
        header = SheetHeader.Step,
        stepArg = head.head,
        stepArgTail = head.tail,
        paneName = head.pane,
        stepMeta = { StepSheetMeta(target, ctx) },
    ) {
        ActivitySheetBody(target, flags)
    }
}

/** The sheet's surface drawn in place (no window): what the boards shoot, since a Dialog is not in a node capture. */
@Composable
internal fun ActivitySheetSurface(target: ActivityTarget, flags: ToolRenderFlags, modifier: Modifier = Modifier, docked: Boolean = currentLayoutClass() == TetherLayoutClass.Phone) {
    val ctx = LocalStepRowContext.current
    val head = remember(target, ctx) { stepHeadOf(target, ctx) }
    TetherSheetSurface(
        title = head.verb,
        modifier = modifier,
        docked = docked,
        onClose = {},
        header = SheetHeader.Step,
        stepArg = head.head,
        stepArgTail = head.tail,
        paneName = head.pane,
        stepMeta = { StepSheetMeta(target, ctx) },
    ) {
        ActivitySheetBody(target, flags)
    }
}

/** The title row of the step header (step-sheet.tsx:226-247): the verb and the (mono) argument as head and tail. */
internal class StepHead(val verb: String, val head: String, val tail: String = "", val pane: String = verb)

internal fun stepHeadOf(target: ActivityTarget, ctx: StepRowContext = StepRowContext()): StepHead = when (target) {
    is ActivityTarget.Task -> taskRowView(target.task, target.state, residue = false).let { StepHead(it.verb, it.arg, "", pane = "${it.verb} ${com.tether.app.ui.text.SafeText.code(it.arg)}") } // the sheet reads no residue line (step-sheet.tsx:190)
    else -> target.stepView(ctx)!!.let { StepHead(it.verb, it.head, it.tail, pane = "${it.verb} ${com.tether.app.ui.text.SafeText.code(it.head + it.tail)}".trim()) }
}

/** The step view of a tool or thinking target (step-sheet.tsx:182, with the row's own context); null for a task. */
internal fun ActivityTarget.stepView(ctx: StepRowContext): StepRowView? = when (this) {
    is ActivityTarget.Tool -> stepRowView(raw, ctx.copy(denied = denied))
    is ActivityTarget.Thinking -> thinkingStepView(block, ctx.copy(turnOpen = turnOpen))
    is ActivityTarget.Task -> null
}

/** step-sheet.tsx:60-64 `metaLabel`: `MCP · <server>` for an MCP call, "Thinking", else the tool name as the engine reported it. */
internal fun stepMetaLabel(view: StepRowView): String = when (view.kind) {
    StepKind.Mcp -> "MCP \u00b7 " + view.head.split(" \u00b7 ")[0]
    StepKind.Thinking -> tr("Thinking")
    else -> serverToolLabel(view.name)
}

/** The meta line (step-sheet.tsx:236-243): a tool's name and `·` (never a task's), the state glyph and its word. */
@Composable
private fun StepSheetMeta(target: ActivityTarget, ctx: StepRowContext) {
    if (target is ActivityTarget.Task) {
        TaskSheetMeta(taskRowView(target.task, target.state, residue = false))
        return
    }
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val view = remember(target, ctx) { target.stepView(ctx)!! }
    val ink = when (view.state) {
        ToolState.Running -> t.running
        ToolState.Error -> t.danger
        else -> t.muted
    }
    val style = TextStyle(fontFamily = type.ui, fontSize = 12.sp, fontWeight = FontWeight(550), lineHeight = 1.2.em)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.8.dp), modifier = Modifier.testTag("sheet-meta")) {
        Text(com.tether.app.ui.text.SafeText.line(stepMetaLabel(view)), style = style, color = t.muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        Text("\u00b7", style = style, color = t.muted)
        when (view.stateGlyph) {
            StepStateGlyph.Loader -> SpinningIcon(TetherIcons.Loader, tint = ink, size = 12.dp)
            StepStateGlyph.AlertTriangle -> Icon(TetherIcons.TriangleAlert, contentDescription = null, tint = ink, modifier = Modifier.size(12.dp))
            StepStateGlyph.Ban -> Icon(TetherIcons.Ban, contentDescription = null, tint = ink, modifier = Modifier.size(12.dp))
            StepStateGlyph.CircleStop -> Icon(TetherIcons.CircleStop, contentDescription = null, tint = ink, modifier = Modifier.size(12.dp))
            StepStateGlyph.Check -> Icon(TetherIcons.Check, contentDescription = null, tint = ink, modifier = Modifier.size(12.dp))
        }
        Text(view.words, style = style, color = ink, maxLines = 1)
    }
}

/** A phone's sheet is docked edge to edge; a wider window gets a centred card up to 720 dp. */
@Composable
private fun activitySheetCardWidth(): Dp {
    val phone = currentLayoutClass() == TetherLayoutClass.Phone
    val screenWidth = LocalConfiguration.current.screenWidthDp
    return if (phone) 352.dp else minOf(720, screenWidth - 48).coerceAtLeast(0).dp
}

@Composable
private fun ColumnScope.ActivitySheetBody(target: ActivityTarget, flags: ToolRenderFlags) {
    val phone = currentLayoutClass() == TetherLayoutClass.Phone
    CompositionLocalProvider(
        LocalFullWidthCards provides true,
        LocalToolClamp provides if (phone) 320.dp else 480.dp,
    ) {
        // The words are selectable and copyable here, as the card's were in the transcript (the row itself is a button).
        SelectableRow {
            when (target) {
                is ActivityTarget.Tool -> Column(Modifier.fillMaxWidth()) {
                    StepCopyRow(target, flags)
                    ToolBlockView(target.raw, flags)
                }
                is ActivityTarget.Thinking -> Column(Modifier.fillMaxWidth()) {
                    StepCopyRow(target, flags)
                    ThinkingSheetBody(target.block.text.orEmpty())
                }
                is ActivityTarget.Task -> TaskSheetBody(target.task, target.state)
            }
        }
    }
}

/** The thinking text as the collapsed card's body drew it (muted 0.82rem / 1.6 markdown), without its 13rem clamp: the sheet scrolls. */
@Composable
private fun ThinkingSheetBody(text: String) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val blocks = remember(text) { parseMarkdown(text) }
    Box(Modifier.fillMaxWidth().padding(8.dp)) {
        MarkdownBody(blocks, type.chatBody.copy(fontSize = 13.12.sp, lineHeight = 1.6.em), t.muted)
    }
}

/**
 * S1 (step-sheet.tsx:252-258, studio.css:569-574): the copy keys above the card, one polite status for the sheet. The kind's
 * primary then "Copy output" ([copyActionsFor]); nothing is drawn (no gap) when there are none. The same key as the task sheet's.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun StepCopyRow(target: ActivityTarget, flags: ToolRenderFlags) {
    val ctx = LocalStepRowContext.current
    val actions = remember(target, ctx, flags) {
        val view = target.stepView(ctx) ?: return@remember emptyList()
        val raw = when (target) {
            is ActivityTarget.Tool -> target.raw
            is ActivityTarget.Thinking -> com.tether.app.protocol.tree.JsObj.of("kind" to com.tether.app.protocol.tree.JsStr("thinking"), "text" to com.tether.app.protocol.tree.JsStr(target.block.text.orEmpty()))
            is ActivityTarget.Task -> return@remember emptyList()
        }
        copyActionsFor(raw, view, flags.richCodex, flags.richOpencode)
    }
    var announce by remember { androidx.compose.runtime.mutableStateOf("") }
    androidx.compose.foundation.layout.Box(
        Modifier.size(0.dp).semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite; contentDescription = announce }.testTag("step-copy-status"),
    )
    if (actions.isNotEmpty()) {
        androidx.compose.foundation.layout.FlowRow(
            Modifier.fillMaxWidth().padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            actions.forEach { TaskCopyKey(it, tagPrefix = "step-copy") { result -> announce = result } }
        }
    }
}
