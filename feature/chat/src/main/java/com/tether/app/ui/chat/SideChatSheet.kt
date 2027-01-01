package com.tether.app.ui.chat

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tether.app.client.ReplyChip
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.serverSentence
import com.tether.app.ui.TetherViewModel
import com.tether.app.ui.components.CssBorder
import com.tether.app.ui.components.SpinningIcon
import com.tether.app.ui.components.cssSurface
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.prefs.UiPrefs
import com.tether.app.ui.theme.LocalReducedMotion
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import com.tether.app.ui.theme.TetherDimens

const val SIDE_CHAT_SHEET_TAG = "side-chat-sheet"
const val SIDE_CHAT_HANDLE_TAG = "side-chat-handle"
const val SIDE_CHAT_KEEP_TAG = "side-chat-keep"
const val SIDE_CHAT_CLOSE_TAG = "side-chat-close"
const val SIDE_CHAT_RETRY_TAG = "side-chat-retry"
const val SIDE_CHAT_PREFIX_TAG = "side-chat-prefix"
val SIDE_CHAT_STARTING: String get() = tr("Starting side chat…")
val SIDE_CHAT_NOTE: String get() = tr("Temporary fork of this session · Close archives it")
val SIDE_CHAT_CLOSE_DESCRIPTION: String get() = tr("Close side chat")
val SIDE_CHAT_EMPTY_TITLE: String get() = tr("Ask about the selection")
val SIDE_CHAT_EMPTY_HINT: String get() = tr("Your main chat stays as it is.")
val SIDE_CHAT_PLACEHOLDER_FIRST: String get() = tr("Ask about the selection…")
val SIDE_CHAT_PLACEHOLDER_NEXT: String get() = tr("Message the side chat…")

/** side-chat-panel.tsx :81: a handle drag past this closes the side chat; less springs back. */
val SIDE_CHAT_DRAG_CLOSE = 48.dp

/**
 * chat-view.tsx `variant="side"` (:1734, 2565, 4181, 4538-4554): what the side chat's own chat is told. Provided by [SideChatHost] around
 * the ONE ChatScreen it composes, and read by the leaves that change (the transcript, the composer, the swimlane): ChatScreen's own body
 * stays as it was (it is at the compiler's data-flow limit).
 */
@Stable
class SideChatEnv(
    val sourceName: String,
    val sessionId: String,
    /** The seed's counter: a new one focuses the composer and replaces its chip (dashboard.tsx seed.seq). */
    val seq: Long,
    /** `forkedFrom.throughTurnId` / `.at`: the copied conversation the prefix line stands for. */
    val throughTurnId: String?,
    val forkAt: Long?,
)

val LocalSideChat = staticCompositionLocalOf<SideChatEnv?> { null }

/**
 * True while the shell draws something over the chat stage whose Back the shell's own handler takes (Telemetry, the drawer, the
 * `⋯` menu, the links popover). The stage stays composed under it, and a Back handler composed later takes the press first, so
 * every Back handler in the stage is off while this is true: Back closes what is on top, whatever order the two were mounted in.
 */
val LocalStageCovered = androidx.compose.runtime.compositionLocalOf { false }

/** chat-view.tsx :4538-4554: "Conversation up to HH:MM · N turns" (N = the through-turn's place, from 1). */
internal fun sidePrefixLabel(forkAt: Long?, turns: Int, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String {
    val time = forkAt?.let { forkTimeLabel(it, zone).substringAfter(", ") }
    return if (time != null) {
        trn(turns, "Conversation up to {time} · {n} turn", "Conversation up to {time} · {n} turns", "time" to time)
    } else {
        trn(turns, "Conversation up to {n} turn", "Conversation up to {n} turns")
    }
}

/** The side chat's copied turns: those up to and including `throughTurnId` (hidden until the prefix line is opened). */
internal fun sideCopiedTurns(turnOrder: List<String>, throughTurnId: String?): List<String> {
    val i = throughTurnId?.let { turnOrder.indexOf(it) } ?: -1
    return if (i < 0) emptyList() else turnOrder.subList(0, i + 1)
}

/** The prefix line (button, `.side-prefix`): [open] turns its chevron and shows the copied turns. */
@Composable
internal fun SideChatPrefix(label: String, open: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Row(
        modifier
            .fillMaxWidth()
            .padding(top = t.css.spaceMd, bottom = 12.dp)
            .heightIn(min = 32.dp)
            .cssSurface(RoundedCornerShape(t.css.rMd), border = CssBorder(1.dp, t.line))
            .clickable(role = Role.Button, onClick = onToggle)
            .semantics { stateDescription = if (open) tr("Expanded") else tr("Collapsed") }
            .padding(horizontal = 10.dp)
            .testTag(SIDE_CHAT_PREFIX_TAG),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(TetherIcons.ChevronRight, contentDescription = null, tint = t.muted, modifier = Modifier.size(14.dp).rotate(if (open) 90f else 0f))
        Text(label, color = t.muted, style = type.body.copy(fontSize = 12.sp, fontWeight = FontWeight(600)), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The empty state of a side chat with no turn of its own (chat-view.tsx :4752-4756). */
@Composable
internal fun SideChatEmpty(modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Column(modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(SIDE_CHAT_EMPTY_TITLE, color = t.white, style = type.body.copy(fontSize = 15.sp, fontWeight = FontWeight(650)))
        Text(SIDE_CHAT_EMPTY_HINT, color = t.muted, style = type.body.copy(fontSize = 13.sp))
    }
}

/** What the sheet shows in its body. */
sealed interface SideChatBody {
    data object Starting : SideChatBody
    data class Error(val text: String) : SideChatBody
    data object Open : SideChatBody
}

/**
 * side-chat-panel.tsx :25-131 (phone sheet, globals.css :11644-11663, 11718-11729): the handle, the head (title over "from <source>",
 * Keep as session, Close), the note and the body. Android Back is consumed here and never closes (the web's Escape only dismisses the
 * inner layer it is in: the layers inside are dialogs or inner Back handlers composed after this one, which win). While the shell covers
 * the stage ([LocalStageCovered]: Telemetry, the drawer, a menu) this handler is off, so Back closes that surface and the sheet stays.
 */
@Composable
fun SideChatSheet(
    sourceName: String,
    body: SideChatBody,
    onRetry: () -> Unit,
    onKeep: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    // Q2: composed BEFORE the content, so an inner BackHandler (a menu, the stop panel) is registered later and takes the press first.
    // Off while the shell covers the stage (Telemetry, the drawer, a menu): the shell's Back closes that surface first.
    BackHandler(enabled = !LocalStageCovered.current) { }
    val reduced = LocalReducedMotion.current
    val shown = remember { MutableTransitionState(reduced).apply { targetState = true } }
    val density = LocalDensity.current
    var drag by remember { mutableFloatStateOf(0f) }
    val closeAt = with(density) { SIDE_CHAT_DRAG_CLOSE.toPx() }
    AnimatedVisibility(shown, modifier, enter = slideInVertically(tween(if (reduced) 0 else 200)) { it }) {
        Column(
            Modifier
                .fillMaxSize()
                .offset { androidx.compose.ui.unit.IntOffset(0, drag.toInt().coerceAtLeast(0)) }
                .cssSurface(RoundedCornerShape(topStart = t.radiusLg, topEnd = t.radiusLg), background = t.css.bgPanel, border = null)
                .topBorder(t.lineStrong, t.radiusLg)
                .semantics { paneTitle = tr("Side chat") }
                .testTag(SIDE_CHAT_SHEET_TAG),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(20.dp)
                    .pointerInput(closeAt) {
                        // side-chat-panel.tsx :81: the finger's whole travel counts (the web follows it from the press), not what is left after the touch slop.
                        detectVerticalDragGestures(
                            onDragStart = { drag = viewConfiguration.touchSlop },
                            onDragEnd = { if (drag > closeAt) onClose() else drag = 0f },
                            onDragCancel = { if (drag > closeAt) onClose() else drag = 0f }, // side-chat-panel.tsx:75-81: pointercancel runs the close check
                        ) { change, amount ->
                            change.consume()
                            drag = (drag + amount).coerceAtLeast(0f)
                        }
                    }
                    .testTag(SIDE_CHAT_HANDLE_TAG),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.width(36.dp).height(4.dp).background(t.lineStrong, RoundedCornerShape(2.dp)))
            }
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 16.dp, end = 4.dp).drawBottomLine(t.line),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(TetherIcons.MessagesSquare, contentDescription = null, tint = t.white, modifier = Modifier.size(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(tr("Side chat"), color = t.white, style = type.body.copy(fontSize = 16.sp, fontWeight = FontWeight(650)), modifier = Modifier.semantics { heading() })
                    Text(tr("from {sourceName}", "sourceName" to sourceName), color = t.muted, style = type.body.copy(fontSize = 13.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                val canKeep = body is SideChatBody.Open
                Row(
                    Modifier
                        .height(40.dp)
                        .alpha(if (canKeep) 1f else 0.55f)
                        .cssSurface(RoundedCornerShape(t.css.rMd), background = t.css.bgPanel, border = CssBorder(1.dp, t.lineStrong))
                        .clickable(enabled = canKeep, role = Role.Button, onClick = onKeep)
                        .padding(horizontal = 10.dp)
                        .testTag(SIDE_CHAT_KEEP_TAG),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(TetherIcons.BookmarkPlus, contentDescription = null, tint = t.white, modifier = Modifier.size(14.dp))
                    Text(tr("Keep as session"), color = t.white, style = type.body.copy(fontSize = 13.sp, fontWeight = FontWeight(600)), maxLines = 1)
                }
                Box(
                    Modifier
                        .size(TetherDimens.touchTargetDp)
                        .clickable(role = Role.Button, onClick = onClose)
                        .semantics { contentDescription = SIDE_CHAT_CLOSE_DESCRIPTION }
                        .testTag(SIDE_CHAT_CLOSE_TAG),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(TetherIcons.X, contentDescription = null, tint = t.muted, modifier = Modifier.size(16.dp))
                }
            }
            Text(
                SIDE_CHAT_NOTE,
                color = t.muted,
                style = type.body.copy(fontSize = 12.sp),
                modifier = Modifier.fillMaxWidth().background(t.css.bgRaised).drawBottomLine(t.line).padding(horizontal = 16.dp, vertical = 6.dp),
            )
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (body) {
                    SideChatBody.Starting -> Row(
                        Modifier.padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SpinningIcon(TetherIcons.Loader, tint = t.muted, size = 16.dp)
                        Text(SIDE_CHAT_STARTING, color = t.muted, style = type.body.copy(fontSize = 14.sp))
                    }
                    is SideChatBody.Error -> Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(serverSentence(body.text), color = t.danger, style = type.body.copy(fontSize = 14.sp, fontWeight = FontWeight(600)), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive })
                        Box(
                            Modifier
                                .heightIn(min = TetherDimens.touchTargetDp)
                                .clickable(role = Role.Button, onClick = onRetry)
                                .testTag(SIDE_CHAT_RETRY_TAG),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Box(
                                Modifier
                                    .height(30.dp)
                                    .cssSurface(RoundedCornerShape(t.css.rMd), border = CssBorder(1.dp, t.lineStrong))
                                    .padding(horizontal = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) { Text(tr("Try again"), color = t.white, style = type.body.copy(fontSize = 13.sp, fontWeight = FontWeight(600))) }
                        }
                    }
                    SideChatBody.Open -> content()
                }
            }
        }
    }
}

/**
 * globals.css:11720 (phone sheet): `border-left: 0; border-top: 1px solid var(--border-strong)` on the rounded top: the stroke follows the
 * two top corners and tapers to nothing at their sides (the ring between the outer rounded top and the same shape moved down by the width).
 */
private fun Modifier.topBorder(color: androidx.compose.ui.graphics.Color, radius: androidx.compose.ui.unit.Dp): Modifier = drawBehind {
    val bw = 1.dp.toPx()
    val r = radius.toPx()
    val zero = androidx.compose.ui.geometry.CornerRadius.Zero
    val outer = androidx.compose.ui.graphics.Path().apply {
        addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, size.width, size.height, androidx.compose.ui.geometry.CornerRadius(r), androidx.compose.ui.geometry.CornerRadius(r), zero, zero))
    }
    val inner = androidx.compose.ui.graphics.Path().apply {
        val c = androidx.compose.ui.geometry.CornerRadius(r, (r - bw).coerceAtLeast(0f))
        addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, bw, size.width, size.height, c, c, zero, zero))
    }
    val ring = androidx.compose.ui.graphics.Path.combine(androidx.compose.ui.graphics.PathOperation.Difference, outer, inner)
    drawPath(ring, color)
}

private fun Modifier.drawBottomLine(color: androidx.compose.ui.graphics.Color): Modifier = drawBehind {
    val w = 1.dp.toPx()
    drawRect(color, topLeft = androidx.compose.ui.geometry.Offset(0f, size.height - w), size = androidx.compose.ui.geometry.Size(size.width, w))
}

/** dashboard.tsx:2883: bumped by Keep and Close; the main composer takes focus when it changes (read in [Composer], provided by [SideChatMainSignals]). */
val LocalMainComposerFocusSeq = staticCompositionLocalOf { 0 }

/** The words Keep announces (dashboard.tsx:1081, polite), and the tag of the 1dp node that carries them. */
val SIDE_CHAT_KEPT_ANNOUNCEMENT: String get() = tr("Kept as a session")
const val SIDE_CHAT_ANNOUNCE_TAG = "side-chat-announce"

/** The side chat model's two counters turned into what the screen does (dashboard.tsx:1078-1094, 2883): see [MainSideChatSignals]. */
@Composable
fun SideChatMainSignals(vm: TetherViewModel, content: @Composable () -> Unit) {
    val focus by vm.sideChat.mainComposerFocusSeq.collectAsStateWithLifecycle()
    val kept by vm.sideChat.keptAnnouncementSeq.collectAsStateWithLifecycle()
    MainSideChatSignals(focus, kept, content)
}

/**
 * [content] (the main chat) sees [focusSeq] through [LocalMainComposerFocusSeq]; a 1dp polite live region (empty until [keptSeq] has moved) says
 * "Kept as a session" (a zero-width mark on every second one so the same words are announced again, as dashboard.tsx:1081 does). Emits
 * into the caller's box.
 */
@Composable
internal fun MainSideChatSignals(focusSeq: Int, keptSeq: Int, content: @Composable () -> Unit) {
    val keptAtMount = remember { keptSeq }
    CompositionLocalProvider(LocalMainComposerFocusSeq provides focusSeq, content = content)
    // ta-rk9b: mounted up front and empty (the web's span is always there, dashboard.tsx:1081), so the first Keep changes the text of a node TalkBack
    // already knows and is announced; a node first created by the Keep sends no change event for itself.
    val said = if (keptSeq == keptAtMount) "" else SIDE_CHAT_KEPT_ANNOUNCEMENT + if (keptSeq % 2 == 0) "\u200b" else ""
    Box(Modifier.size(1.dp).semantics { liveRegion = LiveRegionMode.Polite; contentDescription = said }.testTag(SIDE_CHAT_ANNOUNCE_TAG))
}

/**
 * dashboard.tsx :2806-2868: the side chat of the session on screen, over the chat slot (transcript and composer, never the header).
 * The side chat is an ordinary session of its own: ONE [ChatScreen] over it, told it is the side variant through [LocalSideChat], with a
 * scroll store of its own (the main chat's holds one position and would lose it).
 */
@Composable
fun SideChatHost(
    vm: TetherViewModel,
    prefs: UiPrefs,
    workspaceRoot: String?,
    activeSession: AgentSession?,
    settingsOpen: Boolean,
    modifier: Modifier = Modifier,
    /** ta-b118: the main chat's own background-work press and state, for the side composer's chip and line. */
    telemetryOpen: Boolean = false,
    onOpenBackgroundBand: () -> Unit = {},
) {
    val ui by vm.sideChat.state.collectAsStateWithLifecycle()
    val reply by vm.sideChat.reply.collectAsStateWithLifecycle()
    val current = ui ?: return
    // dashboard.tsx :1052, :1061: the sheet is hidden while the browser pane is open, and an Ask closes the pane.
    val browser = LocalBrowserOpenState.current
    LaunchedEffect(current.seed.seq) { browser?.close?.invoke() }
    val browserOpen = browser?.open == true
    val visible = remember(current, reply, activeSession?.id, settingsOpen, browserOpen) { vm.sideChat.visible(activeSession?.id, settingsOpen, browserOpen) }
    if (!visible || activeSession == null) return
    val sessions by vm.displaySessions.collectAsStateWithLifecycle()
    val projections by vm.client.projections.collectAsStateWithLifecycle()
    val sideId = vm.sideChat.shownSessionId(current)
    val error = vm.sideChat.shownError(current)
    val side = sideId?.let { id -> sessions.firstOrNull { it.id == id } }
    val body = when {
        error != null -> SideChatBody.Error(error)
        side != null -> SideChatBody.Open
        else -> SideChatBody.Starting
    }
    val name = activeSession.name?.takeIf { it.isNotBlank() } ?: tr("this session")
    val trees by vm.client.projectionTrees.collectAsStateWithLifecycle()
    val mainWork = rememberBackgroundWork(vm, activeSession, trees[activeSession.id])
    // dashboard.tsx key={sideChat.sourceId}: another source is another panel.
    androidx.compose.runtime.key(current.sourceId) {
        SideChatSheet(
            sourceName = name,
            body = body,
            onRetry = vm.sideChat::retry,
            onKeep = vm.sideChat::keep,
            onClose = vm.sideChat::close,
            modifier = modifier.fillMaxSize().padding(top = 2.dp),
        ) {
            if (side != null) {
                CompositionLocalProvider(LocalSideMainWork provides mainWork) {
                    SideChatChat(vm, prefs, workspaceRoot, side, projections[side.id], current.seed.chip, current.seed.seq, name, telemetryOpen, onOpenBackgroundBand)
                }
            }
        }
    }
}

@Composable
private fun SideChatChat(
    vm: TetherViewModel,
    prefs: UiPrefs,
    workspaceRoot: String?,
    side: AgentSession,
    projection: com.tether.app.protocol.model.SessionProjection?,
    chip: ReplyChip,
    seq: Long,
    sourceName: String,
    telemetryOpen: Boolean,
    onOpenBackgroundBand: () -> Unit,
) {
    // The side ChatView mounts: attach it as the web does (use-tether.ts :1568 / chat-view.tsx :1875).
    LaunchedEffect(side.id) { vm.client.attachMounted(side.id) }
    // Each new seed seq puts the selection in the side composer (chat-view.tsx :2565), replacing any chip.
    LaunchedEffect(side.id, seq) { vm.replyTo(side.id, chip) }
    val origin = side.forkOrigin
    val env = remember(side.id, seq, origin, sourceName) { SideChatEnv(sourceName, side.id, seq, origin?.throughTurnId, origin?.at) }
    val store = remember(side.id) { TranscriptScrollStore() }
    SideChatLocals(side, env, store) {
        // chat-view.tsx :2092: Ctrl/Cmd+F is the main chat's (the side variant has no find): consumed above ChatScreen's own handler.
        Box(
            Modifier.fillMaxSize().consumeCtrlF(),
        ) {
            ChatScreen(
                vm = vm,
                session = side,
                projection = projection,
                workspaceRoot = workspaceRoot,
                prefs = prefs,
                modifier = Modifier.fillMaxSize(),
                showWorkspaceHeader = false,
                telemetryOpen = telemetryOpen,
                onOpenBackgroundBand = onOpenBackgroundBand,
            )
        }
    }
}

/** What the side ChatView reads about itself: the shell's [LocalChatArchived] is the main chat's, not this one's (GH #350). */
@Composable
internal fun SideChatLocals(side: AgentSession, env: SideChatEnv, store: TranscriptScrollStore, content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalSideChat provides env,
        LocalTranscriptScrollStore provides store,
        LocalChatArchived provides side.runtimeArchived,
        content = content,
    )
}

private fun Modifier.consumeCtrlF(): Modifier = onPreviewKeyEvent { event ->
    (event.isCtrlPressed || event.isMetaPressed) && event.key == Key.F
}
