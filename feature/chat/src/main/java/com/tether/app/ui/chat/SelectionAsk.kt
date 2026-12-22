package com.tether.app.ui.chat

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.text.contextmenu.builder.item
import androidx.compose.foundation.text.contextmenu.modifier.appendTextContextMenuComponents
import androidx.compose.foundation.text.selection.SelectionState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import com.tether.app.client.ChipKind
import com.tether.app.client.ForkActions
import com.tether.app.client.ReplyChip
import com.tether.app.client.forkSupported
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.model.ProviderInfo
import com.tether.app.protocol.model.SessionProjection
import com.tether.app.ui.text.CopyNotices
import com.tether.app.ui.text.LocalCopyNotices
import com.tether.app.ui.text.MSG_TEXT_TAG
import com.tether.app.ui.text.SafeText

// R8 (selection-menu.tsx:17-271, chat-view.tsx:4751-4756): "Ask in side chat" for a text selection. Owner 12-22: ONE pill, the OS selection
// toolbar (Copy, Select all, Ask); the web's separate chip under the selection is intentionally not ported (docs/parity/MATRIX.md).
// Kept out of ChatScreen's body (its flow analysis is at the compiler's limit): the wiring is a field of MessageActions ([SelectionAsk]).

/** chat-view.tsx:4755 / fork-actions.ts FORK_WAIT_TEXT: Ask while the running turn must end first. */
internal const val FORK_WAIT_TEXT = "Available when this turn ends"

/** What the chip does and says: [waitText] non-null = shown disabled with that text; [onAsk] = the R7 Ask for this session. */
@Stable
internal class SelectionAsk(val waitText: String?, val onAsk: (ReplyChip) -> Unit)

/** fork-actions.ts forkWaitTurnId (:53-61): the latest ended turn with no fork anchor while a turn runs, on a session that could fork. */
internal fun forkWaitTurnId(projection: SessionProjection?, facts: ForkActions.Facts): String? {
    if (projection == null || !facts.capable || facts.readOnly || facts.unkeptSideChat || facts.archived || !facts.hasConversation) return null
    if (projection.activeTurnId == null) return null
    for (id in projection.turnOrder.asReversed()) {
        val turn = projection.turnsById[id]
        if (turn?.status == "done") return if (!turn.forkAnchor.isNullOrEmpty()) null else id
    }
    return null
}

/**
 * chat-view.tsx:4755-4756: Ask is offered at protocol >= 183, outside the side variant, on a fork-capable provider, when some turn can
 * be forked or one is waiting for its turn to end. Null = no chip at all; else the chip, with its wait text when only waiting.
 */
internal fun askOffer(
    session: AgentSession?,
    projection: SessionProjection?,
    providers: List<ProviderInfo>,
    serverProtocol: Int?,
    sideVariant: Boolean,
    onAsk: (ReplyChip) -> Unit,
): SelectionAsk? {
    if (session == null || sideVariant || !forkSupported(serverProtocol)) return null
    val capable = providers.firstOrNull { it.id == session.provider }?.capabilities?.fork == true
    if (!capable) return null
    val facts = ForkActions.factsOf(session, projection, capable)
    val turns = projection?.let { p -> p.turnOrder.map { id -> p.turnsById[id].let { ForkActions.Turn(id, it?.status, it?.forkAnchor) } } }.orEmpty()
    val forkTurns = ForkActions.forkableTurnIds(turns, projection?.activeTurnId, facts)
    val waiting = forkWaitTurnId(projection, facts) != null
    if (forkTurns.isEmpty() && !waiting) return null
    return SelectionAsk(if (forkTurns.isEmpty()) FORK_WAIT_TEXT else null, onAsk)
}

/** Where the selection is: the agent message's ids, or none (a user message): selection-menu.tsx:63-66. */
internal class AskTarget(val turnId: String?, val blockId: String?)

/**
 * selection-menu.tsx readSelection: the selected words when EVERY non-blank selected piece is message text (carries [MSG_TEXT_TAG]:
 * never a code block, the head, the stub or the time) and some text remains; the drawn tokens decoded back to the source characters
 * (the copy's rule). Null = no chip.
 */
internal fun selectionAskText(pieces: List<AnnotatedString>): String? {
    val shown = pieces.filter { it.text.isNotBlank() }
    if (shown.isEmpty()) return null
    if (!shown.all { it.getStringAnnotations(MSG_TEXT_TAG, 0, it.length).isNotEmpty() }) return null
    return shown.joinToString("\n") { SafeText.original(it.text) }.trim().takeIf { it.isNotEmpty() }
}

/** Provided by the transcript while Ask is offered; null = rows keep the plain selection (Copy and Select all only). */
internal val LocalSelectionAsk = staticCompositionLocalOf<SelectionAsk?> { null }

private const val ASK_ITEM_KEY = "tether-ask-in-side-chat"
private const val ASK_ITEM_LABEL = "Ask in side chat"

/**
 * Owner 12-22 (one pill): the OS selection toolbar is the only pill. "Ask in side chat" is one more item of that toolbar, added through
 * foundation's [appendTextContextMenuComponents] on the container, so Copy and Select all stay the platform's own and the toolbar
 * is never wrapped (a wrapping LocalTextContextMenuToolbarProvider has a null base inside a SelectionContainer: the platform toolbar
 * would never show). The item is built when the toolbar opens, from the live selection: message text only ([selectionAskText]).
 */
@OptIn(ExperimentalFoundationApi::class)
internal fun Modifier.askMenuItem(ask: SelectionAsk, selection: SelectionState, target: AskTarget, notices: CopyNotices?): Modifier =
    appendTextContextMenuComponents {
        if (selectionAskText(selection.selectedTexts) != null) {
            item(ASK_ITEM_KEY, ASK_ITEM_LABEL) {
                val wait = ask.waitText
                if (wait != null) {
                    // The OS toolbar cannot show a disabled item: the press says why, keeps the selection, opens nothing.
                    notices?.showText(wait)
                } else {
                    val text = selectionAskText(selection.selectedTexts)
                    if (text != null) {
                        selection.clear()
                        close()
                        ask.onAsk(ReplyChip(target.turnId.orEmpty(), target.blockId.orEmpty(), text, ChipKind.Selection))
                    }
                }
            }
        }
    }

/** [SelectableRow] for an eligible message row: its own [SelectionState]; the platform toolbar (Copy, Select all) plus the Ask item. */
@Composable
internal fun AskSelectableRow(ask: SelectionAsk, target: AskTarget, clipboard: androidx.compose.ui.platform.Clipboard, content: @Composable () -> Unit) {
    val selection = remember { SelectionState() }
    val notices = LocalCopyNotices.current
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalClipboard provides clipboard) {
        androidx.compose.foundation.text.selection.SelectionContainer(selection, Modifier.askMenuItem(ask, selection, target, notices)) { content() }
    }
}
