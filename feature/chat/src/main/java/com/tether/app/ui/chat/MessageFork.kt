package com.tether.app.ui.chat

import java.time.format.DateTimeFormatter
import com.tether.app.protocol.i18n.portugueseDatePattern
import com.tether.app.protocol.i18n.DateKind
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tether.app.client.ForkActions
import com.tether.app.client.LabelText
import com.tether.app.client.ForkState
import com.tether.app.protocol.serverSentence
import com.tether.app.protocol.i18n.I18n
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.model.ProviderInfo
import com.tether.app.protocol.model.SessionProjection
import com.tether.app.ui.components.CssBorder
import com.tether.app.ui.components.KeyClasses
import com.tether.app.ui.components.TetherKey
import com.tether.app.ui.components.cssSurface
import com.tether.app.ui.components.sheetScrim
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import com.tether.app.ui.theme.TetherDimens
import java.time.Instant
import java.time.ZoneId
import java.time.format.TextStyle as DateTextStyle
import java.util.Locale

// W110 U2 (tether v183 Fork from here; components/message-copy.tsx f9ac19b4 ForkAction, chat-view.tsx :1733-1764, :4125-4140,
// :4215-4219; globals.css :11554-11591): the confirm sheet, the fork's origin band and the "Forked here" divider.

internal val FORK_CONFIRM_TITLE: String get() = tr("Fork into a new session?")
internal val FORK_CONFIRM_BODY: String get() = tr("A new session starts with this conversation up to here. The original stays as it is.")
internal const val FORK_SHEET_TAG = "fork-sheet"
internal const val FORK_CONFIRM_GO_TAG = "fork-confirm-go"
internal const val FORK_CONFIRM_CANCEL_TAG = "fork-confirm-cancel"
internal const val FORK_CONFIRM_ERROR_TAG = "fork-confirm-error"
internal const val FORK_ORIGIN_TAG = "fork-origin"
internal const val FORK_ORIGIN_LINK_TAG = "fork-origin-link"
internal const val FORK_DIVIDER_TAG = "fork-divider"
internal val FORK_ORIGIN_SUB: String get() = tr("The conversation is copied up to here. The original session is unchanged.")
internal val FORK_DIVIDER_LABEL: String get() = tr("Forked here")

/**
 * `.fork-sheet` (the phone layout of the confirmation): the drag handle, the title with the fork glyph, the body (or the last refusal
 * in the danger ink), then Fork and Cancel stacked full width at 44dp. This is the inline surface; [ForkConfirmSheet] hosts it.
 */
@Composable
internal fun ForkConfirmSheetSurface(error: String?, onConfirm: () -> Unit, onCancel: () -> Unit, modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val r = t.radiusLg
    Column(
        modifier
            .fillMaxWidth()
            .semantics { paneTitle = FORK_CONFIRM_TITLE }
            .cssSurface(RoundedCornerShape(topStart = r, topEnd = r), t.graphite, null, t.css.shadowModal + com.tether.app.ui.components.hardShadow(1.dp, t.lineStrong, inset = true))
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp)
            .testTag(FORK_SHEET_TAG),
    ) {
        Box(
            Modifier
                .align(Alignment.CenterHorizontally)
                .size(width = 36.dp, height = 4.dp)
                .background(t.lineStrong, RoundedCornerShape(2.dp))
                .clearAndSetSemantics { },
        )
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(TetherIcons.GitFork, contentDescription = null, tint = t.white, modifier = Modifier.size(16.dp))
            Text(
                FORK_CONFIRM_TITLE,
                color = t.white,
                style = type.body.copy(fontSize = 16.sp, fontWeight = FontWeight(650), lineHeight = 1.3.em),
                modifier = Modifier.semantics { heading() },
            )
        }
        Spacer(Modifier.height(6.dp))
        if (error != null) {
            Text(
                serverSentence(error),
                color = t.danger,
                style = type.body.copy(fontSize = 14.sp, fontWeight = FontWeight(600), lineHeight = 1.45.em),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }.testTag(FORK_CONFIRM_ERROR_TAG),
            )
        } else {
            Text(FORK_CONFIRM_BODY, color = t.muted, style = type.body.copy(fontSize = 14.sp, lineHeight = 1.45.em))
        }
        Spacer(Modifier.height(16.dp))
        TetherKey(onClick = onConfirm, classes = KeyClasses.ButtonPrimary, label = tr("Fork"), modifier = Modifier.fillMaxWidth().testTag(FORK_CONFIRM_GO_TAG))
        Spacer(Modifier.height(8.dp))
        TetherKey(onClick = onCancel, classes = KeyClasses.ButtonSecondary, label = tr("Cancel"), modifier = Modifier.fillMaxWidth().testTag(FORK_CONFIRM_CANCEL_TAG))
    }
}

/** The confirmation as a modal bottom sheet over the scrim (a press on the scrim, Back or Cancel closes it). */
@Composable
internal fun ForkConfirmSheet(error: String?, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val t = LocalTetherTokens.current
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        // The scrim is drawn here (the skin's), so the window adds no dim of its own.
        (LocalView.current.parent as? DialogWindowProvider)?.window?.setDimAmount(0f)
        Box(
            Modifier
                .fillMaxSize()
                .background(sheetScrim(t))
                .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
            contentAlignment = Alignment.BottomCenter,
        ) {
            ForkConfirmSheetSurface(
                error,
                onConfirm,
                onDismiss,
                // The sheet itself swallows presses (a press inside never reaches the scrim).
                Modifier.clickable(remember { MutableInteractionSource() }, indication = null, onClick = {}),
            )
        }
    }
}

/** The fork's origin band: "Forked from <source> · <time>" ([linkId] = the listed source it links to, else words only). */
@Stable
internal class ForkOriginView(val lead: String, val name: String, val linkId: String?, val time: String, val tail: String = "")

/** What the transcript draws for a fork: its origin band, and the turn the "Forked here" divider sits before (null = none yet). */
@Stable
internal class ForkLineage(val origin: ForkOriginView?, val dividerTurnId: String?)

internal val LocalForkLineage = staticCompositionLocalOf<ForkLineage?> { null }

/** forkTimeLabel (fork-actions.ts): "Dec 7, 13:59" in local time. */
internal fun forkTimeLabel(at: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val date = Instant.ofEpochMilli(at).atZone(zone)
    portugueseDatePattern(DateKind.DayMonthTime)?.let { return DateTimeFormatter.ofPattern(it, I18n.locale(Locale.US)).format(date) }
    val month = date.month.getDisplayName(DateTextStyle.SHORT, I18n.locale(Locale.US))
    return "%s %d, %02d:%02d".format(Locale.US, month, date.dayOfMonth, date.hour, date.minute)
}

/** The lineage of [session] (chat-view.tsx :1754-1764): the source row when it is listed (a link), else the name at the fork. */
internal fun forkLineageOf(session: AgentSession?, projection: SessionProjection?, sessions: List<AgentSession>, zone: ZoneId = ZoneId.systemDefault()): ForkLineage? {
    val origin = session?.forkOrigin ?: return null
    val source = sessions.firstOrNull { it.id == origin.sessionId }
    val name = source?.name?.let(LabelText::label)?.takeIf { it.isNotEmpty() } ?: origin.name?.takeIf { it.isNotEmpty() } ?: tr("the original session")
    val sentence = if (session.sideChat != null) tr("Side chat of {name}") else tr("Forked from {name}")
    val view = ForkOriginView(
        lead = sentence.substringBefore("{name}"),
        tail = sentence.substringAfter("{name}", ""),
        name = name,
        linkId = source?.takeIf { !it.runtimeArchived }?.id,
        time = forkTimeLabel(origin.at, zone),
    )
    return ForkLineage(view, ForkActions.dividerTurnId(origin, projection))
}

/** chat-view.tsx :4181, :4272: the side variant draws no origin band and no "Forked here" divider. */
internal fun forkLineageFor(sideVariant: Boolean, session: AgentSession?, projection: SessionProjection?, sessions: List<AgentSession>): ForkLineage? =
    if (sideVariant) null else forkLineageOf(session, projection, sessions)

/** `.fork-origin`: the bordered band at the head of a fork's transcript (no journal row: drawn from the row's forkedFrom). */
@Composable
internal fun ForkOriginBand(view: ForkOriginView, onOpenSession: (String) -> Unit, modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val line = type.body.copy(fontSize = 13.sp, lineHeight = 1.4.em)
    Row(
        modifier
            .fillMaxWidth()
            .cssSurface(RoundedCornerShape(t.radiusMd), t.graphite, CssBorder(1.dp, t.line))
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag(FORK_ORIGIN_TAG),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(TetherIcons.GitFork, contentDescription = null, tint = t.muted, modifier = Modifier.size(16.dp))
        Column(Modifier.weight(1f)) {
            Row {
                val baseline = Modifier.alignByBaseline()
                Text(view.lead, style = line, color = t.ink, modifier = baseline)
                val nameStyle = line.copy(fontWeight = FontWeight(650))
                if (view.linkId != null) {
                    // The link's text keeps its line; its touch box (the app's 44dp at least) is centred on it and overflows it.
                    Box(baseline.weight(1f, fill = false)) {
                        Text(view.name, style = nameStyle, color = t.accent, maxLines = 1, modifier = Modifier.clearAndSetSemantics {})
                        Box(
                            Modifier
                                .matchParentSize()
                                .overflowingTouchBox(TetherDimens.touchTargetDp)
                                .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClickLabel = tr("Open {name}", "name" to view.name)) { onOpenSession(view.linkId) }
                                .semantics { contentDescription = view.name }
                                .testTag(FORK_ORIGIN_LINK_TAG),
                        )
                    }
                } else {
                    Text(view.name, style = nameStyle, color = t.ink, maxLines = 1, modifier = baseline.weight(1f, fill = false))
                }
                if (view.tail.isNotEmpty()) Text(view.tail, style = line, color = t.ink, modifier = baseline)
                if (view.time.isNotEmpty()) {
                    Text(" · ", style = line, color = t.muted, modifier = baseline)
                    Text(view.time, style = line.copy(fontFamily = type.mono, fontSize = 11.sp), color = t.muted, maxLines = 1, modifier = baseline)
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(FORK_ORIGIN_SUB, style = type.body.copy(fontSize = 12.sp, lineHeight = 1.4.em), color = t.muted)
        }
    }
}

/** A touch box of at least [min] each way, centred on this node's own (fixed) size and overflowing it; its layout size is unchanged. */
private fun Modifier.overflowingTouchBox(min: Dp): Modifier = layout { measurable, constraints ->
    val w = maxOf(constraints.maxWidth, min.roundToPx())
    val h = maxOf(constraints.maxHeight, min.roundToPx())
    val box = measurable.measure(Constraints.fixed(w, h))
    layout(constraints.maxWidth, constraints.maxHeight) { box.place((constraints.maxWidth - w) / 2, (constraints.maxHeight - h) / 2) }
}

/** `.fork-divider`: a rule each side of "FORKED HERE" (the fork glyph, 11sp 650, tracked, uppercase, muted). */
@Composable
internal fun ForkDivider(modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Row(
        modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { contentDescription = FORK_DIVIDER_LABEL }
            .testTag(FORK_DIVIDER_TAG),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.weight(1f).height(1.dp).background(t.lineStrong))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(TetherIcons.GitFork, contentDescription = null, tint = t.muted, modifier = Modifier.size(12.dp))
            Text(
                FORK_DIVIDER_LABEL.uppercase(I18n.locale(Locale.US)),
                color = t.muted,
                style = type.body.copy(fontSize = 11.sp, fontWeight = FontWeight(650), letterSpacing = 0.06.em),
                modifier = Modifier.clearAndSetSemantics { },
            )
        }
        Box(Modifier.weight(1f).height(1.dp).background(t.lineStrong))
    }
}

/**
 * The chat's Fork state for one session: which turn's confirmation is open, and which refusal it has already shown (a newer refusal
 * of this session's fork reopens the confirmation with it, as message-copy.tsx's `seenSeq`).
 */
@Stable
internal class ForkSheetState(private val sessionId: String, seenSeq: Long) {
    var confirmTurn by mutableStateOf<String?>(null)
        private set
    private var seenSeq by mutableLongStateOf(seenSeq)

    /** The refusal to show: this session's, newer than the last one shown. */
    fun error(state: ForkState): com.tether.app.client.ForkRefusal? = state.refusal?.takeIf { it.sessionId == sessionId && it.seq > seenSeq }

    /** The turn the open confirmation forks through, or null when it is closed. */
    fun shownTurn(state: ForkState): String? = error(state)?.turnId ?: confirmTurn

    fun open(turnId: String, state: ForkState) {
        seenSeq = state.refusal?.seq ?: seenSeq
        confirmTurn = turnId
    }

    fun close(state: ForkState) {
        seenSeq = state.refusal?.seq ?: seenSeq
        confirmTurn = null
    }
}

/** Fork's facts for [session] (its provider's `capabilities.fork`, chat-view.tsx :1743-1749) and where its key shows. */
internal fun forkBlocksOf(session: AgentSession, projection: SessionProjection?, providers: List<ProviderInfo>): Map<String, String> {
    val capable = providers.firstOrNull { it.id == session.provider }?.capabilities?.fork == true
    return ForkActions.forkBlocks(projection, ForkActions.factsOf(session, projection, capable))
}

/** What the chat provides its transcript for W110: the message actions (Reply, Fork; null below v183) and the fork's lineage. */
internal class ForkChat(val actions: MessageActions?, val lineage: ForkLineage?)

/**
 * W110 U2 (chat-view.tsx f9ac19b4 :1731-1764): the key on the last finished agent message of each forkable turn, its confirmation
 * (drawn here while open; confirming sends `session-fork`, and the `created` answer opens the new session), this device's fork in
 * flight, and the lineage of a fork. Kept out of ChatScreen's body (its flow analysis is already at the compiler's limit).
 */
@Composable
internal fun forkChatFor(
    vm: com.tether.app.ui.TetherViewModel,
    session: AgentSession?,
    projection: SessionProjection?,
    providers: List<ProviderInfo>,
    sessions: List<AgentSession>,
    serverProtocol: Int?,
    replyChip: com.tether.app.client.ReplyChip?,
): ForkChat {
    val forkState by vm.forkState.collectAsStateWithLifecycle()
    val forkOn = com.tether.app.client.forkSupported(serverProtocol)
    val sheet = remember(session?.id) { ForkSheetState(session?.id.orEmpty(), vm.forkState.value.refusal?.seq ?: 0L) }
    val forkBlocks = remember(session, projection, providers, forkOn) {
        if (forkOn && session != null) forkBlocksOf(session, projection, providers) else emptyMap()
    }
    val onFork: (String) -> Unit = remember(sheet, vm) { { turnId -> sheet.open(turnId, vm.forkState.value) } }
    val busyTurn = forkState.pending?.takeIf { it.sessionId == session?.id }?.turnId
    val actions = messageActionsFor(vm, session, projection, serverProtocol, replyChip, forkBlocks, onFork, busyTurn)
    // chat-view.tsx :4181: no origin band and no "Forked here" divider in the side variant.
    val sideVariant = LocalSideChat.current != null
    val lineage = remember(session, projection, sessions, sideVariant) { forkLineageFor(sideVariant, session, projection, sessions) }
    val sessionId = session?.id
    val turn = if (forkOn && sessionId != null) sheet.shownTurn(forkState) else null
    if (turn != null && sessionId != null) {
        ForkConfirmSheet(
            error = sheet.error(forkState)?.text,
            onConfirm = {
                sheet.close(vm.forkState.value)
                vm.forkSession(sessionId, turn)
            },
            onDismiss = { sheet.close(vm.forkState.value) },
        )
    }
    // The composer's chip is built in ChatScreen from the excerpt alone: its kind and ids reach the composer through the session's scroll holder.
    val scroll = session?.id?.let { rememberTranscriptScroll(it) }
    SideEffect { scroll?.contextChip = replyChip }
    // R8: the selection chip's wiring rides on the message actions (null below v183, in the side variant, without a native fork).
    val ask = remember(vm, session, projection, providers, serverProtocol, sideVariant, actions) {
        val id = session?.id
        if (actions == null || id == null) null else askOffer(session, projection, providers, serverProtocol, sideVariant) { chip -> vm.sideChat.ask(id, chip) }
    }
    val withAsk = remember(actions, ask?.waitText, ask == null) { if (ask == null) actions else actions?.withAsk(ask) }
    return ForkChat(withAsk, lineage)
}
