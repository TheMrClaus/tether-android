package com.tether.app.ui.chat

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.components.CssBorder
import com.tether.app.ui.components.cssSurface
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.text.copyExact
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import kotlinx.coroutines.delay

/** W10c-A: the clipboard write behind a message's Copy key; false when it fails. Tests inject their own. */
internal fun interface MessageCopier { fun copy(text: String): Boolean }

internal val LocalMessageCopier = staticCompositionLocalOf<MessageCopier?> { null }

internal const val MESSAGE_FOOTER_TAG = "message-footer"
internal const val MESSAGE_COPY_TAG = "message-copy"
internal const val MESSAGE_COPY_CHIP_TAG = "message-copy-chip"
internal const val MESSAGE_TIME_TAG = "message-time"
internal val MESSAGE_COPY_DESCRIPTION: String get() = tr("Copy message")
internal val MESSAGE_COPIED: String get() = tr("Copied")
internal val MESSAGE_COPY_FAILED: String get() = tr("Copy failed")
internal const val MESSAGE_COPIED_MS = 1500L
internal const val MESSAGE_COPY_FAILED_MS = 2000L

/** Copy's visual (<= the time text's height) and its touch box (S6: 44dp); the box adds no layout height. */
internal val MessageCopyVisual = 16.dp
internal val MessageCopyTouch = 44.dp

/** The gap between two footer keys: a 48dp pitch, so neighbouring 44dp touch boxes never overlap (design-director B1). */
internal val MessageKeyGap = 32.dp

private enum class CopyState { Idle, Copied, Failed }

internal const val MESSAGE_REPLY_TAG = "message-reply"
internal val MESSAGE_REPLY_DESCRIPTION: String get() = tr("Reply to message")
internal const val MESSAGE_FORK_TAG = "message-fork"
internal val MESSAGE_FORK_DESCRIPTION: String get() = tr("Fork from here")

/** W110 (message-copy.tsx f9ac19b4 MessageReplyAction): [active] = this message is the one in the composer's "Replying to" chip. */
internal class MessageReplyAction(val active: Boolean, val onReply: () -> Unit)

/** W110 U2: the footer's Fork key opens the confirmation ([onFork]); [busy] = this device's fork from here is in flight. */
internal class MessageForkAction(val busy: Boolean = false, val onFork: () -> Unit)

/**
 * W110: what a finished agent message's footer may offer, by message: Reply on any finished agent message, Fork on the last agent
 * message of a forkable turn. Provided by the chat; null (the default, and on a server below v183) = neither shows.
 */
internal class MessageActions(
    val onReply: (turnId: String, blockId: String, text: String) -> Unit,
    val replyingTo: String?,
    /** turnId -> the block id of that turn's last finished agent message, for every forkable turn. */
    val forkBlocks: Map<String, String>,
    val onFork: (turnId: String) -> Unit,
    /** The turn whose fork this device has in flight ("Forking…": the key spins and takes no press); null = none. */
    val forkBusyTurn: String? = null,
    /** R8: the selection chip's wiring (null = not offered: protocol, provider, side variant, nothing forkable). */
    val ask: SelectionAsk? = null,
) {
    fun withAsk(ask: SelectionAsk?): MessageActions = MessageActions(onReply, replyingTo, forkBlocks, onFork, forkBusyTurn, ask)
}

internal val LocalMessageActions = staticCompositionLocalOf<MessageActions?> { null }

/**
 * The message footer, the same for user and agent bubbles: [Fork][Reply][Copy][time] at the bubble's end edge (W110 design §1:
 * Fork outermost, so showing it moves nothing else). [copyText] is the STORED message text (null or blank: no Copy). The row is
 * exactly the time text's height.
 */
@Composable
internal fun MessageFooter(label: String, ink: Color, copyText: String?, reply: MessageReplyAction? = null, fork: MessageForkAction? = null, endInset: Dp = 0.dp) {
    val type = LocalTetherTypography.current
    // studio.css:422, 424, 431-432: the time is mono 600 11 in `inkMuted` at full strength; the row is 24dp tall and 8dp below the
    // content on touch (the app is always touch). [ink] stays for the callers' signature.
    Spacer(Modifier.height(8.dp))
    val time: @Composable () -> Unit = {
        Text(label, style = type.timestamp, color = LocalTetherTokens.current.css.inkMuted, textAlign = TextAlign.End, modifier = Modifier.testTag(MESSAGE_TIME_TAG))
    }
    val copy = !copyText.isNullOrBlank()
    Row(
        Modifier.fillMaxWidth().heightIn(min = 24.dp).padding(end = endInset).testTag(MESSAGE_FOOTER_TAG),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Between two keys the gap is MessageKeyGap, so each key's 44dp touch box is its own (no overlap); before the time, 12dp.
        if (fork != null) {
            MessageActionKey(if (fork.busy) TetherIcons.Loader else TetherIcons.GitFork, MESSAGE_FORK_DESCRIPTION, MESSAGE_FORK_TAG, active = false, busy = fork.busy, onClick = fork.onFork)
            Spacer(Modifier.width(if (reply != null || copy) MessageKeyGap else 12.dp))
        }
        if (reply != null) {
            MessageActionKey(TetherIcons.Reply, MESSAGE_REPLY_DESCRIPTION, MESSAGE_REPLY_TAG, active = reply.active, onClick = reply.onReply)
            Spacer(Modifier.width(if (copy) MessageKeyGap else 12.dp))
        }
        // W122 AND-122 R2 (message-copy.tsx MessageFooter hasTime=false): an empty [label] is a footer without a time (Copy alone).
        if (copy) { MessageCopyButton(copyText!!); if (label.isNotEmpty()) Spacer(Modifier.width(12.dp)) }
        if (label.isNotEmpty()) time()
    }
}

/** A footer action key (Reply, Fork): Copy's visual and touch box; [active] draws it in the accent (the reply in the composer). */
@Composable
private fun MessageActionKey(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, tag: String, active: Boolean, busy: Boolean = false, onClick: () -> Unit) {
    val t = LocalTetherTokens.current
    DisableSelection {
        Box(Modifier.size(MessageCopyVisual), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .wrapContentSize(Alignment.Center, unbounded = true)
                    .size(MessageCopyTouch)
                    .clickable(remember { MutableInteractionSource() }, indication = null, enabled = !busy, role = Role.Button, onClick = onClick)
                    .testTag(tag)
                    .semantics {
                        contentDescription = description
                        if (active) stateDescription = tr("Replying")
                        if (busy) stateDescription = tr("Forking")
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = if (active) t.accent else t.muted, modifier = Modifier.size(MessageCopyVisual))
            }
        }
    }
}

@Composable
private fun MessageCopyButton(text: String) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val context = LocalContext.current
    val copier = LocalMessageCopier.current ?: remember(context) { MessageCopier { s -> copyExact(context, s, notices = null, raw = s, label = "message") } }
    var state by remember { mutableStateOf(CopyState.Idle) }
    var press by remember { mutableStateOf(0) }
    LaunchedEffect(press) {
        if (press == 0) return@LaunchedEffect
        delay(if (state == CopyState.Failed) MESSAGE_COPY_FAILED_MS else MESSAGE_COPIED_MS)
        state = CopyState.Idle
    }
    DisableSelection {
        // The layout box is the visual's size; the 44dp touch box overflows it, centred (no height added).
        Box(Modifier.size(MessageCopyVisual), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .wrapContentSize(Alignment.Center, unbounded = true)
                    .size(MessageCopyTouch)
                    .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button) {
                        state = if (copier.copy(text)) CopyState.Copied else CopyState.Failed
                        press++
                    }
                    .testTag(MESSAGE_COPY_TAG)
                    .semantics {
                        contentDescription = MESSAGE_COPY_DESCRIPTION
                        stateDescription = when (state) { CopyState.Idle -> ""; CopyState.Copied -> MESSAGE_COPIED; CopyState.Failed -> MESSAGE_COPY_FAILED }
                        liveRegion = LiveRegionMode.Polite
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    when (state) { CopyState.Idle -> TetherIcons.Copy; CopyState.Copied -> TetherIcons.Check; CopyState.Failed -> TetherIcons.X },
                    contentDescription = null,
                    tint = when (state) { CopyState.Idle -> t.muted; CopyState.Copied -> t.running; CopyState.Failed -> t.danger },
                    modifier = Modifier.size(MessageCopyVisual),
                )
            }
            if (state != CopyState.Idle) {
                val failed = state == CopyState.Failed
                // Beside the key, out of the row's layout, inward (left) on both sides.
                Box(
                    Modifier
                        .wrapContentSize(Alignment.CenterEnd, unbounded = true)
                        .offset(x = -(MessageCopyVisual + 4.dp)),
                ) {
                    Text(
                        if (failed) MESSAGE_COPY_FAILED else MESSAGE_COPIED,
                        style = type.chatBody.copy(fontSize = 10.88.sp, fontWeight = FontWeight(600), lineHeight = 1.25.em),
                        color = if (failed) t.danger else t.running,
                        softWrap = false,
                        modifier = Modifier
                            .cssSurface(RoundedCornerShape(t.radiusSm), background = t.keyFace, border = CssBorder(1.dp, t.keySide))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                            .testTag(MESSAGE_COPY_CHIP_TAG),
                    )
                }
            }
        }
    }
}
