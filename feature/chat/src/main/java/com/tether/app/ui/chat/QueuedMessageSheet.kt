package com.tether.app.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tether.app.client.QUEUE_TEXT_MAX_BYTES
import com.tether.app.protocol.helpers.QueueWait
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.model.QueuedMessage
import com.tether.app.ui.components.CssBorder
import com.tether.app.ui.components.TetherLayoutClass
import com.tether.app.ui.components.TetherSheet
import com.tether.app.ui.components.TetherSheetSurface
import com.tether.app.ui.components.cssSurface
import com.tether.app.ui.components.currentLayoutClass
import com.tether.app.ui.components.tetherWell
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import com.tether.app.ui.theme.Manrope
import androidx.compose.ui.platform.LocalConfiguration

/** tth-5u90 (spec §2.6): the sheet's parts, tagged for the behaviour tests. */
internal const val QUEUE_SHEET_TEXT_TAG = "queue-sheet-text"
internal const val QUEUE_SHEET_EDIT_TAG = "queue-sheet-edit"
internal const val QUEUE_SHEET_WAIT_TAG = "queue-sheet-wait"
internal const val QUEUE_SHEET_META_TAG = "queue-sheet-meta"
internal val QUEUE_SHEET_WITHDRAW_LABEL: String get() = tr("Withdraw message")
internal val QUEUE_SHEET_REMOVE_LABEL: String get() = tr("Remove")
internal val QUEUE_SHEET_SEND_AGAIN_LABEL: String get() = tr("Send again")

/** The sheet's edit buffer: [value] is what the field shows, [dirty] says the operator typed since the server text last mirrored in. */
@Stable
internal class QueueEditState(initial: String, private val keep: (String?) -> Unit = {}) {
    var value by mutableStateOf(initial)
    var dirty by mutableStateOf(false)
    fun type(next: String) { value = next; dirty = true; keep(next) }
    fun revert(serverText: String) { value = serverText; settle() }
    /** The text was removed, thrown away or is the server's own: nothing typed is left to keep. */
    fun settle() { dirty = false; keep(null) }
    /** The stored text stands: nothing to keep, unless a sent text is still unanswered ([unanswered]). */
    fun unchanged(unanswered: Boolean) { if (unanswered) dirty = false else settle() }
    /** Blank removes; changed saves; unchanged does nothing (the web's blur commit, [queueCommit]). */
    fun commit(serverText: String): QueueCommit = queueCommit(value, serverText)
}

/**
 * The message in full (D-GH-8): a [TetherSheet] (docked on a phone, a centred card from the Medium layout class) holding the
 * meta line, the row's full wait label (plain text: the row's open area owns the one live region), the attachments, the text
 * exactly as stored (read-only) or an editable field for the operator's own rows, and the row's actions. Closing it commits a
 * pending edit with no confirm; on a held row a CHANGED close re-queues it and an UNCHANGED close sends nothing. Send again
 * calls [onSave] with the current text directly (it must reach the server even when unchanged). GH #350: a sheet on a row a
 * reopen held, or one that saw the archive, a row newly held or a lost connection, never sends or removes by being closed.
 * Typed text leaves [QueueDrafts] only when the server's rows show it or by "Discard typed text".
 */
@Composable
internal fun QueuedMessageSheet(
    message: QueuedMessage,
    summary: QueueWait.QueueRowSummary,
    waitLabel: String,
    handedOff: Boolean,
    removable: Boolean,
    offerInterruptAndSend: Boolean,
    confirmationCopy: String,
    confirming: Boolean,
    onConfirmingChange: (Boolean) -> Unit,
    interruptLock: String?,
    interruptTurnId: String?,
    interruptIdentity: Any,
    onInterruptNow: (turnId: String) -> Unit,
    onSave: (text: String) -> Unit,
    onRemove: () -> Unit,
    onClose: () -> Unit,
    /** v165: what the footer's action does to this row: Steer, or Interrupt and send (the default, as before). */
    rowAction: QueueWait.RowAction = QueueWait.RowAction.InterruptAndSend,
    steerPending: Boolean = false,
    onSteer: () -> Unit = {},
    /** GH #350: the chat whose typed text is kept if an archive takes the sheet away; null keeps nothing. */
    sessionId: String? = null,
    /** GH #350: the copy on screen is not live, or the agents are down: the chat may be archived and reopened unseen. */
    linkDown: Boolean = false,
) {
    val drafts = queueDrafts()
    val id = message.queueId
    fun draft() = sessionId?.let { drafts.get(it, id) }
    // Text kept from before (an archive took the sheet, or a send is unanswered) is only sent by a press.
    var pressOnly by remember(id) { mutableStateOf(draft() != null) }
    val openedHeld = remember(id) { message.held }
    val latched = linkDown || (message.held && !openedHeld)
    LaunchedEffect(id, latched) { if (latched) pressOnly = true }
    // A held row of a reopened chat (some keep the reason they had before the archive): every send or removal is a press.
    val reopenedHeld = message.held && (message.heldReason == "reopened" || (sessionId != null && drafts.wasArchived(sessionId)))
    DisposableEffect(id) {
        drafts.showing = id
        onDispose { if (drafts.showing == id) drafts.showing = null }
    }
    val edit = remember(id) {
        val kept = draft()?.text
        QueueEditState(kept ?: message.text) { typed ->
            if (sessionId == null) return@QueueEditState
            if (typed == null) drafts.drop(sessionId, id) else drafts.keep(sessionId, id, typed)
        }.also { it.dirty = kept != null }
    }
    // Text changed on another device mirrors in unless this one is editing.
    LaunchedEffect(message.text) { if (!edit.dirty) edit.value = message.text }
    val editable = message.isOperatorMessage && !handedOff
    // "Send again" on a row that is as stored: nothing typed, so nothing to keep.
    val release: () -> Unit = {
        if (editable) edit.unchanged(draft()?.sent != null)
        onSave(message.text)
    }
    val send: (String) -> Unit = { text ->
        onSave(text)
        if (sessionId != null) drafts.sent(sessionId, id, text)
        edit.dirty = false
    }
    val dismiss: () -> Unit = {
        if (!editable) {
            onClose()
        } else {
            val keepOnly = pressOnly || latched || reopenedHeld
            when (val c = edit.commit(message.text)) {
                QueueCommit.Remove -> if (keepOnly) onClose() else { edit.settle(); onRemove() }
                is QueueCommit.Save -> {
                    if (!keepOnly && draft()?.sent != c.text) send(c.text)
                    onClose()
                }
                QueueCommit.Nothing -> { edit.unchanged(draft()?.sent != null); onClose() }
            }
        }
    }
    val kept = editable && (pressOnly || latched || reopenedHeld) && edit.commit(message.text) != QueueCommit.Nothing
    TetherSheet(onDismiss = dismiss, title = summary.sheetTitle, cardWidth = queueSheetCardWidth()) {
        QueuedMessageSheetBody(
            message, summary, waitLabel, handedOff, removable, editable, edit,
            offerInterruptAndSend, confirmationCopy, confirming, onConfirmingChange, interruptLock, interruptTurnId, interruptIdentity,
            onInterruptNow, send, onRemove, onClose, rowAction, steerPending, onSteer, kept, release,
        )
    }
}

/** The sheet's surface drawn in place (no window): what the boards shoot, since a Dialog is not in a node capture. */
@Composable
internal fun QueuedMessageSheetSurface(
    message: QueuedMessage,
    summary: QueueWait.QueueRowSummary,
    waitLabel: String,
    modifier: Modifier = Modifier,
    handedOff: Boolean = false,
    removable: Boolean = true,
    offerInterruptAndSend: Boolean = false,
    docked: Boolean = currentLayoutClass() == TetherLayoutClass.Phone,
    rowAction: QueueWait.RowAction = QueueWait.RowAction.InterruptAndSend,
) {
    val editable = message.isOperatorMessage && !handedOff
    TetherSheetSurface(title = summary.sheetTitle, modifier = modifier, docked = docked, onClose = {}, cardWidth = queueSheetCardWidth()) {
        QueuedMessageSheetBody(
            message, summary, waitLabel, handedOff, removable, editable, remember { QueueEditState(message.text) },
            offerInterruptAndSend, QUEUE_INTERRUPT_THEN_SENT, false, {}, null, "t1", Unit, {}, {}, {}, {}, rowAction, false, {},
        )
    }
}

@Composable
private fun queueSheetCardWidth(): Dp {
    val phone = currentLayoutClass() == TetherLayoutClass.Phone
    return if (phone) 352.dp else minOf(560, LocalConfiguration.current.screenWidthDp - 48).coerceAtLeast(0).dp
}

@Composable
private fun ColumnScope.QueuedMessageSheetBody(
    message: QueuedMessage,
    summary: QueueWait.QueueRowSummary,
    waitLabel: String,
    handedOff: Boolean,
    removable: Boolean,
    editable: Boolean,
    edit: QueueEditState,
    offerInterruptAndSend: Boolean,
    confirmationCopy: String,
    confirming: Boolean,
    onConfirmingChange: (Boolean) -> Unit,
    interruptLock: String?,
    interruptTurnId: String?,
    interruptIdentity: Any,
    onInterruptNow: (turnId: String) -> Unit,
    onSave: (text: String) -> Unit,
    onRemove: () -> Unit,
    onClose: () -> Unit,
    rowAction: QueueWait.RowAction,
    steerPending: Boolean,
    onSteer: () -> Unit,
    /** Typed text this sheet will not send by being closed: it can be thrown away here. */
    kept: Boolean = false,
    /** Send the row as it is stored ("Send again" with nothing changed). */
    onRelease: () -> Unit = {},
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val focusManager = LocalFocusManager.current
    val held = message.held || handedOff
    // IME Done / Enter = queueCommit (blank removes, changed saves, unchanged does nothing).
    fun commitNow() {
        when (val c = edit.commit(message.text)) {
            QueueCommit.Remove -> { edit.settle(); onRemove() }
            is QueueCommit.Save -> onSave(c.text)
            QueueCommit.Nothing -> Unit
        }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = t.css.spaceSm), verticalArrangement = Arrangement.spacedBy(t.css.spaceSm)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm)) {
            Icon(
                when (summary.glyph) {
                    QueueWait.QueueRowGlyph.AlertTriangle -> TetherIcons.TriangleAlert
                    QueueWait.QueueRowGlyph.CornerDownRight -> TetherIcons.CornerDownRight
                    QueueWait.QueueRowGlyph.ArrowRightLeft -> TetherIcons.ArrowRightLeft
                    QueueWait.QueueRowGlyph.Clock -> TetherIcons.Clock
                },
                contentDescription = null,
                tint = if (summary.glyph == QueueWait.QueueRowGlyph.AlertTriangle) t.brick else t.muted,
                modifier = Modifier.size(13.dp),
            )
            Text(summary.meta, style = type.body.copy(color = if (held) t.brick else t.muted, fontSize = 12.8.sp, fontWeight = FontWeight(650)), modifier = Modifier.testTag(QUEUE_SHEET_META_TAG))
        }
        // The full wait label as plain text: a label change is announced once, by the row's open area.
        Text(waitLabel, style = type.body.copy(color = t.muted, fontSize = 12.8.sp, lineHeight = 18.sp), modifier = Modifier.fillMaxWidth().testTag(QUEUE_SHEET_WAIT_TAG))
        message.attachments?.takeIf { it.isNotEmpty() }?.forEach { a ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(t.css.spaceXs)) {
                Icon(TetherIcons.Paperclip, contentDescription = null, tint = t.muted, modifier = Modifier.size(12.dp))
                Text(a.name, style = type.body.copy(color = t.muted, fontSize = 12.8.sp), maxLines = 1)
            }
        }
        if (editable) {
            val shape = RoundedCornerShape(t.radiusMd)
            BasicTextField(
                value = edit.value,
                onValueChange = { edit.type(it) },
                modifier = Modifier
                    .fillMaxWidth()
                    .tetherWell(t, shape)
                    .heightIn(min = 96.dp)
                    .onPreviewKeyEvent { event ->
                        // Enter (no Shift) commits like IME Done; Escape reverts without saving (queueRowKey).
                        if (event.type == androidx.compose.ui.input.key.KeyEventType.KeyDown &&
                            (event.key == androidx.compose.ui.input.key.Key.Enter || event.key == androidx.compose.ui.input.key.Key.NumPadEnter) &&
                            !event.isShiftPressed
                        ) {
                            commitNow()
                            focusManager.clearFocus()
                            true
                        } else {
                            queueRowKey(event, focusManager) { edit.revert(message.text) }
                        }
                    }
                    .semantics { contentDescription = tr("Edit queued message") }
                    .testTag(QUEUE_SHEET_EDIT_TAG)
                    .padding(horizontal = t.css.spaceSm, vertical = t.css.spaceSm),
                textStyle = type.body.copy(color = t.ink, fontSize = 16.sp, lineHeight = 24.sp),
                cursorBrush = SolidColor(t.violet),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = {
                    commitNow()
                    focusManager.clearFocus()
                }),
            )
        } else {
            SelectionContainer {
                Text(
                    message.text,
                    style = type.body.copy(color = t.ink, fontSize = 14.72.sp, lineHeight = 22.8.sp),
                    modifier = Modifier.fillMaxWidth().testTag(QUEUE_SHEET_TEXT_TAG),
                )
            }
        }
        // The footer: the row's own actions; a footer with no action is not drawn (the handover instruction while one is underway).
        val withdrawLabel = if (message.isPeer) QUEUE_SHEET_WITHDRAW_LABEL else QUEUE_SHEET_REMOVE_LABEL
        val canSendAgain = (editable && message.held) || isSendOnly(message, handedOff)
        val hasFiles = !message.attachments.isNullOrEmpty() || !message.attachmentIds.isNullOrEmpty()
        // A blanked text is not sent; the untouched empty text of a message that is only files is.
        val blocked = editable && edit.value.isBlank() && !(hasFiles && !draftChanged(edit.value, message.text))
        // A changed text over the frame's cap would be refused and the action would take the old one: neither is offered.
        val tooLong = editable && draftChanged(edit.value, message.text) && edit.value.trimEnd().toByteArray(Charsets.UTF_8).size > QUEUE_TEXT_MAX_BYTES
        val offer = offerInterruptAndSend && !blocked && !tooLong
        // Steer and Interrupt and send carry the typed text: it is saved first, on the same socket (the web's order).
        fun saveFirst() {
            if (editable && edit.dirty && draftChanged(edit.value, message.text)) onSave(edit.value.trimEnd())
        }
        val hasActions = removable || canSendAgain || offer || kept
        if (hasActions) {
            Box(Modifier.fillMaxWidth().padding(top = t.css.spaceXs).height(1.dp).background(t.line))
            if (confirming && offer && rowAction == QueueWait.RowAction.InterruptAndSend) {
                QueueInterruptConfirmation(
                    copy = confirmationCopy,
                    onKeepQueued = { onConfirmingChange(false) },
                    onCommit = { turnId ->
                        onConfirmingChange(false)
                        saveFirst()
                        onInterruptNow(turnId)
                        onClose()
                    },
                    lock = interruptLock,
                    identity = interruptIdentity,
                    turnId = interruptTurnId,
                )
            } else {
                @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                androidx.compose.foundation.layout.FlowRow(
                    Modifier.fillMaxWidth().padding(bottom = t.css.spaceSm),
                    horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(t.css.spaceXs),
                ) {
                    // Removing the message does not throw away what was typed for it.
                    if (removable) SheetAction(withdrawLabel, { if (edit.value.isBlank()) edit.settle(); onRemove() })
                    if (canSendAgain) SheetAction(
                        QUEUE_SHEET_SEND_AGAIN_LABEL,
                        {
                            if (editable && draftChanged(edit.value, message.text)) onSave(edit.value.trimEnd()) else onRelease()
                            onClose()
                        },
                        enabled = !blocked,
                    )
                    if (kept) SheetAction(tr("Discard typed text"), { edit.revert(message.text) })
                    if (offer && rowAction == QueueWait.RowAction.Steer) {
                        QueueRowActionPill(
                            action = QueueWait.RowAction.Steer,
                            preview = message.text,
                            pending = steerPending,
                            onSteer = { saveFirst(); onSteer() },
                            onInterrupt = {},
                            lock = interruptLock,
                            identity = interruptIdentity,
                            turnId = interruptTurnId,
                            pillHeight = 44.dp,
                        )
                    } else if (offer) QueueInterruptButton(
                        onClick = { onConfirmingChange(true) },
                        lock = interruptLock,
                        identity = interruptIdentity,
                        turnId = interruptTurnId,
                    )
                }
            }
        }
    }
}

/** One footer button (`.step-sheet-action`, 44 dp): its accessible name is its visible label. */
@Composable
private fun SheetAction(label: String, onClick: () -> Unit, enabled: Boolean = true) {
    val t = LocalTetherTokens.current
    Box(
        Modifier
            .heightIn(min = 44.dp)
            .cssSurface(RoundedCornerShape(t.radiusSm), Color.Transparent, CssBorder(1.dp, t.lineStrong))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = label }
            .padding(horizontal = t.css.spaceMd),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (enabled) t.ink else t.muted, fontFamily = Manrope, fontSize = 13.sp, maxLines = 1)
    }
}
