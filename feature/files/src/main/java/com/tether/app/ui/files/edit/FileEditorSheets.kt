package com.tether.app.ui.files.edit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import com.tether.app.client.FileEditCopy
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tether.app.client.EditSave
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.components.KeyClasses
import com.tether.app.ui.components.TetherDialogSurface
import com.tether.app.ui.components.TetherInputWell
import com.tether.app.ui.components.TetherKey
import com.tether.app.ui.components.dialogScrim
import com.tether.app.ui.files.IconKey
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography

object FileEditorSheetTags {
    const val Sheet = "file-editor-sheet"
    const val SheetScrim = "file-editor-sheet-scrim"
    const val SaveOver = "file-editor-save-over"
    const val SaveToSamePath = "file-editor-save-same-path"
    const val SaveCopy = "file-editor-save-copy"
    const val Reload = "file-editor-reload"
    const val Choose = "file-editor-choose"
    const val Guard = "file-editor-guard"
    const val GuardSave = "file-editor-guard-save"
    const val GuardLeave = "file-editor-guard-leave"
    const val GuardKeep = "file-editor-guard-keep"
    const val NamePrompt = "file-editor-name-prompt"
    const val NameError = "file-editor-name-error"
    const val MixedNotice = "file-editor-mixed"
    const val MixedDismiss = "file-editor-mixed-dismiss"
}

internal val MixedEolCopy: String get() = tr("This file mixes Windows (CRLF) and Unix (LF) line endings. Each line keeps its ending; Windows endings show as ␍. New lines use LF.")
internal val ConflictTitle: String get() = tr("This file changed on disk since you opened it.")
internal val GoneTitle: String get() = tr("This file was deleted or moved since you opened it.")
internal val GoneBody: String get() = tr("Your edits are still here. Save them to the same path to create the file again, or save them as a copy.")
internal val ErrorTitle: String get() = tr("Tether could not save this file.")
internal val ConflictRow: String get() = tr("Changed on disk. Not saved.")
internal val GoneRow: String get() = tr("Deleted or moved. Not saved.")

/** The sentence under "Tether could not save this file." (components/file-edit-panel.tsx:435: the three self-explaining ones stay as they are). */
internal fun errorBody(sentence: String, network: String = FileEditCopy.NETWORK): String =
    // [network] already says so in its own words; the literal below is for the server's text.
    if (sentence == network || sentence.contains("Your edits are still here")) sentence else tr("{sentence} Your edits are still here.", "sentence" to sentence)

private fun conflictBody(c: EditSave.Conflict): String {
    val reason = when (c.reason) {
        com.tether.app.client.EditViewOnly.TooLarge -> tr(" The file on disk is now larger than 5 MB, so the two versions cannot be compared here.")
        com.tether.app.client.EditViewOnly.NotUtf8 -> tr(" The file on disk is now not UTF-8 text, so the two versions cannot be compared here.")
        else -> ""
    }
    // components/file-edit-panel.tsx:411: Compare is offered only when the disk's text came with the conflict.
    val choice = if (c.text != null) tr("Compare the two versions, or choose which one to keep.") else tr("Choose which version to keep.")
    return tr("Your edits are still here and nothing was saved. {choice}{reason}", "choice" to choice, "reason" to reason)
}

/** The band slot under the top bar: the unresolved save answer as one row, and the mixed-endings notice. */
@Composable
internal fun BandSlot(state: FileEditorState, mixedDismissed: Boolean, onDismissMixed: () -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val last = state.lastSave
    val row = state.saveRow
    if (row != null && last != null) {
        val choose = last is EditSave.Conflict || last is EditSave.Gone
        val tone = if (choose) t.amberWash else t.dangerWash
        val edge = if (choose) t.attentionBorder else t.css.dangerBorder
        Row(
            Modifier
                .fillMaxWidth()
                .background(tone)
                .drawBehind { drawRect(edge, topLeft = Offset(0f, size.height - 1.dp.toPx()), size = Size(size.width, 1.dp.toPx())) }
                .heightIn(min = 48.dp)
                .padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 8.dp)
                .testTag(FileEditorTags.SaveRow)
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Assertive },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            androidx.compose.material3.Icon(
                if (choose) TetherIcons.TriangleAlert else TetherIcons.CircleAlert,
                contentDescription = null,
                tint = if (choose) t.amber else t.danger,
                modifier = Modifier.size(18.dp),
            )
            Column(Modifier.weight(1f)) {
                if (choose) {
                    Text(
                        if (last is EditSave.Conflict) ConflictRow else GoneRow,
                        color = t.attentionInk,
                        style = TextStyle(fontFamily = type.ui, fontSize = 14.sp, fontWeight = FontWeight(650)),
                    )
                } else {
                    Text(ErrorTitle, color = t.danger, style = TextStyle(fontFamily = type.ui, fontSize = 14.sp, fontWeight = FontWeight(650)))
                    Text(errorBody(row), color = t.white, style = TextStyle(fontFamily = type.ui, fontSize = 14.sp))
                }
            }
            if (choose) {
                RowAction(tr("Choose…"), state::reopenSheet, t.attentionInk, Modifier.testTag(FileEditorSheetTags.Choose))
            } else {
                RowAction(tr("Save a copy…"), state::openCopyPrompt, t.white, Modifier.testTag(FileEditorSheetTags.SaveCopy))
            }
        }
    }
    if (state.document?.eol == "mixed" && !mixedDismissed) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(t.css.bgPanel)
                .heightIn(min = 48.dp)
                .padding(start = 16.dp)
                .testTag(FileEditorSheetTags.MixedNotice),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            androidx.compose.material3.Icon(TetherIcons.Info, contentDescription = null, tint = t.muted, modifier = Modifier.size(18.dp))
            Text(
                MixedEolCopy,
                color = t.white,
                modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                style = TextStyle(fontFamily = type.ui, fontSize = 13.sp),
            )
            IconKey(TetherIcons.CircleX, tr("Dismiss the line endings notice"), t.muted, onDismissMixed, modifier = Modifier.requiredSize(48.dp).testTag(FileEditorSheetTags.MixedDismiss), iconSize = 18.dp)
        }
    }
}

@Composable
private fun RowAction(label: String, onClick: () -> Unit, color: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = color, style = TextStyle(fontFamily = LocalTetherTypography.current.ui, fontSize = 14.sp, fontWeight = FontWeight(650), textDecoration = TextDecoration.Underline))
    }
}

/**
 * The conflict / gone choices as a bottom sheet over the editor (spec 3.3.3 Band slot). A scrim tap, a swipe down or Back
 * dismisses it and keeps editing; the band row's Choose reopens it.
 */
@Composable
internal fun ChoiceSheet(state: FileEditorState, modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val last = state.lastSave
    val conflict = last as? EditSave.Conflict
    var drag by remember { mutableFloatStateOf(0f) }
    Box(modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(dialogScrim(t))
                .testTag(FileEditorSheetTags.SheetScrim)
                .semantics { onClick(label = tr("Keep editing")) { state.dismissSheet(); true } }
                .pointerInput(Unit) { detectTapGestures { state.dismissSheet() } },
        )
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(t.css.bgPanel, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragStart = { drag = 0f },
                        onVerticalDrag = { _, amount ->
                            drag += amount
                            if (drag > 96.dp.toPx()) { drag = Float.NEGATIVE_INFINITY; state.dismissSheet() }
                        },
                    )
                }
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .testTag(FileEditorSheetTags.Sheet)
                .semantics { paneTitle = if (conflict != null) ConflictTitle else GoneTitle; isTraversalGroup = true },
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(Modifier.align(Alignment.CenterHorizontally).width(32.dp).heightIn(min = 4.dp).background(t.lineStrong, RoundedCornerShape(2.dp)))
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(t.amberWash, RoundedCornerShape(12.dp))
                    .border(1.dp, t.amber, RoundedCornerShape(12.dp))
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                androidx.compose.material3.Icon(TetherIcons.TriangleAlert, contentDescription = null, tint = t.amber, modifier = Modifier.size(22.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        if (conflict != null) ConflictTitle else GoneTitle,
                        color = t.white,
                        style = TextStyle(fontFamily = type.ui, fontSize = 18.sp, lineHeight = 23.4.sp, fontWeight = FontWeight(650)),
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        if (conflict != null) conflictBody(conflict) else GoneBody,
                        color = t.white,
                        style = TextStyle(fontFamily = type.ui, fontSize = 14.sp, lineHeight = 21.sp),
                    )
                }
            }
            if (conflict != null) {
                // Compare is the primary when the disk's text can be compared; without it Save a copy leads.
                if (state.canCompare) {
                    WideButton(tr("Compare"), primary = true, onClick = state::openCompare, modifier = Modifier.fillMaxWidth().testTag(FileEditorMoreTags.SheetCompare))
                }
                WideButton(tr("Save a copy…"), primary = !state.canCompare, onClick = state::openCopyPrompt, modifier = Modifier.fillMaxWidth().testTag(FileEditorSheetTags.SaveCopy))
                WideButton(tr("Reload from disk"), primary = false, onClick = state::reloadFromDisk, modifier = Modifier.fillMaxWidth().testTag(FileEditorSheetTags.Reload))
                WideButton(tr("Save over it"), primary = false, onClick = state::saveOver, modifier = Modifier.fillMaxWidth().testTag(FileEditorSheetTags.SaveOver))
            } else {
                WideButton(tr("Save to the same path"), primary = true, onClick = state::saveToSamePath, modifier = Modifier.fillMaxWidth().testTag(FileEditorSheetTags.SaveToSamePath))
                WideButton(tr("Save a copy…"), primary = false, onClick = state::openCopyPrompt, modifier = Modifier.fillMaxWidth().testTag(FileEditorSheetTags.SaveCopy))
            }
        }
    }
}

/** The unsaved guard: Save and leave / Leave without saving / Keep editing, each 48 dp and full width; Back is Keep editing. */
@Composable
internal fun GuardDialog(state: FileEditorState, modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Box(
        modifier
            .fillMaxSize()
            .background(dialogScrim(t))
            .pointerInput(Unit) { detectTapGestures { state.keepEditing() } },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .padding(24.dp)
                .fillMaxWidth()
                .background(t.css.bgPanel, RoundedCornerShape(28.dp))
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(24.dp)
                .testTag(FileEditorSheetTags.Guard)
                .semantics { paneTitle = tr("Save your changes to {name}?", "name" to state.name); isTraversalGroup = true },
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                tr("Save your changes to {name}?", "name" to state.name),
                color = t.white,
                style = TextStyle(fontFamily = type.ui, fontSize = 18.sp, lineHeight = 23.4.sp, fontWeight = FontWeight(650)),
                modifier = Modifier.semantics { heading() },
            )
            Text(
                tr("You have unsaved edits. If you leave without saving they are lost."),
                color = t.white,
                style = TextStyle(fontFamily = type.ui, fontSize = 14.sp, lineHeight = 21.sp),
            )
            Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                WideButton(tr("Save and leave"), primary = true, onClick = state::saveAndLeave, modifier = Modifier.fillMaxWidth().testTag(FileEditorSheetTags.GuardSave))
                WideButton(tr("Leave without saving"), primary = false, onClick = state::leaveWithoutSaving, modifier = Modifier.fillMaxWidth().testTag(FileEditorSheetTags.GuardLeave))
                WideButton(tr("Keep editing"), primary = false, onClick = state::keepEditing, modifier = Modifier.fillMaxWidth().testTag(FileEditorSheetTags.GuardKeep))
            }
        }
    }
}

/** Save a copy (title `Save a copy`, button `Save copy`): the browser's name prompt. */
@Composable
internal fun NamePromptOverlay(state: FileEditorState, prompt: EditorNamePrompt, modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    Box(
        modifier
            .fillMaxSize()
            .background(dialogScrim(t))
            .pointerInput(Unit) { detectTapGestures { state.closeNamePrompt() } },
        contentAlignment = Alignment.Center,
    ) {
        TetherDialogSurface(
            modifier = Modifier.pointerInput(Unit) { detectTapGestures { } }.testTag(FileEditorSheetTags.NamePrompt),
            title = tr("Save a copy"),
            footer = {
                TetherKey(onClick = state::closeNamePrompt, classes = KeyClasses.ButtonSecondary, label = tr("Cancel"))
                TetherKey(
                    onClick = state::submitNamePrompt,
                    classes = KeyClasses.ButtonPrimary,
                    label = tr("Save copy"),
                    enabled = prompt.value.isNotBlank() && !prompt.submitting,
                )
            },
        ) {
            TetherInputWell(
                value = prompt.value,
                onValueChange = state::updateNamePrompt,
                singleLine = true,
                placeholder = tr("File name"),
                modifier = Modifier.fillMaxWidth().padding(top = t.css.spaceMd),
            )
            if (prompt.error.isNotEmpty()) {
                Text(
                    prompt.error,
                    color = t.danger,
                    style = TextStyle(fontFamily = LocalTetherTypography.current.ui, fontSize = 14.sp),
                    modifier = Modifier
                        .padding(top = t.css.spaceSm)
                        .testTag(FileEditorSheetTags.NameError)
                        .semantics { liveRegion = LiveRegionMode.Assertive },
                )
            }
        }
    }
}
