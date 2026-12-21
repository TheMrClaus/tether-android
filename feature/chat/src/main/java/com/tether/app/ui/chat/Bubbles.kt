package com.tether.app.ui.chat

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.ui.layout.layout
import com.tether.app.ui.theme.TetherDimens
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.withStyle
import com.tether.app.protocol.model.TurnBlock
import com.tether.app.ui.components.CssBorder
import com.tether.app.ui.components.TetherExpandableBlock
import com.tether.app.ui.components.TetherLayoutClass
import com.tether.app.ui.components.cssSurface
import com.tether.app.ui.components.currentLayoutClass
import com.tether.app.ui.components.hardShadow
import com.tether.app.ui.components.maxWidthFraction
import com.tether.app.ui.components.widthMaxContent
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.theme.LocalReducedMotion
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import com.tether.app.ui.theme.TetherTokens
import com.tether.app.ui.theme.TetherTypography
import com.tether.app.ui.text.proseText
import com.tether.app.ui.text.codeLabel

/**
 * The resolved `.chat-bubble` box for one skin and layout class — the cascade of globals.css
 * (4833-4851 base, 8460 phone `--chat-bubble-max: 94%`, 9052-9061 material layer, 11272-11273,
 * 11743, 11931 phone agent `max-width: 100%`) and studio.css (54, 372-375, 455-456).
 */
internal class BubbleLook(
    val maxFraction: Float,
    val padding: PaddingValues,
    val shape: RoundedCornerShape,
    val background: Color,
    val border: CssBorder?,
    val shadows: List<com.tether.app.ui.theme.CssShadow>,
    val ink: Color,
    val style: TextStyle,
)

internal fun bubbleLook(t: TetherTokens, type: TetherTypography, user: Boolean, phone: Boolean): BubbleLook {
    val css = t.css
    // `.chat-bubble` type is 0.875rem / 1.55 at every width (studio.css:408, 420, 671).
    val style = type.chatBody
    return run {
        val padV = if (phone) 14.dp else 16.dp // agent: 0.875rem / 1rem
        val padH = if (phone) 12.dp else 16.dp // user (studio.css:411-413)
        val r = 14.dp // 0.875rem (agent)
        if (user) {
            // studio.css:408-424: a full-width, start-aligned raised block with a strong 1dp edge (R1).
            BubbleLook(
                maxFraction = 1f,
                padding = PaddingValues(start = padH, end = padH, top = 8.dp, bottom = 12.dp),
                shape = RoundedCornerShape(css.rMd),
                background = css.bgRaised,
                border = CssBorder(1.dp, css.borderStrong),
                shadows = emptyList(),
                ink = t.ink,
                style = style,
            )
        } else {
            BubbleLook(
                maxFraction = 1f,
                // `.chat-bubble-agent { padding: 0.25rem 0 }`; the phone `.chat-bubble` padding
                // (studio.css:455) comes later, then `padding-inline: 0` (456).
                padding = PaddingValues(horizontal = 0.dp, vertical = if (phone) padV else 4.dp),
                shape = RoundedCornerShape(r),
                background = Color.Transparent,
                border = null,
                shadows = emptyList(),
                ink = t.ink,
                style = style,
            )
        }
    }
}

internal const val BUBBLE_FRAME_TAG = "bubble-frame"

@Composable
internal fun BubbleBox(look: BubbleLook, alignEnd: Boolean, modifier: Modifier, shrinkToFit: Boolean = true, footer: (@Composable () -> Unit)? = null, content: @Composable () -> Unit) {
    Box(modifier.fillMaxWidth(), contentAlignment = if (alignEnd) Alignment.CenterEnd else Alignment.CenterStart) {
        if (footer != null) {
            // The agent footer sits at the message column's right edge for any reply length: the column is the
            // full width, the content inside stays as wide as its widest line, and the footer row spans the column.
            Column(
                Modifier
                    .maxWidthFraction(look.maxFraction)
                    .testTag(BUBBLE_FRAME_TAG)
                    .cssSurface(look.shape, background = look.background, border = look.border, shadows = look.shadows)
                    .padding(look.border?.width ?: 0.dp)
                    .padding(look.padding),
            ) {
                Column(if (shrinkToFit) Modifier.widthMaxContent() else Modifier) { content() }
                footer()
            }
            return@Box
        }
        Column(
            Modifier
                .maxWidthFraction(look.maxFraction)
                // Shrink-to-fit like the web's inline-sized bubble: as wide as its widest line
                // (a short reply is a short bubble), capped at the max; block children fill that.
                // ta-jtfq: not for a reply that is still streaming. The intrinsic-width pass lays the whole
                // growing text out once more per delta, and the text sizes itself to its content anyway, so its
                // bounds, the caret (start-aligned) and the paragraph alignment are the same without it; the
                // bubble is transparent and borderless, so nothing else shows the column's width.
                // A bubble that does not shrink (a send, pending or failed, or a sent block) is the full column, like the web's
                // block `.chat-bubble-user`: a send keeps its width when it is confirmed.
                .then(if (shrinkToFit) Modifier.widthMaxContent() else Modifier.fillMaxWidth())
                .testTag(BUBBLE_FRAME_TAG)
                .cssSurface(look.shape, background = look.background, border = look.border, shadows = look.shadows)
                .padding(look.border?.width ?: 0.dp)
                .padding(look.padding),
        ) { content() }
    }
}

/** #273: first line of a handover row's bubble: 0.7rem muted, uppercase with 0.04em tracking (the name keeps its casing). */
@Composable
private fun HandoverAttributionLabel(attribution: UserAttribution, ink: Color) {
    val type = LocalTetherTypography.current
    val shown = when (attribution.kind) {
        UserAttribution.Kind.Instruction -> androidx.compose.ui.text.AnnotatedString(attribution.label.uppercase())
        UserAttribution.Kind.Prompt -> androidx.compose.ui.text.buildAnnotatedString {
            append(HANDOVER_PROMPT_LABEL_PREFIX.uppercase())
            append(attribution.label.removePrefix(HANDOVER_PROMPT_LABEL_PREFIX))
        }
    }
    Text(
        shown,
        style = type.chatBody.copy(fontSize = 11.2.sp, fontWeight = FontWeight(400), letterSpacing = 0.04.em, lineHeight = 1.35.em),
        color = ink,
        modifier = Modifier
            .semantics { contentDescription = attribution.label }
            .testTag("handover-attribution"),
    )
}

internal const val MESSAGE_YOU_TAG = "msg-who"

/** `.chat-msg-head` (studio.css:426-441): a 24dp-tall row, items centred, 8dp apart. */
@Composable
internal fun MessageHead(modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(
        modifier.heightIn(min = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

/** The operator's own head: "You", UI 600 12sp / 1.35 in `inkMuted` (studio.css:441). Also the pending / failed send stand-in. */
@Composable
internal fun YouLabel() {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Text(
        "You",
        style = type.ui.let { TextStyle(fontFamily = it, fontSize = 12.sp, fontWeight = FontWeight(600), lineHeight = 1.35.em) },
        color = t.css.inkMuted,
        maxLines = 1,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        modifier = Modifier.testTag(MESSAGE_YOU_TAG),
    )
}

/**
 * w114-A (W110 V1, chat-view.tsx f9ac19b4 :640-660): the head of a message another session sent: "<name> · agent" (the
 * name keeps its casing, " · agent" is uppercase like `.chat-user-attribution`), in the peer ink. Never "You".
 */
@Composable
private fun PeerSenderLabel(peer: PeerSender, ink: Color) {
    val type = LocalTetherTypography.current
    val name = peer.name ?: PEER_SENDER_UNNAMED
    Text(
        androidx.compose.ui.text.buildAnnotatedString {
            // studio.css:433-434: the label is uppercase; a sender's own name keeps its casing and no tracking.
            if (peer.name == null) append(name.uppercase()) else withStyle(androidx.compose.ui.text.SpanStyle(letterSpacing = 0.em)) { append(name) }
            append(PEER_SENDER_SUFFIX.uppercase())
        },
        style = type.chatBody.copy(fontSize = 11.2.sp, fontWeight = FontWeight(400), letterSpacing = 0.04.em, lineHeight = 1.35.em),
        color = ink,
        modifier = Modifier
            .semantics { contentDescription = "$name$PEER_SENDER_SUFFIX, session ${peer.sessionId}" }
            .testTag(PEER_SENDER_TAG),
    )
}

/**
 * USER bubble (chat-view.tsx:556-606): the operator's words as plain pre-wrap text (never
 * markdown), the attachments (T7.4: pictures as thumbnails, other files as chips), and the send time. [timeLabel] is `messageClockTime(block.ts ??
 * turn.startedAt)`; "" hides it.
 */
@Composable
fun UserBubble(block: TurnBlock, modifier: Modifier = Modifier, timeLabel: String = "", find: FindMarks? = null) =
    UserBubble(block, modifier, timeLabel, find, attribution = null)

/** #273: [attribution] is the handover label over the text ("HANDOVER FROM <name>" / "HANDOVER INSTRUCTION · FROM TETHER"). */
@Composable
internal fun UserBubble(block: TurnBlock, modifier: Modifier = Modifier, timeLabel: String = "", find: FindMarks? = null, attribution: UserAttribution?, copyText: String? = null, railClearance: Dp = 0.dp) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val base = bubbleLook(t, type, user = true, phone = currentLayoutClass() == TetherLayoutClass.Phone)
    // W110 V1: a message the operator did not type (a peer message, a handover row) is the peer well, its head in the peer ink.
    val peer = remember(block) { peerSender(block) }
    val peerInk = if (peer != null) peerLook(t) else null
    val look = if (peerInk == null) base else BubbleLook(
        base.maxFraction, base.padding, base.shape, peerInk.background, CssBorder(1.dp, peerInk.border), base.shadows, t.ink, base.style,
    )
    BubbleBox(look, alignEnd = false, modifier, shrinkToFit = false) {
        // studio.css:441: every user block opens with the 24dp head: "You", or the peer / handover label.
        MessageHead {
            if (attribution != null) HandoverAttributionLabel(attribution, peerInk?.ink ?: t.muted)
            else if (peer != null) PeerSenderLabel(peer, peerInk!!.ink)
            else YouLabel()
        }
        // W110 (v183 Reply): what this message answers, between the head and the text.
        block.context?.let { ReplyStub(it, look.ink) }
        // The head names the sender, so the shown text drops the server's prefix (Copy keeps the whole text).
        val text = if (peer != null && attribution == null) peer.shownText else block.text
        if (!text.isNullOrEmpty()) {
            // T5.3: `HighlightedText` — the find marks over the plain text, when it has any.
            // ta-blf: prose ([com.tether.app.ui.text.SafeText]): an override or embedding shows as a token.
            if (find != null) MdText(remember(text, find, t) { markedPlain(text, find, t) }, look.style, look.ink) else Text(proseText(text), style = look.style, color = look.ink)
        }
        val attachments = block.attachments
        if (!attachments.isNullOrEmpty()) BubbleAttachments(attachments, look)
        if (block.steered == true) SteeredStamp(look.ink, pendingSteerNote(block.blockId) ?: STEERED_STAMP)
        // R2 (chat-view.tsx MessageFooter hasTime=false): the waiting steer has no time, and its footer is Copy alone.
        // W122 COPY-GUTTER (studio.css e777c7dd): the right-docked timeline rail overlays the block's last pixels, and a footer with no
        // time puts Copy at that end edge, under the rail. While the rail shows ([railClearance] = how far its column reaches past the
        // transcript's end padding), that footer ends where the rail's column starts: the clearance less the block's end padding, plus
        // Copy's touch overhang (its 44dp box around the 16dp glyph); the block's 1dp border is the clearance. A timed footer keeps its place.
        val footerInset = if (timeLabel.isEmpty() && railClearance > 0.dp) {
            railClearance - look.padding.calculateRightPadding(LayoutDirection.Ltr) + (MessageCopyTouch - MessageCopyVisual) / 2
        } else {
            0.dp
        }
        if (timeLabel.isNotEmpty() || (pendingSteerNote(block.blockId) != null && !copyText.isNullOrBlank())) MessageFooter(timeLabel, look.ink, copyText = copyText, endInset = footerInset)
    }
}

internal const val REPLY_STUB_TAG = "reply-stub"
internal const val REPLYING_TO = "Replying to"

/**
 * W110 (globals.css f9ac19b4 .chat-reply-stub): the sent "Replying to" stub: a 2dp rule at the start, the Reply glyph, the label
 * and the one-line excerpt, all in the muted ink.
 */
@Composable
private fun ReplyStub(context: com.tether.app.protocol.model.MessageContextExcerpt, ink: Color) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val excerpt = remember(context.excerpt) { com.tether.app.client.ReplyExcerpt.display(context.excerpt) }
    val style = type.chatBody.copy(fontSize = 12.sp, lineHeight = 1.35.em)
    // chat-view.tsx :663-677: the stub is ONE button; a selection says "Asking about" with the TextQuote glyph.
    val selection = context.kind == "selection"
    val label = if (selection) ASKING_ABOUT else REPLYING_TO
    val jump = LocalMessageJump.current
    Box(
        Modifier
            .padding(top = 2.dp, bottom = 6.dp)
            .overflowTouchHeight(TetherDimens.touchTargetDp)
            .clickable(role = Role.Button) { jump?.invoke(context.sourceTurnId.orEmpty(), context.sourceBlockId.orEmpty()) }
            .semantics(mergeDescendants = true) { contentDescription = "$label: $excerpt. Show message" }
            .testTag(REPLY_STUB_TAG),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.fillMaxHeight().width(2.dp).background(t.lineStrong))
            Spacer(Modifier.width(8.dp))
            Icon(if (selection) TetherIcons.TextQuote else TetherIcons.Reply, contentDescription = null, tint = t.muted, modifier = Modifier.size(12.dp).testTag(if (selection) COMPOSER_CONTEXT_ICON_SELECTION_TAG else COMPOSER_CONTEXT_ICON_REPLY_TAG))
            Spacer(Modifier.width(6.dp))
            Text(label, style = style.copy(fontWeight = FontWeight(650)), color = t.muted, maxLines = 1, softWrap = false)
            Spacer(Modifier.width(6.dp))
            Text(excerpt, style = style, color = t.muted, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
    }
}

/** A touch box at least [min] tall, centred on this node's natural height and overflowing it: the layout height is the natural one. */
private fun Modifier.overflowTouchHeight(min: androidx.compose.ui.unit.Dp): Modifier = layout { measurable, constraints ->
    val natural = measurable.minIntrinsicHeight(constraints.maxWidth)
    val h = maxOf(natural, min.roundToPx())
    val placeable = measurable.measure(constraints.copy(minHeight = h, maxHeight = maxOf(constraints.maxHeight, h)))
    layout(placeable.width, natural) { placeable.place(0, (natural - placeable.height) / 2) }
}

/** Spec §1 V6: a queued message delivered INTO the running turn says so: `CornerDownRight` + [STEERED_STAMP]. A turn-end delivery has no stamp. */
internal const val STEERED_STAMP = "Sent during the turn"
internal const val STEERED_STAMP_TAG = "steered-stamp"

/**
 * v192 (W122 OCB-C; lib/delivery-state.ts:30-41 at 134f24ae): a steer OpenCode holds behind a parked approval or question and has not
 * run yet is drawn as the steered user bubble with a waiting note instead of [STEERED_STAMP]. The block id's prefix picks the copy:
 * [PENDING_STEER_NOTE] while the open turn has a pending approval or question, else [PENDING_STEER_NEXT_NOTE] (after a Stop).
 */
internal const val PENDING_STEER_BLOCK_PREFIX = "pending-steer:"
internal const val PENDING_STEER_TAG = "pending-steer"
internal const val PENDING_STEER_NOTE = "Waiting — OpenCode runs this after you answer the request above."
internal const val PENDING_STEER_NEXT_NOTE = "Waiting — OpenCode sends this with your next message."
internal const val PENDING_STEER_NEXT_BLOCK_PREFIX = "pending-steer-next:"

/** lib/delivery-state.ts:38 pendingSteerNote: the waiting note of a pending-steer block id, null for any other block. */
internal fun pendingSteerNote(blockId: String): String? = when {
    blockId.startsWith(PENDING_STEER_BLOCK_PREFIX) -> PENDING_STEER_NOTE
    blockId.startsWith(PENDING_STEER_NEXT_BLOCK_PREFIX) -> PENDING_STEER_NEXT_NOTE
    else -> null
}

/**
 * chat-view.tsx:4738-4745 (134f24ae): the projection's `pendingSteers` as steered user blocks, oldest first, for the transcript's
 * foot (after the local send bubbles). The copy is the ruled one while the open turn holds a pending approval or question.
 */
internal fun pendingSteerBlocks(projection: com.tether.app.protocol.model.SessionProjection): List<TurnBlock> {
    if (projection.pendingSteers.isEmpty()) return emptyList()
    val openTurn = projection.activeTurnId?.let { projection.turnsById[it] }
    val requestOpen = openTurn != null && openTurn.pendingApprovals.size + openTurn.pendingQuestions.size > 0
    val prefix = if (requestOpen) PENDING_STEER_BLOCK_PREFIX else PENDING_STEER_NEXT_BLOCK_PREFIX
    return projection.pendingSteers.map { entry ->
        TurnBlock(
            blockId = prefix + entry.queueId,
            kind = com.tether.app.protocol.model.Vocab.BLOCK_USER_MESSAGE,
            text = entry.text,
            attachments = entry.attachments,
            from = entry.from,
            steered = true,
            queueId = entry.queueId,
            context = entry.context,
        )
    }
}

@Composable
private fun SteeredStamp(ink: Color, note: String = STEERED_STAMP) {
    val type = LocalTetherTypography.current
    Spacer(Modifier.height(4.8.dp))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.8.dp),
        modifier = Modifier.alpha(0.75f).semantics(mergeDescendants = true) {}.testTag(STEERED_STAMP_TAG),
    ) {
        Icon(TetherIcons.CornerDownRight, contentDescription = null, tint = ink, modifier = Modifier.size(12.dp))
        Text(note, style = type.chatBody.copy(fontSize = 10.88.sp, fontWeight = FontWeight(600), lineHeight = 1.25.em), color = ink)
    }
}

/**
 * Observes the streaming agent text's intrinsic-size queries (test seam, ta-jtfq): called once for every width or
 * height the text is asked about before it is measured, each of which lays the whole text out. Null in production.
 */
internal val LocalStreamingTextObserver = androidx.compose.runtime.staticCompositionLocalOf<(() -> Unit)?> { null }

private class IntrinsicQueryProbe(private val onQuery: () -> Unit) : androidx.compose.ui.layout.LayoutModifier {
    override fun androidx.compose.ui.layout.MeasureScope.measure(
        measurable: androidx.compose.ui.layout.Measurable,
        constraints: androidx.compose.ui.unit.Constraints,
    ): androidx.compose.ui.layout.MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }

    override fun androidx.compose.ui.layout.IntrinsicMeasureScope.minIntrinsicWidth(measurable: androidx.compose.ui.layout.IntrinsicMeasurable, height: Int): Int =
        measurable.minIntrinsicWidth(height).also { onQuery() }

    override fun androidx.compose.ui.layout.IntrinsicMeasureScope.maxIntrinsicWidth(measurable: androidx.compose.ui.layout.IntrinsicMeasurable, height: Int): Int =
        measurable.maxIntrinsicWidth(height).also { onQuery() }

    override fun androidx.compose.ui.layout.IntrinsicMeasureScope.minIntrinsicHeight(measurable: androidx.compose.ui.layout.IntrinsicMeasurable, width: Int): Int =
        measurable.minIntrinsicHeight(width).also { onQuery() }

    override fun androidx.compose.ui.layout.IntrinsicMeasureScope.maxIntrinsicHeight(measurable: androidx.compose.ui.layout.IntrinsicMeasurable, width: Int): Int =
        measurable.maxIntrinsicHeight(width).also { onQuery() }
}

/**
 * AGENT bubble (chat-view.tsx:677-702). While streaming (`done !== true`) the text is plain
 * pre-wrap and a violet caret blinks on the line below it; once done the text becomes markdown and
 * the send time appears. An interrupted message says so in words. Nothing renders for a message
 * with neither text nor the interrupted mark.
 */
@Composable
internal fun AgentBubble(block: TurnBlock, modifier: Modifier = Modifier, timeLabel: String = "", find: FindMarks? = null, copyText: String? = null, turnId: String? = null, head: AgentHead? = null) {
    val text = block.text.orEmpty()
    if (text.isEmpty() && block.aborted != true) return
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val look = bubbleLook(t, type, user = false, phone = currentLayoutClass() == TetherLayoutClass.Phone)
    val done = block.done == true
    val onIntrinsic = LocalStreamingTextObserver.current
    // R3: the stamp shows from the first render (chat-view.tsx:784, 815); Copy, Reply and Fork wait for `done`.
    val label = timeLabel
    val phone = currentLayoutClass() == TetherLayoutClass.Phone
    // W110: Reply on a finished agent message with text, Fork on the last one of a forkable turn (v183 servers only: the chat
    // provides [LocalMessageActions] there and nowhere else).
    val actions = LocalMessageActions.current
    val reply = if (actions != null && turnId != null && done && text.isNotEmpty()) {
        MessageReplyAction(actions.replyingTo == block.blockId) { actions.onReply(turnId, block.blockId, text) }
    } else {
        null
    }
    val fork = if (actions != null && turnId != null && done && actions.forkBlocks[turnId] == block.blockId) MessageForkAction(busy = actions.forkBusyTurn == turnId) { actions.onFork(turnId) } else null
    val footer: (@Composable () -> Unit)? = if (label.isNotEmpty()) ({ MessageFooter(label, look.ink, copyText = if (done) copyText else null, reply = reply, fork = fork, endInset = if (phone) 8.dp else 0.dp) }) else null
    BubbleBox(look, alignEnd = false, modifier, shrinkToFit = done, footer = footer) {
        if (head != null) AgentHeadRow(head, endInset = if (phone) 8.dp else 0.dp)
        if (text.isNotEmpty()) {
            if (done) {
                val blocks = remember(text) { parseMarkdown(text) }
                MarkdownBody(blocks, look.style, look.ink, find = find, fileLinks = true)
            } else if (find != null) {
                MdText(remember(text, find, t) { markedPlain(text, find, t) }, look.style, look.ink)
            } else {
                Text(
                    proseText(text),
                    style = look.style,
                    color = look.ink,
                    modifier = if (onIntrinsic != null) Modifier.then(IntrinsicQueryProbe(onIntrinsic)) else Modifier,
                )
            }
        }
        if (!done) StreamingCaret(look.style)
        if (block.aborted == true) {
            Spacer(Modifier.height(t.css.spaceXs))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.8.dp),
                modifier = Modifier.semantics(mergeDescendants = true) {},
            ) {
                Icon(TetherIcons.CircleStop, contentDescription = null, tint = t.faint, modifier = Modifier.size(12.dp))
                Text(
                    "interrupted",
                    style = type.chatBody.copy(fontSize = 10.88.sp, fontWeight = FontWeight(600), letterSpacing = 0.01.em, lineHeight = 1.25.em),
                    color = t.faint,
                )
            }
        }
    }
}

internal const val AGENT_HEAD_TAG = "agent-head"

/**
 * `.chat-msg-head` of an agent reply (chat-view.tsx:786-797, studio.css:426-439): [16dp provider glyph] [name] [served model], one
 * line, 4dp under it; on a phone 8dp short of the end (the timeline rail). The model gives way first; its full id is the node's
 * description (the web's `title`).
 */
@Composable
private fun AgentHeadRow(head: AgentHead, endInset: androidx.compose.ui.unit.Dp) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    MessageHead(
        Modifier.fillMaxWidth().padding(bottom = 4.dp, end = endInset).semantics { contentDescription = head.servedModel?.let { "${head.label}, $it" } ?: head.label }.testTag(AGENT_HEAD_TAG),
    ) {
        com.tether.app.ui.icons.ProviderTile(
            head.provider,
            Modifier.size(16.dp).clearAndSetSemantics {},
            color = t.css.inkStrong,
            markSize = 16.dp,
        )
        Text(
            head.label,
            style = TextStyle(fontFamily = type.ui, fontSize = 14.sp, fontWeight = FontWeight(650), lineHeight = 1.35.em),
            color = t.css.inkStrong,
            maxLines = 1,
            softWrap = false,
        )
        if (head.servedModel != null) {
            Text(
                head.servedModel,
                style = TextStyle(fontFamily = type.mono, fontSize = 11.sp, fontWeight = FontWeight.Normal, lineHeight = 1.2.em),
                color = t.css.inkMuted,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false).testTag("agent-head-model"),
            )
        }
    }
}

/**
 * `.chat-caret` (globals.css:5050-5059): a 0.5rem × 1rem violet block, 2px in, bottom on the
 * line's text-bottom, blinking `steps(2, start)` over 1s (on 0-50%, off after). It follows the
 * `.chat-msg-text` div, so it sits in its own line box under the text. Reduced motion: steady.
 */
@Composable
internal fun StreamingCaret(style: TextStyle) {
    val t = LocalTetherTokens.current
    val reduced = LocalReducedMotion.current
    val density = LocalDensity.current
    val lineHeight: Dp = with(density) { (style.fontSize.value * (style.lineHeight.value.takeIf { it > 0f } ?: 1.2f)).sp.toDp() }
    // text-bottom = the content area's bottom: half the leading above the line box's bottom.
    val contentArea = with(density) { (style.fontSize.value * 1.366f).sp.toDp() }
    val halfLeading = ((lineHeight - contentArea) / 2).coerceAtLeast(0.dp)
    val alpha: Float = if (reduced) {
        1f
    } else {
        val transition = rememberInfiniteTransition(label = "caret")
        val value by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0f,
            animationSpec = infiniteRepeatable(
                animation = keyframes {
                    durationMillis = 1000
                    1f at 0
                    1f at 499
                    0f at 500
                    0f at 999
                },
                repeatMode = RepeatMode.Restart,
            ),
            label = "caretAlpha",
        )
        value
    }
    Box(Modifier.height(lineHeight).fillMaxWidth(), contentAlignment = Alignment.BottomStart) {
        Box(
            Modifier
                .padding(start = 2.dp, bottom = halfLeading)
                .size(width = 8.dp, height = 16.dp)
                .graphicsLayer { this.alpha = alpha }
                .background(t.violet)
                .semantics { contentDescription = "Streaming" },
        )
    }
}

/**
 * Thinking (chat-view.tsx:651-676, globals.css:6405-6451): its own row, a `<details>` collapsed by
 * default. Head: chevron (turns 90° open) + brain + "Thinking" in muted mono 0.78rem, padded
 * `space-xs space-md`. Body: `--tint-xs` box with a 1px `--line` border, `--radius-md`, muted
 * 0.82rem/1.6 markdown clamped at 13rem with the expand toggle (never a nested scroller).
 */
@Composable
fun ThinkingCard(block: TurnBlock, modifier: Modifier = Modifier) {
    val text = block.text.orEmpty()
    if (text.isEmpty()) return
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val reduced = LocalReducedMotion.current
    val phone = currentLayoutClass() == TetherLayoutClass.Phone
    var open by rememberSaveable(block.blockId) { mutableStateOf(false) }
    val rotation by animateFloatAsState(if (open) 90f else 0f, if (reduced) snap() else tween(120), label = "thinkingChevron")
    val shape = RoundedCornerShape(t.radiusMd)
    Column(modifier.maxWidthFraction(if (phone) 1f else t.css.chatCardWidth)) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button) { open = !open }
                .semantics(mergeDescendants = true) {
                    contentDescription = "Thinking"
                    stateDescription = if (open) "Expanded" else "Collapsed"
                }
                .padding(horizontal = t.css.spaceMd, vertical = t.css.spaceXs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(TetherIcons.ChevronRight, contentDescription = null, tint = t.muted, modifier = Modifier.size(13.dp).rotate(rotation))
            Spacer(Modifier.width(t.css.spaceSm))
            Icon(TetherIcons.Brain, contentDescription = null, tint = t.muted, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(t.css.spaceSm))
            // T6.7: `.chat-thinking-head { user-select: none }`.
            androidx.compose.foundation.text.selection.DisableSelection {
                Text("Thinking", style = type.codeBlock.copy(fontSize = 12.48.sp, lineHeight = TextUnit.Unspecified), color = t.muted, modifier = Modifier.weight(1f))
            }
        }
        if (open) {
            val bodyStyle = type.chatBody.copy(fontSize = 13.12.sp, lineHeight = 1.6.em)
            val blocks = remember(text) { parseMarkdown(text) }
            Spacer(Modifier.height(t.css.spaceXs))
            Box(
                Modifier
                    .fillMaxWidth()
                    .cssSurface(shape, background = t.tintXs, border = CssBorder(1.dp, t.line))
                    .padding(1.dp)
                    .padding(horizontal = t.css.spaceMd, vertical = t.css.spaceSm),
            ) {
                TetherExpandableBlock(clamp = 208.dp) { // `.chat-thinking-body .chat-expand-clip { max-height: 13rem }`
                    MarkdownBody(blocks, bodyStyle, t.muted)
                }
            }
        }
    }
}

/**
 * T7.4 (chat-view.tsx:561-600, v112): the `.chat-bubble-attachments` row — wrapping, `space-xs`
 * apart, `space-xs` below the text. An attached picture the server materialized (`mediaRef`) is a
 * real thumbnail through the transcript's own tool-media path (the paired origin's
 * `/api/tool-media/<sha256>.<ext>` only, no redirects, bounded, the same "Image unavailable" tile
 * when it cannot load; a tap opens the viewer); every other attachment keeps its name chip, the
 * name drawn by the one-line rule (`codeLabel`: TAB / LF / CR are tokens too). A picture the
 * engine could only take as a staged path says so ("sent as a path"; with a thumbnail, the note
 * under the row).
 *
 * Divergence (fail visible): the web chips only attachments with NO `mediaRef`, so one whose ref is
 * malformed shows nothing at all; here it keeps its chip.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun BubbleAttachments(attachments: List<com.tether.app.protocol.model.AttachmentMeta>, look: BubbleLook) {
    val t = LocalTetherTokens.current
    val split = remember(attachments) { splitAttachments(attachments) }
    Spacer(Modifier.height(t.css.spaceXs))
    androidx.compose.foundation.layout.FlowRow(
        modifier = Modifier.testTag("bubble-attachments"),
        horizontalArrangement = Arrangement.spacedBy(t.css.spaceXs),
        verticalArrangement = Arrangement.spacedBy(t.css.spaceXs),
    ) {
        if (split.media.isNotEmpty()) ToolMediaRow(split.media, bare = true)
        split.chips.forEach { attachment -> BubbleAttachmentChip(attachment, look) }
        if (split.media.isNotEmpty() && split.sentAsPath) {
            Text(
                "Sent to the agent as a file path, not an image.",
                style = look.style.copy(fontSize = 11.2.sp),
                color = t.muted,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** `.chat-bubble-attachment`: a glyph (FileText for a picture, else Paperclip), the name, "sent as a path". */
@Composable
private fun BubbleAttachmentChip(attachment: com.tether.app.protocol.model.AttachmentMeta, look: BubbleLook) {
    val t = LocalTetherTokens.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .widthIn(max = 224.dp)
            .background(t.tintLg, RoundedCornerShape(t.radiusSm))
            .padding(horizontal = 6.4.dp, vertical = 1.6.dp)
            .testTag("bubble-attachment-chip"),
    ) {
        Icon(
            if (attachment.mediaType.startsWith("image/")) TetherIcons.FileText else TetherIcons.Paperclip,
            contentDescription = null,
            tint = look.ink,
            modifier = Modifier.size(12.dp),
        )
        Text(
            codeLabel(attachment.name),
            style = look.style.copy(fontSize = 12.8.sp),
            color = t.ink,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (attachment.delivery == "path") {
            Text("sent as a path", style = look.style.copy(fontSize = 10.88.sp), color = t.muted, maxLines = 1)
        }
    }
}

/** What a user message's attachments draw as: thumbnails, chips, and whether one went as a path. */
@androidx.compose.runtime.Immutable
internal class BubbleAttachmentSplit(val media: List<ToolMediaItem>, val chips: List<com.tether.app.protocol.model.AttachmentMeta>, val sentAsPath: Boolean)

/**
 * chat-view.tsx:565-571: an attachment is a thumbnail when its `mediaRef` is an image `media_ref`
 * (the server materializes images only), else a chip. The ref's url is not trusted here: the loader
 * accepts only the paired origin's `/api/tool-media/` paths and shows the failure tile otherwise.
 */
internal fun splitAttachments(attachments: List<com.tether.app.protocol.model.AttachmentMeta>): BubbleAttachmentSplit {
    val media = ArrayList<ToolMediaItem>()
    val chips = ArrayList<com.tether.app.protocol.model.AttachmentMeta>()
    for (attachment in attachments) {
        val item = attachment.mediaRef?.let { ref ->
            runCatching { com.tether.app.protocol.tree.JsCodec.fromJson(ref) }.getOrNull()
        }?.let { value ->
            val record = value as? com.tether.app.protocol.tree.JsObj
            if ((record?.get("type") as? com.tether.app.protocol.tree.JsStr)?.value == "media_ref") toMediaItem(value) else null
        }?.takeIf { !it.isVideo }
        if (item != null) media += item else chips += attachment
    }
    return BubbleAttachmentSplit(media, chips, attachments.any { it.delivery == "path" })
}
