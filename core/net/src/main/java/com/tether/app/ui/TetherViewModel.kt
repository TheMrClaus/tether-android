package com.tether.app.ui

import com.tether.app.protocol.i18n.I18n
import com.tether.app.protocol.helpers.SessionListHome
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.tether.app.client.AttachmentSendResult
import com.tether.app.client.ConnectionState
import com.tether.app.client.StagedAttachments
import com.tether.app.client.CreatedReply
import com.tether.app.client.DraftComposerModel
import com.tether.app.client.DraftSubmitResult
import com.tether.app.client.EventLog
import com.tether.app.client.Handover
import com.tether.app.client.HandoverInterrupts
import com.tether.app.client.HandoverRequests
import com.tether.app.client.HandoverSubmitResult
import com.tether.app.client.LogoutResult
import com.tether.app.client.NewSessionChoice
import com.tether.app.client.TetherClient
import com.tether.app.client.isWarning
import com.tether.app.client.serverOrigin
import com.tether.app.protocol.Attachment
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.model.AgentSession
import java.util.UUID
import com.tether.app.protocol.model.HistorySession
import com.tether.app.ui.prefs.DraftStore
import com.tether.app.ui.prefs.InMemoryDraftStore
import com.tether.app.ui.prefs.bestEffortPreferenceWrite
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Thin view-model over [TetherClient]: selection, the new-session draft composer
 * ([draftComposer]; ta-8cv: a new session is selected only from its own create's
 * `created`, matched by requestId), the event-anchored clock, per-session composer
 * drafts, the error toast, and the Health & Event Log badge (unseen warnings).
 */
class TetherViewModel(
    val client: TetherClient,
    private val draftStore: DraftStore = InMemoryDraftStore(),
    private val monotonicClock: () -> Long = SystemClock::elapsedRealtime,
) : ViewModel() {

    /**
     * ta-jtfq: [TetherClient.sessions] as the screens draw it: the same list, except that the per-event `updatedAt` /
     * `lastMessageAt` / `lastSeq` stamps of a streaming reply do not republish it while no age word or order changes
     * ([displayStable]). The shell, the drawer and the chat read this; code that needs the stamps exactly reads the client.
     */
    val displaySessions: StateFlow<List<AgentSession>> = displayStable(
        client.sessions,
        viewModelScope,
        history = client.historiesByCwd
            .map { byCwd -> byCwd.values.flatten().associate { it.historyId to it.updatedAt } }
            .stateIn(viewModelScope, SharingStarted.Eagerly, client.historiesByCwd.value.values.flatten().associate { it.historyId to it.updatedAt }),
    )

    private val _selectedSessionId = MutableStateFlow<String?>(null)

    /**
     * ta-coik.42: the chat the console shows when it is listed, resolved from the web's two slots
     * ([pendingSessionId] outranks [activeId] while it names a listed chat; [selectionShown]). The
     * shell shows it only while it is in `visibleSessions` (dashboard.tsx 90fbb9f :709-717).
     */
    val selectedSessionId: StateFlow<String?> = _selectedSessionId.asStateFlow()

    // ta-coik.42 (declared before init, like the opening row: the created collector may run during it).
    private val _activeId = MutableStateFlow<String?>(null)

    /** dashboard.tsx 90fbb9f :274 `activeId`: the operator's pick (a sidebar row, the one-time pick). */
    val activeId: StateFlow<String?> = _activeId.asStateFlow()

    private val _pendingSessionId = MutableStateFlow<String?>(null)

    /**
     * dashboard.tsx 90fbb9f :292 `pendingSessionId`: a target that outranks [activeId] once it is
     * listed (a link, the remembered chat, a `created`, a live search hit). It waits with no limit
     * (only the remembered chat's boot restore gives it up, :856-886), so the chat on screen stays
     * until the target appears; an explicit selection, a resume and the restore giving up retire it.
     */
    val pendingSessionId: StateFlow<String?> = _pendingSessionId.asStateFlow()

    /** The shell's "Show ended sessions" (null: not read yet, nothing filtered), for `visibleSessions`. */
    private var showEnded: Boolean? = null

    // T5.2 (declared before init: the created collector may run during it).
    /**
     * dashboard.tsx:202-206 — the history row the operator just opened, highlighted before the
     * server has created its live session, so nothing snaps back to the previous chat meanwhile.
     */
    private val _openingHistoryId = MutableStateFlow<String?>(null)
    val openingHistoryId: StateFlow<String?> = _openingHistoryId.asStateFlow()

    /** The first view of this view model is resolved (the remembered chat is seeded, or not, once). */
    private var bootViewSeen = false

    /** dashboard.tsx:855 `bootRestoreRef`: the boot restore has run (or has nothing left to do). */
    private var restoreSettled = false

    private val _restoreGraceElapsed = MutableStateFlow(false)

    /**
     * dashboard.tsx:849-854: discovery's bounded grace, 2 s after a connection opens (armed once per
     * connection; once elapsed it stays so).
     */
    val restoreGraceElapsed: StateFlow<Boolean> = _restoreGraceElapsed.asStateFlow()

    private val _listLive = MutableStateFlow(false)

    /**
     * ta-coik.41 r2: a server snapshot has listed the sessions since this sign-in (the web has no list
     * before its first `ready`, use-tether.ts 90fbb9f :769). A list read back from the device's saved
     * copy is not one, so the one-time pick waits for this.
     */
    val listLive: StateFlow<Boolean> = _listLive.asStateFlow()

    /** The newest `created` seq already acted on (a reply that arrived before this VM is not a new one). */
    private var followedCreatedSeq = 0L

    /**
     * Operator-chosen project folder (the folder picker's result). Null means
     * the server's default folder (ready.workspaceRoot). New sessions inherit
     * it as their cwd; selecting it re-runs history discovery for that subtree.
     */
    private val _currentWorkspace = MutableStateFlow<String?>(null)
    val currentWorkspace: StateFlow<String?> = _currentWorkspace.asStateFlow()

    /**
     * ta-8cv (T8.1): the new-session draft composer (use-draft-composer.ts), held here like the
     * web's dashboard holds the hook, so the draft survives a session switch and a rotation. It is
     * the only path a new session takes ([createNewSession]); its own matched `created` is the one
     * a new session is selected from.
     */
    val draftComposer = DraftComposerModel(
        client = client,
        draftStore = draftStore,
        scope = viewModelScope,
        currentWorkspace = { _currentWorkspace.value },
        saveSessionDraft = { origin, sessionId, text -> saveSessionDraft(origin, sessionId, text) },
        onSessionCreated = { sessionId, origin -> onOwnCreate(sessionId, origin) },
        onHandoverRequested = { sourceId -> handoverClaims.add(sourceId) },
        onHandoverSucceeded = { hideDraft() },
    )

    /**
     * ta-abm (T8.1 slice 2): dashboard.tsx `draftOpen` — the operator is composing a new session.
     * Held here with the draft itself, so a rotation, a recreated shell or a session switch neither
     * closes the sheet nor loses what is in it. It stays true across the create round trip (the sheet
     * gives way to the launching stage while [DraftComposerModel] is creating, and comes back with
     * the prompt and the error when the create fails); a `created`, a selection, a resume and a
     * server switch close it (dashboard.tsx 781, selectSession, reopen; the web's /login unmounts it).
     */
    private val _draftOpen = MutableStateFlow(false)
    val draftOpen: StateFlow<Boolean> = _draftOpen.asStateFlow()

    /** dashboard.tsx openDraft: raise the new-session sheet over whatever is on screen (nothing is deselected). */
    fun openDraft() {
        // T8.5 (dashboard.tsx 90fbb9f :313-315): a manually opened composer never inherits takeover mode.
        draftComposer.setTakeover(null)
        _draftOpen.value = true
    }

    /**
     * The "+" on a workspace block (dashboard.tsx:1141-1144): [cwd] becomes the current workspace and the sheet opens
     * on it, every press. The draft keeps what the operator wrote, but its folder is this press's: a folder an earlier
     * sheet resolved or the operator picked there must not outlive the press (w118d, the previous project came back).
     */
    fun openDraftIn(cwd: String) {
        selectWorkspace(cwd)
        draftComposer.seedCwd(cwd)
        openDraft()
    }

    /** dashboard.tsx closeDraft: the sheet goes; the draft (text, folder, provider, attachments) stays. */
    fun closeDraft() {
        // T8.5 (dashboard.tsx :320-322): cancelling the composer cancels the takeover.
        draftComposer.setTakeover(null)
        // W129: closing the box drops a first message still being checked.
        draftComposer.cancelCommandCheck()
        hideDraft()
    }

    /**
     * T8.5 (dashboard.tsx 90fbb9f :325-336 takeOverInNewSession): the limit card's "Take over in a new
     * session" — ask for [sourceId]'s brief (on behalf of the selected session, else the source
     * itself) and raise the new-session composer in takeover mode; the brief seeds its prompt.
     */
    fun takeOverInNewSession(sourceId: String) {
        draftComposer.setTakeover(sourceId)
        client.requestHandoffBrief(sourceId, _selectedSessionId.value ?: sourceId)
        _draftOpen.value = true
    }

    /**
     * v151 (dashboard.tsx:1321-1338): "Change settings..." of the Hand over dialog: raise the New Session sheet in
     * handover mode for [sourceId]. False (nothing opened) when the source is not listed, the server is below
     * protocol 151 (it would silently drop `successor`), or the source's engine is not in the catalog
     * ([Handover.canChangeSettings]: the dialog then says so and stays open).
     */
    fun openHandoverDraft(sourceId: String): Boolean {
        if (!Handover.v151(client.serverProtocolVersion.value)) return false
        val source = client.sessions.value.firstOrNull { it.id == sourceId } ?: return false
        draftComposer.setTakeover(null)
        if (!draftComposer.openHandover(source)) return false
        _draftOpen.value = true
        return true
    }

    /** Every way the sheet goes (close, a selection, a resume, a `created`, another server, sign-out). */
    private fun hideDraft() {
        // v151: however the sheet goes, handover mode ends with it (the normal draft is put back; a pending request
        // stays outstanding and a later refusal rides the toast).
        draftComposer.closeHandover()
        // ta-m7ef (dashboard.tsx 1bf4a465 :334-340): however the sheet goes away, a pending setup check or
        // confirmation goes with it: reopening must never show an approval the operator walked away from.
        draftComposer.cancelSetup()
        _draftOpen.value = false
    }

    /**
     * The selected sub-agent run tab per session (null/absent = the whole
     * session transcript). Owned here — like the web's dashboard — NOT in the
     * composable, so it survives recomposition; consumers resolve the id by
     * lookup against the current runs list, so a vanished run degrades to the
     * Session tab by itself (no reset effect).
     */
    private val _selectedRunIdBySession = MutableStateFlow<Map<String, String?>>(emptyMap())
    val selectedRunIdBySession: StateFlow<Map<String, String?>> = _selectedRunIdBySession.asStateFlow()

    fun selectRun(sessionId: String, runId: String?) {
        _selectedRunIdBySession.value = _selectedRunIdBySession.value + (sessionId to runId)
    }

    /**
     * Unsent composer text per session (T2.3; the web's `tether:draft:<id>`, chat-view.tsx:
     * 1561-1584). A session is present once its stored draft has been loaded ([loadDraft]) or
     * the operator has typed; absent means "not loaded yet". Every change is written through
     * to [draftStore], so a draft survives a session switch, a rotation (this view model) and
     * process death (the store).
     *
     * T7.1: the map holds the drafts of ONE server origin, [draftOrigin] (the canonical origin of
     * [TetherClient.serverUrl], as T1.3/ta-s8q keys unsent input). When the configured server
     * changes, the map empties and the other origin's drafts are read from its own namespace;
     * a load or write that started for the old origin never lands in the new one. With no server
     * configured (no origin) a draft lives in memory only.
     */
    private val _drafts = MutableStateFlow<Map<String, String>>(emptyMap())
    val drafts: StateFlow<Map<String, String>> = _drafts.asStateFlow()
    private val draftLoads = HashSet<String>()
    private var draftOrigin: String? = serverOrigin(client.serverUrl.value)
    private val draftWrites = Channel<DraftWrite>(Channel.UNLIMITED)

    /** [text] with the refusals up to [seen] in it (null: the editor was never given one); or, with [shown], that mark. */
    private data class DraftWrite(val origin: String, val sessionId: String, val text: String, val seen: Long?, val shown: Long? = null)

    /** W129: the newest refused command [_drafts] holds, per session, and the watchers of the sessions loaded here. */
    private val seenRefusals = HashMap<String, Long>()
    private val refusalWatches = HashMap<String, Job>()

    /** Load [sessionId]'s stored draft once; never overwrites text typed meanwhile. */
    fun loadDraft(sessionId: String) {
        if (!draftLoads.add(sessionId)) return
        val origin = draftOrigin
        if (origin == null) {
            _drafts.update { if (sessionId in it) it else it + (sessionId to "") }
            return
        }
        refusalWatches[sessionId] = viewModelScope.launch {
            try {
                if (sessionId !in _drafts.value) {
                    // The text and the newest refusal in it, read as one.
                    var revision: Long
                    var stored: String
                    do {
                        revision = draftStore.revision(origin, sessionId)
                        stored = draftStore.read(origin, sessionId)
                    } while (revision != draftStore.revision(origin, sessionId))
                    if (draftOrigin != origin) return@launch // the server changed while reading
                    if (sessionId !in _drafts.value) {
                        _drafts.update { it + (sessionId to stored) }
                        if (revision > 0) holds(origin, sessionId, revision)
                    }
                }
                draftStore.refused(origin, sessionId).collect { onRefusedStored(origin, sessionId, it) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                draftLoads.remove(sessionId) // unreadable now: nothing is overwritten, the next open reads again
            }
        }
    }

    /** The mounted chat, or the side chat over it, by the sheet's own rules: after a first Ask its id is only in the reply. */
    private fun onScreen(sessionId: String): Boolean =
        sessionId == mountedChat ||
            (sideChat.visible(mountedChat, settingsPageOpen = false, browserOpen = false) && sessionId == sideChat.shownSessionId())

    /** [_drafts] now has every refusal up to [seq]. */
    private fun holds(origin: String, sessionId: String, seq: Long) {
        seenRefusals[sessionId] = seq
        draftWrites.trySend(DraftWrite(origin, sessionId, "", null, shown = seq))
    }

    /** The store added refused texts: they wait for the composer on screen, else they join the draft here at once. */
    private fun onRefusedStored(origin: String, sessionId: String, entries: List<com.tether.app.ui.prefs.RefusedAppend>) {
        if (draftOrigin != origin) return
        val floor = _composerInserts.value[sessionId]?.refused?.lastOrNull()?.seq ?: seenRefusals[sessionId] ?: 0
        val fresh = entries.filter { it.seq > floor }
        if (fresh.isEmpty()) return
        _composerInserts.update { m ->
            val waiting = m[sessionId] ?: ComposerArrival()
            m + (sessionId to waiting.copy(refused = waiting.refused + fresh))
        }
        if (!onScreen(sessionId)) adoptRefused(sessionId)
    }

    /** The waiting refused texts enter the draft held here (not written: the store has them). */
    private fun adoptRefused(sessionId: String): List<com.tether.app.ui.prefs.RefusedAppend> {
        val waiting = _composerInserts.value[sessionId] ?: return emptyList()
        val origin = draftOrigin ?: return emptyList()
        if (waiting.refused.isEmpty()) return emptyList()
        _composerInserts.update { if (waiting.shared.isEmpty()) it - sessionId else it + (sessionId to ComposerArrival(waiting.shared)) }
        _drafts.update { it + (sessionId to withRefused(it[sessionId].orEmpty(), waiting.refused)) }
        holds(origin, sessionId, waiting.refused.last().seq)
        return waiting.refused
    }

    private fun withRefused(draft: String, entries: List<com.tether.app.ui.prefs.RefusedAppend>): String =
        entries.fold(draft) { text, entry -> com.tether.app.ui.prefs.appendRefusedText(text, entry.text) }

    /** [sessionId]'s draft if already loaded, else null (a snapshot read, not a subscription). */
    fun loadedDraft(sessionId: String): String? =
        _drafts.value[sessionId]?.let { withRefused(it, _composerInserts.value[sessionId]?.refused.orEmpty()) }

    /** [sessionId]'s draft once loaded (immediately if it already is). */
    suspend fun awaitDraft(sessionId: String): String {
        loadDraft(sessionId)
        _drafts.mapNotNull { it[sessionId] }.first()
        adoptRefused(sessionId)
        return _drafts.value[sessionId].orEmpty()
    }

    /**
     * ta-8cv: the orphaned first message (use-draft-composer.ts:429-437): stored as [sessionId]'s
     * draft on [origin] (awaited: a failure throws, and the draft composer keeps the text), then
     * shown in that session's composer unless something was typed there meanwhile.
     */
    private suspend fun saveSessionDraft(origin: String, sessionId: String, text: String) {
        draftStore.write(origin, sessionId, text)
        if (draftOrigin == origin) _drafts.update { if (it[sessionId].isNullOrEmpty()) it + (sessionId to text) else it }
    }

    /** The composer's text changed; "" (sent or cleared) removes the stored draft, like the web. */
    fun setDraft(sessionId: String, text: String) {
        if (_drafts.value[sessionId] == text) return
        _drafts.update { it + (sessionId to text) }
        draftOrigin?.let { draftWrites.trySend(DraftWrite(it, sessionId, text, seenRefusals[sessionId])) }
    }

    /**
     * W129: a slash command was refused. The client has put its text in the chat's stored draft (the one place that does),
     * and [loadDraft]'s watcher brings it here; this only says why. A chat not on screen is told which command.
     */
    private fun announceRefusedCommand(refused: com.tether.app.client.RefusedCommand) {
        val shown = refused.origin == draftOrigin && onScreen(refused.sessionId)
        val words = if (shown) {
            com.tether.app.protocol.reduce.SlashReasons.known(refused.code)
        } else {
            com.tether.app.protocol.reduce.SlashReasons.queued(refused.code, refused.name)
        }
        if (words != null) showToast(words, fromServer = false) else onServerError(com.tether.app.client.ServerErrorText(refused.message, refused.origin))
    }

    private val _replyChips = MutableStateFlow<Map<String, com.tether.app.client.ReplyChip>>(emptyMap())

    /**
     * W110 (v183 Reply): the agent message each session's composer is replying to (the "Replying to" chip), by session id.
     * Kept in memory for this run of the app; a send that carried it clears it.
     */
    val replyChips: StateFlow<Map<String, com.tether.app.client.ReplyChip>> = _replyChips.asStateFlow()

    /** The Reply chip under an agent message: the next send from [sessionId]'s composer answers [chip]. */
    fun replyTo(sessionId: String, chip: com.tether.app.client.ReplyChip) = _replyChips.update { it + (sessionId to chip) }

    /** The chip's X (or a send that carried it): the next send answers nothing. */
    fun clearReply(sessionId: String) = _replyChips.update { it - sessionId }

    // W110 (v183 Fork from here): the requestIds of this device's forks; the `created` echoing one opens the new session.
    private val forkRequestIds = java.util.Collections.synchronizedSet(LinkedHashSet<String>())

    /** W110: this device's fork in flight ("Forking…" on its Fork key) and its last refusal (shown in the confirmation). */
    val forkState: StateFlow<com.tether.app.client.ForkState> get() = client.forkState

    /**
     * W110 (use-tether.ts f9ac19b4 forkSession): fork [sessionId] through the end of turn [turnId] into a new top-level session,
     * which opens when the server answers. False when it was not sent (a fork in flight, a server below 183, no live link).
     */
    fun forkSession(sessionId: String, turnId: String): Boolean {
        val requestId = client.forkSession(sessionId, turnId) ?: return false
        synchronized(forkRequestIds) {
            forkRequestIds.add(requestId)
            while (forkRequestIds.size > FORK_REQUEST_IDS_KEPT) forkRequestIds.remove(forkRequestIds.first())
        }
        return true
    }

    /** W110 U2 (use-tether.ts forkAgain): re-arm the failed fork [sessionId] itself. False when not sent (a server below 183, no link). */
    fun forkAgain(sessionId: String): Boolean = client.forkAgain(sessionId)

    /** W110 U3: the side chat of the session on screen (memory only, like the web's component state). */
    val sideChat = com.tether.app.ui.SideChatModel(client)

    init {
        viewModelScope.launch { client.sideChatReply.collect { sideChat.onReply(it) } }
        // W142: an in-chat Mode pick the server confirmed becomes that agent's start Mode in New chat.
        viewModelScope.launch { client.confirmedModes.collect { draftComposer.onModeConfirmed(it) } }
    }

    private val _composerInserts = MutableStateFlow<Map<String, ComposerArrival>>(emptyMap())

    /**
     * T11.2: text shared into Tether from another app, waiting for [sessionId]'s composer (the chat
     * view takes it once its draft is hydrated and adds it to the end, as a paste would; nothing is sent).
     */
    val composerInserts: StateFlow<Map<String, ComposerArrival>> = _composerInserts.asStateFlow()

    fun insertIntoComposer(sessionId: String, text: String) {
        if (text.isEmpty()) return
        _composerInserts.update { m ->
            val waiting = m[sessionId] ?: ComposerArrival()
            m + (sessionId to waiting.copy(shared = appendDraftText(waiting.shared, text)))
        }
    }

    /** What waits for [sessionId]'s composer, removed (null: nothing). Refused texts join the draft held here as it is taken. */
    fun takeComposerInsert(sessionId: String): ComposerArrival? {
        val refused = adoptRefused(sessionId)
        var shared = ""
        _composerInserts.update { m ->
            shared = m[sessionId]?.shared.orEmpty()
            m - sessionId
        }
        return if (shared.isEmpty() && refused.isEmpty()) null else ComposerArrival(shared, refused)
    }

    /**
     * T7.4: the composer's staged attachments (one session on one server, memory only). They
     * survive a rotation (this view model) but not process death, and are dropped on a server
     * switch, a sign-out or revocation (configured going false), a switch to another session, and
     * when their session locks (read-only, handed off or archived) or leaves the list. Only an
     * explicit Send transmits them ([sendAttachments]).
     *
     * r2 (L4, verifier M1): every one of those triggers drops ([StagedAttachments.clear], which
     * bumps its generation) whether or not anything is staged yet, so a FIRST pick still being read
     * when it fires is discarded too, never staged into the session or server it no longer belongs
     * to; the stager also re-checks [attachmentsAllowed] when the read is done.
     */
    val stagedAttachments = StagedAttachments()

    /**
     * ta-delivery A2: a picked photo uploads in the background the moment it is staged ([AttachmentUploads], run by
     * WorkManager so it survives backgrounding and process death). Staged id -> upload id; a photo removed from the
     * composer cancels its upload and deletes its bytes; a Send hands the ids to the client, whose pending record then
     * owns them. No ledger on the client (the demo) = nothing uploads and a send goes inline as it always did.
     */
    private val stagedUploadIds = java.util.concurrent.ConcurrentHashMap<Long, String>()
    private val stagedUploadsStarting: MutableSet<Long> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    init {
        client.uploads?.let { hub ->
            viewModelScope.launch { stagedAttachments.current.collect { set -> syncStagedUploads(hub, set) } }
        }
    }

    private fun syncStagedUploads(hub: com.tether.app.client.AttachmentUploads, set: StagedAttachments.Set?) {
        val present = set?.items?.map { it.id }?.toSet().orEmpty()
        for ((stagedId, uploadId) in stagedUploadIds.entries.toList()) {
            if (stagedId in present) continue
            stagedUploadIds.remove(stagedId)
            hub.cancelStaged(uploadId, viewModelScope)
        }
        if (set == null) return
        for (item in set.items) {
            if (stagedUploadIds.containsKey(item.id) || !stagedUploadsStarting.add(item.id)) continue
            viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    val bytes = try {
                        java.util.Base64.getDecoder().decode(item.attachment.data)
                    } catch (_: IllegalArgumentException) {
                        null
                    }
                    val uploadId = bytes?.let { hub.begin(set.origin, set.sessionId, item.attachment.name, item.attachment.mediaType, it) }
                    if (uploadId != null) {
                        // Removed while its bytes were being spooled: nothing is left to upload.
                        if (stagedAttachments.items(set.origin, set.sessionId).any { it.id == item.id }) stagedUploadIds[item.id] = uploadId
                        else hub.cancelStaged(uploadId, viewModelScope)
                    }
                } finally {
                    stagedUploadsStarting.remove(item.id)
                }
            }
        }
    }

    /** The link origin last seen (T7.4 r2: a move to another server drops what is staged or being read). */
    private var lastLinkOrigin: String? = null

    /**
     * T7.4 r2: may a pick for [sessionId] be staged now? Only for the selected session, while it is
     * listed and not locked (read-only, handed off). An archived runtime is not a lock: the web's
     * composer does not lock on it either (chat-view.tsx 29537e0, only the mention candidates skip it).
     */
    fun attachmentsAllowed(sessionId: String): Boolean {
        if (_selectedSessionId.value != sessionId) return false
        val session = client.sessions.value.firstOrNull { it.id == sessionId } ?: return false
        return !attachmentsLocked(session)
    }

    private fun attachmentsLocked(s: AgentSession): Boolean = s.readOnly || !s.handedOffTo.isNullOrEmpty()

    /** Another server is configured: its drafts are its own (read on demand from its namespace). */
    private fun onServerUrl(url: String?) {
        val origin = serverOrigin(url)
        // T6.7 r2: a server's words never outlive the switch to another server.
        dropServerToastUnless(origin)
        // T7.4: attachments staged for one server are never offered to another (r2: nor is a pick
        // still being read when the server changes).
        val staged = stagedAttachments.current.value
        if ((staged != null && staged.origin != origin) || origin != draftOrigin) stagedAttachments.clear()
        // ta-8cv: the draft composer's preferences are that server's own.
        draftComposer.onOrigin(origin)
        if (origin == draftOrigin) return
        // ta-coik.41 r2: another server is another web origin, a page of its own: its console starts
        // afresh (selection, remembered chat, restore, current workspace). Not the first server
        // learnt after a cold start (no previous origin).
        if (draftOrigin != null) resetConsole()
        // ta-abm: the dropped draft's sheet goes with its server.
        hideDraft()
        draftOrigin = origin
        draftLoads.clear()
        refusalWatches.values.forEach { it.cancel() }
        refusalWatches.clear()
        seenRefusals.clear()
        // Refused texts waiting for a composer are in their own server's stored drafts.
        _composerInserts.update { m -> m.filterValues { it.shared.isNotEmpty() }.mapValues { ComposerArrival(it.value.shared) } }
        _drafts.value = emptyMap()
    }

    /**
     * The warning count the operator acknowledged by opening the log (dashboard.tsx:194-199
     * `seenWarnAt`), with the sign-in [EventLog.generation] it was taken in. The web's mark lives
     * in the Dashboard, which unmounts on /login, so every sign-in starts at 0; this view model
     * outlives the login screen, so a mark from another generation reads as 0 instead.
     */
    private data class SeenMark(val count: Int, val generation: Long)

    private val seenWarnAt = MutableStateFlow(SeenMark(0, client.eventLog.value.generation))

    /**
     * Warnings (non-`info` log entries) not seen yet: `max(0, warnCount - seenWarnAt)`, like the
     * web. After a server restart empties the log (same generation) the count can only rise again
     * past the acknowledged mark, exactly as there.
     */
    val unseenWarnings: StateFlow<Int> = combine(client.eventLog, seenWarnAt) { log, seen -> unseen(log, seen) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, unseen(client.eventLog.value, seenWarnAt.value))

    /** Opening the log acknowledges every warning logged so far (dashboard.tsx:199 `openLog`). */
    fun openLog() {
        val log = client.eventLog.value
        seenWarnAt.value = SeenMark(warnCount(log), log.generation)
    }

    private fun warnCount(log: EventLog): Int = log.entries.count { it.isWarning }

    private fun unseen(log: EventLog, seen: SeenMark): Int =
        maxOf(0, warnCount(log) - if (seen.generation == log.generation) seen.count else 0)

    private val _activeToast = MutableStateFlow<String?>(null)

    /** The toast's words (whoever wrote them); [toast] also says who. */
    val activeToast: StateFlow<String?> = _activeToast.asStateFlow()

    private val _toast = MutableStateFlow<Toast?>(null)

    /**
     * T6.7: the one error toast (the web's `.error-toast`), and whether a SERVER wrote its words
     * ([TetherClient.serverErrors]: cleaned by the client, shown attributed so they cannot pass for
     * the app's own).
     */
    val toast: StateFlow<Toast?> = _toast.asStateFlow()

    private fun showToast(text: String, fromServer: Boolean, origin: String? = null) {
        _toast.value = Toast(text, fromServer, origin)
        _activeToast.value = text
    }

    /** T6.7 r2: a server toast from anywhere but [origin] (null: no server) is closed. */
    private fun dropServerToastUnless(origin: String?) {
        val shown = _toast.value ?: return
        if (shown.fromServer && shown.origin != origin) dismissToast()
    }

    /**
     * T6.7 r2: a server's words are shown only while their server is the one configured and (when
     * connected) the one the socket is on; they are tagged with the socket they came in on.
     */
    private fun onServerError(error: com.tether.app.client.ServerErrorText) {
        val configured = serverOrigin(client.serverUrl.value)
        val live = client.consentOrigin.value
        if (configured != null && configured != error.origin) return
        if (live != null && live != error.origin) return
        showToast(error.text, fromServer = true, origin = error.origin)
    }

    /**
     * Event-anchored clock (visual-spec §4 TurnActivity): elapsed readings anchor
     * the latest journal ts we have seen for a session to the device's MONOTONIC
     * clock — never raw wall-clock vs ts, so a skewed device clock cannot inflate
     * or reverse the reading.
     */
    private data class Anchor(val serverTs: Long, val monotonicMs: Long)

    private val anchors = HashMap<String, Anchor>()
    private var globalAnchor: Anchor? = null

    // ta-ozn2.3 (#273): this device's handover claims (dashboard.tsx:1214-1290), in memory only.
    private val handoverClaims = HandoverRequests()

    /** The source ids this device asked to hand over and has not settled: drives the local "requested" flag. */
    val handoverRequested: StateFlow<Set<String>> = handoverClaims.requested

    /**
     * The single UI entry point of "Hand over to a new lead" (the dialog's confirm). A claim is kept only when the
     * frame went out; a failed send (the client says LINK_RECONNECTING) sets no flag. Returns whether it was sent.
     */
    fun requestHandover(sessionId: String): Boolean {
        if (sessionId in handoverClaims.requested.value) return false // already asked: a second tap sends nothing
        if (!client.handoverRequest(sessionId)) return false
        handoverInterrupts.forget(sessionId)
        handoverClaims.add(sessionId)
        return true
    }

    private val handoverInterrupts = HandoverInterrupts()

    /**
     * The handover sheet's submit. [interrupt] (ta-dznd, "Interrupt and hand over") sends the same request and remembers
     * the turn running now, so [HandoverInterrupts] can stop it once the instruction row is waiting. A plain submit
     * drops an earlier wish: plain Hand over never stops a turn.
     */
    fun submitHandover(interrupt: Boolean = false): HandoverSubmitResult {
        val sourceId = draftComposer.state.value.handover?.sourceId
        val turnId = sourceId?.let { client.projections.value[it]?.activeTurnId }
        val origin = client.consentOrigin.value
        val result = draftComposer.submitHandover()
        if (result != HandoverSubmitResult.Sent || sourceId == null) return result
        if (interrupt && turnId != null) {
            handoverInterrupts.arm(sourceId, turnId, origin, monotonicClock())
        } else {
            handoverInterrupts.forget(sourceId)
        }
        return result
    }

    /** v151: the source ids whose `handover-cancel` this device sent and the server has not echoed ("Stopping handover..."). */
    private val _handoverStopping = MutableStateFlow<Set<String>>(emptySet())
    val handoverStopping: StateFlow<Set<String>> = _handoverStopping.asStateFlow()

    /** The stopping ids whose stage the server has shown since the press (handoverStoppingSeenRef). */
    private val stoppingSeen = mutableSetOf<String>()

    /**
     * v151 (dashboard.tsx:1301-1306): the operator's explicit "Stop handover" press, the ONLY sender of `handover-cancel`.
     * No confirm. The row and strip read "Stopping..." until the server echoes. False (nothing sent) below protocol 151
     * or when the link cannot take it (a failed send sets no flag).
     */
    fun stopHandover(sessionId: String): Boolean {
        if (!Handover.v151(client.serverProtocolVersion.value)) return false
        if (!client.handoverCancel(sessionId, UUID.randomUUID().toString())) return false
        _handoverStopping.value = _handoverStopping.value + sessionId
        onStoppingSessions(client.sessions.value) // the web effect re-runs at the press: a stage already shown counts as seen
        return true
    }

    /**
     * dashboard.tsx:1350-1382: the stopping flag clears (a) once the stage has appeared and then gone, or the session
     * is gone; (b) on a refusal of that stop; (c) on every snapshot (SF-1: a stop can be lost to a socket drop, and a
     * stage that is still present reads as a live "Stop handover" again).
     */
    private fun onStoppingSessions(sessions: List<AgentSession>) {
        val stopping = _handoverStopping.value
        if (stopping.isEmpty()) return
        val done = mutableSetOf<String>()
        for (id in stopping) {
            val row = sessions.firstOrNull { it.id == id }
            if (row == null) { done += id; continue }
            if (Handover.underway(row)) stoppingSeen += id else if (id in stoppingSeen) done += id
        }
        if (done.isNotEmpty()) {
            stoppingSeen -= done
            _handoverStopping.value = stopping - done
        }
    }

    private fun clearStopping(ids: Collection<String>?) {
        if (ids == null) { stoppingSeen.clear(); _handoverStopping.value = emptySet(); return }
        stoppingSeen -= ids.toSet()
        _handoverStopping.value = _handoverStopping.value - ids.toSet()
    }

    /** The open session's background-work Stop states (background-work.tsx:83-98), one for the Inspector band and the phone line. */
    val backgroundStop = MutableStateFlow(com.tether.app.protocol.helpers.BackgroundWork.StopModel())

    /** One instance for the open session: the menus, the panel and the live row read it (dashboard.tsx:1754-1782). */
    val restart = RestartEngineController(client, viewModelScope).also { controller ->
        viewModelScope.launch { _selectedSessionId.collect { controller.setSession(it) } }
        viewModelScope.launch { client.restartEngineReplies.collect { controller.onReplies(it) } }
    }

    /** W122 DMN-4A: the one "Stop programs this session started…" confirm (dashboard.tsx stopProgramsTarget), opened from any row. */
    val stopPrograms = StopProgramsController(client, viewModelScope)

    /** A "Restart engine…" row: [enabled] = not pending and the dry view is not blocked; [line] is its second line. */
    data class RestartMenu(val enabled: Boolean, val line: String, val dry: com.tether.app.protocol.helpers.RestartEngineUi.DryView?, val pending: Boolean)

    /** The Restart row for [sessionId] (null = no row: [com.tether.app.protocol.helpers.RestartEngineUi.rowFacts]), live. */
    fun restartMenuState(sessionId: String): kotlinx.coroutines.flow.Flow<RestartMenu?> =
        combine(client.sessions, client.providers, client.serverProtocolVersion, restart.held, restart.pending) { sessions, providers, protocol, held, pending ->
            val row = sessions.firstOrNull { it.id == sessionId } ?: return@combine null
            val persistent = providers.firstOrNull { it.id == row.provider }?.capabilities?.persistentSessions == true
            if (!com.tether.app.protocol.helpers.RestartEngineUi.rowFacts(persistent, row.readOnly, row.runtimeArchived, !row.handedOffTo.isNullOrEmpty(), protocol)) return@combine null
            val dry = held?.takeIf { it.sessionId == sessionId }?.view
            val isPending = pending?.sessionId == sessionId
            RestartMenu(
                enabled = !isPending && com.tether.app.protocol.helpers.RestartEngineUi.dryBlocked(dry) == null,
                line = com.tether.app.protocol.helpers.RestartEngineUi.menuLine(dry, isPending),
                dry = dry,
                pending = isPending,
            )
        }.distinctUntilChanged()

    /** The session menu's Hand over row for [sessionId] (null while it is not listed), live. */
    fun handoverMenuState(sessionId: String): kotlinx.coroutines.flow.Flow<Handover.MenuState?> =
        combine(client.sessions, handoverClaims.requested, client.serverProtocolVersion, _handoverStopping, client.projections) { sessions, requested, protocol, stopping, projections ->
            val projection = projections[sessionId]
            sessions.firstOrNull { it.id == sessionId }?.let {
                Handover.menuState(
                    it, sessionId in requested, sessions, protocol,
                    stopping = sessionId in stopping,
                    hasInstructionRow = projection?.queuedMessages?.any { m -> m.isHandoverRequest } == true,
                    turnRunning = projection?.activeTurnId != null,
                )
            }
        }.distinctUntilChanged()

    /**
     * What the strip above the composer says for [sessionId] (null = nothing underway): the v151 stage line
     * ([Handover.handoverStageView]) on a server at protocol >= 151, else the W33 pending notice exactly as shipped.
     * Replaces [handoverUnderWay] (B2 wires it).
     */
    fun handoverStrip(sessionId: String): kotlinx.coroutines.flow.Flow<Handover.Strip?> =
        combine(client.sessions, handoverClaims.requested, client.serverProtocolVersion, _handoverStopping, client.projections) { sessions, requested, protocol, stopping, projections ->
            val projection = projections[sessionId]
            Handover.strip(
                sessions.firstOrNull { it.id == sessionId }, sessionId in requested, protocol,
                stopping = sessionId in stopping,
                hasInstructionRow = projection?.queuedMessages?.any { m -> m.isHandoverRequest } == true,
                turnRunning = projection?.activeTurnId != null,
            )
        }.distinctUntilChanged()

    /** The "Handover under way" banner: asked here (not yet settled) or the server's own `handoverPending`, and not yet handed off. */
    fun handoverUnderWay(sessionId: String): kotlinx.coroutines.flow.Flow<Boolean> =
        combine(client.sessions, handoverClaims.requested) { sessions, requested ->
            val row = sessions.firstOrNull { it.id == sessionId }
            row != null && row.handedOffTo == null && (sessionId in requested || row.handoverPending)
        }.distinctUntilChanged()

    /** Following the banner's link ends this device's claim on the source it was viewing (openSessionFromNotice). */
    fun openHandoverPeer(fromSessionId: String?, peerId: String) {
        fromSessionId?.let { handoverClaims.drop(listOf(it)) }
        selectSession(peerId)
    }

    private fun onHandoverState(sessions: List<AgentSession>, resolvedSelected: String?) {
        handoverClaims.settle(sessions)
        for (decision in handoverClaims.decide(resolvedSelected, sessions)) {
            if (decision.action == Handover.NavigationDecision.Action.Navigate) decision.to?.let(::selectSession)
        }
    }

    init {
        // The focus rule runs on the RESOLVED selection, never on a pending open request.
        viewModelScope.launch {
            combine(client.sessions, _selectedSessionId) { sessions, selected -> sessions to selected }
                .collect { (sessions, selected) -> onHandoverState(sessions, selected) }
        }
        viewModelScope.launch {
            client.handoverRefusals.collect {
                // A refused request queues no row: the wish must not wait for a later plain Hand over's row.
                handoverInterrupts.clear()
                handoverClaims.onRefusal(client.sessions.value)
            }
        }
        viewModelScope.launch {
            client.handoverStopRefusals.collect { id -> clearStopping(listOf(id)) }
        }
        viewModelScope.launch {
            client.sessions.collect { sessions ->
                onStoppingSessions(sessions)
                draftComposer.onSessions(sessions)
            }
        }
        viewModelScope.launch {
            // Every snapshot (one per connect) is authoritative: the local stopping flag goes, and a handover composer
            // reconciles a request that was pending across the drop.
            client.snapshotSeq.collect {
                clearStopping(null)
                draftComposer.onSessions(client.sessions.value)
            }
        }
        viewModelScope.launch {
            client.configured.collect { configured ->
                if (!configured) {
                    handoverClaims.clear()
                    handoverInterrupts.clear()
                }
            }
        }
        viewModelScope.launch {
            client.projections.collect { projections ->
                for (send in handoverInterrupts.step(projections, monotonicClock())) {
                    client.interrupt(send.sessionId, send.origin, send.turnId, stopBackground = false, queueId = send.queueId)
                }
            }
        }
        viewModelScope.launch {
            client.sessions.collect { list -> onSessions(list) }
        }
        viewModelScope.launch {
            client.serverUrl.collect { url -> onServerUrl(url) }
        }
        // One ordered writer: a burst of keystrokes collapses to the latest text per session.
        viewModelScope.launch {
            for (first in draftWrites) {
                val latest = LinkedHashMap<Pair<String, String>, DraftWrite>()
                val marks = ArrayList<DraftWrite>()
                var next: DraftWrite? = first
                while (next != null) {
                    if (next.shown != null) marks.add(next) else latest[next.origin to next.sessionId] = next
                    next = draftWrites.tryReceive().getOrNull()
                }
                for (write in latest.values) {
                    bestEffortPreferenceWrite {
                        val seen = write.seen
                        if (seen == null) draftStore.write(write.origin, write.sessionId, write.text) else draftStore.edit(write.origin, write.sessionId, write.text, seen)
                    }
                }
                // After the texts: a mark never hides a refusal from a text written before the editor had it.
                for (mark in marks) bestEffortPreferenceWrite { draftStore.markShown(mark.origin, mark.sessionId, mark.shown!!) }
            }
        }
        viewModelScope.launch {
            client.errors.collect { message -> showToast(message, fromServer = false) }
        }
        viewModelScope.launch {
            client.serverErrors.collect { error -> onServerError(error) }
        }
        viewModelScope.launch { client.refusedCommands.collect { announceRefusedCommand(it) } }
        viewModelScope.launch {
            // T6.7 r2: the link moved to another server: that server's words are not this one's.
            // T7.4: nor are the attachments staged for the other one.
            client.consentOrigin.collect { origin ->
                if (origin != null) {
                    dropServerToastUnless(origin)
                    val staged = stagedAttachments.current.value
                    val moved = lastLinkOrigin != null && lastLinkOrigin != origin
                    if ((staged != null && staged.origin != origin) || moved) stagedAttachments.clear()
                    lastLinkOrigin = origin
                }
            }
        }
        // T7.4 r2 (L4b): signed out or revoked, even with the same server URL kept (a re-pairing
        // to the same server starts with nothing staged, and nothing still being read lands).
        viewModelScope.launch {
            client.configured.collect { configured ->
                if (!configured) {
                    stagedAttachments.clear()
                    draftComposer.clearAttachments()
                }
            }
        }
        // T5.2: follow this device's own create/resume reply (dashboard.tsx:708-722).
        viewModelScope.launch {
            val seenSeq = client.createdSessions.value?.seq ?: 0L
            // ta-8cv r2 (security F2): every reply in order, never conflated away.
            client.createdReplies.collect { reply -> onCreated(reply, seenSeq) }
        }
        // ta-8cv: the draft composer's other inputs (use-draft-composer.ts effects): the catalog and
        // workspace it resolves against, the `error` frames, and the link its create went out on.
        viewModelScope.launch {
            combine(client.providerCatalog, client.providerCatalogLive, client.providers, client.workspaceRoot, _currentWorkspace) { _, _, _, _, _ -> }
                .collect { draftComposer.refresh() }
        }
        viewModelScope.launch {
            client.createErrorReplies.collect { reply -> draftComposer.onCreateError(reply) }
        }
        // ta-23f: the answers to the composer's own `worktree-inspect` (it keeps only its own).
        viewModelScope.launch {
            client.worktreeSources.collect { reply -> draftComposer.onWorktreeSource(reply) }
        }
        // T8.5 (dashboard.tsx :356-372): the takeover brief seeds the composer once it lands.
        viewModelScope.launch {
            combine(client.handoffBriefs, draftComposer.state.map { it.takeoverSourceId }.distinctUntilChanged()) { briefs, _ -> briefs }
                .collect { briefs -> draftComposer.onHandoffBriefs(briefs) }
        }
        viewModelScope.launch {
            combine(client.connection, client.linkEpoch, ::Pair).collect { (connection, epoch) -> draftComposer.onLink(connection, epoch) }
        }
        // ta-kfrh (use-tether.ts:752-754): the web clears ANY error when the socket opens. The app's
        // `open` is the linkEpoch bump (the new socket, before the handshake); the initial value is skipped.
        viewModelScope.launch {
            client.linkEpoch.drop(1).collect { dismissToast() }
        }
        // ta-coik.41 (dashboard.tsx:849-854): the boot restore's grace, armed on each connection.
        viewModelScope.launch {
            client.connection.collectLatest { state ->
                if (state != ConnectionState.Connected) return@collectLatest
                // r2: the list is the server's from here (its `ready` set it before Connected).
                _listLive.value = true
                kotlinx.coroutines.delay(RESTORE_GRACE_MS)
                _restoreGraceElapsed.value = true
            }
        }
    }

    private fun onSessions(list: List<AgentSession>) {
        val mono = monotonicClock()
        for (session in list) {
            val existing = anchors[session.id]
            if (existing == null || session.updatedAt > existing.serverTs) {
                anchors[session.id] = Anchor(session.updatedAt, mono)
            }
        }
        val latest = list.maxOfOrNull { it.updatedAt }
        if (latest != null && (globalAnchor == null || latest > globalAnchor!!.serverTs)) {
            globalAnchor = Anchor(latest, mono)
        }

        // T7.4: attachments staged for a session that locked (read-only, handed off, archived) go;
        // r2: so do those of a session that left the list (verifier L3), and a lock of the SELECTED
        // session drops a first pick still being read for it (nothing staged yet: L4a).
        // ta-coik.42: a pending target now listed (or gone again) changes the chat on screen.
        resolveSelection()
        val staged = stagedAttachments.current.value
        val stagedGone = staged != null && list.firstOrNull { it.id == staged.sessionId }.let { it == null || attachmentsLocked(it) }
        val selectedNow = _selectedSessionId.value
        val selectedLocked = selectedNow != null && list.firstOrNull { it.id == selectedNow }?.let(::attachmentsLocked) == true
        if (stagedGone || selectedLocked) stagedAttachments.clear()

        // ta-coik.41: a selection whose session left the list is KEPT (dashboard.tsx 90fbb9f: nothing
        // clears `activeId`; `selectedSession` :709-717 just resolves to nothing, so the empty workspace
        // shows, and the chat is on screen again if it comes back). ta-coik.42: a pending target that
        // leaves falls back to `activeId`, as there.

        // Drop run-tab selections for sessions that no longer exist (archive /
        // workspace switch) — stale entries are inert (consumers resolve by
        // lookup) but this keeps the map from growing unbounded over time.
        val liveIds = list.mapTo(HashSet()) { it.id }
        val runSelections = _selectedRunIdBySession.value
        if (runSelections.isNotEmpty() && runSelections.any { it.key !in liveIds }) {
            _selectedRunIdBySession.value = runSelections.filterKeys { it in liveIds }
        }
    }

    /** Server-time "now" for a session, from the event anchor + monotonic delta. */
    fun serverNow(sessionId: String?): Long {
        val anchor = sessionId?.let { anchors[it] } ?: globalAnchor
        ?: return System.currentTimeMillis()
        return anchor.serverTs + (monotonicClock() - anchor.monotonicMs)
    }

    fun selectSession(id: String) {
        // dashboard.tsx:300-304 selectActiveId: an explicit selection retires a pending target.
        _pendingSessionId.value = null
        showSelected(id)
        if (mountedChat == id) {
            // Re-selected while its chat view stays on screen: the web remounts nothing (dashboard.tsx
            // `key={activeSession.id}`), so the client sends only if another session was attached since.
            client.attach(id)
        } else {
            // This open mounts the chat view: its attach is the mount's (the shell's report consumes it).
            attachedForMount = id
            client.attachMounted(id)
        }
    }

    // ta-coik.39 r2: the chat whose view the shell reports on screen (the web's mounted ChatView:
    // Sessions, not Usage, not a create in flight; dashboard.tsx 90fbb9f :1572-1647), and an open's
    // attach still to be matched with the mount it causes. Held here, so a rotation (which recomposes
    // the shell and reports the same chat again) is no mount.
    private var mountedChat: String? = null
    private var attachedForMount: String? = null

    /**
     * ta-coik.39 r2: the shell's report of the chat view on screen ([sessionId]; null: none). A real
     * mount (another chat, or the same one back from Overview, Scheduled, Usage or a create) attaches
     * it as the web's ChatView mount does (use-tether.ts 90fbb9f :1568, afterSeq = cursor), unless an
     * open just attached it for this very mount. The same report again (recomposition, rotation,
     * background and back) does nothing.
     */
    fun chatViewShown(sessionId: String?) {
        if (sessionId == mountedChat) return
        mountedChat = sessionId
        if (sessionId == null) return
        val opened = attachedForMount == sessionId
        attachedForMount = null
        if (!opened) client.attachMounted(sessionId)
    }

    /** [selectSession] without the attach (the caller attaches, or already has). */
    private fun showSelected(id: String) {
        // dashboard.tsx:227 selectActiveId — every explicit selection retires the opening row.
        _openingHistoryId.value = null
        // ta-abm (dashboard.tsx selectSession): a selection closes the new-session sheet; the draft stays.
        hideDraft()
        // T7.4: staged attachments belong to the conversation they were picked in (the web's ChatView).
        val staged = stagedAttachments.current.value
        if (staged != null && staged.sessionId != id) stagedAttachments.clear()
        _activeId.value = id
        loadDraft(id)
        resolveSelection()
    }

    /**
     * ta-coik.42: re-resolve [selectedSessionId] from the two slots and the listed chats (`visibleSessions`:
     * an ended one only with "Show ended sessions" on, dashboard.tsx :609-611). When the chat on screen
     * changes, what was staged for the previous one goes (T7.4 r2: a first pick still being read too),
     * as the web's ChatView remounts with nothing staged.
     */
    private fun resolveSelection() {
        val list = client.sessions.value
        val filter = showEnded
        val next = selectionShown(_pendingSessionId.value, _activeId.value) { id ->
            list.any { it.id == id && (filter != false || it.status != "exited" || it.runtimeArchived) }
        }
        if (next == _selectedSessionId.value) return
        stagedAttachments.clear()
        _selectedSessionId.value = next
        next?.let(::loadDraft)
    }

    /** ta-coik.42: the shell's "Show ended sessions" ([showEnded]; null until it is read). */
    fun setShowEnded(value: Boolean?) {
        if (showEnded == value) return
        showEnded = value
        resolveSelection()
    }

    /**
     * dashboard.tsx 90fbb9f :1172-1174 `endSession`: the header's End session first commits the chat on
     * screen as the pick (`selectActiveId(activeSession.id)`: the pending target and the opening row
     * retire). Nothing is attached: the same chat stays mounted.
     */
    fun commitSelection(id: String) {
        _openingHistoryId.value = null
        _pendingSessionId.value = null
        _activeId.value = id
        resolveSelection()
    }

    private val _openRequests = MutableSharedFlow<String>(extraBufferCapacity = 4)

    /**
     * T4.4: sessions opened from outside the shell (a deep link, a notification, a session link in
     * a chat). No replay, so a recreated shell never re-runs an old one. The phone shell closes its
     * drawer and popover for each, as a sidebar pick does; the sidebar makes the session's workspace
     * block current (dashboard.tsx focusWorkspaceFor on `pendingSessionId`).
     */
    val openRequests: SharedFlow<String> = _openRequests.asSharedFlow()

    private val _bootLinkPending = MutableStateFlow(false)

    /**
     * T15.4 r2: a session link came with the intent that LAUNCHED the app and has not settled yet
     * (it waits for the stored settings and the session list). Like the web's `?session=` on a
     * cold load it wins the console's boot view: Sessions, with nothing behind it. Set by the root
     * that routes links; never by a link arriving later (that one steps to Sessions).
     */
    val bootLinkPending: StateFlow<Boolean> = _bootLinkPending.asStateFlow()

    fun setBootLinkPending(pending: Boolean) {
        _bootLinkPending.value = pending
    }

    /**
     * ta-nrgn (dashboard.tsx:526 `coldLinkSessionIdRef`): the session the launching link names. Only the
     * boot link sets it, never a later link or the remembered chat. The first open spends it, whichever
     * session that is (:1471-1472), and it stays spent for this view model: a new tracker (another
     * server, a new shell) or a recreated activity offering the launch intent again never re-arms it.
     */
    var coldLinkSessionId: String? = null
        private set
    private var coldLinkSpent = false

    fun noteColdLink(sessionId: String) {
        if (!coldLinkSpent) coldLinkSessionId = sessionId
    }

    fun spendColdLink() {
        coldLinkSpent = true
        coldLinkSessionId = null
    }

    /**
     * ta-coik.42 (dashboard.tsx 90fbb9f :1125-1139, the notification click's `tether:open`): a link's
     * target becomes [pendingSessionId] and nothing else changes. The chat on screen ([activeId]) stays
     * until the target is listed, then the target is shown; the opening row and the new-session sheet
     * stay too. Nothing is attached: the chat attaches when its view mounts ([chatViewShown]). Plus an
     * [openRequests] event (Sessions, the drawer).
     */
    fun openSession(id: String) {
        _pendingSessionId.value = id
        loadDraft(id)
        resolveSelection()
        _openRequests.tryEmit(id)
    }

    /**
     * ta-coik.43 (dashboard.tsx 90fbb9f :1110-1118, the popstate handler): Back onto a history entry
     * that names a conversation makes it [pendingSessionId] and nothing else changes; it is shown once
     * it is listed (until then the chat on screen stays). Nothing is attached (the mount does), and no
     * [openRequests] event: the web's popstate neither pushes a view nor closes the drawer.
     */
    fun returnToSession(id: String) {
        _pendingSessionId.value = id
        loadDraft(id)
        resolveSelection()
    }

    /**
     * ta-coik.42 (dashboard.tsx 90fbb9f :1261-1270 `openGlobalHit`, a hit whose conversation is live):
     * the pick and the opening row clear and the live session becomes [pendingSessionId]; the sheet
     * closes. Nothing is attached (the mount does). Plus an [openRequests] event.
     */
    fun openSearchHit(id: String) {
        _openingHistoryId.value = null
        _activeId.value = null
        _pendingSessionId.value = id
        hideDraft()
        loadDraft(id)
        resolveSelection()
        _openRequests.tryEmit(id)
    }

    // ------------------------------------------------------------------
    // ta-coik.41 / ta-coik.42: the web's selection model (dashboard.tsx 90fbb9f): `activeId` (a pick)
    // and `pendingSessionId` (a link, the remembered chat, a `created`, a live search hit), and the
    // chat on screen is whichever names a listed chat, the pending one first ([selectionShown]).
    // ------------------------------------------------------------------

    /**
     * dashboard.tsx:736-748: the console's first view is resolved ([sessionsView]: it is Sessions).
     * Once per view model (a cold start, or a process the system brought back): on Sessions, with no
     * link and nothing opening, the chat this device last had open ([remembered], the stored
     * `lastOpenedSession`) becomes the pending selection. Nothing is attached: the chat attaches when
     * its view mounts ([chatViewShown]).
     */
    fun onBootView(sessionsView: Boolean, remembered: com.tether.app.ui.prefs.LastOpenedSession?) {
        if (bootViewSeen) return
        bootViewSeen = true
        if (!sessionsView || remembered == null) return
        if (_pendingSessionId.value != null || _activeId.value != null || _openingHistoryId.value != null || _bootLinkPending.value) return
        _pendingSessionId.value = remembered.sessionId
        loadDraft(remembered.sessionId)
        resolveSelection()
    }

    /**
     * dashboard.tsx:856-886, the boot restore, re-evaluated on every change of its inputs and acted
     * on at most once. While the remembered chat ([remembered], the stored `lastOpenedSession`) is
     * still [pendingSessionId] and not in the session list, it waits for [histories] (the current
     * workspace's discovered conversations) or the grace ([restoreGraceElapsed]); then it returns the
     * conversation to reopen by its historyId, or, with none, gives the remembered chat up (the pending
     * target clears; [activeId] is untouched, so with nothing picked the one-time pick may run).
     * Returns null when there is nothing to reopen now; the caller reopens what it returns
     * (dashboard.tsx `reopen`: the block becomes current, [resumeHistory], seen).
     */
    fun bootRestoreStep(
        sessionsView: Boolean,
        histories: List<HistorySession>,
        remembered: com.tether.app.ui.prefs.LastOpenedSession?,
    ): HistorySession? {
        if (restoreSettled || !sessionsView) return null
        val grace = _restoreGraceElapsed.value
        val stillPending = remembered != null && _pendingSessionId.value == remembered.sessionId &&
            client.sessions.value.none { it.id == remembered.sessionId }
        if (!stillPending) {
            if (grace) restoreSettled = true
            return null
        }
        if (histories.isEmpty() && !grace) return null
        restoreSettled = true
        val hit = remembered!!.historyId?.let { id -> histories.firstOrNull { it.historyId == id } }
        if (hit == null) {
            _pendingSessionId.value = null
            resolveSelection()
        }
        return hit
    }

    /**
     * dashboard.tsx:752-763, the one-time pick: on Sessions ([sessionsView]) with nothing selected,
     * pending or opening (a cold start with no link and no remembered chat, the restore given up, a
     * return to Sessions with nothing selected) and a non-empty [visible] list (`visibleSessions`),
     * the first chat in [currentWorkspace], else the first listed, is selected and kept. A selection
     * whose chat left the list is still a selection, so nothing is picked over it. Nothing is
     * attached: the chat attaches when its view mounts. Waits for the boot view (the remembered chat
     * is seeded first, as the web seeds it at mount).
     */
    fun pickIfNothingSelected(sessionsView: Boolean, visible: List<AgentSession>, currentWorkspace: String?) {
        if (!bootViewSeen || !_listLive.value || !sessionsView || visible.isEmpty()) return
        if (_activeId.value != null || _pendingSessionId.value != null || _openingHistoryId.value != null || _bootLinkPending.value) return
        val homes = SessionListHome.homes(visible)
        val preferred = visible.firstOrNull { homes.of(it) == currentWorkspace } ?: visible.first()
        _activeId.value = preferred.id
        loadDraft(preferred.id)
        resolveSelection()
    }

    /**
     * dashboard.tsx:1352-1364 navigateTo("sessions") from the top bar: with nothing selected, the
     * remembered chat ([remembered]) becomes [pendingSessionId] when it is listed ([visible]).
     * "Nothing selected" is the web's `selectedSession?.id ?? pendingSessionId` being null: no pending
     * target, and no pick or a picked chat that left the list.
     */
    fun onNavigateToSessions(visible: List<AgentSession>, remembered: com.tether.app.ui.prefs.LastOpenedSession?) {
        val shown = selectionShown(_pendingSessionId.value, _activeId.value) { id -> visible.any { it.id == id } }
        if (_pendingSessionId.value != null || (shown != null && visible.any { it.id == shown })) return
        val id = remembered?.sessionId ?: return
        if (visible.none { it.id == id }) return
        _pendingSessionId.value = id
        loadDraft(id)
        resolveSelection()
    }

    /**
     * The web's /login unmount (a sign-out, another server): nothing selected, pending or opening, the
     * remembered chat seeded again on the next boot view, the grace and the live list re-armed by the
     * next connection, and the current workspace settled again on its `ready` (use-tether.ts :783).
     */
    private fun resetConsole() {
        _activeId.value = null
        _pendingSessionId.value = null
        _openingHistoryId.value = null
        resolveSelection()
        bootViewSeen = false
        restoreSettled = false
        _restoreGraceElapsed.value = false
        _listLive.value = false
        _currentWorkspace.value = null
    }

    /**
     * Choose the workspace new sessions run in (a sidebar block, "Add workspace"). Since v93 every
     * block is on screen at once, so the open conversation stays put (dashboard.tsx switchProject /
     * chooseWorkspace leave it alone, T5.1); the sidebar re-declares its full watch set after this
     * `discover`.
     */
    fun selectWorkspace(cwd: String) {
        if (cwd == _currentWorkspace.value) return
        _currentWorkspace.value = cwd
        // T5.3: use-tether.ts:1351 — the previous workspace's content hits go with it.
        client.clearSearchResults()
        client.discover(cwd)
    }

    /**
     * ta-coik.41 (use-tether.ts 90fbb9f :783-785): on `ready` the web fixes its current workspace to
     * the one it already has, else the preferred one (the last-opened chat's folder, else the default
     * workspace: dashboard.tsx:207), else the server's root ([resolved]), and keeps it until the
     * operator picks another. Only when nothing is chosen yet; nothing is sent (the sidebar's watch
     * discovers it, as the web's `ready` handler does).
     */
    fun settleWorkspace(resolved: String?) {
        if (resolved.isNullOrEmpty() || _currentWorkspace.value != null) return
        _currentWorkspace.value = resolved
    }

    /**
     * ta-895 / ta-8cv: the New session picker's tap on [choice], drawn for [expectedOrigin], in the
     * current workspace, through the draft composer ([DraftComposerModel.submitChoice]: the web's
     * frame with its mode (a sandbox tier for Codex only) and a fresh requestId; the client re-checks it under
     * its lock). Sent: the session whose `created` echoes that requestId is selected when it lands,
     * and no other. Anything else: nothing was created, and nothing is selected later.
     */
    fun createNewSession(choice: NewSessionChoice, expectedOrigin: String?): DraftSubmitResult =
        draftComposer.submitChoice(choice, expectedOrigin)

    /**
     * Busy turns queue; idle sessions send. Text only (T7.4): a message with attachments goes
     * through [sendAttachments] alone, so a non-empty [attachments] is refused here (false, the
     * draft and the chips kept) and never reaches the durable outbox.
     */
    fun sendOrQueue(sessionId: String, text: String, attachments: List<Attachment> = emptyList(), holding: Boolean = false): Boolean {
        if (attachments.isNotEmpty()) {
            reportLocalError(ATTACHMENTS_REFUSED_COPY)
            return false
        }
        val context = replyContext(sessionId, text)
        val projection = client.projections.value[sessionId]
        // W34 (chat-view.tsx 62ceca46 :3488 `holding ? queueMessage : sendText`): while a handover is underway (v151) a
        // message is HELD, not sent, even when no turn runs (waiting_background); the server moves it to the new session.
        if (projection?.activeTurnId != null || holding) {
            if (context != null) client.queueAddWithContext(sessionId, text, context) else client.queueAdd(sessionId, text)
        } else {
            if (context != null) client.sendWithContext(sessionId, text, context) else client.send(sessionId, text)
        }
        if (context != null) clearReply(sessionId)
        return true
    }

    /**
     * W110 (chat-view.tsx f9ac19b4 :3893-3898): the session's Reply chip as the context of a send (idle, queued or held, with
     * attachments or browser picks too), to a server at v183 or newer only; a slash text goes out unchanged and keeps the chip.
     */
    private fun replyContext(sessionId: String, text: String): com.tether.app.protocol.MessageContext? =
        _replyChips.value[sessionId]
            ?.takeIf { !text.trimStart().startsWith("/") && com.tether.app.client.messageContextSupported(client.serverProtocolVersion.value) }
            ?.context(sessionId)

    /**
     * T7.4: send [text] with the attachments staged for [sessionId] (and [mention], a delegation),
     * from an explicit Send only. [expectedOrigin] is the server the composer was drawn for; the
     * staged set must belong to it and to [sessionId], or nothing is sent. The client re-checks the
     * link, the origin, the session's liveness and locks, idleness and the frame size under its lock
     * ([TetherClient.sendAttachments]). Sent: the staged set is cleared. Anything else keeps it (and
     * the draft) and returns why.
     */
    fun sendAttachments(
        sessionId: String,
        text: String,
        mention: com.tether.app.protocol.DelegateMention?,
        expectedOrigin: String?,
        extra: List<Attachment> = emptyList(),
    ): AttachmentSendResult {
        val current = stagedAttachments.current.value
        val staged = current?.takeIf { it.sessionId == sessionId && it.items.isNotEmpty() }
        if (staged == null && extra.isEmpty()) return AttachmentSendResult.Empty
        // [extra]: T8.6 part 2 — the element screenshots of the picks riding this send (chat-view.tsx
        // 90fbb9f :3199-3203: `[...attachments, ...pickAttachments]`); they are not staged files.
        // ta-coik.69: a composer drawn with no server recorded (expectedOrigin null: offline) is no other server's:
        // it sends once the link is up. What is refused is a composer drawn for a DIFFERENT server, or a staged
        // set recorded for a server other than the live one (the client re-checks the socket's origin itself).
        val liveOrigin = attachmentOrigin()
        if (staged != null) {
            if (expectedOrigin != null && staged.origin != expectedOrigin) return AttachmentSendResult.NotLive
            if (expectedOrigin == null && staged.origin != null && liveOrigin != null && staged.origin != liveOrigin) return AttachmentSendResult.NotLive
        } else if (expectedOrigin != null && expectedOrigin != liveOrigin) {
            return AttachmentSendResult.NotLive
        }
        if (client.connection.value != ConnectionState.Connected) return AttachmentSendResult.NotConnected
        val files = staged?.items?.map { it.attachment }.orEmpty()
        // A2: ids only when every staged photo has an upload and nothing inline rides along (the element screenshots
        // [extra] are not uploaded): the frame carries ids OR bytes, never both.
        val ids = staged?.items?.map { stagedUploadIds[it.id] }.orEmpty()
        val byId = client.uploads != null && extra.isEmpty() && ids.isNotEmpty() && ids.all { it != null }
        // W110 (chat-view.tsx f9ac19b4 :3916-3925, :3958-3966): the Reply chip rides attachments and picks, never a delegation.
        val context = if (mention == null) replyContext(sessionId, text) else null
        val result = if (byId) {
            client.sendUploaded(sessionId, text, files, ids.filterNotNull(), mention, expectedOrigin, context = context)
        } else {
            client.sendAttachments(sessionId, text, files + extra, mention, expectedOrigin, context = context)
        }
        if (result == AttachmentSendResult.Sent && context != null) clearReply(sessionId)
        if (result == AttachmentSendResult.Sent && staged != null) {
            // The pending record owns the uploads now: the staged set going away must not cancel them.
            staged.items.forEach { stagedUploadIds.remove(it.id) }
            stagedAttachments.clear()
        }
        return result
    }

    /**
     * The server origin attachments are staged under now: the configured server's (a client with
     * none configured, such as the demo, answers with its link's origin; a signed-out client has
     * neither).
     */
    fun attachmentOrigin(): String? = draftOrigin ?: client.consentOrigin.value

    /**
     * T7.3: an idle send that delegates (chat-view.tsx:3150-3167: never queued — queue-add carries
     * no mention). False when nothing was recorded (a turn runs, attachments (T7.4: those go through
     * [sendAttachments]), or a mention the current catalog does not offer); the composer then keeps
     * the draft and the chip.
     */
    fun sendDelegated(sessionId: String, text: String, attachments: List<Attachment>, mention: com.tether.app.protocol.DelegateMention, expectedOrigin: String?): Boolean {
        // T7.4: a delegation with attachments is [sendAttachments]'s (never the durable outbox's).
        if (attachments.isNotEmpty()) {
            reportLocalError(ATTACHMENTS_REFUSED_COPY)
            return false
        }
        if (client.projections.value[sessionId]?.activeTurnId != null) return false
        return client.sendDelegated(sessionId, text, attachments, mention, expectedOrigin) == com.tether.app.client.MentionResult.Sent
    }

    /** Client-side failure that never hit the server (e.g. unreadable attachment). */
    fun reportLocalError(message: String) {
        showToast(message, fromServer = false)
    }

    fun dismissToast() {
        _toast.value = null
        _activeToast.value = null
    }

    /**
     * What the login screen says after a user logout, when there is something
     * to say about the server side (null = nothing to add).
     */
    private val _logoutNotice = MutableStateFlow<String?>(null)
    val logoutNotice: StateFlow<String?> = _logoutNotice.asStateFlow()

    fun logout() {
        // T7.4 r2: nothing staged, or still being read, outlives the decision to sign out (ta-abm r2:
        // the new-session draft's attachments neither).
        stagedAttachments.clear()
        draftComposer.clearAttachments()
        viewModelScope.launch {
            _logoutNotice.value = logoutNoticeFor(client.logout())
            stagedAttachments.clear()
            draftComposer.clearAttachments()
            // ta-coik.41: the web's Dashboard unmounts on /login, so the next sign-in boots afresh.
            resetConsole()
            // ta-abm: so does the new-session sheet (the draft itself is the server's, kept in memory).
            hideDraft()
            // T5.3: the web's search state lives in the Dashboard, which /login unmounts.
            _globalSearchOpen.value = false
            _globalSearchForm.value = GlobalSearchForm()
            _findRequest.value = null
        }
    }

    private var shownLanguage = I18n.current

    /**
     * The UI calls this each time it is composed anew (a language change recreates the activity and
     * this model survives). Transient banners hold text made in the previous language: they close.
     */
    fun onLanguageChanged() {
        if (shownLanguage == I18n.current) return
        shownLanguage = I18n.current
        dismissToast()
        dismissLogoutNotice()
        draftComposer.clearError()
    }

    fun dismissLogoutNotice() {
        _logoutNotice.value = null
    }

    // ------------------------------------------------------------------
    // T5.2: resume a discovered conversation (dashboard.tsx reopen, use-tether.ts resumeHistory).
    // ------------------------------------------------------------------

    /**
     * dashboard.tsx:394-409 (90fbb9f :465-479 `reopen`): send `resume`; only if it went out, the row
     * becomes the opening one and both the pick and the pending target clear (the transcript waits
     * for the server's `created`). A
     * refusal (history gone, recoverable work elsewhere) arrives as an `error` toast and leaves
     * the row opening, as on the web. Returns whether the frame was sent.
     */
    fun resumeHistory(history: HistorySession): Boolean {
        if (!client.resume(history)) return false
        hideDraft()
        _openingHistoryId.value = history.historyId
        _pendingSessionId.value = null
        _activeId.value = null
        resolveSelection()
        return true
    }

    /**
     * dashboard.tsx:708-722: the unicast reply is a deliberate target; it outranks the rest.
     *
     * ta-8cv: a reply that carries a `requestId` answers a create, and is followed only when the
     * draft composer matches it to ITS in-flight create (requestId, newer seq, the create's socket;
     * [onOwnCreate]); a stale or foreign one is never selected. A reply without one answers a
     * resume and opens the resumed session as it lands, as the web's dashboard does for every
     * `created` (r2, verifier P3: also while a create is in flight). It cannot take that create's
     * place: the create completes only on its own reply, which then opens ITS session, so whichever
     * reply lands last is on screen, exactly as on the web.
     *
     * ta-2ew (R1): a reply is its server's ([CreatedReply.origin]); one handled after a switch to
     * another server (still buffered here) opens nothing ([openCreated]).
     */
    private fun onCreated(reply: CreatedReply?, seenAtStart: Long) {
        if (reply == null || reply.seq <= maxOf(seenAtStart, followedCreatedSeq)) return
        followedCreatedSeq = reply.seq
        // W110 (dashboard.tsx f9ac19b4, the createdSession effect): this device's fork opens like its own create.
        if (reply.requestId != null && forkRequestIds.remove(reply.requestId)) {
            openCreated(reply.session.id, reply.origin)
            return
        }
        if (reply.requestId != null) {
            draftComposer.onCreated(reply)
            return
        }
        openCreated(reply.session.id, reply.origin)
    }

    /** ta-8cv: the draft composer's own create made [sessionId] (from its reply, or from the record after a drop). */
    private fun onOwnCreate(sessionId: String, origin: String) = openCreated(sessionId, origin)

    /**
     * ta-2ew (R1): [origin] (the server the reply came from; null: a client that does not stamp its
     * replies) must still be the configured server. The client checks it and subscribes the session
     * in one step under its lock ([TetherClient.attachIfConfigured]), so a switch cannot slip between;
     * refused, nothing here changes (no selection, the sheet stays).
     *
     * ta-coik.42 (dashboard.tsx 90fbb9f :771-785): the reply's session becomes [pendingSessionId] (the
     * opening row clears, [activeId] stays), so the chat on screen stays until the new one is listed.
     * The attach still goes out with the reply, as the server's own watch moves with it (below).
     */
    private fun openCreated(sessionId: String, origin: String?) {
        if (origin != null && !client.attachIfConfigured(sessionId, origin)) return
        // ta-coik.39 r2: that attach is the one of the mount it causes (the server watches the
        // created session already: server.mjs 90fbb9f :9073, :9294, :9319).
        if (origin != null && mountedChat != sessionId) attachedForMount = sessionId
        // A client that does not stamp its replies attaches as a sidebar open of a new chat does.
        if (origin == null && _selectedSessionId.value != sessionId) {
            if (mountedChat == sessionId) {
                client.attach(sessionId)
            } else {
                attachedForMount = sessionId
                client.attachMounted(sessionId)
            }
        }
        _openingHistoryId.value = null
        // dashboard.tsx:781: every `created` (this draft's own, or a resume's) closes the sheet.
        hideDraft()
        _pendingSessionId.value = sessionId
        loadDraft(sessionId)
        resolveSelection()
    }

    // ------------------------------------------------------------------
    // T5.3: the global search modal and the in-chat find request (dashboard.tsx:421-427,
    // 1157-1194). Held here so both survive a rotation; the web's modal stays mounted while
    // closed, so its query and filters survive a close and reopen too.
    // ------------------------------------------------------------------

    private val _accountsLink = MutableStateFlow(false)

    /** A tapped sign-in notice asks for Accounts & limits; the shell takes it once. */
    val accountsLink: StateFlow<Boolean> = _accountsLink.asStateFlow()

    fun openAccountsFromLink() {
        _accountsLink.value = true
    }

    fun takeAccountsLink() {
        _accountsLink.value = false
    }

    private val _globalSearchOpen = MutableStateFlow(false)
    val globalSearchOpen: StateFlow<Boolean> = _globalSearchOpen.asStateFlow()

    private val _globalSearchForm = MutableStateFlow(GlobalSearchForm())
    val globalSearchForm: StateFlow<GlobalSearchForm> = _globalSearchForm.asStateFlow()

    /**
     * dashboard.tsx:426 `findRequest`: the query that surfaced a result, for the opened session's
     * in-chat find bar — keyed by historyId so it fires only on that conversation, and by a nonce
     * so opening the same conversation again re-triggers the jump.
     */
    private val _findRequest = MutableStateFlow<FindRequest?>(null)
    val findRequest: StateFlow<FindRequest?> = _findRequest.asStateFlow()
    private var findNonce = 0L

    /** dashboard.tsx:1157 (the sidebar key) and 1186-1194 (Ctrl/Cmd+Shift+F). */
    fun openGlobalSearch() {
        _globalSearchOpen.value = true
    }

    /** dashboard.tsx:1158-1161: closing also clears the results and drops any in-flight reply. */
    fun closeGlobalSearch() {
        _globalSearchOpen.value = false
        client.clearGlobalSearch()
    }

    fun updateGlobalSearchForm(form: GlobalSearchForm) {
        _globalSearchForm.value = form
    }

    /** dashboard.tsx:1179-1180: arm the in-chat find for [historyId]'s conversation. */
    fun requestFind(query: String, historyId: String) {
        findNonce += 1
        _findRequest.value = FindRequest(query, findNonce, historyId)
    }
}

/**
 * components/global-search.tsx's own state (57-60): the typed text, the harness chips, the time
 * window (`any` | `1d` | `7d` | `30d`) and "This workspace only".
 */
data class GlobalSearchForm(
    val text: String = "",
    val providers: List<String> = emptyList(),
    val timeWindow: String = "any",
    val scopeToWorkspace: Boolean = false,
)

/** dashboard.tsx:426 — `{ query, nonce, historyId }`. */
data class FindRequest(val query: String, val nonce: Long, val historyId: String)

/** Login-screen copy for a finished logout (see [TetherClient.logout] for the semantics). */
fun logoutNoticeFor(result: LogoutResult): String? = when (result) {
    LogoutResult.Revoked -> null
    LogoutResult.LocalOnly ->
        tr("Signed out on this phone. It stays paired with the server until it is revoked in " +
            "Settings → Paired devices.")
    LogoutResult.ServerNotReached ->
        tr("Signed out on this phone, but the server could not be reached. That session stays valid " +
            "until it expires or is signed out in Settings → Signed-in sessions.")
}

class TetherViewModelFactory(
    private val client: TetherClient,
    private val draftStore: DraftStore = InMemoryDraftStore(),
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = TetherViewModel(client, draftStore) as T
}

/**
 * ta-coik.42 (dashboard.tsx 90fbb9f :710-717 `selectedSession`): the pending target when [listed], else
 * the pick. With no pick the pending target is returned even when not listed, so a caller that shows
 * only listed chats ([listed] again) shows nothing, as the web does.
 */
fun selectionShown(pending: String?, active: String?, listed: (String) -> Boolean): String? =
    if (pending != null && listed(pending)) pending else active ?: pending

/** ta-coik.41 (dashboard.tsx:851): how long the boot restore waits for discovery after a connection opens. */
const val RESTORE_GRACE_MS = 2_000L

/** T7.4: attachments handed to the text-only send (the composer never does; nothing is sent). */
internal val ATTACHMENTS_REFUSED_COPY: String get() = tr("Not connected — the message and its attachments were not sent.")

/** W110: how many of this device's fork requestIds are remembered for their `created` answer (one is in flight at a time). */
private const val FORK_REQUEST_IDS_KEPT = 16

/** T6.7: an error toast's words, and whether a server wrote them ([TetherViewModel.toast]). */
data class Toast(val text: String, val fromServer: Boolean, val origin: String? = null)

/**
 * What waits for a chat's composer: [shared], text from another app (added as if typed), and [refused], commands the
 * server refused, already in the stored draft (shown, never written again).
 */
data class ComposerArrival(val shared: String = "", val refused: List<com.tether.app.ui.prefs.RefusedAppend> = emptyList())

/**
 * T11.2: [added] (text shared from another app) after what the draft already holds: on a line of its
 * own when the draft has text that does not already end a line.
 */
fun appendDraftText(current: String, added: String): String = when {
    added.isEmpty() -> current
    current.isEmpty() -> added
    current.endsWith("\n") -> current + added
    else -> current + "\n" + added
}
