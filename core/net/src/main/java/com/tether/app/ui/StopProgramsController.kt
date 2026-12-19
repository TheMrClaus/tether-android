package com.tether.app.ui

import com.tether.app.client.TetherClient
import com.tether.app.protocol.helpers.StopProgramsUi
import com.tether.app.protocol.helpers.StopProgramsUi.View
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * W122 DMN-4A (AND-122): the confirm behind "Stop programs this session started…", ported from tether components/stop-programs-dialog.tsx
 * and dashboard.tsx `openStopPrograms` (bk/w122-int e777c7dd). Opening sends ONE dry run (press 1, never stops anything); only [commit],
 * the danger key in the list state, sends the stop (press 2) with exactly the counted identities. A reply that does not come in time is
 * the error (dry run) or no-reply (commit) state; nothing is ever re-sent from here: a "turn active" refusal goes back to the list with
 * the turn-started line and waits for another press. Every send carries a token; a reply for an older send (closed, reopened, re-checked)
 * is dropped. Time is the [scope]'s, so a test dispatcher advances it.
 */
class StopProgramsController(private val client: TetherClient, private val scope: CoroutineScope) {
    /** The session the confirm is open for; [nonce] bumps on every open, so a second open of the same session re-runs the dry run. */
    data class Target(val sessionId: String, val name: String, val restartAvailable: Boolean, val nonce: Int)

    private val _target = MutableStateFlow<Target?>(null)
    val target: StateFlow<Target?> = _target.asStateFlow()
    private val _view = MutableStateFlow<View>(View.Checking)
    val view: StateFlow<View> = _view.asStateFlow()
    private val _now = MutableStateFlow(0L)

    /** The wall clock read when the last reply landed (the rows' "started 2 h ago"). */
    val now: StateFlow<Long> = _now.asStateFlow()
    internal var clock: () -> Long = System::currentTimeMillis
    private var token = 0

    /** The row's press: the confirm opens in "checking" and sends its one dry run. */
    fun open(sessionId: String, name: String, restartAvailable: Boolean) {
        _target.value = Target(sessionId, name, restartAvailable, (_target.value?.nonce ?: 0) + 1)
        check()
    }

    /** Opening, Check again and Try again: ONE dry run; its reply's view replaces "checking". Never sends anything else. */
    fun check() {
        val target = _target.value ?: return
        val sent = ++token
        _view.value = View.Checking
        scope.launch {
            val reply = client.stopSessionPrograms(target.sessionId, dryRun = true, timeoutMs = StopProgramsUi.STOP_PROGRAMS_DRY_TIMEOUT_MS)
            if (sent != token) return@launch
            _now.value = clock()
            _view.value = StopProgramsUi.fromDry(reply)
        }
    }

    /**
     * The danger key: ONE commit of exactly the counted identities from the list view (false = this view has no commit, nothing sent).
     * The reply folds the then-current view once.
     */
    fun commit(): Boolean {
        val target = _target.value ?: return false
        val shown = _view.value
        val sent = StopProgramsUi.commitOf(shown) ?: return false
        val mine = ++token
        _view.value = StopProgramsUi.stopping(shown)
        scope.launch {
            val reply = client.stopSessionPrograms(target.sessionId, force = sent.force, expect = sent.expect, timeoutMs = StopProgramsUi.STOP_PROGRAMS_COMMIT_TIMEOUT_MS)
            if (mine != token) return@launch
            _now.value = clock()
            _view.value = StopProgramsUi.fromCommit(_view.value, reply)
        }
        return true
    }

    /** Cancel, Close, Done, Back or a scrim tap; refused while stopping (the web's dialog cannot close then). */
    fun close(): Boolean {
        if (_view.value is View.Stopping) return false
        token++
        _target.value = null
        _view.value = View.Checking
        return true
    }
}
