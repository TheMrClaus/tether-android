package com.tether.app.client

import com.tether.app.protocol.i18n.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Everything the update surfaces draw. [view] is the web's `deriveUpdateView` of [doc] and the run this install started or saw. */
data class ServerUpdateState(
    val doc: UpdateDoc? = null,
    val view: UpdateView = UpdateView.Idle,
    /** The last read got no answer (the server is restarting or the link dropped); [doc] is the last known state. */
    val outage: Boolean = false,
    val signedOut: Boolean = false,
    /** 404: a server from before the route. Nothing is drawn. */
    val unsupported: Boolean = false,
    /** A 403 on a read: the server's refusal, in plain words. Never a silent nothing. */
    val refusal: String? = null,
    val checking: Boolean = false,
    val starting: Boolean = false,
    /** Why the last Update press did not start (or the stale note), in plain words. */
    val startNote: String? = null,
    /** [startNote] is the "a newer version came out" note, not a refusal. */
    val startStale: Boolean = false,
    val readFailed: Boolean = false,
) {
    /** What the "available" banner is dismissed by: the version on offer (its sha when it has no name). Null when nothing is on offer. */
    val availableKey: String?
        get() = doc?.let { it.latestVersion ?: it.latestSha }

    /** The Settings section draws: something to say about the server's update (404 and `enabled:false` draw nothing). */
    val sectionVisible: Boolean
        get() = !unsupported && (refusal != null || signedOut || (doc?.enabled == true) || (doc == null && readFailed))

    /** The app-level banner: a release is ready (and the app can install it), or a run is going, done or failed. Never on a refusal. */
    val bannerVisible: Boolean
        get() = refusal == null && !signedOut && !unsupported && doc?.enabled == true && when (val v = view) {
            UpdateView.Idle -> false
            is UpdateView.Pending -> !v.refused && doc.actionable
            else -> true
        }
}

/**
 * The server update's state and calls, for ONE app run (tether hooks/use-update-status.ts). [run] polls while the
 * caller keeps it running (the app: signed in and in the foreground); a 401 ends it. The tracked run id and the launch
 * stamp live here, not in a screen: they survive Settings closing, the socket dropping and the server restarting (the
 * document is kept through the outage). They do not survive the process dying: a run seen `running` after that is
 * followed again, one that already ended is not shown as a result (the Settings row still shows the version it is on).
 */
class ServerUpdateController(
    private val source: ServerUpdateSource,
    private val origin: () -> String?,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
    private val idleMs: Long = IDLE_MS,
    private val fastMs: Long = FAST_MS,
    /** Who the answers are for: the server and the credential. When it changes, what was tracked or shown belongs to someone else and is dropped. */
    private val identity: () -> Any? = origin,
    /** A state to start from (a picture's: no read is made, since [origin] is null there). */
    seed: ServerUpdateState = ServerUpdateState(),
) {
    private val _state = MutableStateFlow(seed)
    private var seenIdentity: Any? = identity()
    val state: StateFlow<ServerUpdateState> = _state.asStateFlow()

    /** A banner press asks the shell to open Settings on the server update; the shell takes it with [takeOpenRequest]. */
    private val _openRequests = MutableStateFlow(0)
    val openRequests: StateFlow<Int> = _openRequests.asStateFlow()
    private var openTaken = 0
    private var revealTaken = 0

    private var memory = UpdateMemory()
    private val kick = Channel<Unit>(Channel.CONFLATED)
    private var inflightStart = false

    /** Another server or credential: the tracked run and the last result are cleared, so an old "Updated to vX" never shows for a new pairing. */
    fun syncIdentity() {
        val now = identity()
        if (now == seenIdentity) return
        seenIdentity = now
        memory = UpdateMemory()
        _state.value = ServerUpdateState()
    }

    fun requestOpen() { _openRequests.update { it + 1 } }

    /** True once per request. */
    fun takeOpenRequest(): Boolean {
        val n = _openRequests.value
        if (n == openTaken) return false
        openTaken = n
        return true
    }

    /** True once per banner press, for the Settings section that scrolls itself into view (taken apart from the shell's open request). */
    fun takeRevealRequest(): Boolean {
        val n = _openRequests.value
        if (n == revealTaken) return false
        revealTaken = n
        return true
    }

    /** The calm poll: 60 s idle, 1.5 s while a deploy runs, 5 min when updates are off, refused or unsupported. Reads at once on entry (a return to the foreground). */
    suspend fun run() {
        while (true) {
            val outcome = read()
            if (outcome == Read.SignedOut) return
            val s = _state.value
            val launched = memory.launched
            val running = s.doc?.deploy?.state == DeployState.Running || (launched != null && clock() - launched.at < 120_000)
            val delayMs = when {
                running -> fastMs
                s.unsupported || s.refusal != null || s.doc?.enabled == false -> SLOW_MS
                else -> idleMs
            }
            withTimeoutOrNull(delayMs) { kick.receive() }
        }
    }

    private enum class Read { Ok, Other, SignedOut }

    private suspend fun read(): Read {
        syncIdentity()
        val o = origin()
        if (o == null) {
            _state.update { it.copy(signedOut = true, outage = false) }
            return Read.SignedOut
        }
        val asked = identity()
        val r = try { source.document(o) } catch (e: CancellationException) { throw e } catch (_: Exception) { UpdateReply.Failed(null) }
        // An answer for the previous server or credential is not this one's.
        if (identity() != asked) return Read.Other
        return apply(r)
    }

    private fun apply(r: UpdateReply<UpdateDoc>): Read = when (r) {
        is UpdateReply.Ok -> {
            accept(r.value)
            _state.update { it.copy(signedOut = false, outage = false, unsupported = false, refusal = null, readFailed = false) }
            Read.Ok
        }
        UpdateReply.Unsupported -> { _state.update { it.copy(unsupported = true, signedOut = false, outage = false) }; Read.Other }
        UpdateReply.SignedOut -> { _state.update { it.copy(signedOut = true, outage = false) }; Read.SignedOut }
        // The refusal is the server's own sentence, shown. A refused read never clears a document already known.
        is UpdateReply.Refused -> { _state.update { it.copy(refusal = ServerUpdateCopy.refusedSentence(r.text), signedOut = false, outage = false) }; Read.Other }
        // No answer: keep the last known document (the restart outage).
        is UpdateReply.Failed -> { _state.update { it.copy(outage = true, readFailed = it.doc == null) }; recompute(); Read.Other }
    }

    private fun accept(doc: UpdateDoc) {
        var m = memory
        val d = doc.deploy
        // A run we did not start (another device, or before this process) is followed too, so its result shows.
        if (d != null && d.state == DeployState.Running && m.trackedId != d.id) m = m.copy(trackedId = d.id)
        // The launch is reported on (its own id came back): the synthetic start is over.
        if (m.launched != null && d?.id == m.launched.id) m = m.copy(launched = null)
        memory = m
        _state.update { it.copy(doc = doc, view = ServerUpdateRules.derive(doc, m, clock())) }
    }

    private fun recompute() {
        _state.update { it.copy(view = ServerUpdateRules.derive(it.doc, memory, clock())) }
    }

    /** A real check against the remote (Settings asks when it opens, and on Check now). */
    fun check() {
        syncIdentity()
        val o = origin() ?: return
        if (_state.value.checking) return
        val asked = identity()
        scope.launch {
            _state.update { it.copy(checking = true) }
            val r = try { source.check(o) } catch (e: CancellationException) { throw e } catch (_: Exception) { UpdateReply.Failed(null) }
            // An answer for the previous server or credential is not this one's.
            if (identity() != asked) { syncIdentity(); return@launch }
            when (r) {
                is UpdateReply.Ok -> apply(r)
                UpdateReply.SignedOut -> apply(r)
                is UpdateReply.Refused -> apply(r)
                UpdateReply.Unsupported -> apply(r)
                // A check that could not run changes nothing; the polled document stays.
                is UpdateReply.Failed -> Unit
            }
            _state.update { it.copy(checking = false) }
        }
    }

    /** POST deploy with the latest sha, mapped as the web's `start` maps it, plus the refusal text shown plainly. */
    fun start() {
        syncIdentity()
        val o = origin() ?: return
        val latest = _state.value.doc?.latestSha
        if (latest == null) {
            _state.update { it.copy(startNote = tr("Couldn't start the update: there is no new version to install."), startStale = false) }
            return
        }
        if (inflightStart) return
        inflightStart = true
        val asked = identity()
        scope.launch {
            _state.update { it.copy(starting = true, startNote = null, startStale = false) }
            try {
                val r = try { source.deploy(o, latest) } catch (e: CancellationException) { throw e } catch (_: Exception) { UpdateReply.Failed(null) }
                // An answer for the previous server or credential is not this one's.
                if (identity() != asked) { syncIdentity(); return@launch }
                val note = startNoteFor(r)
                _state.update { it.copy(startNote = note?.text, startStale = note?.stale == true) }
            } finally {
                inflightStart = false
                _state.update { it.copy(starting = false) }
            }
        }
    }

    private class StartNote(val text: String, val stale: Boolean = false)

    private fun startNoteFor(r: UpdateReply<DeployAnswer>): StartNote? {
        when (r) {
            is UpdateReply.Ok -> {
                val a = r.value
                val code = a.code
                if (a.status == 202 && a.id != null) {
                    memory = UpdateMemory(trackedId = a.id, dismissedId = null, launched = UpdateMemory.Launch(a.id, clock()))
                    recompute()
                    kick.trySend(Unit)
                    return null
                }
                if (a.status == 409 && code == "stale") {
                    val prev = _state.value.doc
                    if (prev != null && a.latestSha != null) {
                        val fresh = prev.copy(latestSha = a.latestSha, latestVersion = a.latestVersion, pending = UpdatePending.Yes, notes = emptyList())
                        _state.update { it.copy(doc = fresh, view = ServerUpdateRules.derive(fresh, memory, clock())) }
                    }
                    check()
                    return StartNote(ServerUpdateCopy.STALE_NOTE, stale = true)
                }
                return StartNote(when {
                    a.status == 409 && code == "busy" -> { kick.trySend(Unit); tr("Couldn't start the update: an update is already running.") }
                    a.status == 409 && code == "disabled" -> tr("Couldn't start the update: updates are turned off on this server.")
                    a.status == 409 && code == "deploy_unavailable" -> tr("Couldn't start the update: this server is not running as a service, so it cannot update itself.")
                    a.status == 409 && code == "untagged-install" -> tr("Couldn't start the update: this install runs code that is not a release, so it cannot be replaced by one.")
                    a.status == 409 && code == "not-ahead" -> { check(); tr("Couldn't start the update: this install is already up to date.") }
                    a.status == 400 || a.status == 413 -> tr("Couldn't start the update: the request was not valid.")
                    a.status == 502 -> tr("Couldn't start the update: the latest version could not be read just now. Try again in a moment.")
                    a.status == 500 -> tr("Couldn't start the update: the server could not start it.")
                    else -> tr("Couldn't start the update: the server answered unexpectedly.")
                })
            }
            // 403: the server's own refusal text, in plain words: never a silent no-op.
            is UpdateReply.Refused -> return StartNote(ServerUpdateCopy.refusedSentence(r.text))
            UpdateReply.SignedOut -> { _state.update { it.copy(signedOut = true) }; return StartNote(tr("Sign in again to update the server.")) }
            UpdateReply.Unsupported -> return StartNote(tr("Couldn't start the update: this server has no update route."))
            is UpdateReply.Failed -> return StartNote(tr("Couldn't start the update: the server did not answer."))
        }
    }

    /** The failure card was shown once. */
    fun dismiss(runId: String) {
        memory = memory.copy(dismissedId = runId, launched = null)
        recompute()
    }

    /** The finished run was acknowledged. */
    fun finish() {
        memory = memory.copy(trackedId = null, launched = null)
        recompute()
    }

    fun clearStartNote() { _state.update { it.copy(startNote = null, startStale = false) } }

    companion object {
        const val IDLE_MS = 60_000L
        const val FAST_MS = 1_500L
        const val SLOW_MS = 5 * 60_000L

        /** No client (previews, fakes): nothing is ever sent. */
        val None: ServerUpdateController by lazy {
            ServerUpdateController(ServerUpdateSource.Unavailable, { null }, kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob()))
        }
    }
}
