package com.tether.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.CompositionLocalProvider
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.text.CopyNoticeHost
import com.tether.app.ui.text.CopyNotices
import com.tether.app.ui.text.LocalCopyNotices
import com.tether.app.ui.text.SafeCopyClipboard
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import com.tether.app.ui.theme.LocalReducedMotion
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tether.app.protocol.model.SessionProjection
import com.tether.app.protocol.model.Vocab
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.tree.JsObj
import com.tether.app.ui.components.KeyClasses
import com.tether.app.ui.components.TetherKey
import com.tether.app.ui.components.TetherLayoutClass
import com.tether.app.ui.components.currentLayoutClass
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import com.tether.app.ui.theme.TetherTokens
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import java.time.ZoneId

/**
 * Observes row compositions (test seam for the long-transcript performance check): called with
 * the row's key every time a transcript row actually (re)composes. Null in production.
 */
internal val LocalChatRowObserver = staticCompositionLocalOf<((String) -> Unit)?> { null }

/** `.chat-scroll` padding and gaps for one skin × layout class (globals.css 4802-4827, 8457, 11235, 11930; studio.css 370-371, 453). */
internal class TranscriptSpacing(val padding: PaddingValues, val scrollGap: Dp, val turnGap: Dp)

internal fun transcriptSpacing(t: TetherTokens, phone: Boolean): TranscriptSpacing {
    val css = t.css
    return if (phone) {
                    TranscriptSpacing(PaddingValues(horizontal = 16.dp, vertical = 24.dp), scrollGap = 22.4.dp, turnGap = 16.dp)
                } else {
                    TranscriptSpacing(PaddingValues(horizontal = 32.dp, vertical = 32.dp), scrollGap = 28.dp, turnGap = 16.dp)
                }
}

/**
 * The transcript (chat-view.tsx `.chat-scroll`, 3317-3530): one lazy list of [ChatItem] rows with
 * stable keys, so a 5k-block session composes only what is on screen and a streaming delta
 * recomposes only the row it touched.
 *
 * Follow mode is the web's (chat-view.tsx:1825-1907): the view sticks to the newest content until
 * the reader scrolls UP by hand (a user drag — never inferred from position), and only the
 * "Jump to latest" key re-engages it. A bounded snapshot (v115) shows "Load N earlier turns" at
 * the top; tapping it asks for exactly those turns ([onFetchTurns] `(0, trimmedCount)`).
 */
@Composable
internal fun ChatTranscript(
    projection: SessionProjection,
    tree: JsObj?,
    showThinking: Boolean,
    onFetchTurns: (fromIndex: Int, toIndex: Int) -> Unit,
    modifier: Modifier = Modifier,
    roster: (@Composable () -> Unit)? = null,
    zone: ZoneId = ZoneId.systemDefault(),
    listState: LazyListState = rememberLazyListState(),
    /** ta-jyj0: the follow mode, hoisted with [listState] so a shell switch keeps both. */
    follow: FollowState = remember { FollowState() },
    /** ta-jyj0: where a recreated activity left the reader; put back once rows exist. */
    restore: TranscriptAnchor? = null,
    /** ta-twjm: the reader's activity-group toggles, hoisted with [listState] so a shell switch keeps them. */
    groupToggles: GroupToggles = rememberSaveable(saver = GroupToggles.Saver) { GroupToggles() },
    showTimeline: Boolean = true,
    /** ta-4vun: false where the host paints the well itself (only over its own region), so the part of this box that overflows the region over the composer's strip stays transparent, as the web's `.chat-scroll` is. */
    wellBackground: Boolean = true,
    /** T5.3: the in-chat find over this transcript (null: the bar is closed). */
    find: TranscriptFind? = null,
    richCodex: Boolean = false,
    richOpencode: Boolean = false,
    /**
     * T6.3: what the approval and question cards may do (read through [LocalConsent]). The default
     * is fail-closed: every card renders disabled with "Connect to answer" and nothing is sent.
     */
    consent: ConsentActions = ConsentActions.Unavailable,
    /** T6.6: what the notices' X and the limit card may do (fail-closed default: nothing is sent). */
    notices: NoticeActions = NoticeActions.Unavailable,
    /** T6.3: `capabilities?.interactiveApprovals !== false` (chat-view.tsx:1929). */
    showApprovals: Boolean = true,
    /** T6.4: open a finished background command's output (its transcript chip). Keep it stable. */
    onOpenCommand: (commandId: String) -> Unit = {},
    /**
     * T6.5 (T13.2's saved-copy rule): true only while this copy is live ([ChatFreshness.isLive]).
     * Otherwise the timeline never says a reply is on its way.
     */
    liveCopy: Boolean = false,
    /** ta-coik.19: this session's unresolved and given-up sends, drawn at the foot of the list. */
    sends: SendBubbles = SendBubbles.None,
    /**
     * ta-4711 (dashboard.tsx:1424-1445): the id of the request the Overview's "Review request" asked for, while this
     * session is the target's. The transcript brings that card to the viewport's centre, focuses it, and says so once
     * through [onReviewShown]; it never answers anything.
     */
    reviewFocus: String? = null,
    onReviewShown: () -> Unit = {},
    /** #273: AgentSession.handedOffFrom of the session shown: its "Continued from" strip leads the list and its first prompt row is labelled. */
    handedOffFrom: String? = null,
    /** #273: the session [handedOffFrom] names, while it is listed (null: unlisted, so the strip is words only). */
    handoffPeer: AgentSession? = null,
    onOpenSession: (String) -> Unit = {},
    /** W34: the server speaks protocol >= 151: the handover notices read the web's new words. */
    handoverV151: Boolean = false,
    /** #301: what the shown session's own handover changed (the "Continued from" strip's change row); null = none. */
    handoverChange: HandoverChangeView? = null,
    /** R9: a pending restart commit's force flag (the live row); null = none. Committing re-arms follow-to-bottom (A2, chat-view.tsx:3297). */
    restartLive: Boolean? = null,
) {
    // Round 3: the card store in scope (the chat screen's), or one saved here.
    val cardStates = rememberCardStates()
    CompositionLocalProvider(LocalConsent provides consent, LocalCardStates provides cardStates, LocalNoticeActions provides notices) {
        ChatTranscriptBody(projection, tree, showThinking, onFetchTurns, modifier, roster, zone, listState, follow, restore, groupToggles, showTimeline, find, richCodex, richOpencode, showApprovals, consent.sessionId, onOpenCommand, liveCopy, sends, wellBackground, reviewFocus, onReviewShown, handedOffFrom, handoffPeer, onOpenSession, handoverV151, handoverChange, restartLive)
    }
}

@Composable
private fun ChatTranscriptBody(
    projection: SessionProjection,
    tree: JsObj?,
    showThinking: Boolean,
    onFetchTurns: (fromIndex: Int, toIndex: Int) -> Unit,
    modifier: Modifier,
    roster: (@Composable () -> Unit)?,
    zone: ZoneId,
    listState: LazyListState,
    follow: FollowState,
    restore: TranscriptAnchor?,
    groupToggles: GroupToggles,
    showTimeline: Boolean,
    find: TranscriptFind?,
    richCodex: Boolean,
    richOpencode: Boolean,
    showApprovals: Boolean,
    consentSessionId: String?,
    onOpenCommand: (String) -> Unit,
    liveCopy: Boolean,
    sends: SendBubbles,
    wellBackground: Boolean,
    reviewFocus: String?,
    onReviewShown: () -> Unit,
    handedOffFrom: String?,
    handoffPeer: AgentSession?,
    onOpenSession: (String) -> Unit,
    handoverV151: Boolean,
    handoverChange: HandoverChangeView?,
    restartLive: Boolean?,
) {
    val t = LocalTetherTokens.current
    val phone = currentLayoutClass() == TetherLayoutClass.Phone
    val spacing = transcriptSpacing(t, phone)
    // T6.2: the reader's activity-group toggles, each remembered with the default it overrode
    // (a `<details open={default}>` resets when its default changes, as React drives it). The
    // reset is applied where the default is READ: the build reads a snapshot and reports each stale read,
    // and GroupToggles.resolve replays it on the main thread right after that build (builds run one at a
    // time, each from a fresh snapshot), so a toggle whose default changed is gone before any later build.
    // ta-coik.37: the rows, the timeline's prompts and every other per-change derivation are built OFF
    // the main thread (the last result shows meanwhile); the first build for a session is synchronous.
    // Everything the build reads is captured here, on the main thread, as immutable values: the toggles
    // as a snapshot of the map, never `groupToggles::resolve`.
    // A relative file mention is asked about again when the session's turn ends (active -> not active).
    val mentionExistence = LocalMentionExistence.current
    val turnActive = projection.activeTurnId != null
    val wasActive = remember(consentSessionId, mentionExistence) { booleanArrayOf(turnActive) }
    SideEffect {
        if (wasActive[0] && !turnActive) mentionExistence?.endTurn()
        wasActive[0] = turnActive
    }
    // v175: the card shows only when the host says the server speaks protocol >= 175 (ProposalActions.cardShown).
    val proposalCard = LocalProposalActions.current.cardShown
    // w105: the divider's mark, for the main chat only (a side chat's transcript is another session).
    val newSince = if (LocalSideChat.current == null) LocalNewSince.current?.mark else null
    val proposalViewport = remember { TranscriptViewport() }
    proposalViewport.scrollBy = { delta -> listState.scrollBy(delta) }
    val observer = LocalChatDerivationObserver.current
    val signedOutNotices = LocalSignedOutNotices.current
    val signedOut = signedOutNotices?.let { notices ->
        SignedOutRow(consentSessionId ?: projection.tetherSessionId, projection.accountAuth, projection.turnOrder.lastOrNull()).takeIf(notices::shows)
    }
    val rowInputs = remember(projection, tree, showThinking, zone, richCodex, groupToggles.version, showApprovals, consentSessionId, observer, handedOffFrom, handoverV151, proposalCard, restartLive, newSince, signedOut) {
        ChatRowsInputs(projection, tree, showThinking, zone, richCodex, showApprovals, consentSessionId, observer, handedOffFrom, handoverV151, proposalCard, restartLive, newSince, signedOut)
    }
    val rows = rememberDerived(
        sessionKey = consentSessionId ?: projection.tetherSessionId,
        inputs = rowInputs,
        capture = { groupToggles.snapshot() },
        // A stale toggle is dropped where its default was read (the replay on the main thread).
        onPublish = { built -> built.toggleReads.forEach { groupToggles.resolve(it.key, it.default) } },
    ) { toggles -> deriveChatRows(rowInputs, toggles) }
    // chat-view.tsx :4538-4554 (side variant): the copied turns stay hidden behind the prefix line until it is opened.
    val side = LocalSideChat.current
    val copiedTurns = remember(projection.turnOrder, side?.throughTurnId) { side?.let { sideCopiedTurns(projection.turnOrder, it.throughTurnId) }.orEmpty() }
    var prefixOpen by remember(side?.sessionId) { mutableStateOf(false) }
    val items = if (side != null && copiedTurns.isNotEmpty() && !prefixOpen) {
        remember(rows.items, copiedTurns) { val hide = copiedTurns.map { "$it/" }; rows.items.filterNot { item -> hide.any { item.key.startsWith(it) } } }
    } else {
        rows.items
    }
    val sidePrefix = if (copiedTurns.isNotEmpty()) 1 else 0
    val sideEmpty = side != null && projection.turnOrder.size == copiedTurns.size && sends.pending.isEmpty() && sends.failed.isEmpty()
    // ta-8hcc: the files this session touched go to the opener's stable holder (a relative mention is resolved when tapped);
    // it takes a new index only when the touched paths change, so a streaming delta publishes nothing.
    val fileOpener = LocalWorkspaceFileOpener.current
    val touchedKey = consentSessionId ?: projection.tetherSessionId
    SideEffect { fileOpener?.touched?.publish(touchedKey, rows.touched) }
    // L2: lazy keys must be unique or Compose throws; a repeated block id, run id or a command id
    // that spells another row's key gets an ordinal (the first keeps its own key).
    val lazyKeys = remember(items) { uniqueLazyKeys(items.map { it.key }) }
    // ta-4za3: an approval card is several host items (head, one per path entry, tail), so the host list is the
    // flat run of them; every index below (story points, find, the follow pin) is an index into this list.
    val host = remember(items) { hostRows(items) }
    val onToggleGroup: (ChatItem.ToolGroup) -> Unit = remember(groupToggles) { { group -> groupToggles.toggle(group) } }
    val toolRender = remember(richCodex, richOpencode, showThinking) { ToolRenderFlags(richCodex, richOpencode, showThinking) }
    // M2: the session's cwd rides on the projection (no ChatScreen argument); "" is none.
    val stepRowContext = remember(projection.cwd, richCodex, richOpencode, showThinking) { StepRowContext(projection.cwd.ifEmpty { null }, richCodex, richOpencode, showThinking = showThinking) }
    // #273: the successor's "Continued from" strip is the list's first item, before the roster.
    // W110 U2: a fork's origin band leads the list the same way (chat-view.tsx f9ac19b4 :4125-4140).
    val forkLineage = LocalForkLineage.current
    val forkBand = forkLineage?.origin
    val handoffStrip = !handedOffFrom.isNullOrEmpty()
    val fromStrip = (if (handoffStrip) 1 else 0) + (if (forkBand != null) 1 else 0) + sidePrefix + (if (sideEmpty) 1 else 0)
    // The "Forked here" divider sits above the first row of the fork's first turn of its own.
    val forkDividerRow = remember(host, forkLineage?.dividerTurnId) {
        forkLineage?.dividerTurnId?.let { turnId -> host.rows.indexOfFirst { it.item.key.startsWith("$turnId/") }.takeIf { it >= 0 } }
    }
    val leading = (if (roster != null) 1 else 0) + fromStrip

    // Story points: the conversation timeline rail (T6.5) indexes operator prompts. They come from
    // the tree (T2.2's faithful port of lib/conversation-story-points.ts) at the owner's limits.
    val storyPoints = rows.storyPoints
    val storyPointIndex = remember(storyPoints) {
        storyPoints.withIndex().associate { (i, sp) -> "${sp.turnId}:${sp.blockId}" to i }
    }
    val storyPointToLazyIndex = remember(items, storyPointIndex, leading, host) {
        val m = HashMap<Int, Int>()
        items.forEachIndexed { i, item ->
            if (item is ChatItem.Block && item.block.kind == Vocab.BLOCK_USER_MESSAGE) {
                storyPointIndex["${item.turnId}:${item.block.blockId}"]?.let { sp -> m[sp] = host.firstIndexOf[i] + leading }
            }
        }
        m
    }
    val itemKeyToSpIndex = remember(items, storyPointIndex) {
        val m = HashMap<Any, Int>()
        items.forEach { item ->
            if (item is ChatItem.Block && item.block.kind == Vocab.BLOCK_USER_MESSAGE) {
                storyPointIndex["${item.turnId}:${item.block.blockId}"]?.let { sp -> m[item.key] = sp }
            }
        }
        m
    }
    val hasTimeline = showTimeline && storyPoints.isNotEmpty()
    // conversation-timeline.module.css: the desktop rail docks left in the stage's gutter, the
    // mobile one right; here the layout class decides (the expanded layout is the web's desktop).
    // ta-8h5k (M2): the side is the web's own query, conversation-timeline.tsx:27 `(max-width: 63.99rem)`, which is
    // independent of the shell breakpoint: right below 1024 dp (the Phone class is below 768 and so is inside it).
    val narrow = phone || LocalConfiguration.current.screenWidthDp < 1024
    val timelineSide = if (narrow) TimelineSide.Right else TimelineSide.Left

    var sticky by follow::sticky
    // ta-jyj0: the reader's place from before the activity was recreated, by row key, put back before the
    // first measure that has rows (a reader who was following has none: the pin takes them to the end).
    val restored = remember { booleanArrayOf(restore == null) }
    if (!restored[0] && restore != null && items.isNotEmpty()) {
        restored[0] = true
        val at = if (restore.key == "subagent-roster") fromStrip else lazyKeys.indexOf(restore.key).takeIf { it >= 0 }?.plus(leading)
        // ta-gvyf: a place that names no row any more (trimmed, a pending-send / failed-send row, no key at all) puts the
        // reader at the latest message, as a chat opens; a list left at index 0 would open a non-following reader at the top.
        if (at != null) listState.requestScrollToItem(at, restore.offset) else sticky = true
    }
    // A card that shrinks above the reader must not move what they are reading.
    val proposalShrink = remember { ProposalShrinkAnchor() }
    remember(items) { proposalShrink.apply { rowsChanged(items, listState) } }
    val followGuard = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // A hand drag moving the content down = reading upward: stop following.
                if (source == NestedScrollSource.UserInput && available.y > 0f) sticky = false
                return Offset.Zero
            }
        }
    }
    // ta-coik.35: a scroll that is not a hand drag (TalkBack moving its focus to a row that is off screen
    // or partly cut, a switch control, a bring-into-view) never reaches the guard above, which sees only
    // pointer input. A reader moving up through the transcript leaves follow mode exactly as a hand drag
    // does. The follow code's own pins are exempt: the flag stays up for one frame after a pin, so the
    // collector below (which runs on the next snapshot apply) cannot read a pin as the reader's move.
    val ownScroll = remember { booleanArrayOf(false) }
    suspend fun pinToEnd(index: Int) {
        ownScroll[0] = true
        try {
            listState.scrollToItem(index, scrollOffset = Int.MAX_VALUE / 2)
            withFrameNanos { }
        } finally {
            ownScroll[0] = false
        }
    }
    LaunchedEffect(listState) {
        snapshotFlow { listState.lastScrolledBackward }
            .distinctUntilChanged()
            // ta-jyj0: a carried list state still holds its last direction; only a move seen here counts.
            .drop(1)
            .collect { backward -> if (backward && !ownScroll[0]) sticky = false }
    }
    // ta-jj9k (owner-directed): a reader who settles at the bottom (no scroll in progress, nothing further to scroll)
    // is at the latest message: following resumes and "Jump to latest" goes, as after a tap on it. The same rule as the
    // sub-agent panel's (SubagentRuns.kt). The web re-engages only on a click (chat-view.tsx:1942-1955); this is the
    // owner's ask. Not while a find match or a Review-request card is being shown (each stops following on purpose and
    // leaves the list at its end), and not under the follow code's own pins.
    val holdsPlace by rememberUpdatedState(find?.activeHit != null || reviewFocus != null)
    LaunchedEffect(listState) {
        // [laidOut]: before the first measure that has rows the list reports it cannot scroll forward; a reader put at
        // the top by a restore (or a screen that opens unfollowed) is not at the bottom for that.
        snapshotFlow { Triple(listState.isScrollInProgress, listState.canScrollForward, listState.layoutInfo.visibleItemsInfo.isNotEmpty()) }
            .collect { (scrolling, canForward, laidOut) ->
                if (laidOut && !scrolling && !canForward && !sticky && !holdsPlace && !ownScroll[0]) sticky = true
            }
    }
    // ta-coik.19: the send bubbles are the list's last rows; following the newest content follows them.
    // v192 (W122 OCB-C): the steers OpenCode holds behind a parked form follow the send bubbles (chat-view.tsx:4738).
    val pendingSteers = remember(projection) { pendingSteerBlocks(projection) }
    val sendRows = sends.pending.size + sends.failed.size + pendingSteers.size
    val lastIndex = host.rows.size + leading + sendRows - 1
    // A2 (chat-view.tsx:1942-1952, 3297): committing a restart re-arms follow-to-bottom so the pinned live row is scrolled into view.
    LaunchedEffect(restartLive != null) {
        if (restartLive != null) sticky = true
    }
    LaunchedEffect(items, sticky, sendRows) {
        if (sticky && lastIndex >= 0) pinToEnd(lastIndex)
    }
    // ta-coik.33: the newest row can grow after the rows were built (a card, an image or a long reply
    // laid out late), and the well can shrink under it (the keyboard, a banner): while following, the
    // view stays pinned to its bottom. Keyed on the last row's measured size and the viewport only, so
    // a scroll that is not a hand drag (TalkBack, a programmatic move) is never pulled back.
    LaunchedEffect(listState) {
        var before: LastRowLayout? = null
        snapshotFlow {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.takeIf { it.index == info.totalItemsCount - 1 }
            LastRowLayout(info.viewportSize, last?.index, last?.size)
        }
            .distinctUntilChanged()
            .collect { now ->
                val was = before
                before = now
                if (was == null) return@collect
                val resized = now.viewport != was.viewport
                val grew = now.index != null && now.index == was.index && now.size != was.size
                if (!resized && !grew) return@collect
                // Never from inside the layout pass that reported the change, and never against a
                // scroll already under way: on the next frame, if still following and not at the end.
                withFrameNanos { }
                if (sticky && listState.canScrollForward && !listState.isScrollInProgress) {
                    val end = listState.layoutInfo.totalItemsCount - 1
                    if (end >= 0) pinToEnd(end)
                }
            }
    }

    // T5.3 chat-view.tsx:2066-2074: land on the active OCCURRENCE, centred. A jump stops the
    // follow mode (so the next streamed delta does not pull the view away from the match), brings
    // the row holding it on screen (a lazy row far away is not composed), waits for its text to
    // report the mark's bounds ([LocalFindActiveMark]), and centres them.
    val activeHit = find?.activeHit
    val activeKey = activeHit?.let { "${it.turnId}/${it.blockId}#${it.ordinal}" }
    val mark = remember(activeKey) { arrayOfNulls<androidx.compose.ui.geometry.Rect>(1) }
    val viewport = remember { arrayOfNulls<androidx.compose.ui.geometry.Rect>(1) }
    val reduced = LocalReducedMotion.current
    LaunchedEffect(activeKey) {
        val hit = activeHit ?: return@LaunchedEffect
        sticky = false
        val row = items.indexOfFirst { it is ChatItem.Block && it.turnId == hit.turnId && it.block.blockId == hit.blockId }
        if (row < 0) return@LaunchedEffect
        val index = host.firstIndexOf[row] + leading
        if (listState.layoutInfo.visibleItemsInfo.none { it.index == index }) listState.scrollToItem(index)
        var frames = 0
        while (mark[0] == null && frames++ < FIND_REPORT_FRAMES) withFrameNanos { }
        withFrameNanos { }
        val at = mark[0] ?: return@LaunchedEffect
        val box = viewport[0] ?: return@LaunchedEffect
        val delta = at.center.y - box.center.y
        if (reduced) listState.scrollBy(delta) else listState.animateScrollBy(delta)
    }
    val reportMark: (androidx.compose.ui.geometry.Rect) -> Unit = { mark[0] = it }

    // chat-view.tsx :555-574 (jumpToMessage): the context chip's and the sent stub's jump to an agent message of THIS transcript.
    val jumpScroll = consentSessionId?.let { rememberTranscriptScroll(it) }
    val jumpScope = rememberCoroutineScope()
    val latestItems by rememberUpdatedState(items)
    val latestHost by rememberUpdatedState(host)
    val latestLeading by rememberUpdatedState(leading)
    val latestJumpReduced by rememberUpdatedState(reduced)
    val messageJump: (String, String) -> Unit = remember(listState) {
        { turnId, blockId ->
            if (turnId.isNotEmpty() && blockId.isNotEmpty()) {
                val row = latestItems.indexOfFirst { it is ChatItem.Block && it.turnId == turnId && it.block.blockId == blockId }
                if (row >= 0) {
                    val lazyIndex = latestHost.firstIndexOf[row] + latestLeading
                    val plan = planJump(listState, lazyIndex, latestJumpReduced)
                    if (plan.up) sticky = false
                    jumpScope.launch { runJump(listState, lazyIndex, plan) }
                }
            }
        }
    }
    DisposableEffect(jumpScroll, messageJump) {
        jumpScroll?.jumpTo = messageJump
        onDispose { if (jumpScroll?.jumpTo === messageJump) jumpScroll?.jumpTo = null }
    }

    // ta-8h5k (C2): from 48rem to 63.99rem the web's `.chat-scroll` pads 32 / 32 / 32 / 48 (top, right, bottom, left) and
    // the right-docked rail overlays that 32; it is not added beside it.
    // ta-xxda: the phone's is the same. The web's `.chat-scroll` pads 16 / 16 (studio.css:461) and the right-docked rail is
    // an absolute overlay (conversation-timeline.module.css:5-7: `position: absolute`, z 18, the page reserves no width for
    // it), so the card, bubbles and tool cards all end at W - 16 and the rail lies over the gutter and the right part of the
    // rows, as the app's own rail already does (it is a full-height overlay). Only the Left gutter (the desktop stage's
    // 3.4rem, globals.css:1446) is added beside the rows.
    val midBand = !phone && narrow
    val layoutPadding = PaddingValues(
        start = spacing.padding.calculateLeftPadding(LayoutDirection.Ltr) +
            if (midBand) 16.dp else if (hasTimeline && timelineSide == TimelineSide.Left) timelineColumnWidth(timelineSide) else 0.dp,
        end = spacing.padding.calculateRightPadding(LayoutDirection.Ltr),
        top = spacing.padding.calculateTopPadding(),
        bottom = spacing.padding.calculateBottomPadding(),
    )
    val layoutDirection = LocalLayoutDirection.current
    val noticeTrailingActionClearance = if (
        hasTimeline && timelineSide == TimelineSide.Right && layoutDirection == LayoutDirection.Ltr
    ) {
        (timelineColumnWidth(timelineSide) - layoutPadding.calculateRightPadding(layoutDirection)).coerceAtLeast(0.dp)
    } else {
        0.dp
    }

    // The space above a row (a card's later segments sit flush: the card paints its own seams).
    val gapAt: (Int, HostRow) -> androidx.compose.ui.unit.Dp = { index, r ->
        when {
            r.segment != null && r.segment.part != ApprovalPart.Head -> 0.dp
            index + leading == 0 -> 0.dp
            // G1 (studio.css:523 `.is-rows` gap 2px): every item of an OPEN group sits 2 dp under the one above, the first under the summary
            // too; an ungrouped row takes the turn / scroll gap below (globals.css:4867-4875), like the task row.
            r.item is ChatItem.Block && r.item.grouped || r.item is ChatItem.Denial && r.item.nested -> StepRowsGap
            // L5b: an anchored task row is a `.chat-turn` child (studio.css:407, gap 1rem); only the residue is a `.chat-scroll` child (:667).
            r.item is ChatItem.Task && !r.item.residue -> spacing.turnGap
            r.item.startsGroup -> spacing.scrollGap
            r.item.tight -> t.css.spaceSm
            else -> spacing.turnGap
        }
    }

    // ta-4711 (dashboard.tsx:1424-1445): "Review request" lands on the exact card. The card is brought to the
    // viewport's centre (`scrollIntoView({ block: "center" })`, instant: the web's scroll-behavior is auto, and the
    // list's ends clamp it), then focused (`focus({ preventScroll: true })`: the card itself, never its Allow), once
    // per request. Focus comes BEFORE the centring so the focused row stays pinned when the centring moves it off screen
    // (no bring-into-view afterwards). The move is the transcript's own, and the follow mode takes the web's rule on the
    // NET move: toward older rows it stops following (chat-view.tsx:1947-1955), a move down leaves it as it was.
    val reviewRequester = remember { FocusRequester() }
    val review = remember(reviewFocus, reviewRequester) { reviewFocus?.let { ReviewFocus(it, reviewRequester) } }
    val reviewCentred = remember { arrayOfNulls<String>(1) }
    val reviewShown by rememberUpdatedState(onReviewShown)
    val reviewDensity = LocalDensity.current
    LaunchedEffect(reviewFocus, items) {
        val id = reviewFocus
        if (id == null) {
            reviewCentred[0] = null
            return@LaunchedEffect
        }
        if (reviewCentred[0] == id) return@LaunchedEffect
        val row = items.indexOfFirst {
            (it is ChatItem.Approval && it.approval.requestId == id) || (it is ChatItem.Question && it.question.requestId == id)
        }
        // Not rendered yet: the next change of the rows runs this again (dashboard.tsx:1436-1438).
        if (row < 0) return@LaunchedEffect
        // Behind the follow code's own pin (declared above): the web's mount pin runs first, then the centring.
        while (ownScroll[0]) withFrameNanos { }
        val head = host.firstIndexOf[row] + leading
        val last = head + (if (row + 1 < items.size) host.firstIndexOf[row + 1] else host.rows.size) - host.firstIndexOf[row] - 1
        val gapHead = with(reviewDensity) { gapAt(head - leading, host.rows[head - leading]).toPx() }
        ownScroll[0] = true
        try {
            landOnReviewCard(listState, reviewRequester, head, last, gapHead) { sticky = false }
        } finally {
            ownScroll[0] = false
        }
        reviewCentred[0] = id
        reviewShown()
    }

    // ta-a5jl: the detail sheet's host: one sheet at a time, keyed "<turnId>/<blockId>", saved with the screen so it
    // survives a rotation and a process restore. [activityOpener] is what the rows call to open it.
    val openActivity = rememberSaveable { mutableStateOf<String?>(null) }
    val activityOpener = LocalActivityOpener.current ?: remember { ActivityOpener { openActivity.value = it }.also { o -> o.openKeyOf = { openActivity.value } } }
    val copyNotices = remember { CopyNotices() }
    // R8: "Ask in side chat" under a text selection, while the chat offers it (MessageActions.ask).
    val selectionAsk = LocalMessageActions.current?.ask
    val askLayer = remember { SelectionAskLayer() }
    Box(modifier.fillMaxSize().then(if (wellBackground) Modifier.background(chatWellColor(t)) else Modifier)) {
        CompositionLocalProvider(LocalFindActiveMark provides if (activeKey != null) reportMark else null, LocalCopyNotices provides copyNotices, LocalActivityOpener provides activityOpener, LocalStepRowContext provides stepRowContext, LocalTranscriptViewport provides proposalViewport, LocalMessageJump provides messageJump, LocalSelectionAskLayer provides if (selectionAsk != null) askLayer else null) {
        ProvideApprovalState {
        ProvideReviewFocus(review) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(followGuard)
                .onGloballyPositioned { viewport[0] = it.boundsInRoot(); proposalViewport.bounds = it.boundsInWindow() }
                .testTag("chat-transcript"),
            contentPadding = layoutPadding,
        ) {
            if (side != null && copiedTurns.isNotEmpty()) {
                item(key = "side-prefix", contentType = "side-prefix") {
                    SideChatPrefix(sidePrefixLabel(side.forkAt, copiedTurns.size, zone), prefixOpen, { prefixOpen = !prefixOpen })
                }
            }
            if (sideEmpty) item(key = "side-empty", contentType = "side-empty") { SideChatEmpty() }
            if (forkBand != null) {
                item(key = "fork-origin", contentType = "fork-origin") {
                    ForkOriginBand(forkBand, onOpenSession, Modifier.padding(top = t.css.spaceMd))
                }
            }
            if (handoffStrip) {
                item(key = "handoff-from", contentType = "handoff-from") {
                    HandoffNotice(HandoffVariant.From, handoffPeer, onOpenSession, Modifier.padding(top = t.css.spaceMd), change = handoverChange)
                }
            }
            if (roster != null) {
                item(key = "subagent-roster", contentType = "roster") { roster() }
            }
            itemsIndexed(
                host.rows,
                key = { index, r -> if (r.segment == null) lazyKeys[r.itemIndex] else "${lazyKeys[r.itemIndex]}/${r.segment.key}" },
                contentType = { _, r -> r.segment?.contentType ?: r.item.contentType() },
            ) { index, r ->
                val item = r.item
                val gap = gapAt(index, r)
                val marks = if (find != null && item is ChatItem.Block) {
                    findMarksFor(find.results, find.needle, find.activeHit, item.turnId, item.block.blockId)
                } else {
                    null
                }
                CompositionLocalProvider(LocalNoticeTrailingActionClearance provides noticeTrailingActionClearance) {
                    val forkDivider = index == forkDividerRow
                    if (forkDivider) ForkDivider(Modifier.padding(top = gap + t.css.spaceMd))
                    ChatRow(
                        item = item,
                        onFetchTurns = onFetchTurns,
                        modifier = Modifier.padding(top = if (forkDivider) t.css.spaceMd else gap),
                        find = marks,
                        toolRender = toolRender,
                        onToggleGroup = onToggleGroup,
                        onOpenCommand = onOpenCommand,
                        zone = zone,
                        segment = r.segment,
                    )
                }
            }
            // chat-view.tsx 90fbb9f :3730-3737 (issue #135): unresolved and abandoned sends at the foot of
            // the transcript, so a send is never invisible while in flight, reconnecting, or lost.
            items(sends.pending, key = { "pending-send:${it.key}" }, contentType = { "pending-send" }) { row ->
                PendingSendBubble(row, Modifier.padding(top = if (host.rows.size + leading == 0 && row === sends.pending.first()) 0.dp else spacing.scrollGap))
            }
            items(sends.failed, key = { "failed-send:${it.key}" }, contentType = { "failed-send" }) { row ->
                val first = host.rows.size + leading == 0 && sends.pending.isEmpty() && row === sends.failed.first()
                FailedSendBubble(row, { sends.onDismiss(row.key) }, Modifier.padding(top = if (first) 0.dp else spacing.scrollGap), onSendAgain = { sends.onSendAgain(row.key) })
            }
            // W122 OCB-C (chat-view.tsx:4738-4746): a steer OpenCode accepted behind a parked approval or question, not run yet: the
            // steered user bubble with its waiting note, until the turn that runs it takes it (or it is settled as not run).
            items(pendingSteers, key = { "pending-steer:${it.queueId}" }, contentType = { "pending-steer" }) { block ->
                val first = host.rows.size + leading == 0 && sends.isEmpty && block === pendingSteers.first()
                UserBubble(block, Modifier.padding(top = if (first) 0.dp else spacing.scrollGap).testTag(PENDING_STEER_TAG), attribution = null, copyText = block.text, railClearance = noticeTrailingActionClearance)
            }
        }
        }
        }
        }

        if (hasTimeline) {
            ConversationTimeline(
                points = storyPoints,
                listState = listState,
                storyPointToLazyIndex = storyPointToLazyIndex,
                itemKeyToSpIndex = itemKeyToSpIndex,
                side = timelineSide,
                liveCopy = liveCopy,
                zone = zone,
                onScrolledUp = { sticky = false },
                modifier = Modifier.align(if (timelineSide == TimelineSide.Right) AbsoluteAlignment.CenterRight else AbsoluteAlignment.CenterLeft),
            )
        }

        if (!sticky) {
            val scope = rememberCoroutineScope()
            // `.chat-jump`: a round charcoal cap at the well's bottom-right (globals.css:4776-4800).
            TetherKey(
                onClick = {
                    sticky = true
                    scope.launch { if (lastIndex >= 0) pinToEnd(lastIndex) }
                },
                classes = KeyClasses.ChatJump,
                icon = TetherIcons.ArrowDown,
                iconSize = 18.dp,
                contentDescription = tr("Jump to latest"),
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = t.css.spaceLg, bottom = t.css.spaceLg),
            )
        }

        if (selectionAsk != null) SelectionAskChipLayer(askLayer, selectionAsk, { listState.firstVisibleItemIndex * 1_000_003 + listState.firstVisibleItemScrollOffset })

        // ta-coik.64: information only: how many hidden controls the copied (exact) text holds.
        CopyNoticeHost(copyNotices, Modifier.align(Alignment.BottomCenter).padding(horizontal = t.css.spaceLg, vertical = t.css.spaceLg))

        // ta-a5jl: the open sheet reads its block from the projection on every change (never from the row list: an activity
        // group that closes as its run ends must not close the sheet), and closes when the block has left the projection.
        val sheetKey = openActivity.value
        if (sheetKey != null) {
            val target = remember(projection, tree, sheetKey, toolRender.showThinking) { activityTarget(projection, tree, sheetKey, toolRender.showThinking) }
            if (target == null) {
                LaunchedEffect(sheetKey) { openActivity.value = null }
            } else {
                val sheetAnchor = remember(projection.turnOrder, sheetKey) { activityKeyAnchor(projection, sheetKey) }
                CompositionLocalProvider(LocalCopyNotices provides copyNotices, LocalFileMentionAnchor provides sheetAnchor, LocalStepRowContext provides stepRowContext) {
                    ActivitySheet(
                        target = target,
                        flags = toolRender,
                        onDismiss = {
                            activityOpener.returnKey = sheetKey
                            openActivity.value = null
                        },
                    )
                }
            }
        }
        // The row that opened a closed sheet takes focus back (it asks while it is composed); the ask lapses after a frame or two.
        val returnKey = activityOpener.returnKey
        LaunchedEffect(returnKey) {
            if (returnKey != null) {
                withFrameNanos { }
                withFrameNanos { }
                activityOpener.returnKey = null
            }
        }
    }
}

/** One host-list row: an item, or one segment of an approval card (ta-4za3). */
internal class HostRow(val itemIndex: Int, val item: ChatItem, val segment: ApprovalSegment?)

/** The host list's rows for [items], and where each item's first row sits in them. */
internal class HostRows(val rows: List<HostRow>, val firstIndexOf: IntArray)

internal fun hostRows(items: List<ChatItem>): HostRows {
    val rows = ArrayList<HostRow>(items.size)
    val first = IntArray(items.size)
    items.forEachIndexed { i, item ->
        first[i] = rows.size
        if (item is ChatItem.Approval) GrantLayouts.of(item.approval).segments.forEach { rows.add(HostRow(i, item, it)) } else rows.add(HostRow(i, item, null))
    }
    return HostRows(rows, first)
}

/** ta-coik.33: what the follow mode watches of the layout: the viewport, and the newest row when it is on screen. */
private data class LastRowLayout(val viewport: androidx.compose.ui.unit.IntSize, val index: Int?, val size: Int?)

/** The transcript's canvas: `--ti-transcript` (studio.css:449, :466; light `--bg-panel`, dark `--bg-canvas`). */
internal fun chatWellColor(t: TetherTokens): androidx.compose.ui.graphics.Color =
    t.css.tiTranscript

private fun ChatItem.contentType(): String = when (this) {
    is ChatItem.Block -> block.kind
    else -> this::class.java.simpleName
}

/** One transcript row. Skippable: an equal [item] (same block instance) does not recompose. */
@Composable
private fun ChatRow(
    item: ChatItem,
    onFetchTurns: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
    find: FindMarks? = null,
    toolRender: ToolRenderFlags = ToolRenderFlags.Default,
    onToggleGroup: (ChatItem.ToolGroup) -> Unit = {},
    onOpenCommand: (String) -> Unit = {},
    zone: ZoneId = ZoneId.systemDefault(),
    segment: ApprovalSegment? = null,
) {
    val observer = LocalChatRowObserver.current
    if (observer != null) SideEffect { observer(item.key) }
    Box(modifier.fillMaxWidth()) {
        // T6.7: the transcript's words are selectable and copyable, as on the web, one row at a time:
        // a selection can never run across the transcript or into the header and composer (the
        // runaway selection the web fixed, globals.css:136-160). Rows that are controls, not
        // reading, stay out of it. ta-coik.64: a copy is the exact source text, as the browser's
        // ([SafeCopyClipboard] decodes the drawn tokens; the copy notice only informs).
        if (item.selectableText && item !is ChatItem.Question /* ta-bp5u: QuestionCard wraps its own words */) {
            SelectableRow(askTargetOf(item)) { ChatRowContent(item, onFetchTurns, find, toolRender, onToggleGroup, onOpenCommand, zone, segment) }
        } else {
            ChatRowContent(item, onFetchTurns, find, toolRender, onToggleGroup, onOpenCommand, zone, segment)
        }
    }
}

/** A key equal only to itself, with a constant hash: a new one rebuilds the nodes without moving rememberSaveable's keys below it. */
private class FreshRow {
    override fun hashCode(): Int = 0
}

/**
 * T6.7: one row's words in their own selection (a selection never runs across rows), copied through
 * [SafeCopyClipboard] (ta-coik.64: the exact source, the drawn tokens decoded). The row's keys still
 * take their taps; a key that must never join a selection says so itself ([NoticeDismissButton]).
 */
@Composable
internal fun SelectableRow(askTarget: AskTarget? = null, content: @Composable () -> Unit) {
    val base = androidx.compose.ui.platform.LocalClipboard.current
    val notices = LocalCopyNotices.current
    val clipboard = remember(base, notices) { SafeCopyClipboard(base, notices) }
    val askLayer = LocalSelectionAskLayer.current
    // A list row the LazyColumn reuses must get new selection nodes: foundation's toolbar handler node (1.12.1) keeps the menu it
    // last built across reuse, so a reused one can offer "Select all" only. This remember is fresh in a reused row, and so is the key.
    val fresh = remember { FreshRow() }
    key(fresh) {
        if (askLayer != null && askTarget != null) {
            // R8: a message's words wrap the OS callout so the transcript can draw "Ask in side chat" under the selection.
            AskSelectableRow(askLayer, askTarget, clipboard, content)
        } else {
            CompositionLocalProvider(androidx.compose.ui.platform.LocalClipboard provides clipboard) {
                SelectionContainer { content() }
            }
        }
    }
}

/** R8: where a row's selection may ask: a user message (no ids) or an agent message (its turn and block); any other row null. */
internal fun askTargetOf(item: ChatItem): AskTarget? {
    if (item !is ChatItem.Block) return null
    return when (item.block.kind) {
        Vocab.BLOCK_USER_MESSAGE -> AskTarget(null, null)
        Vocab.BLOCK_MESSAGE -> AskTarget(item.turnId, item.block.blockId)
        else -> null
    }
}

/**
 * T6.7: whether a row's words take part in text selection. r2: an ALLOWLIST: the blocks (bubbles),
 * denials, answered questions, outcome and session-error rows, a Codex turn's
 * plan / diff / review, and the continuation and retry markers. ta-coik.22: and, as on the web
 * (globals.css 90fbb9f sets no `user-select: none` on them), the cards and notices: the approval,
 * question and limit cards (and the scheduled resume), the provider, compaction and session
 * notices; their keys keep acting on a tap. Out stay the single-control rows (Load earlier, an activity row (ta-a5jl: a
 * tool call or thinking block, one button that opens the detail sheet, whose body is the selectable text), an
 * activity group's summary — `user-select: none` on the web too, globals.css :4611-4617 — and a
 * background command chip, a button on the web). A new row kind is out until it is added here.
 */
internal val ChatItem.selectableText: Boolean
    get() = when (this) {
        is ChatItem.Block -> !isActivityRow
        is ChatItem.Denial, is ChatItem.Answered, is ChatItem.Outcome, is ChatItem.SessionError,
        is ChatItem.TurnPlan, is ChatItem.TurnDiff, is ChatItem.TurnReview,
        is ChatItem.Continuation, is ChatItem.Retry,
        is ChatItem.Approval, is ChatItem.Question, is ChatItem.RateLimit,
        is ChatItem.ProviderNotice, is ChatItem.Compaction, is ChatItem.SessionNotice, is ChatItem.Proposal, is ChatItem.RestartLive,
        -> true
        is ChatItem.LoadEarlier, is ChatItem.SignedOut, is ChatItem.ToolGroup, is ChatItem.BgCommand, is ChatItem.Task, is ChatItem.NewSince -> false
    }

@Composable
private fun ChatRowContent(
    item: ChatItem,
    onFetchTurns: (Int, Int) -> Unit,
    find: FindMarks?,
    toolRender: ToolRenderFlags,
    onToggleGroup: (ChatItem.ToolGroup) -> Unit,
    onOpenCommand: (String) -> Unit,
    zone: ZoneId,
    segment: ApprovalSegment? = null,
) {
    run {
        when (item) {
            // T13.2: a saved copy cannot fetch them: say so instead of offering a dead key.
            is ChatItem.LoadEarlier -> if (LocalOlderTurnsUnavailable.current) OlderTurnsNotDownloaded() else LoadEarlierKey(item.count) {
                val range = loadEarlierRange(item.count)
                onFetchTurns(range.first, range.last + 1)
            }
            is ChatItem.NewSince -> NewSinceRow()
            is ChatItem.Continuation -> ContinuationMarker()
            is ChatItem.Block -> CompositionLocalProvider(
                LocalFileMentionAnchor provides remember(item.turnId, item.block.blockId) { FileMentionAnchor(item.turnId, item.block.blockId) },
            ) { when (item.block.kind) {
                Vocab.BLOCK_USER_MESSAGE -> UserBubble(item.block, timeLabel = item.timeLabel, find = find, attribution = item.attribution, copyText = item.block.text)
                Vocab.BLOCK_MESSAGE -> AgentBubble(item.block, timeLabel = item.timeLabel, find = find, copyText = item.block.text, turnId = item.turnId, head = item.replyLead)
                // ta-a5jl: a tool call and a thinking block are one compact row; the card / text is in the detail sheet.
                Vocab.BLOCK_THINKING -> ActivityThinkingRow(item.block, item.activityKey, live = item.liveThinking, turnOpen = item.turnOpen)
                Vocab.BLOCK_TOOL -> ActivityToolRow(item.raw ?: remember(item.block) { item.block.asTree() }, item.activityKey, item.grouped, item.denied)
                // T7.3: the v54 `!` command panel (command_output_started / _delta / _completed).
                COMMAND_OUTPUT_BLOCK -> remember(item.raw) { commandOutputView(item.raw) }?.let { CommandOutputPanel(it) }
                else -> {}
            } }
            is ChatItem.Denial -> PermissionDenialCard(item.denial, item.target, item.run, nested = item.nested)
            is ChatItem.Answered -> AnsweredQuestionCard(item.answered)
            is ChatItem.Retry -> item.turn.apiRetry?.let { ApiRetryMarker(it) }
            is ChatItem.Approval -> if (segment != null) ApprovalSegmentView(item.approval, segment) else ApprovalCard(item.approval)
            is ChatItem.Question -> QuestionCard(item.question, answered = item.answered)
            is ChatItem.Outcome -> OutcomeBadge(item.turn, interrupt = item.interrupt, zone = zone, at = item.at, restartMessageFollows = item.restartMessageFollows)
            is ChatItem.ProviderNotice -> ProviderNoticeRow(item.notice)
            is ChatItem.Compaction -> CompactionRow(item.compaction, providerLabel = item.providerLabel)
            is ChatItem.SessionNotice -> SessionNoticeRow(item.notice)
            is ChatItem.RestartLive -> RestartLiveRow(item.force)
            is ChatItem.RateLimit -> if (item.prompt.status == "awaiting_choice") RateLimitCard(item.prompt, zone = zone) else ScheduledResumeRow(item.prompt, zone = zone)
            is ChatItem.ToolGroup -> ToolActivityHeader(
                summary = item.summary,
                running = item.running,
                hasErrors = item.hasErrors,
                open = item.open,
                onToggle = { onToggleGroup(item) },
            )
            is ChatItem.TurnPlan -> CodexPlanCard(item.plan)
            is ChatItem.TurnDiff -> CodexUnifiedDiff(item.unifiedDiff)
            is ChatItem.TurnReview -> CodexReviewCard(item.review)
            is ChatItem.BgCommand -> BackgroundCommandChip(item.command) { onOpenCommand(item.command.commandId) }
            is ChatItem.SessionError -> SessionErrorRow(item.text, item.ts, zone)
            is ChatItem.SignedOut -> LocalSignedOutNotices.current?.Notice(item.row)
            is ChatItem.Proposal -> ProposalCard(item.proposal)
            is ChatItem.Task -> TaskRow(item.model)
        }
    }
}

/**
 * `.load-earlier-button` (globals.css:6320-6339): centred, 0.78rem muted, `--tint-xs` on a 1px
 * `--border` (= `--line`), `--radius-sm`, padded `space-xs space-md`, at least 44px tall.
 */
@Composable
private fun LoadEarlierKey(count: Int, onClick: () -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val shape = RoundedCornerShape(t.radiusSm)
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Row(
            Modifier
                .heightIn(min = 44.dp)
                .background(t.tintXs, shape)
                .border(1.dp, t.line, shape)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = t.css.spaceMd, vertical = t.css.spaceXs)
                .testTag(ChatItem.LOAD_EARLIER_KEY),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Text(loadEarlierLabel(count), style = type.body.copy(fontSize = 12.48.sp), color = t.muted)
        }
    }
}

/** T5.3: what the transcript needs from the find bar (chat-view.tsx findResults + the active hit). */
@androidx.compose.runtime.Immutable
internal class TranscriptFind(val results: FindResults, val needle: String, val activeHit: FindHit?)

/** How many frames the jump waits for the active mark's text to lay out and report. */
private const val FIND_REPORT_FRAMES = 10

/** T6.2: which renderer a tool block gets (chat-view.tsx `richCodex` / `richOpencode` gates). */
@androidx.compose.runtime.Immutable
internal data class ToolRenderFlags(val richCodex: Boolean, val richOpencode: Boolean, val showThinking: Boolean) {
    companion object {
        val Default = ToolRenderFlags(richCodex = false, richOpencode = false, showThinking = false)
    }
}

/** `BlockView` for a tool (chat-view.tsx:707-724): the engine's rich card when it has one, else the generic card. */
@Composable
internal fun ToolBlockView(block: JsObj, flags: ToolRenderFlags, nested: Boolean = false) {
    when {
        flags.richCodex && codexRichToolKind(block) != null -> CodexRichToolCard(block, nested)
        flags.richOpencode && opencodeRichToolKind(block) != null -> OpencodeRichToolCard(block, nested)
        else -> ToolCard(block, flags.showThinking, nested = nested)
    }
}

/** A reader's toggle of one activity group, and the default it overrode. */
internal data class GroupToggle(val default: Boolean, val open: Boolean)

/**
 * The reader's group toggles. [resolve] is the only reader: a toggle recorded against another
 * default is dropped there and then (React re-sets `open` when the prop changes), so it can never
 * come back even if the default flips twice between two builds of the rows. [version] is the
 * snapshot state a toggle bumps to rebuild the rows; a drop needs no rebuild (the row just built
 * already shows the default).
 */
internal class GroupToggles(initial: Map<String, GroupToggle> = emptyMap()) {
    private val map = HashMap(initial)
    var version by androidx.compose.runtime.mutableIntStateOf(0)
        private set

    fun resolve(key: String, default: Boolean): Boolean {
        val toggle = map[key] ?: return default
        if (toggle.default != default) {
            map.remove(key)
            return default
        }
        return toggle.open
    }

    fun toggle(group: ChatItem.ToolGroup) {
        map[group.key] = GroupToggle(group.defaultOpen, !group.open)
        version++
    }

    fun snapshot(): Map<String, GroupToggle> = HashMap(map)

    companion object {
        /** One toggle as plain text: the default it overrode, whether it is open, then the group's key. */
        fun encodeEntry(key: String, v: GroupToggle): String = "${if (v.default) 1 else 0}${if (v.open) 1 else 0}$key"
        fun decodeEntry(raw: String): Pair<String, GroupToggle> = raw.substring(2) to GroupToggle(raw[0] == '1', raw[1] == '1')

        val Saver: Saver<GroupToggles, Any> = Saver(
            save = { store -> ArrayList(store.snapshot().map { (k, v) -> encodeEntry(k, v) }) },
            restore = { saved ->
                @Suppress("UNCHECKED_CAST")
                GroupToggles((saved as List<String>).associate { decodeEntry(it) })
            },
        )
    }
}

/** The engine gates: `provider` + `engineGeneration` (chat-view.tsx:2122-2127). */
fun isRichCodexSession(provider: String?, engineGeneration: String?): Boolean =
    provider == "codex" && engineGeneration == "codex-app-server-v2"

fun isRichOpencodeSession(provider: String?, engineGeneration: String?): Boolean =
    provider == "opencode" && engineGeneration == "opencode-serve-v2"

/** L2: [keys] made unique, in order: the first keeps its key, a repeat gets the lowest free "<key>#<n>". */
internal fun uniqueLazyKeys(keys: List<String>): List<String> {
    val used = HashSet<String>(keys.size * 2)
    return keys.map { k -> uniqueKey(k, used) }
}

/** [key], or the lowest "<key>#<n>" not in [used]; records the result in [used]. */
internal fun uniqueKey(key: String, used: MutableSet<String>): String {
    if (used.add(key)) return key
    var n = 1
    while (!used.add("$key#$n")) n++
    return "$key#$n"
}
