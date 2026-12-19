package com.tether.app.ui

import com.tether.app.client.RestartReplies
import com.tether.app.client.TetherClient
import com.tether.app.protocol.helpers.RestartEngineUi
import com.tether.app.protocol.helpers.RestartEngineUi.DryView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Port of hooks/use-restart-dry-run.ts:13-52 + dashboard.tsx:1756-1782 + the commit side of chat-view.tsx:3264-3301 (R7, R9).
 * ONE instance for the open session: the phone `⋯` menu, the drawer row menu and the composer's panel read the same dry view, request
 * nonce and pending commit. Time is the [scope]'s `delay`, so a test dispatcher advances it.
 */
class RestartEngineController(private val client: TetherClient, private val scope: CoroutineScope) {
    /** The dry view of one session and the reply count it must exceed to settle. */
    data class Held(val sessionId: String, val view: DryView, val baseline: Int)

    /** A commit this client sent: its force flag and the reply count it must exceed. */
    data class Commit(val sessionId: String, val force: Boolean, val baseline: Int)

    sealed interface Outcome {
        /** A non-dry "turn active" reply: the panel reopens with the refusal line and the force label. */
        data object Refused : Outcome

        /** A flash line (the composer shows it with the RotateCcw icon). */
        data class Flash(val text: String) : Outcome
    }

    private var session: String? = null
    private var lastN = 0
    private val _held = MutableStateFlow<Held?>(null)
    val held: StateFlow<Held?> = _held.asStateFlow()
    private val _pending = MutableStateFlow<Commit?>(null)
    val pending: StateFlow<Commit?> = _pending.asStateFlow()
    private val _request = MutableStateFlow(0)

    /** The nonce that opens the panel (a value seen at first composition is not a request). */
    val request: StateFlow<Int> = _request.asStateFlow()
    private val _outcomes = MutableSharedFlow<Outcome>(extraBufferCapacity = 8)
    val outcomes: SharedFlow<Outcome> = _outcomes.asSharedFlow()
    private var dryTimer: Job? = null
    private var commitTimer: Job? = null
    private var noticeSession: String? = null
    private var noticeSeen = 0

    /** The dry view for [sessionId] (null = none held for it). */
    fun dry(sessionId: String?): DryView? = _held.value?.takeIf { it.sessionId == sessionId }?.view

    /** Switching session drops the view, its timer and the pending commit. */
    fun setSession(sessionId: String?) {
        if (sessionId == session) return
        session = sessionId
        dryTimer?.cancel(); dryTimer = null
        commitTimer?.cancel(); commitTimer = null
        _held.value = null
        _pending.value = null
        // use-restart-dry-run.ts:21-28: the baseline is the stored reply count of the session now open, never reset to 0.
        lastN = sessionId?.let { client.restartEngineReplies.value.bySession[it]?.n } ?: 0
    }

    /** `check(keep)`: one dry-run frame; a menu opening shows "checking", a panel re-check (`keep`) leaves a Ready view in place. */
    fun check(keep: Boolean = false) {
        val id = session ?: return
        dryTimer?.cancel(); dryTimer = null
        val baseline = lastN
        if (!client.restartEngine(id, dryRun = true)) {
            _held.value = Held(id, DryView.Unknown, baseline)
            return
        }
        val current = _held.value
        _held.value = if (keep && current != null && current.sessionId == id && current.view is DryView.Ready) current.copy(baseline = baseline)
        else Held(id, DryView.Checking, baseline)
        dryTimer = scope.launch {
            delay(RestartEngineUi.RESTART_DRY_TIMEOUT_MS)
            val now = _held.value
            if (now != null && now.sessionId == id && now.view is DryView.Checking) _held.value = now.copy(view = DryView.Unknown)
        }
    }

    /** The shared reply map; a dry reply newer than the check's baseline settles it, a commit reply ends the pending state. */
    fun onReplies(replies: RestartReplies) {
        val id = session ?: return
        val stored = replies.bySession[id]
        lastN = stored?.n ?: 0
        if (stored == null) return
        val reply = stored.reply
        val held = _held.value
        if (held != null && held.sessionId == id && reply.dryRun && stored.n > held.baseline) {
            dryTimer?.cancel(); dryTimer = null
            _held.value = Held(id, RestartEngineUi.dryFromReply(reply), stored.n)
        }
        val commit = _pending.value
        if (commit != null && commit.sessionId == id && !reply.dryRun && stored.n > commit.baseline) {
            endPending()
            if (reply.reason == "turn active") {
                _outcomes.tryEmit(Outcome.Refused)
            } else {
                RestartEngineUi.replyFlash(reply)?.let { _outcomes.tryEmit(Outcome.Flash(it)) }
            }
        }
    }

    /** The panel's Restart (or Stop turn and restart): true = the frame went out and the live row shows. */
    fun commit(force: Boolean): Boolean {
        val id = session ?: return false
        if (!client.restartEngine(id, force = force)) {
            _outcomes.tryEmit(Outcome.Flash(RestartEngineUi.RESTART_UNSUPPORTED_FLASH))
            return false
        }
        _pending.value = Commit(id, force, lastN)
        commitTimer?.cancel()
        commitTimer = scope.launch {
            delay(RestartEngineUi.RESTART_COMMIT_TIMEOUT_MS)
            if (_pending.value != null) {
                _pending.value = null
                _outcomes.tryEmit(Outcome.Flash(RestartEngineUi.RESTART_NO_REPLY_FLASH))
            }
        }
        return true
    }

    /** The open session's count of `engine_restarted` provider notices: it going up ends the live row (no flash). */
    fun onNoticeCount(sessionId: String, count: Int) {
        if (noticeSession != sessionId) {
            noticeSession = sessionId
            noticeSeen = count
            return
        }
        if (count > noticeSeen) endPending()
        noticeSeen = count
    }

    /** The menu rows' "open the panel" press: bumps the nonce. */
    fun openPanel() {
        _request.value = _request.value + 1
    }

    private fun endPending() {
        commitTimer?.cancel(); commitTimer = null
        _pending.value = null
    }
}
