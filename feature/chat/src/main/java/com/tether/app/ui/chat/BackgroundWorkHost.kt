package com.tether.app.ui.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tether.app.protocol.helpers.BackgroundWork
import com.tether.app.protocol.helpers.BackgroundWorkRow
import com.tether.app.protocol.helpers.BgStopState
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.helpers.RestartEngineUi
import com.tether.app.protocol.tree.JsArr
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.arr
import com.tether.app.protocol.tree.obj
import com.tether.app.protocol.tree.str
import com.tether.app.ui.TetherViewModel

/**
 * background-work.tsx:56-199 `useBackgroundWorkOwner`: the open session's background-work rows between turns (never read-only, never
 * on a server below 157, where "each one has a Stop" would be false) and their per-row Stop state. The Inspector band and the phone
 * line each call [rememberBackgroundWork]: the fold is idempotent and its model lives in the view model, so both read ONE state.
 */
@Immutable
class BackgroundWorkUi(
    /** The visible rows: empty while a turn runs (`busy`), on a read-only session, and below protocol 157. */
    val rows: List<BackgroundWorkRow>,
    val states: Map<String, BgStopState>,
    /** `tap(row)`: a Stopping row does nothing; otherwise one `stop-background` frame, and the row is Stopping when it went out. */
    val tap: (BackgroundWorkRow) -> Unit,
) {
    val words: BackgroundWork.ChipWords get() = BackgroundWork.chipWords(rows, states)

    companion object {
        val None = BackgroundWorkUi(emptyList(), emptyMap()) {}
    }
}

/**
 * ta-b118: inside the side chat, the MAIN session's work (dashboard.tsx:2437: the side ChatView sits in the one
 * `BackgroundWorkContext`, whose rows are the open session's). Provided by [SideChatHost].
 */
internal val LocalSideMainWork = compositionLocalOf { BackgroundWorkUi.None }

@Composable
fun rememberBackgroundWork(vm: TetherViewModel, session: AgentSession?, state: JsObj?): BackgroundWorkUi {
    // The side chat never folds rows of its own: one owner, the open session's (a second scope would also reset its Stop states).
    if (LocalSideChat.current != null) return LocalSideMainWork.current
    val providers by vm.client.providers.collectAsStateWithLifecycle()
    val replies by vm.client.backgroundStopReplies.collectAsStateWithLifecycle()
    val protocol by vm.client.serverProtocolVersion.collectAsStateWithLifecycle()
    val held by vm.backgroundStop.collectAsStateWithLifecycle()
    val persistent = session != null && providers.firstOrNull { it.id == session.provider }?.capabilities?.persistentSessions == true
    val runs = remember(state) { collectSubagentRuns(state) }
    val all = remember(session, state, persistent, runs, protocol) { backgroundRowsOf(session, state, persistent, protocol, runs) }
    val scope = BackgroundWork.scopeKey(session?.id ?: "", replies.epoch, session?.engineGeneration)
    val folded = remember(held, scope, session?.id, replies, all) {
        BackgroundWork.fold(
            held, scope, session?.id ?: "", replies.epoch,
            replies.byKey.mapValues { (_, r) -> BackgroundWork.StopReplyIn(r.status, r.error, r.n) },
            all,
        )
    }
    SideEffect { if (folded !== held) vm.backgroundStop.value = folded }
    val busy = backgroundTurnRunning(state)
    val visible = remember(all, folded.states) { BackgroundWork.visible(all, folded.states) }
    val sessionId = session?.id
    val tap = remember(vm, sessionId, scope, all) {
        { row: BackgroundWorkRow ->
            if (sessionId != null) {
                vm.backgroundStop.value = BackgroundWork.press(vm.backgroundStop.value, scope, row) { vm.client.stopBackground(sessionId, row.target) }
            }
        }
    }
    return remember(busy, visible, folded.states, tap) { backgroundWorkUi(busy, visible, folded.states, tap) }
}

/** background-work.tsx:162: while a turn runs (`busy`) the visible rows are none. */
internal fun backgroundWorkUi(busy: Boolean, visible: List<BackgroundWorkRow>, states: Map<String, BgStopState>, tap: (BackgroundWorkRow) -> Unit) =
    BackgroundWorkUi(if (busy) emptyList() else visible, states, tap)

/** A turn is open: the rows are not shown between nothing and nothing (background-work.tsx:162 `busy`). */
internal fun backgroundTurnRunning(state: JsObj?): Boolean = state?.get("activeTurnId")?.str != null

/** Every row of the session before the between-turns gate: none on a read-only session or a server below 157. */
internal fun backgroundRowsOf(session: AgentSession?, state: JsObj?, persistent: Boolean, protocol: Int?, runs: List<SubagentRun>): List<BackgroundWorkRow> {
    if (session == null || session.readOnly || !BackgroundWork.stopBackgroundFrameSupported(protocol)) return emptyList()
    val titles = runs.filter { it.source == RunSource.SPAWNED }.associate { it.runId.removePrefix("spawn::") to it.title }
    return BackgroundWork.rows(state, session.provider, session.engineGeneration, persistent, session.handedOffTo, session.handoverStageCode, titles)
}

/** R5/R7/R9: the restart controller's views for one screen, wired OUT of ChatScreen's body (the compiler's heap). */
@Immutable
class RestartWiring(val restart: ComposerRestart?, val live: Boolean?)

@Composable
fun rememberRestartWiring(vm: TetherViewModel, session: AgentSession?, tree: JsObj?, onRestoreRestartFocus: () -> Unit): RestartWiring {
    val sessionId = session?.id
    val held by vm.restart.held.collectAsStateWithLifecycle()
    val request by vm.restart.request.collectAsStateWithLifecycle()
    val composerRestart = remember(vm, sessionId, held, request, onRestoreRestartFocus) {
        ComposerRestart(
            dry = held?.takeIf { it.sessionId == sessionId }?.view,
            request = request,
            check = { keep -> vm.restart.check(keep) },
            commit = { force -> vm.restart.commit(force) },
            outcomes = vm.restart.outcomes,
            restoreFocus = onRestoreRestartFocus,
        )
    }
    // R9: the `engine_restarted` notice count going up ends the live row.
    val notices = remember(tree) {
        (tree?.get("providerNotices").arr ?: JsArr.EMPTY).count { it.obj?.get("code").str == RestartEngineUi.RESTART_NOTICE_CODE }
    }
    LaunchedEffect(sessionId, notices) { sessionId?.let { vm.restart.onNoticeCount(it, notices) } }
    // dashboard.tsx :2817-2868: the side ChatView is given no `restart` (chat-view.tsx :2738: no "Restart engine…" without it).
    return RestartWiring(if (LocalSideChat.current != null) null else composerRestart, null)
}

/** R9: a pending restart commit's force flag for this session (the transcript's live row); null = none. */
@Composable
fun rememberRestartLive(vm: TetherViewModel, session: AgentSession?): Boolean? {
    val sessionId = session?.id
    val pending by vm.restart.pending.collectAsStateWithLifecycle()
    if (LocalSideChat.current != null) return null
    return pending?.takeIf { it.sessionId == sessionId }?.force
}
