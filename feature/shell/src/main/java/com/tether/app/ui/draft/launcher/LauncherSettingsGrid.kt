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
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
)

/**
 * Spec section 6: the cells in order: Workspace, Isolation, Mode or Approvals (follows the harness: Claude, Codex and
 * opencode have a Mode select, Reasonix its Approvals, any other harness neither; a handover carries no Approvals so
 * it simply has none), Name. Pure.
 */
fun launcherGridCells(options: DraftSessionOptions, workspacePath: String, isolationLabel: String, name: String): List<LauncherCell> = buildList {
    add(LauncherCell(LauncherCellKind.Workspace, "Workspace", workspacePath, "Workspace, $workspacePath", tag = LauncherGridTags.Workspace))
    add(LauncherCell(LauncherCellKind.Isolation, "Isolation", isolationLabel, "Isolation, $isolationLabel", tag = LauncherGridTags.Isolation))
    options.mode?.let { m ->
        val word = m.current?.label ?: m.label
        add(LauncherCell(LauncherCellKind.Mode, "Mode", word, "${options.modeAriaLabel}, $word", danger = options.modeDanger, tag = LauncherGridTags.Mode))
    }
    options.approvals?.let { a ->
        add(LauncherCell(LauncherCellKind.Approvals, "Approvals", a.word, "${a.ariaLabel}, ${a.word}", danger = a.danger, tag = LauncherGridTags.Approvals))
    }
    add(LauncherCell(LauncherCellKind.Name, "Name", name, "Session name", tag = LauncherGridTags.Name))
}

/** Cells flow [columns]-up; an odd last cell takes the whole last row (it "spans"). */
fun launcherGridRows(cells: List<LauncherCell>, columns: Int = 2): List<List<LauncherCell>> = cells.chunked(columns.coerceAtLeast(1))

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
    worktreeDetails: (@Composable () -> Unit)? = null,
) {
    val cells = launcherGridCells(options, workspacePath, isolationLabel, name)
    Column(modifier.fillMaxWidth().testTag(LauncherGridTags.Grid), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in launcherGridRows(cells, columns)) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (cell in row) {
                    when (cell.kind) {
                        LauncherCellKind.Name -> NameCell(cell, name, onName)
                        else -> SelectCell(cell, onClick = { onOpen(cell.kind) }, below = if (cell.kind == LauncherCellKind.Mode) autoChip else null)
                    }
                }
            }
        }
        worktreeDetails?.invoke()
    }
}

@Composable
private fun CellLabel(text: String) {
    val t = LocalTetherTokens.current
    Text(
        text.uppercase(),
        color = t.muted,
        style = LocalTetherTypography.current.body.copy(fontFamily = LocalTetherTypography.current.mono, fontSize = 11.sp, fontWeight = FontWeight(650), letterSpacing = 0.08.em),
        maxLines = 1,
        overflow = TextOverflow.Clip,
        modifier = Modifier.clearAndSetSemantics { testTag = LauncherGridTags.Label },
    )
}

@Composable
private fun RowScope.CellFrame(modifier: Modifier, content: @Composable () -> Unit) {
    val t = LocalTetherTokens.current
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier
            .weight(1f)
            .fillMaxHeight()
            .defaultMinSize(minHeight = 60.dp)
            .clip(shape)
            .background(t.graphite)
            .border(1.dp, t.line, shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.TopStart,
    ) { content() }
}

@Composable
private fun RowScope.SelectCell(cell: LauncherCell, onClick: () -> Unit, below: (@Composable () -> Unit)?) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val focused by source.collectIsFocusedAsState()
    val mono = cell.kind == LauncherCellKind.Workspace
    CellFrame(
        Modifier
            .defaultMinSize(minHeight = TetherDimens.touchTargetDp)
            // Spec section 3: focus = 2dp accent outline, 2dp offset (radius md 12).
            .focusRing(focused, RoundedCornerShape(12.dp), t.accent)
            .background(if (pressed) t.pressShade else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = cell.description }
            .testTag(cell.tag),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            CellLabel(cell.label)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    cell.value,
                    color = if (cell.danger) t.danger else t.white,
                    // Honest-Mono: only the path is mono (web C6); the path ellipsizes at its start, everything else wraps.
                    style = (if (mono) type.body.copy(fontFamily = type.mono) else type.body).copy(fontSize = 14.sp),
                    maxLines = if (mono) 1 else Int.MAX_VALUE,
                    overflow = if (mono) TextOverflow.StartEllipsis else TextOverflow.Clip,
                    modifier = Modifier.weight(1f, fill = false).clearAndSetSemantics { },
                )
                Icon(TetherIcons.ChevronDown, contentDescription = null, tint = t.muted, modifier = Modifier.size(16.dp))
            }
            below?.invoke()
        }
    }
}

@Composable
private fun RowScope.NameCell(cell: LauncherCell, value: String, onValue: (String) -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val focus = remember { FocusRequester() }
    CellFrame(
        Modifier
            .defaultMinSize(minHeight = TetherDimens.touchTargetDp)
            // The spare space of the cell focuses the field (no click semantics: the field is the control).
            .pointerInput(Unit) { detectTapGestures { focus.requestFocus() } }
            .testTag(cell.tag),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            CellLabel(cell.label)
            Box(Modifier.fillMaxWidth()) {
                if (value.isEmpty()) {
                    Text("Auto-name", color = t.faint, style = type.body.copy(fontSize = 16.sp), modifier = Modifier.clearAndSetSemantics { })
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValue,
                    singleLine = true,
                    textStyle = type.body.copy(fontSize = 16.sp, color = t.white),
                    cursorBrush = SolidColor(t.accent),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focus)
                        .semantics { contentDescription = cell.description }
                        .testTag(LauncherGridTags.NameField),
                )
            }
        }
    }
}
