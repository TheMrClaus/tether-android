package com.tether.app.ui.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.components.CssBorder
import com.tether.app.ui.components.cssSurface
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.TetherDimens
import com.tether.app.ui.theme.LocalTetherTypography

/** W110 (v183 Reply): the composer's "Replying to" chip: the one-line [excerpt] of the message it answers, and its X. */
class ComposerReply(val excerpt: String, val onClear: () -> Unit)

internal const val COMPOSER_REPLY_TAG = "composer-reply"
internal const val COMPOSER_REPLY_REMOVE_TAG = "composer-reply-remove"
internal val COMPOSER_REPLY_REMOVE_DESCRIPTION: String get() = tr("Remove reply")
internal val COMPOSER_SELECTION_REMOVE_DESCRIPTION: String get() = tr("Remove selection")
internal const val COMPOSER_REPLY_JUMP_TAG = "composer-reply-jump"
internal const val COMPOSER_CONTEXT_ICON_SELECTION_TAG = "context-icon-selection"
internal const val COMPOSER_CONTEXT_ICON_REPLY_TAG = "context-icon-reply"
internal val SHOW_THE_MESSAGE: String get() = tr("Show the message")
internal val ASKING_ABOUT: String get() = tr("Asking about")

/**
 * globals.css f9ac19b4 .composer-context (pointer: coarse): the well's first row, one 40dp chip on the raised surface, the Reply
 * glyph, "Replying to" in the muted ink, the excerpt ellipsized, and an X in a 40dp place with a 44dp touch box.
 */
@Composable
internal fun ComposerReplyChip(reply: ComposerReply, sessionId: String? = null) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    // chat-view.tsx :5384-5397: the kind (Selection = the side chat's "Asking about"), its ids for the jump; the chip itself comes down
    // through the session's scroll holder (ChatScreen builds [reply] from the excerpt alone). A stale holder (another excerpt) is ignored.
    val scroll = sessionId?.let { rememberTranscriptScroll(it) }
    val chip = scroll?.contextChip?.takeIf { it.excerpt == reply.excerpt }
    val selection = chip?.kind == com.tether.app.client.ChipKind.Selection
    val label = if (selection) ASKING_ABOUT else REPLYING_TO
    val jumpTo = scroll?.jumpTo
    Box(Modifier.fillMaxWidth().padding(start = 10.dp, top = 10.dp, end = 10.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .height(40.dp)
                .cssSurface(RoundedCornerShape(t.radiusMd), background = t.graphiteRaised, border = CssBorder(1.dp, t.line))
                .padding(start = 10.dp, end = 2.dp)
                .semantics { contentDescription = label }
                .testTag(COMPOSER_REPLY_TAG),
        ) {
            Icon(if (selection) TetherIcons.TextQuote else TetherIcons.Reply, contentDescription = null, tint = t.muted, modifier = Modifier.size(16.dp).testTag(if (selection) COMPOSER_CONTEXT_ICON_SELECTION_TAG else COMPOSER_CONTEXT_ICON_REPLY_TAG))
            Spacer(Modifier.width(6.dp))
            // The label and the excerpt are ONE press target that jumps to the message (a selection with no ids does nothing).
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .clickable(onClickLabel = SHOW_THE_MESSAGE, role = Role.Button) { if (chip != null) jumpTo?.invoke(chip.turnId, chip.blockId) }
                    .testTag(COMPOSER_REPLY_JUMP_TAG),
            ) {
            Text(
                label,
                style = type.chatBody.copy(fontSize = 12.sp, fontWeight = FontWeight(650), lineHeight = 1.em),
                color = t.muted,
                maxLines = 1,
                softWrap = false,
            )
            Spacer(Modifier.width(6.dp))
            Text(
                reply.excerpt,
                style = type.chatBody.copy(fontSize = 13.sp, lineHeight = 1.2.em),
                color = t.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            }
            Spacer(Modifier.width(6.dp))
            // The X keeps its 40dp place in the chip; its touch box is the app's 44dp, centred and overflowing it (no height added).
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .wrapContentSize(Alignment.Center, unbounded = true)
                        .size(TetherDimens.touchTargetDp)
                        .clickable(role = Role.Button, onClick = reply.onClear)
                        .semantics { contentDescription = if (selection) COMPOSER_SELECTION_REMOVE_DESCRIPTION else COMPOSER_REPLY_REMOVE_DESCRIPTION }
                        .testTag(COMPOSER_REPLY_REMOVE_TAG),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(TetherIcons.X, contentDescription = null, tint = t.muted, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

/**
 * W110: the message actions the chat provides to its bubbles, or null when the connected server is below v183 (no Reply, no Fork)
 * or no session is open. Reply puts the message in this session's composer chip.
 */
@Composable
internal fun messageActionsFor(
    vm: com.tether.app.ui.TetherViewModel,
    session: com.tether.app.protocol.model.AgentSession?,
    projection: com.tether.app.protocol.model.SessionProjection?,
    serverProtocol: Int?,
    chip: com.tether.app.client.ReplyChip?,
    /** W110 U2: turnId -> the block id carrying Fork ([forkBlocksOf]); the Fork key opens the confirmation ([onFork]). */
    forkBlocks: Map<String, String> = emptyMap(),
    onFork: (turnId: String) -> Unit = {},
    forkBusyTurn: String? = null,
): MessageActions? {
    val sessionId = session?.id ?: return null
    if (!com.tether.app.client.messageContextSupported(serverProtocol)) return null
    return androidx.compose.runtime.remember(vm, sessionId, chip?.blockId, forkBlocks, onFork, forkBusyTurn) {
        MessageActions(
            onReply = { turnId, blockId, text -> vm.replyTo(sessionId, com.tether.app.client.ReplyChip(turnId, blockId, text)) },
            replyingTo = chip?.blockId,
            forkBlocks = forkBlocks,
            onFork = onFork,
            forkBusyTurn = forkBusyTurn,
        )
    }
}
