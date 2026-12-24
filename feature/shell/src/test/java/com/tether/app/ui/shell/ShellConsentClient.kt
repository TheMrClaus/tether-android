package com.tether.app.ui.shell

import com.tether.app.client.ConnectionState
import com.tether.app.client.LoginResult
import com.tether.app.client.PairResult
import com.tether.app.client.TetherClient
import com.tether.app.protocol.Attachment
import com.tether.app.protocol.ServerMessage
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.model.DirectoryListing
import com.tether.app.protocol.model.HistorySession
import com.tether.app.protocol.model.ProviderInfo
import com.tether.app.protocol.model.SessionProjection
import com.tether.app.protocol.tree.JsObj
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/** T6.3 round 4: ChatTestClient's twin for MainShell tests (feature:chat test sources are not visible here). */
class ShellConsentClient : TetherClient {
    /** T6.3: the link state the consent cards read. */
    val link = MutableStateFlow<ConnectionState>(ConnectionState.Connected)
    // T9.3: the scheduled actions the Scheduled destination draws, and the controls it sent.
    val scheduled = MutableStateFlow(com.tether.app.client.ScheduledActionsState())
    override val scheduledActions: StateFlow<com.tether.app.client.ScheduledActionsState> get() = scheduled
    val scheduleControls = java.util.concurrent.CopyOnWriteArrayList<Pair<String, String>>()
    override fun controlSchedule(scheduleId: String, action: String): Boolean = scheduleControls.add(scheduleId to action)
    override val connection: StateFlow<ConnectionState> get() = link
    override val sessions = MutableStateFlow<List<AgentSession>>(emptyList())
    /** tth-japi: tests post a `created` reply here (the VM reads it through createdReplies). */
    val created = MutableStateFlow<com.tether.app.client.CreatedReply?>(null)
    override val createdSessions: StateFlow<com.tether.app.client.CreatedReply?> get() = created
    /** ta-4711: tests set it (a provider without `interactiveApprovals` draws no approval card). */
    val providerList = MutableStateFlow<List<ProviderInfo>>(emptyList())
    override val providers: StateFlow<List<ProviderInfo>> get() = providerList
    override val workspaceRoot: StateFlow<String?> = MutableStateFlow("/w")
    override val projections = MutableStateFlow<Map<String, SessionProjection>>(emptyMap())
    override val projectionTrees = MutableStateFlow<Map<String, JsObj>>(emptyMap())
    override val histories: StateFlow<List<HistorySession>> = MutableStateFlow(emptyList())
    override val directories: StateFlow<DirectoryListing?> = MutableStateFlow(null)
    override val sessionControls: StateFlow<Map<String, ServerMessage.SessionControls>> = MutableStateFlow(emptyMap())
    override val errors: SharedFlow<String> = MutableSharedFlow()
    override val configured: StateFlow<Boolean> = MutableStateFlow(true)
    override val trimmedBefore: StateFlow<Map<String, Int>> = MutableStateFlow(emptyMap())

    /** #273: the server speaks v150 (the Hand over row shows); every handover-request frame the UI sent, in order. */
    override val serverProtocolVersion = MutableStateFlow<Int?>(150)
    val handoverCalls = java.util.concurrent.CopyOnWriteArrayList<String>()
    override fun handoverRequest(sessionId: String): Boolean = handoverCalls.add(sessionId)

    /** W34: every `handover-cancel` the UI sent (session id, request id). */
    val handoverCancels = java.util.concurrent.CopyOnWriteArrayList<Pair<String, String>>()
    override fun handoverCancel(sessionId: String, requestId: String): Boolean = handoverCancels.add(sessionId to requestId)

    /** T7.1: the configured server (drafts are kept per its origin); null = none, as before. */
    val server = MutableStateFlow<String?>(null)
    override val serverUrl: StateFlow<String?> get() = server

    /** The providers API; none unless a test gives one. */
    var providerSource: com.tether.app.client.ProviderCliSource = com.tether.app.client.ProviderCliSource.Unavailable
    override val providerCli: com.tether.app.client.ProviderCliSource get() = providerSource

    /** T7.1: what the composer put on the wire path: `send:<text>`, `queue-add:<text>`, … */
    val outbox = java.util.concurrent.CopyOnWriteArrayList<String>()

    /** T6.3: sessions confirmed live, and the ledger's decided keys (tests drive both). */
    val live = MutableStateFlow<Set<String>>(emptySet())
    val decided = MutableStateFlow<Set<String>>(emptySet())
    override val liveSessions: StateFlow<Set<String>> get() = live
    /** T13.2 r3: keeps the interface's empty syncStates, so it reports no freshness (the T6.3 rule). */
    override val reportsFreshness: Boolean = false
    override val decidedRequests: StateFlow<Set<String>> get() = decided
    val unconfirmed = MutableStateFlow<Set<String>>(emptySet())
    override val unconfirmedRequests: StateFlow<Set<String>> get() = unconfirmed

    /** The test "server" origin the cards fingerprint for. */
    val origin = MutableStateFlow<String?>(SHELL_TEST_ORIGIN)
    override val consentOrigin: StateFlow<String?> get() = origin

    /**
     * T6.3: every consent call the UI made, in order, NOT de-duplicated (the UI's own send-once
     * guard is what the behaviour tests prove): `approval:<session>:<request>:<choiceId|decision>[:<grant>]`,
     * `question:<session>:<request>:<answers>[:<response>]`.
     */
    val consentCalls = java.util.concurrent.CopyOnWriteArrayList<String>()

    /** What the next consent call returns (the real client's verdict). */
    var consentResult: com.tether.app.client.ConsentResult = com.tether.app.client.ConsentResult.Sent

    fun show(session: AgentSession, tree: JsObj) {
        live.value = live.value + session.id
        sessions.value = listOf(session) + sessions.value.filter { it.id != session.id }
        projections.value = projections.value + (session.id to com.tether.app.protocol.model.LegacyProjectionAdapter.adaptOnce(tree)!!)
        projectionTrees.value = projectionTrees.value + (session.id to tree)
    }

    override suspend fun login(baseUrl: String, password: String, username: String): LoginResult = error("unused")
    override suspend fun pair(baseUrl: String, code: String, label: String): PairResult = error("unused")
    override fun start() = Unit
    override fun stop() = Unit
    override fun attach(sessionId: String) {
        attachCalls += sessionId
    }
    /** ta-coik.39 r2: a chat view mount (the web's ChatView mount attach); recorded in [attachCalls] too. */
    val mountCalls = java.util.concurrent.CopyOnWriteArrayList<String>()

    /** ta-rk9b: the side chat calls a test can read (an open returns a request id so the reply can match it). */
    val sideChatKept = java.util.concurrent.CopyOnWriteArrayList<String>()
    override fun openSideChat(sourceId: String): String? = "side-req"
    override fun keepSideChat(sessionId: String): Boolean { sideChatKept += sessionId; return true }
    override fun attachMounted(sessionId: String) {
        mountCalls += sessionId
        attach(sessionId)
    }
    override fun send(sessionId: String, text: String, attachments: List<Attachment>) {
        outbox += "send:$text"
    }
    override fun queueAdd(sessionId: String, text: String) {
        outbox += "queue-add:$text"
    }
    override fun queueEdit(sessionId: String, queueId: String, text: String) {
        outbox += "queue-edit:$queueId:$text"
    }
    override fun queueRemove(sessionId: String, queueId: String) {
        outbox += "queue-remove:$queueId"
    }
    override fun approval(
        sessionId: String,
        requestId: String,
        expectedFingerprint: String,
        choiceId: String?,
        decision: String?,
        grantedPermissions: com.tether.app.protocol.GrantedPermissions?,
    ): com.tether.app.client.ConsentResult {
        consentCalls += "approval:$sessionId:$requestId:${choiceId ?: decision}" + (grantedPermissions?.let { ":" + it.toJsonObject() } ?: "")
        return settle(sessionId, requestId, expectedFingerprint)
    }
    override fun answerQuestion(
        sessionId: String,
        requestId: String,
        expectedFingerprint: String,
        picks: List<com.tether.app.client.ConsentGuard.QuestionPick>,
        skipped: Set<Int>,
    ): com.tether.app.client.ConsentResult {
        // Like the real client: the guard builds the answer from the request (and refuses bad indices).
        val tree = projectionTrees.value[sessionId]
        val request = com.tether.app.client.ConsentGuard.pendingQuestion(tree, requestId)
        val reply = request?.let { com.tether.app.client.ConsentGuard.buildAnswers(it, picks, skipped) }
        consentCalls += "question:$sessionId:$requestId:" + (reply?.let { "${it.answers}" + (it.response?.let { r -> ":$r" } ?: "") } ?: "<invalid $picks>")
        return settle(sessionId, requestId, expectedFingerprint)
    }

    /** Like the real client: a sent decision is published in [decided]. */
    private fun settle(sessionId: String, requestId: String, fingerprint: String): com.tether.app.client.ConsentResult {
        val result = consentResult
        if (result == com.tether.app.client.ConsentResult.Sent) decided.value = decided.value + com.tether.app.client.consentKey(sessionId, requestId, fingerprint)
        return result
    }
    override fun resumeHistory(historyId: String, cwd: String) = Unit
    override fun discover(cwd: String) = Unit
    override fun browse(cwd: String?) = Unit
    override fun requestSessionControls(sessionId: String) = Unit
    override fun pin(sessionId: String, pinned: Boolean) = Unit
    override fun rename(sessionId: String, name: String) = Unit
    override fun archive(sessionId: String) = Unit
    /** T13.2 r2/r3: every End session the shell asked for (`<session>@<origin>`). */
    /** T15.4 r2: every sign-out the UI asked for. */
    val logoutCalls = java.util.concurrent.atomic.AtomicInteger(0)
    override suspend fun logout(): com.tether.app.client.LogoutResult {
        logoutCalls.incrementAndGet()
        return com.tether.app.client.LogoutResult.LocalOnly
    }

    val killCalls = java.util.concurrent.CopyOnWriteArrayList<String>()
    override fun kill(sessionId: String, expectedOrigin: String?) {
        killCalls += "$sessionId@$expectedOrigin"
    }
    /** T6.7 r2: every interrupt the shell asked for (`<session>@<origin>#<turn>`). */
    val interruptCalls = java.util.concurrent.CopyOnWriteArrayList<String>()
    override fun interrupt(sessionId: String, expectedOrigin: String?, expectedTurnId: String): com.tether.app.client.InterruptResult {
        interruptCalls += "$sessionId@$expectedOrigin#$expectedTurnId"
        return com.tether.app.client.InterruptResult.Sent
    }
    /** T15.2: the Overview feed the tests drive, and every call the UI made to it or to mark-seen. */
    val overviewState = MutableStateFlow(com.tether.app.protocol.overview.OverviewClientState())
    override val overview: StateFlow<com.tether.app.protocol.overview.OverviewClientState> get() = overviewState
    val feedCalls = java.util.concurrent.CopyOnWriteArrayList<String>()
    /** ta-coik.52: every subscription asked for, in order. */
    val subscriptions = java.util.concurrent.CopyOnWriteArrayList<com.tether.app.protocol.overview.OverviewSubscription>()
    override fun subscribeOverview(subscription: com.tether.app.protocol.overview.OverviewSubscription): Boolean {
        feedCalls += "overview-subscribe"
        subscriptions += subscription
        return true
    }
    override fun unsubscribeOverview() {
        feedCalls += "overview-unsubscribe"
    }
    val seenCalls = java.util.concurrent.CopyOnWriteArrayList<String>()
    override fun markSeen(historyId: String, seenAt: Long): Boolean {
        seenCalls += historyId
        return true
    }
    val attachCalls = java.util.concurrent.CopyOnWriteArrayList<String>()
    override fun reconnectIfIdle() = Unit
    override fun setAppForeground(foreground: Boolean) = Unit
    override fun retryConnection() = Unit
}

const val SHELL_TEST_ORIGIN = "http://127.0.0.1:4290"
