package com.tether.app.ui.draft.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.key
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.invisibleToUser
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tether.app.protocol.i18n.tr
import kotlin.math.sign
import kotlin.math.roundToInt
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tether.app.client.DraftSessionOptions
import com.tether.app.ui.components.focusRing
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import com.tether.app.ui.theme.TetherDimens

/** Test tags of the launcher's settings grid (W10d-A spec section 6). */
object LauncherGridTags {
    const val Grid = "launcher-grid"
    const val Workspace = "launcher-cell-workspace"
    const val Isolation = "launcher-cell-isolation"
    const val IsolationState = "launcher-cell-isolation-state"
    const val NamePlaceholder = "launcher-cell-name-placeholder"
    fun glyph(kind: LauncherCellKind) = "launcher-cell-glyph-${kind.name.lowercase()}"
    fun value(kind: LauncherCellKind) = "launcher-cell-value-${kind.name.lowercase()}"
    fun chevron(kind: LauncherCellKind) = "launcher-cell-chevron-${kind.name.lowercase()}"
    const val Mode = "launcher-cell-mode"
    const val Approvals = "launcher-cell-approvals"
    const val Name = "launcher-cell-name"
    const val NameField = "launcher-cell-name-field"
    const val Label = "launcher-cell-label"
}

/** What a grid cell is: a select-opening cell, or the Name text field. */
enum class LauncherCellKind { Workspace, Isolation, Mode, Approvals, Name }

/** One grid cell as the grid decides it (pure; the rows of [launcherGridRows] are lists of these). */
data class LauncherCell(
    val kind: LauncherCellKind,
    val label: String,
    val value: String,
    val description: String,
    val danger: Boolean = false,
    val tag: String,
    /** The trailing state token of the Isolation cell (draft-composer.tsx:517 `.launcher-state`): "ON" / "OFF"; null = none. */
    val state: String? = null,
)

/**
 * Spec section 6: the cells in order: Workspace, Isolation, Mode or Approvals (follows the harness: Claude, Codex and
 * opencode have a Mode select, Reasonix its Approvals, any other harness neither; a handover carries no Approvals so
 * it simply has none), Name. Pure.
 */
fun launcherGridCells(
    options: DraftSessionOptions,
    workspacePath: String,
    isolationLabel: String,
    name: String,
    showIsolation: Boolean = true,
    showName: Boolean = true,
    nameLabel: String = com.tether.app.client.Handover.NAME_FIELD_LABEL,
    /** Whether isolation (a worktree) is on; null draws no ON/OFF token (the web draws it on every non-handover launcher). */
    isolationOn: Boolean? = null,
): List<LauncherCell> = buildList {
    add(LauncherCell(LauncherCellKind.Workspace, tr("Workspace"), workspacePath, tr("Workspace, {path}", "path" to workspacePath), tag = LauncherGridTags.Workspace))
    if (showIsolation) add(LauncherCell(LauncherCellKind.Isolation, tr("Isolation"), isolationLabel, tr("Isolation, {isolation}", "isolation" to isolationLabel), tag = LauncherGridTags.Isolation, state = isolationOn?.let { if (it) "ON" else "OFF" }))
    options.mode?.let { m ->
        val word = m.current?.label ?: m.label
        add(LauncherCell(LauncherCellKind.Mode, tr("Mode"), word, "${options.modeAriaLabel}, $word", danger = options.modeDanger, tag = LauncherGridTags.Mode))
    }
    options.approvals?.let { a ->
        add(LauncherCell(LauncherCellKind.Approvals, tr("Approvals"), a.word, "${a.ariaLabel}, ${a.word}", danger = a.danger, tag = LauncherGridTags.Approvals))
    }
    if (showName) add(LauncherCell(LauncherCellKind.Name, nameLabel, name, tr("Session name"), tag = LauncherGridTags.Name))
}

/**
 * The Name cell's wiring when the sheet hosts the field (W34 pins): the label is merged into the field's own node, the helper line
 * is the field's description and a block of its own under the field, a pending request disables it, and the IME key is Next (to the
 * message box) or Done (handover). The defaults are the plain launcher cell of P4.
 */
data class LauncherNameSpec(
    val label: String = com.tether.app.client.Handover.NAME_FIELD_LABEL,
    val hint: String? = null,
    val enabled: Boolean = true,
    val imeDone: Boolean = false,
    val merged: Boolean = false,
    val rowTag: String = LauncherGridTags.Name,
    val fieldTag: String = LauncherGridTags.NameField,
    val hintTag: String = "launcher-cell-name-hint",
    val onNext: () -> Unit = {},
    val maxChars: Int = Int.MAX_VALUE,
    val placeholder: String = com.tether.app.client.Handover.NAME_PLACEHOLDER,
)

/** Cells flow [columns]-up; an odd last cell takes the whole last row (it "spans"). */
fun launcherGridRows(cells: List<LauncherCell>, columns: Int = 2): List<List<LauncherCell>> = cells.chunked(columns.coerceAtLeast(1))

/**
 * [launcherGridRows] as one layout: each row's cells share its width as a `Row` shares equal weights (an odd last cell takes
 * the row) and are as tall as the row's tallest (`IntrinsicSize.Min`).
 */
@Composable
private fun CellRows(columns: Int, gap: Dp, content: @Composable () -> Unit) {
    Layout(content, Modifier.fillMaxWidth()) { measurables, constraints ->
        val space = gap.roundToPx()
        var y = 0
        val placed = measurables.chunked(columns).map { row ->
            val room = (constraints.maxWidth - space * (row.size - 1)).coerceAtLeast(0)
            val unit = room.toFloat() / row.size
            var rest = room - unit.roundToInt() * row.size
            val widths = row.map { val px = rest.sign; rest -= px; (unit.roundToInt() + px).coerceAtLeast(0) }
            val height = row.indices.maxOf { row[it].minIntrinsicHeight(widths[it]) }
            val cells = row.mapIndexed { n, cell -> cell.measure(Constraints.fixed(widths[n], height)) }
            (y to cells).also { y += height + space }
        }
        layout(constraints.maxWidth, (y - space).coerceAtLeast(0)) {
            for ((top, row) in placed) {
                var x = 0
                for (cell in row) { cell.placeRelative(x, top); x += cell.width + space }
            }
        }
    }
}

/**
 * W10d-A spec section 6: the 2 x 2 settings grid (4 columns on a tablet). A cell is min 60dp, padding 10/12, radius md;
 * the whole cell is the 44dp+ target and opens the existing select through [onOpen]; Name is the field itself.
 * [autoChip] sits in the Mode cell under the value; [worktreeDetails] is the full-width panel under the grid.
 */
@Composable
fun LauncherSettingsGrid(
    options: DraftSessionOptions,
    workspacePath: String,
    isolationLabel: String,
    name: String,
    onName: (String) -> Unit,
    onOpen: (LauncherCellKind) -> Unit,
    modifier: Modifier = Modifier,
    columns: Int = 2,
    autoChip: (@Composable () -> Unit)? = null,
    /** Spec section 6 (the sheet passes true): the chip sits beside the Mode value when the cell is wide enough and wraps under it when narrow. False: always under (the P4 grid). */
    chipInline: Boolean = false,
    worktreeDetails: (@Composable () -> Unit)? = null,
    /** False in a handover: no Isolation cell (the sheet says "works in this folder" instead). */
    showIsolation: Boolean = true,
    /** False below protocol 151: no Name cell. */
    showName: Boolean = true,
    /** Test tag per select cell (the sheet keeps the tags its older tests pin); absent = the cell's own. */
    tags: Map<LauncherCellKind, String> = emptyMap(),
    nameSpec: LauncherNameSpec = LauncherNameSpec(),
    /** The Isolation cell's ON/OFF token (null = none). */
    isolationOn: Boolean? = null,
    /**
     * Hosts a select cell: gets the cell's kind and the cell itself (a function of its click), so the sheet can wrap it in the
     * existing select, whose popup opens from this cell. Null: the cell just calls [onOpen].
     */
    cellHost: (@Composable (kind: LauncherCellKind, cell: @Composable (onClick: () -> Unit) -> Unit) -> Unit)? = null,
) {
    val cells = launcherGridCells(options, workspacePath, isolationLabel, name, showIsolation, showName, nameSpec.label, isolationOn)
    Column(modifier.fillMaxWidth().testTag(LauncherGridTags.Grid), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // All cells are siblings, so a change of [columns] only moves them: the keyboard changes it on a wide window while
        // the Name field is focused, and a cell rebuilt in another row would drop the focus (and the keyboard with it).
        CellRows(columns.coerceAtLeast(1), 8.dp) {
            for (cell in cells) {
                key(cell.kind) {
                    Box {
                        when (cell.kind) {
                            LauncherCellKind.Name -> NameCell(cell, name, onName, nameSpec)
                            else -> {
                                val drawn = cell.copy(tag = tags[cell.kind] ?: cell.tag)
                                val body: @Composable (() -> Unit) -> Unit = { click ->
                                    SelectCell(drawn, onClick = click, below = if (cell.kind == LauncherCellKind.Mode) autoChip else null, inline = chipInline)
                                }
                                if (cellHost != null) cellHost(cell.kind) { click -> body(click) } else body { onOpen(cell.kind) }
                            }
                        }
                    }
                }
            }
        }
        worktreeDetails?.invoke()
    }
}

@Composable
private fun CellLabel(text: String) {
    val sink = LocalLabelStyleSink.current
    Text(
        text.uppercase(),
        style = launcherLabelStyle(),
        onTextLayout = { sink?.invoke("grid", it.layoutInput.style) },
        maxLines = 1,
        overflow = TextOverflow.Clip,
        modifier = Modifier.clearAndSetSemantics { testTag = LauncherGridTags.Label },
    )
}

@Composable
private fun CellFrame(modifier: Modifier, content: @Composable () -> Unit) {
    val t = LocalTetherTokens.current
    val shape = RoundedCornerShape(t.css.rMd)
    Box(
        modifier
            .fillMaxSize()
            .defaultMinSize(minHeight = 60.dp)
            .clip(shape)
            .background(t.graphite)
            .border(1.dp, t.line, shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.TopStart,
    ) { content() }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun SelectCell(cell: LauncherCell, onClick: () -> Unit, below: (@Composable () -> Unit)?, inline: Boolean = false) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val focused by source.collectIsFocusedAsState()
    val mono = cell.kind == LauncherCellKind.Workspace
    CellFrame(
        Modifier
            .defaultMinSize(minHeight = TetherDimens.touchTargetDp)
            // `.launcher-cell:focus-within`: 2dp accent outline, 2dp offset, on the cell's `--r-md` corner (launcher-frame.css:87-95).
            .focusRing(focused, RoundedCornerShape(t.css.rMd), t.accent)
            .background(if (pressed) t.pressShade else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = cell.description }
            .testTag(cell.tag),
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            CellLabel(cell.label)
            val compact = inline && below != null
            val valueRow: @Composable () -> Unit = {
                // `.launcher-cell .draft-chip` (app/launcher-frame.css:75,110-127): the glyph, the value at 600 in --ink-strong (Mode --danger),
                // the chevron at the cell's end (`svg:last-child { margin-left: auto }`), then the `.launcher-state` token.
                val ink = if (cell.danger) t.danger else t.css.inkStrong
                val glyph = when (cell.kind) { LauncherCellKind.Workspace -> TetherIcons.Folder; LauncherCellKind.Isolation -> TetherIcons.Split; else -> null }
                Row(Modifier.then(if (compact) Modifier else Modifier.fillMaxWidth()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (glyph != null) Icon(glyph, contentDescription = null, tint = ink, modifier = Modifier.size(16.dp).testTag(LauncherGridTags.glyph(cell.kind)))
                    Text(
                        cell.value,
                        color = ink,
                        // Honest-Mono: only the path is mono (web C6); the path ellipsizes at its start, everything else wraps.
                        style = (if (mono) type.body.copy(fontFamily = type.mono) else type.body).copy(fontSize = 14.sp, fontWeight = androidx.compose.ui.text.font.FontWeight(600)),
                        maxLines = if (mono) 1 else Int.MAX_VALUE,
                        overflow = if (mono) TextOverflow.StartEllipsis else TextOverflow.Clip,
                        modifier = (if (compact) Modifier.weight(1f, fill = false) else Modifier.weight(1f)).semantics { invisibleToUser() }.testTag(LauncherGridTags.value(cell.kind)),
                    )
                    Icon(TetherIcons.ChevronDown, contentDescription = null, tint = ink, modifier = Modifier.size(16.dp).testTag(LauncherGridTags.chevron(cell.kind)))
                    if (cell.state != null) {
                        // `.launcher-state` (launcher-frame.css:134-136): mono 0.6875rem / 600, tracked .05em, --ink-muted; ON is --run with a leading dot.
                        val on = cell.state == "ON"
                        Text(
                            if (on) "● " + tr("ON") else tr("OFF"),
                            color = if (on) t.css.run else t.css.inkMuted,
                            style = type.body.copy(fontFamily = type.mono, fontSize = 11.sp, fontWeight = androidx.compose.ui.text.font.FontWeight(600), letterSpacing = 0.05.em),
                            modifier = Modifier.testTag(LauncherGridTags.IsolationState),
                        )
                    }
                }
            }
            if (inline && below != null) {
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) { valueRow(); below() }
            } else {
                valueRow()
                below?.invoke()
            }
        }
    }
}

@Composable
private fun NameCell(cell: LauncherCell, value: String, onValue: (String) -> Unit, spec: LauncherNameSpec) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val focus = remember { FocusRequester() }
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val shape = RoundedCornerShape(t.css.rMd)
    CellFrame(
        Modifier
            // First: focusing the field reveals the whole cell and its ring, and again when the keyboard opens after it.
            .ringRoom()
            .defaultMinSize(minHeight = TetherDimens.touchTargetDp)
            // The Name cell is a focusable like every other cell: the same 2dp accent ring, 2dp off (the field's own focus).
            .focusRing(focused, shape, t.accent)
            // The spare space of the cell focuses the field (no click semantics: the field is the control).
            .pointerInput(spec.enabled) { if (spec.enabled) detectTapGestures { focus.requestFocus() } }
            .testTag(spec.rowTag),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            CellLabel(cell.label)
            Box(Modifier.fillMaxWidth()) {
                if (value.isEmpty()) {
                    Text(spec.placeholder, color = t.faint, style = type.body.copy(fontSize = 16.sp), modifier = Modifier.semantics { invisibleToUser() }.testTag(LauncherGridTags.NamePlaceholder))
                }
                BasicTextField(
                    value = value,
                    onValueChange = { next -> onValue(next.filter { it != '\n' }.take(spec.maxChars)) },
                    enabled = spec.enabled,
                    singleLine = true,
                    textStyle = type.body.copy(fontSize = 16.sp, color = t.white),
                    cursorBrush = SolidColor(t.accent),
                    keyboardOptions = KeyboardOptions(
                        capitalization = if (spec.merged) KeyboardCapitalization.None else KeyboardCapitalization.Sentences,
                        autoCorrectEnabled = spec.merged.not(),
                        imeAction = if (spec.imeDone || !spec.merged) ImeAction.Done else ImeAction.Next,
                    ),
                    keyboardActions = KeyboardActions(onNext = { spec.onNext() }, onDone = { }),
                    interactionSource = source,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focus)
                        .semantics {
                            if (spec.merged) {
                                // W34: the field's name is its label, the helper is its description (aria-describedby); no description masks the value.
                                text = AnnotatedString(spec.label)
                                if (spec.hint != null) stateDescription = spec.hint
                            } else {
                                contentDescription = cell.description
                            }
                        }
                        .testTag(spec.fieldTag),
                )
            }
            if (spec.hint != null) {
                SelectionContainer {
                    Text(
                        spec.hint,
                        color = t.muted,
                        style = type.ui.let { type.body.copy(fontFamily = it, fontSize = 12.sp, lineHeight = 1.4.em) },
                        modifier = Modifier.fillMaxWidth().testTag(spec.hintTag),
                    )
                }
            }
        }
    }
}
