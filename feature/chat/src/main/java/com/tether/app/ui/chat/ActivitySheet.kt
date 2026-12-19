package com.tether.app.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.tether.app.ui.components.SheetHeader
import com.tether.app.ui.components.SpinningIcon
import com.tether.app.ui.icons.TetherIcons
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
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
    val head = remember(target) { stepHeadOf(target) }
    TetherSheet(
        onDismiss = onDismiss,
        title = head.verb,
        header = SheetHeader.Step,
        stepArg = head.arg,
        paneName = head.pane,
        stepMeta = { StepSheetMeta(target) },
    ) {
        ActivitySheetBody(target, flags)
    }
}

/** The sheet's surface drawn in place (no window): what the boards shoot, since a Dialog is not in a node capture. */
@Composable
internal fun ActivitySheetSurface(target: ActivityTarget, flags: ToolRenderFlags, modifier: Modifier = Modifier, docked: Boolean = currentLayoutClass() == TetherLayoutClass.Phone) {
    val head = remember(target) { stepHeadOf(target) }
    TetherSheetSurface(
        title = head.verb,
        modifier = modifier,
        docked = docked,
        onClose = {},
        header = SheetHeader.Step,
        stepArg = head.arg,
        paneName = head.pane,
        stepMeta = { StepSheetMeta(target) },
    ) {
        ActivitySheetBody(target, flags)
    }
}

/** The title row of the step header: the verb and the (mono) argument after it. */
internal class StepHead(val verb: String, val arg: String, val pane: String = verb)

internal fun stepHeadOf(target: ActivityTarget): StepHead = when (target) {
    is ActivityTarget.Task -> taskRowView(target.task, target.state, residue = false).let { StepHead(it.verb, it.arg, pane = "${it.verb} ${com.tether.app.ui.text.SafeText.code(it.arg)}") } // the sheet reads no residue line (step-sheet.tsx:190)
    // step-row-model.ts:355-363: "Thinking" while it streams, else "Thought", and the thinking line as the argument.
    is ActivityTarget.Thinking -> StepHead(if (target.block.done == false) "Thinking" else "Thought", thinkingLine(target.block.text.orEmpty()))
    is ActivityTarget.Tool -> {
        val model = target.rowModel()
        // The generic kind is titled by the tool's name (ta-ktlw), so its argument is what follows that name.
        val arg = if (model.verb == ActivityGenericVerb) model.arg.removePrefix(activityArgText(target.raw.toolName())).trim() else model.arg
        StepHead(activitySheetTitle(target), arg)
    }
}

/** The meta line (step-sheet.tsx:236-243): a tool's name and `·` (never a task's), the state glyph and its word. */
@Composable
private fun StepSheetMeta(target: ActivityTarget) {
    if (target is ActivityTarget.Task) {
        TaskSheetMeta(taskRowView(target.task, target.state, residue = false))
        return
    }
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val model = remember(target) { target.rowModel() }
    val name = (target as? ActivityTarget.Tool)?.raw?.toolName()?.let(::activityArgText)?.takeIf { it.isNotEmpty() } ?: model.verb
    val ink = when (model.state) {
        ToolState.Running -> t.running
        ToolState.Error -> t.danger
        else -> t.muted
    }
    val words = if (model.state == ToolState.Done) "done" else model.words
    val style = TextStyle(fontFamily = type.ui, fontSize = 12.sp, fontWeight = FontWeight(550), lineHeight = 1.2.em)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.8.dp), modifier = Modifier.testTag("sheet-meta")) {
        Text(com.tether.app.ui.text.SafeText.line(name), style = style, color = t.muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        Text("·", style = style, color = t.muted)
        when (model.state) {
            ToolState.Running -> SpinningIcon(TetherIcons.Loader, tint = ink, size = 12.dp)
            ToolState.Error -> Icon(TetherIcons.TriangleAlert, contentDescription = null, tint = ink, modifier = Modifier.size(12.dp))
            ToolState.Interrupted -> Icon(TetherIcons.CircleStop, contentDescription = null, tint = ink, modifier = Modifier.size(12.dp))
            ToolState.Done -> Icon(TetherIcons.Check, contentDescription = null, tint = ink, modifier = Modifier.size(12.dp))
        }
        Text(words, style = style, color = ink, maxLines = 1)
    }
}

/**
 * ta-ktlw: the sheet's title names the action. The row's verb for a built-in kind (Shell, Read, Edit, Search, Thinking,
 * MCP ...); for the generic kind, whose verb is only "Tool", the tool's display name (the row argument's first token).
 * The ROW keeps its verb. The name is the tool's own word, so it is drawn by the one-line code rule (a bidi or control
 * character in it is a token, never raw: the title is a plain string).
 */
internal fun activitySheetTitle(target: ActivityTarget): String {
    val model = target.rowModel()
    if (target !is ActivityTarget.Tool || model.verb != ActivityGenericVerb) return model.verb
    return activityArgText(target.raw.toolName()).let { if (it.isEmpty()) model.verb else com.tether.app.ui.text.SafeText.line(it) }
}

private fun ActivityTarget.rowModel(): ActivityRowModel = when (this) {
    is ActivityTarget.Tool -> activityRowModel(raw)
    is ActivityTarget.Thinking -> thinkingRowModel(block)
    // Not an activity row: the task's own model draws it (TaskRows.kt); these are only the title the sheet shows.
    is ActivityTarget.Task -> taskRowView(task, state, residue = false).let { ActivityRowModel(it.verb, ActivityGlyph.Wrench, it.arg, ToolState.Done) }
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
                is ActivityTarget.Tool -> ToolBlockView(target.raw, flags)
                is ActivityTarget.Thinking -> ThinkingSheetBody(target.block.text.orEmpty())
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
