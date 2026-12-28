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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tether.app.protocol.helpers.BackgroundWorkGlyph
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.tree.JsObj
import com.tether.app.ui.components.CssBorder
import com.tether.app.ui.components.cssSurface
import com.tether.app.ui.components.maxWidthFraction
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.text.LocalCopyNotices
import com.tether.app.ui.text.codeDirection
import com.tether.app.ui.text.codeText
import com.tether.app.ui.text.copyExact
import com.tether.app.ui.text.proseText
import com.tether.app.ui.theme.CssShadow
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import kotlinx.coroutines.delay

/*
 * L5b: the finished background-task row (step-row.tsx:84-128, studio.css:524-546, 600-602) and the task sheet's body
 * (tool-card.tsx:160-214, step-sheet.tsx:129-167, studio.css:569-574, 603-613). The model is TaskRowModel.kt; the sheet frame
 * is ActivitySheet.kt on the design system's [com.tether.app.ui.components.SheetHeader.Step].
 */

internal fun BackgroundWorkGlyph.icon(): ImageVector = when (this) {
    BackgroundWorkGlyph.Terminal -> TetherIcons.Terminal
    BackgroundWorkGlyph.Bot -> TetherIcons.Bot
    BackgroundWorkGlyph.Activity -> TetherIcons.Activity
}

internal fun TaskStateGlyph.icon(): ImageVector = when (this) {
    TaskStateGlyph.Check -> TetherIcons.Check
    TaskStateGlyph.AlertTriangle -> TetherIcons.TriangleAlert
    TaskStateGlyph.CircleStop -> TetherIcons.CircleStop
    TaskStateGlyph.OctagonX -> TetherIcons.OctagonX
}

/** The sheet key of a task row (step-row.tsx:111 registerRef `task:<id>`). */
internal fun taskSheetKey(taskId: String): String = TASK_SHEET_PREFIX + taskId

/** studio.css:600-602: completed faint, failed danger, stopped / killed muted (the glyph and the word). */
@Composable
internal fun taskStateInk(status: String): Color {
    val t = LocalTetherTokens.current
    return when (status) {
        "failed" -> t.danger
        "stopped", "killed" -> t.muted
        else -> t.faint
    }
}

private val TaskGlyph = StepGlyphSize
private val TaskGap = StepGap
private val TaskRowStart = StepRowStart
private val TaskRowFloor = StepRowFloor

/**
 * One finished task: [kind glyph 14] 8 [verb] 8 [arg + meta] 8 [state glyph 12 + word]. One button the width of its lane,
 * padded 33 / 12 (the web's `.step-row`), at least 48 dp tall; the items wrap when the line is full (a larger font), as an
 * activity row does (deliberate: the web row truncates at any zoom). Pressed `--tint-sm`; its sheet open: `--violet-wash`
 * and ink words. One accessible node: "<verb> <arg> <meta>, <status>", a button, "Show details".
 */
@Composable
internal fun TaskRow(model: TaskRowModel, modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val opener = LocalActivityOpener.current
    val key = taskSheetKey(model.taskId)
    val expanded = opener?.openKeyOf?.invoke() == key
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val focus = remember { FocusRequester() }
    val returns = opener?.returnKey == key
    LaunchedEffect(returns) { if (returns) runCatching { focus.requestFocus() } }
    val words = if (expanded) t.ink else t.muted
    val stateInk = taskStateInk(model.status)
    val argStyle = if (model.prose) {
        TextStyle(fontFamily = type.ui, fontSize = 13.sp, fontWeight = FontWeight(500), lineHeight = 1.25.em)
    } else {
        TextStyle(fontFamily = type.mono, fontSize = 12.sp, fontWeight = FontWeight(450), lineHeight = 1.25.em, textDirection = codeDirection)
    }
    // The inline-or-wrap rule (T2): the argument's slot keeps room for the meta, its 8 dp gap and an ellipsis, else the state wraps
    // (a clipped duration would read as a wrong value).
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val argRoom = remember(model.meta, argStyle, density) {
        if (model.meta.isEmpty()) 0 else {
            fun w(text: String) = measurer.measure(text, argStyle, softWrap = false, maxLines = 1, density = density).size.width
            w("…") + w(model.meta) + with(density) { TaskGap.roundToPx() }
        }
    }
    val policy = remember(argRoom) { activityRowPolicyOf(argRoom) }
    val description = model.description
    Box(modifier.fillMaxWidth()) {
        Layout(
            content = {
                Icon(model.glyph.icon(), contentDescription = null, tint = t.faint, modifier = Modifier.layoutId("glyph").size(TaskGlyph).testTag("task-row-glyph"))
                Text(
                    model.verb,
                    style = TextStyle(fontFamily = type.ui, fontSize = 13.sp, fontWeight = FontWeight(600), lineHeight = 1.25.em),
                    color = words,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                    modifier = Modifier.layoutId("verb").testTag("task-row-verb"),
                )
                Row(Modifier.layoutId("arg"), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (model.prose) proseText(model.arg) else codeText(model.arg),
                        style = argStyle,
                        color = words,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false).testTag("task-row-arg"),
                    )
                    if (model.meta.isNotEmpty()) {
                        Text(
                            model.meta,
                            style = argStyle,
                            color = t.faint,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(start = TaskGap).testTag("task-row-meta"),
                        )
                    }
                }
                Row(Modifier.layoutId("state"), verticalAlignment = Alignment.CenterVertically) {
                    Icon(model.stateGlyph.icon(), contentDescription = null, tint = stateInk, modifier = Modifier.size(12.dp).testTag("task-state-${model.status}"))
                    Text(
                        model.status,
                        style = TextStyle(fontFamily = type.ui, fontSize = 11.52.sp, fontWeight = FontWeight(600), lineHeight = 1.em),
                        color = stateInk,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(start = 4.8.dp).testTag("task-row-status"),
                    )
                }
            },
            modifier = Modifier
                .maxWidthFraction(cardFraction(false))
                .fillMaxWidth()
                .testTag("task-row")
                .focusRequester(focus)
                .clickable(interaction, indication = null, role = Role.Button, onClickLabel = tr("Show details")) { opener?.onOpen?.invoke(key) }
                .clearAndSetSemantics { contentDescription = description; stateDescription = if (expanded) tr("Expanded") else tr("Collapsed") }
                .heightIn(min = TaskRowFloor)
                .cssSurface(
                    RoundedCornerShape(t.radiusSm),
                    when {
                        pressed -> t.tintSm
                        expanded -> t.violetWash
                        else -> Color.Transparent
                    },
                    shadows = if (focused) listOf(CssShadow(true, 0.dp, 0.dp, 0.dp, 2.dp, t.violet)) else emptyList(),
                )
                .padding(start = TaskRowStart, end = 12.dp),
            measurePolicy = policy,
        )
    }
}

// ---- the sheet's body ----

/** The meta line under the title: the state glyph and `"<status> · <ran for>"` (step-sheet.tsx:236-243). */
@Composable
internal fun TaskSheetMeta(model: TaskRowModel) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val ink = if (model.status == "failed") t.danger else t.muted
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.testTag("task-sheet-meta")) {
        Icon(model.stateGlyph.icon(), contentDescription = null, tint = ink, modifier = Modifier.size(12.dp))
        Text(
            if (model.meta.isNotEmpty()) "${model.status} · ${model.meta}" else model.status,
            style = TextStyle(fontFamily = type.ui, fontSize = 12.sp, fontWeight = FontWeight(550), lineHeight = 1.2.em),
            color = ink,
            maxLines = 1,
            modifier = Modifier.padding(start = 4.8.dp).testTag("task-sheet-status"),
        )
    }
}

/** The task sheet's body: the Copy keys, the facts, Summary and Output file (or the empty line). */
@Composable
internal fun TaskSheetBody(task: JsObj, state: JsObj) {
    // The sheet's body sits in a SelectionContainer (a box: its children are drawn on top of each other), so the status
    // node, the keys and the detail are ONE column, or the detail would cover the first Copy key and take its touches.
    Column(Modifier.fillMaxWidth()) { TaskSheetBodyColumn(task, state) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TaskSheetBodyColumn(task: JsObj, state: JsObj) {
    var announce by remember { mutableStateOf("") }
    // step-sheet.tsx:205 focuses the body on open, never a Copy key. Nothing here takes focus when the sheet opens (a forced
    // focus makes the first Back press clear it instead of closing the sheet), and the Close key is the first stop of a keyboard.
    // The polite announcement of a copy (the web's visually-hidden `role=status` region, step-sheet.tsx:270: out of flow, so 0dp here; ta-attb).
    Box(Modifier.size(0.dp).semantics { liveRegion = LiveRegionMode.Polite; contentDescription = announce }.testTag("task-copy-status"))
    val actions = remember(task) { taskCopyActions(task) }
    if (actions.isNotEmpty()) {
        FlowRow(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            actions.forEach { TaskCopyKey(it) { announce = it } }
        }
    }
    TaskDetail(task, state)
}

private enum class CopyPhase { Idle, Copied, Failed }

/** `.step-sheet-action` + CopyButton (step-sheet.tsx:142-167): Copy, then Check for 1.5 s; "Copy failed" for 2 s. */
@Composable
internal fun TaskCopyKey(action: StepCopyAction, tagPrefix: String = "task-copy", onResult: (String) -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val context = LocalContext.current
    val notices = LocalCopyNotices.current
    val copier = LocalMessageCopier.current ?: remember(context, notices) { MessageCopier { s -> copyExact(context, s, notices, raw = s, label = "task") } }
    var phase by remember { mutableStateOf(CopyPhase.Idle) }
    var press by remember { mutableIntStateOf(0) }
    LaunchedEffect(press) {
        if (press == 0) return@LaunchedEffect
        delay(if (phase == CopyPhase.Failed) MESSAGE_COPY_FAILED_MS else MESSAGE_COPIED_MS)
        phase = CopyPhase.Idle
    }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val label = if (phase == CopyPhase.Failed) tr("Copy failed") else action.label
    Row(
        Modifier
            .testTag("$tagPrefix-${action.noun}")
            .clickable(interaction, indication = null, role = Role.Button) {
                val ok = copier.copy(action.text)
                phase = if (ok) CopyPhase.Copied else CopyPhase.Failed
                press++
                onResult(if (ok) action.done else tr("Copy failed"))
            }
            .clearAndSetSemantics { contentDescription = label }
            .heightIn(min = TaskRowFloor)
            .cssSurface(
                RoundedCornerShape(t.radiusSm),
                if (pressed) t.tintSm else Color.Transparent,
                CssBorder(1.dp, t.line),
                shadows = if (focused) listOf(CssShadow(false, 0.dp, 0.dp, 0.dp, 2.dp, t.graphite), CssShadow(false, 0.dp, 0.dp, 0.dp, 4.dp, t.violet)) else emptyList(),
            )
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            if (phase == CopyPhase.Copied) TetherIcons.Check else TetherIcons.Copy,
            contentDescription = null,
            tint = t.muted,
            modifier = Modifier.size(14.dp).testTag(if (phase == CopyPhase.Copied) "$tagPrefix-check" else "$tagPrefix-glyph"),
        )
        Text(label, style = TextStyle(fontFamily = type.ui, fontSize = 12.sp, fontWeight = FontWeight(600), lineHeight = 1.em), color = t.muted, maxLines = 1, softWrap = false)
    }
}

/** tool-card.tsx:174-214: the facts, the summary, the output file, or the empty line. */
@Composable
internal fun TaskDetail(task: JsObj, state: JsObj) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val facts = remember(task, state) { taskFacts(task, state) }
    val summary = (task["summary"] as? com.tether.app.protocol.tree.JsStr)?.value.orEmpty()
    val outputFile = (task["outputFile"] as? com.tether.app.protocol.tree.JsStr)?.value.orEmpty()
    val model = remember(task, state) { taskRowView(task, state, residue = false) }
    Column(Modifier.fillMaxWidth().testTag("task-detail")) {
        TaskFactGrid(facts, model)
        if (summary.isNotEmpty()) {
            TaskSection(tr("Summary")) {
                Text(
                    proseText(summary),
                    style = TextStyle(fontFamily = type.ui, fontSize = 14.sp, fontWeight = FontWeight(500), lineHeight = 1.55.em),
                    color = t.ink,
                    modifier = Modifier.testTag("task-summary"),
                )
            }
        }
        if (outputFile.isNotEmpty()) {
            Box(Modifier.padding(top = if (summary.isNotEmpty()) 16.dp else 0.dp))
            TaskSection(tr("Output file")) { TaskPath(outputFile) }
        }
        if (summary.isEmpty() && outputFile.isEmpty()) {
            Text(
                tr("No summary or output file was reported for this task."),
                style = TextStyle(fontFamily = type.ui, fontSize = 13.sp, fontWeight = FontWeight(500), lineHeight = 1.4.em),
                color = t.muted,
                modifier = Modifier.testTag("task-empty"),
            )
        }
    }
}

@Composable
private fun TaskSection(heading: String, content: @Composable () -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Column {
        Text(
            heading,
            style = TextStyle(fontFamily = type.ui, fontSize = 12.sp, fontWeight = FontWeight(600), lineHeight = 1.2.em),
            color = t.muted,
            modifier = Modifier.padding(bottom = 6.dp).semantics { heading() },
        )
        content()
    }
}

/** The output file: ONE link when it is an absolute path and the host opens files, else plain text (tool-card.tsx:205). */
@Composable
private fun TaskPath(path: String) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val opener = LocalWorkspaceFileOpener.current
    val style = TextStyle(fontFamily = type.mono, fontSize = 13.sp, fontWeight = FontWeight(450), lineHeight = 1.5.em, textDirection = codeDirection)
    val text = codeText(path, breakAnywhere = true)
    if (!path.startsWith("/") || opener == null) {
        Text(text, style = style, color = t.ink, modifier = Modifier.testTag("task-path"))
        return
    }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val underline = if (pressed) t.ink else t.faint
    Text(
        text,
        style = style,
        color = t.ink,
        onTextLayout = { layout = it },
        modifier = Modifier
            .testTag("task-path")
            .clickable(interaction, indication = null, role = Role.Button, onClickLabel = tr("Open file")) { opener.open(path) }
            .cssSurface(RoundedCornerShape(2.dp), if (pressed) t.tintMd else Color.Transparent)
            .drawBehind {
                val l = layout ?: return@drawBehind
                for (i in 0 until l.lineCount) {
                    val y = l.getLineBaseline(i) + 3.dp.toPx()
                    drawLine(underline, Offset(l.getLineLeft(i), y), Offset(l.getLineRight(i), y), strokeWidth = 1.dp.toPx())
                }
            },
    )
}

/** `.step-task-facts` (studio.css:603-609): labels max-content, values fill, 6 dp between rows, 16 dp between columns, 16 dp below. */
@Composable
private fun TaskFactGrid(facts: List<TaskFact>, model: TaskRowModel) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val labelStyle = TextStyle(fontFamily = type.ui, fontSize = 12.sp, fontWeight = FontWeight(600), lineHeight = 1.55.em)
    val valueStyle = TextStyle(fontFamily = type.ui, fontSize = 13.sp, fontWeight = FontWeight(500), lineHeight = 1.4.em)
    val codeStyle = TextStyle(fontFamily = type.mono, fontSize = 12.sp, fontWeight = FontWeight(450), lineHeight = 1.4.em, textDirection = codeDirection)
    Layout(
        content = {
            facts.forEach { fact ->
                Text(fact.label, style = labelStyle, color = t.muted, modifier = Modifier.layoutId("label").testTag("task-fact-label"))
                Row(Modifier.layoutId("value"), verticalAlignment = Alignment.CenterVertically) {
                    val ink = if (fact.kind == TaskFactKind.Status && model.status == "failed") t.danger else t.ink
                    if (fact.kind == TaskFactKind.Status) {
                        Icon(model.stateGlyph.icon(), contentDescription = null, tint = ink, modifier = Modifier.size(12.dp).padding(end = 0.dp))
                        Box(Modifier.width(4.8.dp))
                    }
                    Text(
                        if (fact.kind == TaskFactKind.Code) codeText(fact.value, breakAnywhere = true) else proseText(fact.value),
                        style = if (fact.kind == TaskFactKind.Code) codeStyle else valueStyle,
                        color = ink,
                        modifier = Modifier.testTag("task-fact-value"),
                    )
                }
            }
        },
        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp).testTag("task-facts"),
    ) { measurables, constraints ->
        val labels = measurables.filter { it.layoutId == "label" }
        val values = measurables.filter { it.layoutId == "value" }
        val colGap = 16.dp.roundToPx()
        val rowGap = 6.dp.roundToPx()
        val loose = Constraints(maxWidth = constraints.maxWidth)
        val labelW = labels.maxOfOrNull { it.maxIntrinsicWidth(Constraints.Infinity) }?.coerceAtMost(constraints.maxWidth) ?: 0
        val valueW = (constraints.maxWidth - labelW - colGap).coerceAtLeast(0)
        val lp = labels.map { it.measure(loose.copy(maxWidth = labelW)) }
        val vp = values.map { it.measure(Constraints(maxWidth = valueW)) }
        val heights = lp.indices.map { maxOf(lp[it].height, vp[it].height) }
        val total = heights.sum() + rowGap * (heights.size - 1).coerceAtLeast(0)
        layout(constraints.maxWidth, total) {
            var y = 0
            lp.indices.forEach { i ->
                lp[i].placeRelative(0, y)
                vp[i].placeRelative(labelW + colGap, y + (heights[i] - vp[i].height) / 2)
                y += heights[i] + rowGap
            }
        }
    }
}
