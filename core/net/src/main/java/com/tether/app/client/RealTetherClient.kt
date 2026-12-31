package com.tether.app.client

import com.tether.app.client.sync.MirrorLink
import com.tether.app.client.sync.SessionRetention
import com.tether.app.client.sync.SessionStore
import com.tether.app.mirror.Hydration
import com.tether.app.mirror.JournalMirror
import com.tether.app.mirror.MirrorIndex
import com.tether.app.protocol.AgentEvent
import com.tether.app.protocol.Attachment
import com.tether.app.protocol.ClientMessage
import com.tether.app.protocol.GrantedPermissions
import com.tether.app.protocol.HELLO_CLIENT_ANDROID
import com.tether.app.protocol.NodeSummary
import com.tether.app.protocol.PROTOCOL_VERSION
import com.tether.app.protocol.reduce.SlashReasons
import com.tether.app.protocol.ServerMessage
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.model.DirectoryListing
import com.tether.app.protocol.model.HistorySession
import com.tether.app.protocol.model.ProviderInfo
import com.tether.app.protocol.fold.isOpenCurrentTurn
import com.tether.app.protocol.fold.projectionHasNoticeKey
import com.tether.app.protocol.fold.reduce
import com.tether.app.protocol.model.SessionProjection
import com.tether.app.protocol.str
import com.tether.app.protocol.helpers.BackgroundWork
import com.tether.app.protocol.helpers.QueueWait
import com.tether.app.protocol.helpers.RestartEngineUi
import com.tether.app.protocol.helpers.StopProgramsUi
import com.tether.app.protocol.BackgroundStopTarget
import com.tether.app.protocol.helpers.PendingWorkspace
import com.tether.app.protocol.helpers.get
import com.tether.app.protocol.tree.js
import com.tether.app.protocol.tree.JsArr
import com.tether.app.protocol.tree.JsCodec
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsStr
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/**
 * `host`, or `host:port` for a non-default port: what the user typed, minus
 * the scheme; an IPv6 literal in brackets. When that reads the same as
 * [versus] (the server now in force, e.g. after an http -> https switch on
 * one host) the scheme is kept, so the notice never names the server the
 * user is on as the one the records were kept for.
 */
internal fun displayHost(origin: String, versus: String? = null): String {
    val url = origin.toHttpUrlOrNull() ?: return origin
    val host = bracketedHost(url.host)
    val short = if (url.port == HttpUrl.defaultPort(url.scheme)) host else "$host:${url.port}"
    return if (versus != null && versus != origin && displayHost(versus) == short) "${url.scheme}://$short" else short
}

/** See RealTetherClient.raceHook (tests only). */
internal enum class RacePoint {
    FrameAdmitted, FrameHandled, DrainComputed, VerdictChecked, SignInStarted, OriginSwitched,

    /** ta-2ew: a sign-in moved the URL to another origin; its views (the create answers too) are not cleared yet. */
    ServerMoved,

    /** ta-coik.3: the server's close was answered; the socket refuses sends but is still the bound one. */
    SocketClosing,

    /** ta-coik.19 r2: sends given up on are computed (the store lock released) and not yet published. */
    FailedComputed,

    /** ta-2vm7: an event is folded outside the lock (payload: the session id) and not yet published. */
    EventFolded,
}

/** T7.2: a `*-control-result` message is shown in one status line; a longer one is cut. */
private const val MAX_CONTROL_MESSAGE = 500

/** [android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW]: from this level up the client releases what is not on screen. */
private const val TRIM_MEMORY_RUNNING_LOW = 10

/** use-tether.ts:339, the web's word for any frame its `send` could not put on the link. */
private val LINK_RECONNECTING: String get() = tr("The secure link is reconnecting. Your input was not sent.")

/** W129: how long a refused text that could not be stored waits for its next try (doubling, up to the maximum). */
private const val REFUSAL_RETRY_MS = 500L
private const val REFUSAL_RETRY_MAX_MS = 30_000L

/** At most one consent-refusal full resync per session in this window (tth-9hvv, #5). */
private const val CONSENT_RESYNC_DEBOUNCE_MS = 10_000L

/**
 * Why a consent tap was refused, kept inside the client (the public ConsentResult is unchanged):
 * it selects the operator line on the `errors` flow. Native-only wording: the web never refuses
 * locally (it sends and the server answers). [resyncs]: the refusal proves the card on screen
 * disagrees with this device's tree.
 */
internal enum class ConsentRefusal(val resyncs: Boolean) {
    Answered(true),
    NoTurn(true),
    NotOpen(true),
    Drift(false),
    Decided(false),
    ;

    /** [noun] is "decision" (an approval) or "answer" (a question). */
    fun line(noun: String): String {
        val decision = noun == "decision"
        return when (this) {
            Answered -> tr("That question was already answered. Your answer was not sent.")
            NoTurn -> if (decision) tr("This device has no running turn. Your decision was not sent.") else tr("This device has no running turn. Your answer was not sent.")
            NotOpen -> if (decision) tr("That request is no longer open here. Your decision was not sent.") else tr("That request is no longer open here. Your answer was not sent.")
            Drift -> if (decision) {
                tr("The request on screen is out of date. Your decision was not sent. Check it and try again.")
            } else {
                tr("The request on screen is out of date. Your answer was not sent. Check it and try again.")
            }
            Decided -> if (decision) tr("Your earlier decision was already sent. This one was not sent.") else tr("Your earlier answer was already sent. This one was not sent.")
        }
    }
}

/** T8.2 (use-tether.ts 90fbb9f :73): BROWSE_TIMEOUT_MS = UNACKED_CLOSE_MS. */
private const val BROWSE_TIMEOUT_MS: Long = PendingInput.UNACKED_CLOSE_MS

/** lib/worktree-scripts.mjs:35-36: the server keeps at most this much of a script's output. */
private const val MAX_WORKTREE_LOG_LINES = 200
private const val MAX_WORKTREE_LOG_LINE_CHARS = 500

/** lib/protocol-enums.ts LIMITS.USER_MESSAGE_BYTES: the most text a `queue-edit` frame may carry (UTF-8 bytes). */
const val QUEUE_TEXT_MAX_BYTES = 64 * 1024

/** protocol-validate.mjs "dismiss-notice": `isNonEmptyString(dismissKey, 512)`. */
private const val DISMISS_KEY_MAX = 512

/** T6.7: how many sent interrupts per session a socket remembers the turns of. */
private const val INTERRUPTS_REMEMBERED = 8

/** ta-8cv r2: create replies buffered for a slow collector, and create answers remembered by requestId. */
private const val CREATE_REPLIES_BUFFERED = 64

/** ta-23f: lib/protocol-validate.mjs `worktree-inspect.requestId`: a bounded non-empty string (<=64 chars). */
private const val INSPECT_REQUEST_ID_MAX = 64

private const val CREATE_REPLIES_REMEMBERED = 32

/** T7.4: a message with attachments offered to the durable path (never used for them). */
/** A2: how long a background upload waits for the stored sign-in to be read before it tries again later. */
internal const val UPLOAD_SETTINGS_WAIT_MS = 10_000L

internal val ATTACHMENTS_NOT_SENT_COPY: String get() = tr("Not connected — the message and its attachments were not sent.")

/** use-tether.ts:1169: a failed `interrupt_result` without the server's own words. */
internal val INTERRUPT_NOT_DELIVERED: String get() = tr("The interrupt request could not be delivered.")

/** T6.7: the server stopped a turn other than the one the Interrupt key was drawn for. */
internal val INTERRUPT_REACHED_LATER_TURN: String get() = tr("The interrupt reached a turn that started after you tapped: the turn you tapped for had already ended.")

/** Application close code: the server revoked this device (see server.mjs §disconnectDeviceSockets). */
private const val CLOSE_DEVICE_REVOKED = 4001

/** ta-coik.1 r3: a device id a superseded pairing may revoke (tether mints 16 hex characters). */
private val SUPERSEDED_DEVICE_ID = Regex("^[A-Za-z0-9_-]{1,128}$")

/** Application close code: the cookie session was revoked (server.mjs §disconnectRevokedSessionSockets). */
private const val CLOSE_SESSION_REVOKED = 4002

/** A hydration read that has not landed by then counts as "no saved copy" (T13.1): recovered by a full attach. */
private const val MIRROR_HYDRATE_TIMEOUT_MS = 15_000L

/** A mirror bind that has not answered by then means no mirror for this process (T13.1, M2). */
private const val MIRROR_BIND_TIMEOUT_MS = 5_000L

/**
 * ta-rv0o 1l: how long the socket waits at the local-bind gate ([RealTetherClient.awaitLocalBind]). The binds
 * inside are bounded (a mirror bind, the boot purge: 5 s each); the unsent-input read is not, so the gate is.
 */
private const val LOCAL_BIND_TIMEOUT_MS = 20_000L

/** ta-uchk L2: the pause before a superseded sign-in's revoke is tried a second time. */
private const val REVOKE_RETRY_MS = 300L

/** Upper bound on the frame thread's wait for a seqless event's mirror cursor clear (T13.1). */
private const val SEQLESS_CLEAR_WAIT_MS = 2_000L

/** ta-exi: start()'s reads of the stored settings before it fails closed (see readSessionForStart). */
private const val SETTINGS_READ_ATTEMPTS = 3

/** ta-exi: the pause between those reads. */
private const val SETTINGS_READ_RETRY_MS = 250L

/** §3.1 rule 5: mirror-restored sessions re-attached on `ready`, beyond pinned ones. */

/**
 * Upper bound on the best-effort server calls made while signing out. Public so the logout
 * hook's own blocking call (the push unregister, ta-jt9 I-B) is bounded by the same value.
 */
const val LOGOUT_CALL_TIMEOUT_MS = 5_000L

/** An RFC 9110 auth-scheme token, short enough to show on the login screen. */
private val AUTH_SCHEME = Regex("[A-Za-z][A-Za-z0-9!#$%&'*+.^_`|~-]{0,31}")

/** The first product of a `Server` header ("nginx/1.27.1"), short enough to show. */
private val SERVER_PRODUCT = Regex("[A-Za-z][A-Za-z0-9._/-]{0,39}")

internal const val PASSKEY_LOGIN_OPTIONS_PATH = "/api/auth/passkey/login/options"
internal const val PASSKEY_LOGIN_VERIFY_PATH = "/api/auth/passkey/login/verify"

/** The most a passkey route's answer may be: a challenge is a few hundred bytes. */
private const val PASSKEY_BODY_CAP: Long = 64L * 1024L

/** The app's words for a passkey sign-in that went wrong on the phone (the server's own are shown as they come). */
object PasskeyLoginCopy {
    /** r2 (security F1): the app's phrase wherever a passkey is refused for an http address. */
    val NEEDS_HTTPS: String get() = tr("Passkeys need an https:// address.")
    val WRONG_RP: String get() = tr("This server asked for a passkey for another address, so none was offered. Sign in with the address the console itself uses.")
    val UNREADABLE: String get() = tr("The server sent an unusable passkey challenge.")
    val UNREADABLE_ANSWER: String get() = tr("The passkey answer could not be read, so nothing was sent.")
    val NO_CREDENTIAL: String get() = tr("This phone has no passkey for this console. Add one in Settings → Devices, or sign in another way.")
    val UNSUPPORTED: String get() = tr("No passkey provider on this phone can sign in. Turn one on in Android Settings, or sign in another way.")
    val FAILED: String get() = tr("Passkey sign-in failed.")
}

private val REDIRECT_MESSAGE: String get() = tr("The server redirected this request instead of answering it. Check the URL (https:// or http://). " +
        "If a sign-in gateway (SSO) is in front of Tether, pair this device with a code instead.")

/**
 * Production [TetherClient]: OkHttp WebSocket + cookie/device-token auth + the
 * attach / reconnect / durable-send discipline of specs/protocol-spec.md §5.
 *
 * Connection manager (T1.2), per connection EPOCH (one socket):
 * ```
 * Disconnected/AuthRequired --start/login/pair--> Connecting
 * Connecting --auth probe ok, upgrade--> (socket open, NOT yet live)
 *   --ready--> window check --> send hello --> Connected --> attach every
 *   subscribed / pending session with afterSeq = its cursor
 *   --ready outside the window / version_mismatch--> VersionMismatch (terminal)
 * any socket loss / ping timeout / half-open sweep --> Disconnected
 *   --> reconnect after Backoff.next() (reset by the next accepted ready)
 * close 4001 / 4002, or auth probe authenticated:false --> AuthRequired,
 *   credential cleared, URL kept, signedOutReason set (terminal)
 * auth probe redirect / 401 / 403 (a gateway) --> AuthRequired, credential kept
 * logout() --> AuthRequired, credential cleared (+ POST /api/auth/logout for a cookie)
 * restricted local network (+ repeated timeouts) --> LocalNetworkBlocked (no loop)
 * background > BACKGROUND_GRACE_MS --> socket closed, reconnects stop until foreground
 * ```
 * Nothing but `ping`/`hello` goes out before `ready`: every other frame waits for
 * the handshake of the current epoch.
 *
 * v109 node registry (T1.5): `nodes` replaces [nodes]; every `node-result`
 * becomes [nodeResult]. addNode/removeNode/probeNode send ONE frame tagged with
 * a fresh requestId and end on its `node-result` (or a correlated `error`), on
 * the socket going away (LinkLost, from detachSocketLocked), or on
 * [nodeRequestTimeoutMs]. Never queued, persisted or retried. T10.3: each is
 * drawn for an origin and goes out only on a socket opened for it. The registry is
 * kept across a reconnect (the web never clears it) and emptied on logout, a
 * server-side sign-out and a new sign-in.
 *
 * Durable send is per server ORIGIN (ta-s8q), as the web's localStorage is.
 * The origin is [serverOrigin]: `scheme://host:port`, OkHttp-canonical (case,
 * default port and trailing slash do not matter; another port, scheme or host
 * is another server). The in-memory pending store is tagged with the origin
 * it belongs to ([pendingOrigin]) and persisted in that origin's slot only
 * ([SettingsStore.readPendingInput]). Invariants:
 * - a record, and the attach of its session, only ever go out on a socket
 *   opened for the store's origin (drainPending / onReady check [socketOrigin],
 *   and pending frames go out on the socket they were computed for);
 * - a sign-in to ANOTHER origin sets the current store aside under its own
 *   origin (kept in memory for this process, exact, and merged into that
 *   origin's slot on disk), surfaces a notice, and clears everything else that
 *   is per server: subscriptions, cursors, reconciled sessions, tombstones,
 *   attached sessions, sessions and projections. Signing in to that origin
 *   again brings its records back under the ordinary T1.3 rules;
 * - a sign-in to the SAME origin (a re-login after expiry) changes nothing:
 *   the T1.3 guarantees hold exactly as for a reconnect;
 * - set-aside records do not expire while away. On return the T1.3 10-minute
 *   rule (and the retry cap) is applied the moment the store is restored,
 *   BEFORE anything can drain: expired records are dropped with the sweeper's
 *   "could not be delivered" notice and never transmitted. The same holds for
 *   a store restored after process death, and it is what the web does to an
 *   origin whose page was closed: expiring them while signed in elsewhere
 *   would only move that notice out of the context it is about;
 * - slots are not wiped by logout (a re-login to the same origin delivers
 *   them). A slot of another origin whose records have ALL passed that age
 *   (or that holds none) is pruned when a store is bound (start / sign-in),
 *   with the same notice for any records it held; nothing else prunes slots.
 *
 * Origin keying of the staged outbox (SYNC_DESIGN §5.3, T13.3) must follow the
 * same slots: the outbox key sits next to its origin's pending slot, in the
 * same edit.
 *
 * Construction (integrator):
 * ```
 * val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
 * val client = RealTetherClient(
 *     settings = DataStoreSettings.create(context.filesDir, scope),
 *     httpClient = OkHttpClient(),
 *     scope = scope,
 * )
 * client.start()
 * ```
 * Wire [reconnectIfIdle] to ConnectivityManager.NetworkCallback.onAvailable and
 * to Activity/Process lifecycle onResume. Call [stop] only on logout.
 *
 * [localNetworkAccess] reports the Android 17 local-network block. When it
 * applies to the server, login/pair/connect report LocalNetworkBlocked instead of
 * touching the network. A local host is known from the URL before any traffic;
 * a name that turns out to resolve to a LAN address is known after a transport
 * failure. The UI then asks for the permission.
 */
class RealTetherClient(
    private val settings: SettingsStore,
    private val httpClient: OkHttpClient = OkHttpClient(),
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
    private val backoff: Backoff = Backoff(),
    private val sweepIntervalMs: Long = 2_000,
    private val localNetworkAccess: LocalNetworkAccess = LocalNetworkAccess.Unrestricted,
    private val scheduler: Scheduler = CoroutineScheduler(scope),
    /**
     * Runs during a user [logout] with the credential that was just forgotten
     * (already gone from [settings]), e.g. to unregister push for a device token.
     * Bounded by [LOGOUT_CALL_TIMEOUT_MS] at its suspension points; failures are ignored.
     * That bound cannot interrupt a blocking call inside the hook, which must carry its
     * own: the push unregister's HTTP call has a [LOGOUT_CALL_TIMEOUT_MS] call timeout.
     * So the hook can take about twice the bound (~10 s), and a whole logout, with the
     * server revoke's own call timeout, about three times (~15 s).
     */
    private val onLogout: suspend (baseUrl: String, credential: Credential) -> Unit = { _, _ -> },
    /** How long a node-add/remove/probe waits for its `node-result` (timed on [scheduler]). */
    private val nodeRequestTimeoutMs: Long = NodeRegistryRules.REQUEST_TIMEOUT_MS,
    /**
     * T13.1 journal mirror (SYNC_DESIGN §2): null = off (the `mirrorEnabled` rollback flag).
     * Bound to the origin in force; wiped with its data key on logout and revocation.
     */
    mirror: JournalMirror? = null,
    /**
     * ta-exi: how long the stored-settings collector ([configured], [serverUrl],
     * [storedSettingsLoaded]) waits before it resubscribes after a store error. Reset by its
     * next successful read.
     */
    private val settingsBackoff: Backoff = Backoff(),
    /**
     * ta-coik.32: one line per connection milestone (start / resume / network change, then the
     * probe, the upgrade, ready, the open chat's snapshot), timed in ms. Fixed words only: never a
     * host, an id or content. The app logs them under `TetherTiming`.
     */
    timing: (String) -> Unit = {},
    /**
     * tth-dywx (#4): one line per socket loss (onFailure / onClosed): exception CLASS only, close
     * code, a bounded printable-ASCII reason, socket age, ms since the last inbound frame and the
     * last server ping, foreground, probe pending. Never a URL, host, token or message text. The app
     * logs them under `TetherLink` (`adb logcat -s TetherLink`). Default: nothing.
     */
    private val linkLog: (String) -> Unit = {},
    /**
     * tth-1om0 (#3): where idle pooled connections and an abandoned socket are closed (a close
     * writes TLS close_notify; Android 17's StrictMode refuses that on the main thread). Never the
     * caller's thread.
     */
    private val ioDispatcher: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.IO,
    /**
     * ta-2vm7: the most the projections of the sessions this client keeps in memory may weigh (an
     * estimate from the frames' sizes). Default: a quarter of the heap limit.
     */
    private val retentionBudgetBytes: Long = Runtime.getRuntime().maxMemory() / 4,
    /** ta-2vm7: how many sessions stay in memory besides the open one. */
    retainedOthers: Int = SessionRetention.DEFAULT_OTHERS,
    /**
     * ta-delivery A1: app-private storage for the bytes of a pending message's attachments, so the
     * message survives process death. Null = off (a record with attachments is memory-only, the
     * web's rule).
     */
    private val attachmentSpool: AttachmentSpool? = null,
    /**
     * ta-delivery A2: the ledger of photos uploaded in the background at pick (WorkManager). Null = off: every
     * attachment goes inline on the `send` frame, as before.
     */
    private val attachmentUploads: AttachmentUploads? = null,
    /**
     * W129: the composer drafts. A refused slash command's text is stored here before its pending record goes, so it is
     * never only in memory (no screen alive, process death). Null = off (tests): [refusedCommands] alone carries it.
     */
    private val refusedDrafts: com.tether.app.ui.prefs.DraftStore? = null,
) : TetherClient {

    override val uploads: AttachmentUploads? get() = attachmentUploads

    private val trace = TimingTrace(timing)

    // T13.1: frame -> mirror writes (null when the mirror is off).
    // Null again once the mirror failed to bind in time (M2): no mirror for this process. The
    // wipe path keeps [mirrorForWipe], so a logout still destroys whatever is on disk.
    @Volatile
    private var mirrorLink: MirrorLink? = mirror?.let(::MirrorLink)
    private val mirrorForWipe: JournalMirror? = mirror

    // The origin the mirror is bound to (or being bound to); null = unbound. Guarded by lock.
    private var mirrorOrigin: String? = null

    // Bumped by every mirror bind, wipe and server switch: a hydration started under an older
    // binding never publishes (security review L1). Guarded by lock.
    private var mirrorGeneration = 0L

    // Session ids the server listed (ready / created / session-update). With subscribed and
    // pending sessions these are the only ones mirrored until T13.5 bounds the cache (L3).
    private val listedSessionIds = HashSet<String>()

    // --- T13.1 attach policy for mirror-restored cursors (guarded by lock; empty while off) ---
    // Cursors restored from the mirror and not yet refreshed by a snapshot in this process:
    // the only ones the ready re-attach caps (§3.1 rule 5).
    private val seededFromMirror = HashSet<String>()
    // Last time the UI opened (attached) a session: orders the capped re-attach.
    private val lastOpenedAt = HashMap<String, Long>()

    // --- ta-coik.32 (R3): the open chat first on a new socket (guarded by lock) ---
    // The session the UI opened last (attach()): the chat on screen. Its attach goes out first on a
    // new socket, the rest after its snapshot, and it is attached last too, so the server (which
    // watches the LAST session a socket attached, server.mjs `watchedSessionId`) watches it.
    private var focusSessionId: String? = null
    // When each session was last opened in this process ([clock]): the deferred re-attach's order.
    private val openedAt = HashMap<String, Long>()
    // The re-attach of the current socket still waiting for the focus's snapshot.
    private var deferredAttach: DeferredAttach? = null
    // A re-attach released by its timer before the focus's snapshot: the focus is attached again
    // once that snapshot is in (from its new cursor), so the server still ends up watching it.
    private var rewatchOnSnapshot: Pair<WebSocket, String>? = null
    // ta-coik.39: the session of the last `attach` handed to a socket (recorded under [lock] as it
    // is sent, so in wire order): the one the server watches on that socket (server.mjs `watchedSessionId`).
    private var lastAttachSent: Pair<WebSocket, String>? = null

    private class DeferredAttach(
        val socket: WebSocket,
        /** The chat on screen: every attach() during the wait moves it. */
        var focus: String,
        val ids: MutableList<String>,
        /** Something went out after the focus's attach: the focus is attached again, last. */
        var rewatch: Boolean,
    ) {
        var timer: Cancellable? = null
        /** Sessions whose snapshot arrived on [socket] during the wait. */
        val snapshotted = HashSet<String>()
    }

    /**
     * Every request that carries (or obtains) a credential goes through this
     * client, which NEVER follows redirects: OkHttp strips `Authorization` on a
     * cross-host redirect but not a hand-set `Cookie` header, and a redirected
     * login/claim could hand the password or the minted token to another host.
     */
    private val authHttp: OkHttpClient = httpClient.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    /**
     * ta-coik.32 (R4): the §5.3 auth probe over HTTP/1.1, like the upgrade that follows it
     * ([TetherWebSocket] upgrades over HTTP/1.1 on [authHttp]). The two then have the same pool
     * address, so the upgrade reuses the connection the probe just made instead of opening a second
     * TCP + TLS handshake. Still one after the other: a sign-out while the probe is out means no
     * socket ever opens with that credential.
     */
    @Volatile
    private var probeHttp: OkHttpClient = authHttp.newBuilder()
        .protocols(listOf(okhttp3.Protocol.HTTP_1_1))
        .build()

    /**
     * The client the upgrade runs on. Until a return after a long absence it is [authHttp] itself;
     * after one it is [authHttp] on a pool of its own (see [retireLinkConnections]).
     */
    @Volatile
    private var upgradeHttp: OkHttpClient = authHttp

    /** The pool [probeHttp] and [upgradeHttp] use once [retireLinkConnections] has run; null before. */
    private var linkPool: okhttp3.ConnectionPool? = null

    /**
     * tth-1om0 (#3): the connections made before an absence or a network change must not carry the
     * new link, AND closing them must not happen on the caller's thread (main, on a return) AND the
     * reconnect must not wait for it. A pool cannot be marked, so by construction: the probe and
     * the upgrade move, synchronously, to a NEW empty pool (it cannot hold a reusable connection,
     * whatever the old pool's eviction has or has not done yet); the old pools are evicted, and
     * [abandoned] cancelled, on [ioDispatcher]. Only the link's own two calls moved: everything else
     * keeps its pool, which is evicted in the same background step as before (a request reusing a
     * dead idle one before that finishes waits out its read timeout, as on any network change).
     */
    private fun retireLinkConnections(abandoned: WebSocket?) {
        val fresh = okhttp3.ConnectionPool()
        val old = synchronized(lock) {
            val previous = linkPool
            linkPool = fresh
            probeHttp = probeHttp.newBuilder().connectionPool(fresh).build()
            upgradeHttp = authHttp.newBuilder().connectionPool(fresh).build()
            previous
        }
        scope.launch(ioDispatcher) {
            runCatching { httpClient.connectionPool.evictAll() }
            runCatching { old?.evictAll() }
            runCatching { abandoned?.cancel() }
        }
    }

    private val lock = Any()

    // --- connection state (guarded by lock) ---
    // Logout or 4001: nothing reconnects until a new credential is adopted.
    private var stopped = false
    // Outside the native window: terminal until retryConnection() (user action).
    private var versionHalt: Incompatibility? = null
    // Backgrounded past the grace period: no socket, no reconnects, until foreground.
    private var backgroundSuspended = false
    private var inForeground = true
    // ta-coik.32 (R1): when the app last left the foreground ([clock]); null while in front.
    private var backgroundedAt: Long? = null
    private var backgroundTask: Cancellable? = null
    private var connecting = false
    // Connect-attempt generation: bumped by every sign-in, stop(), logout() and default-network change,
    // which also free [connecting]. An attempt carries the generation it started
    // in; once that is stale the attempt does NOTHING (no state, no socket, and
    // it never owns or releases [connecting]), so neither an old credential nor
    // an old attempt's bookkeeping can outlive the change.
    private var connectGeneration = 0L
    // The auth probe of the current attempt while it runs (cancelled when the attempt ends).
    private var probeCall: okhttp3.Call? = null
    private var socket: WebSocket? = null
    private var socketListener: SocketListener? = null
    private var socketOpen = false
    // The current socket's `ready` was accepted (window ok, hello sent): the
    // connection is live and ordinary frames may go out.
    private var handshakeDone = false
    // ta-coik.32 (R2): when the current socket's `ready` was accepted ([clock]); a socket that
    // worked at least [ConnectionTimings.IMMEDIATE_RECONNECT_MIN_LIFETIME_MS] is replaced at once.
    private var handshakeAt = 0L
    // Connection epoch = one socket. Sessions attached during the current epoch;
    // an attach() for one of them is a no-op (T0.3: attach idempotent per epoch).
    private var epoch = 0L
    private val attachedThisEpoch = HashSet<String>()
    private var reconnectTask: Cancellable? = null
    private var pingTask: Cancellable? = null

    /** W7 H1: the ONE foreground heartbeat run (armed at READY and on a foreground return; see [armHeartbeatLocked]). */
    private var heartbeatTask: Cancellable? = null
    private var consecutiveTimeouts = 0
    private var sweeperJob: Job? = null
    private var baseUrlValue: HttpUrl? = null
    // start() has read the persisted server + credential at least once.
    private var settingsLoaded = false

    /**
     * ta-coik.36: start()'s local bind (the saved-copy database and the unsent input) that is still
     * running. The connect's auth probe (a request and its answer: it writes nothing) goes out
     * alongside it, but the socket is not opened until this is back to 0 ([awaitLocalBind]): the
     * mirror must be bound, and its restored cursors seeded, before the first frame of the origin
     * arrives. A count, not a flag: overlapping start() calls (an activity re-created) each hold it.
     */
    private val localBindsInFlight = MutableStateFlow(0)

    /**
     * ta-huo3: who holds [localBindsInFlight], one token per start() (guarded by [lock]). The count is
     * always this set's size. A holder that never ends is let go by the gate's timeout
     * ([awaitLocalBind]), so a later connect (a fresh sign-in's) does not wait out the timeout again;
     * the hung start()'s own release afterwards is then a no-op, never a second decrement.
     */
    private val localBindHolders = HashSet<Any>()

    /** Caller holds [lock]. */
    private fun acquireLocalBindLocked(): Any = Any().also {
        localBindHolders.add(it)
        localBindsInFlight.value = localBindHolders.size
    }

    /** Idempotent. Caller holds [lock]. */
    private fun releaseLocalBindLocked(holder: Any) {
        if (localBindHolders.remove(holder)) localBindsInFlight.value = localBindHolders.size
    }

    // ta-rv0o 1l: the credential start() last adopted FROM THE STORE (not one a sign-in in this process
    // brought). If the local-bind gate times out while it is still the one in force, it is un-adopted
    // again: the end state of a settings read that failed. Guarded by [lock].
    private var adoptedFromStore: Credential? = null
    // ta-jt9 L-B: bumped by every sign-out (logout(), stop(), a credential the server rejected).
    // A start() adopts what it read from the store only if no sign-out happened since it began:
    // its snapshot may predate the sign-out and still hold the credential being forgotten.
    private var signOutEpoch = 0L
    // ta-jt9 L-B1: the credential the last sign-out forgot. A start() never adopts it from the
    // store, whenever it read its snapshot: the store may still hold it until the clear lands.
    private var forgottenCredential: Credential? = null
    // ta-jt9 L-1: sign-outs whose store clear has not landed yet (logout, stop(), a rejection).
    // While any is in flight a start() adopts nothing (the store may still hold what it clears,
    // also when nothing was in memory to remember as forgotten), and a sign-in waits for them
    // before it writes the store (a clear landing after it would delete the new credential).
    // Written under [lock]; the flow mirrors it so a sign-in can wait for 0.
    private val signOutClearsInFlight = MutableStateFlow(0)
    // ta-coik.1 r3 (security re-review, Low): the sign-in generation. Every sign-in (login(), pair(),
    // passkeyLoginStart(), whose request carries it to passkeyLoginFinish()) reads it when it begins;
    // adoptCredential() adopts only while it is unchanged and moves it on when it does, and a user
    // sign-out (logout(), stop()) moves it too. So a slower second sign-in that the first has already
    // beaten, that a sign-out overtook, or that a sign-in to another server overtook, is never adopted
    // (no reconnect, no store write, no silent sign-in back, no move back to the earlier server): its
    // minted session is revoked instead ([revokeSuperseded]). A credential the server rejected does not
    // move it (no user intent: a sign-in begun before that still stands). Guarded by [lock].
    private var signInGeneration = 0L
    // ta-coik.1 r3: one adoption at a time, so the store and memory always hold the same sign-in.
    private val adoptMutex = Mutex()
    // ta-coik.1 r4 (ta-5csf L1, verifier R3-1): the sign-in the user started LAST decides the server.
    // Every sign-in the user starts (login(), pair(), a passkey prompt, a passkey picked from autofill)
    // takes the next start number and names its target origin while it runs ([SignInTicket]). An
    // attempt is not adopted while one started after it, to ANOTHER server, is still pending: that
    // newer one decides (it is adopted, or it fails and the older one may still land after it). One
    // started after it and already adopted moved [signInGeneration], which refuses it as well. Attempts
    // to the same server keep first-wins (the generation). Guarded by [lock].
    private var signInStarts = 0L
    private val pendingSignIns = HashMap<Long, String>()

    // ta-coik.21 r2: moves each time [credentialValue] becomes a different credential (by value).
    private val credentialEpochState = MutableStateFlow(0L)
    override val credentialEpoch: StateFlow<Long> = credentialEpochState

    // The ONE credential in force. Cookie (password login) and device token
    // (pairing) differ only in the header they add, so the connect loop below
    // never branches on the auth mode. ta-coik.21 r2: every change to a different
    // one moves [credentialEpoch] (set under [lock], as every write here is).
    private var credentialValue: Credential? = null
        set(value) {
            val changed = value != field
            field = value
            if (changed) credentialEpochState.value = credentialEpochState.value + 1
        }

    @Volatile
    private var lastInboundAt = 0L

    /**
     * ta-nl5m: when ANYTHING last arrived on the live socket: a server frame (as [lastInboundAt]) or a
     * WebSocket-level ping (the server's 30 s heartbeat, which is answered below the protocol and
     * never reaches [handleFrame]). Read only by the resume decision in [setAppForeground]: whether the
     * process was frozen (the heartbeat went unanswered) or was thawed in time. It is kept apart from
     * [lastInboundAt] on purpose: that one means "a server FRAME" for the half-open sweep, the pending
     * rows' verdict and the diagnostics.
     */
    @Volatile
    private var lastWireInboundAt = 0L

    /** tth-dywx: when the server's last WebSocket ping reached a socket's reader (0 = none yet). Diagnostics only. */
    @Volatile
    private var lastServerPingAt = 0L

    /** W7 H2: when the current socket's last WS pong was WRITTEN to the wire (RTC's own clock; 0 = none yet). Diagnostics only. */
    @Volatile
    private var lastPongWrittenAt = 0L

    /** tth-dywx: when the current socket's upgrade was started (0 = none). Diagnostics only. */
    @Volatile
    private var socketStartedAt = 0L

    /**
     * ta-nl5m: the fresh connect attempt a return from the background starts may fail once for a
     * reason the absence explains (a pooled connection a gateway dropped meanwhile): that first failure
     * retries at once, the next ones back off as ever. Set on such a return, spent by the first failure
     * or cleared by the first socket that opens. Guarded by [lock].
     */
    private var resumeRetryLeft = false

    // --- protocol state (guarded by lock) ---
    private val tracker = CursorTracker()
    private val subscribed = LinkedHashSet<String>()

    // ta-2vm7: which sessions keep a projection in memory (guarded by lock). Only these are subscribed,
    // attached on a new socket, hydrated, or have a snapshot published; the rest are released.
    private val retention = SessionRetention(maxOthers = retainedOthers, budgetBytes = retentionBudgetBytes)

    // The size in characters of the frame being handled: the estimate of what it adds to memory.
    // Written by the socket's reader thread just before it handles the frame, read by that thread only.
    private var inboundChars = 0

    // ta-2vm7: sessions that hold unsent or unacknowledged input but are not kept in memory keep a cursor
    // (so the live acknowledgement of that input still lands) and no tree. Their next open forgets the
    // cursor: a cursor with no tree would be answered with no state and leave the chat blank. Under lock.
    private val cursorsWithoutTree = HashSet<String>()

    private fun holdsInputLocked(sessionId: String): Boolean = pendingStore.records.any { it.sessionId == sessionId }

    // ta-coik.19 (web issue #135): the reactive mirror of [pendingStore] the chat draws its
    // "sending" / "waiting for link" bubbles from, and the sends given up on ("Not delivered").
    private val pendingSendsState = MutableStateFlow<List<PendingSendRow>>(emptyList())
    override val pendingSends: StateFlow<List<PendingSendRow>> = pendingSendsState
    private val failedSendsState = MutableStateFlow<List<FailedSend>>(emptyList())
    override val failedSends: StateFlow<List<FailedSend>> = failedSendsState
    // ta-coik.19 r2: moved, with [failedSendsState] emptied, in the same locked section as every server
    // switch and sign-out; a failed bubble computed under an older value is never published.
    private var failedGeneration = 0L

    // v154: the supervisor's own down/up. Per socket: a new connection starts "up" (the server says "down" again).
    private val supervisorDownState = MutableStateFlow(false)
    override val supervisorDown: StateFlow<Boolean> = supervisorDownState

    // Every store change republishes [pendingSends] (use-tether.ts 90fbb9f :409-424 syncPendingState,
    // called after every mutation of pendingRef). A multi-step change computes its store first and
    // assigns it once, so no half-done state is ever shown.
    private var pendingStore = PendingInput.emptyStore()
        set(value) {
            field = value
            publishPendingSends()
        }

    // tth-w641, guarded by [lock]: [pendingOrigin]'s records an archive parked, by key. Never drained or expired;
    // each is a failed row until Dismiss, Send again, or the server proving it accepted the key.
    private val parked = LinkedHashMap<String, PendingInput.ParkedRecord>()
    // The canonical origin [pendingStore] belongs to. Null = not bound to a
    // server yet (a fresh process before its first start(), or after stop()).
    private var pendingOrigin: String? = null
    // The origin [socket] was opened for (set with its listener, cleared on detach).
    private var socketOrigin: String? = null
    // Stores of OTHER origins set aside by a sign-in switch in this process:
    // exact (tries, attachments), so returning restores them as they were.
    private val setAside = HashMap<String, SetAsideStore>()
    // Bumped by stop(): a set-aside write queued before the wipe must not land after it.
    private var pendingWipe = 0L
    // The newest wipe whose settings.clear() completed. Until it catches up
    // with [pendingWipe] the disk slots are dead: a binding reads them as empty.
    private var wipeLanded = 0L
    // The unattributed 0.6.0 slot was checked (and its notice shown) in this process.
    private var unattributedChecked = false
    // [pendingOrigin]'s persisted store was read and merged in (start()/a sign-in);
    // nothing drains or is written before that, so a cold start never overwrites
    // what the last process left.
    private var pendingLoaded = false
    private val reconciledSessions = HashSet<String>()
    // use-tether.ts clearedRef: keys removed for any reason (acked, withdrawn,
    // expired, evicted), persisted with the records; bounded by MAX_TOMBSTONES.
    private var clearedKeys = LinkedHashSet<String>()
    // Every store change bumps this; the writer only ever moves the file forward.
    private var pendingVersion = 0L
    // v109 node requests awaiting their `node-result`, by requestId. Only the
    // requestId and the waiter live here, never the frame (node-add's credential
    // is not retained past the send). Emptied (LinkLost) whenever the socket goes.
    private val nodeRequests = HashMap<String, CompletableDeferred<NodeRequestOutcome>>()
    // T6.3: sessions a snapshot confirmed on the CURRENT socket (SYNC_DESIGN §4.1 "Live"); a
    // decision is transmitted only for one of them. Emptied with the socket, the epoch, the server.
    private val liveThisEpoch = HashSet<String>()
    // T6.3: every (origin, session, request) this process decided, so none is ever sent twice.
    private val consentLedger = ConsentLedger()

    // --- flows ---
    private val connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    private val sessionsState = MutableStateFlow<List<AgentSession>>(emptyList())
    private val providersState = MutableStateFlow<List<ProviderInfo>>(emptyList())

    /** T7.3: the `providers-snapshot` catalog of the current server (the `@` Agents). */
    private val providerCatalogState = MutableStateFlow<List<ProviderCatalogEntry>>(emptyList())

    /**
     * ta-895: the connection [epoch] and origin whose socket delivered [providerCatalogState] (-1 /
     * null: none). A profile id goes out on `create` only from the catalog of the CURRENT socket
     * ([liveCatalogLocked]). Guarded by [lock].
     */
    private var catalogEpoch = -1L
    private var catalogOrigin: String? = null
    private val providerCatalogLiveState = MutableStateFlow(false)

    private val workspaceRootState = MutableStateFlow<String?>(null)
    private val hiddenAgentSessionCountState = MutableStateFlow<Int?>(null)

    // T2.1D: the v128 trees are the source of truth; the typed projections are adapted from
    // them by one memoized adapter per session. T13.1 (c): owned by [sessionStore] (SYNC_DESIGN §2.6
    // step 3), which the mirror hydrates and the connection feeds. Guarded by [lock].
    private val sessionStore = SessionStore()
    private val historiesState = MutableStateFlow<List<HistorySession>>(emptyList())
    private val directoriesState = MutableStateFlow<DirectoryListing?>(null)
    // T8.2 (use-tether.ts 90fbb9f :249-262, issue #141): the latest correlated `browse` and the one
    // durable workspace-activation intent (lib/pending-workspace.mjs, a JS-shaped slot), with their
    // published projections. Guarded by [lock].
    private val browseStatusState = MutableStateFlow<BrowseStatus?>(null)
    private var browseRequestId: String? = null
    private var browseTimer: Cancellable? = null
    private val workspaceSelectState = MutableStateFlow<WorkspaceSelectStatus?>(null)
    private var workspaceIntent: com.tether.app.protocol.tree.JsValue? = null
    // The watch set and seen stamps of the latest `discover` (use-tether.ts watchedRef / lastSeenRef),
    // which a redelivered intent carries as the web's drain does.
    private var discoverWatch: List<String> = emptyList()
    private var discoverLastSeen: Map<String, Long> = emptyMap()
    private val sessionControlsState = MutableStateFlow<Map<String, ServerMessage.SessionControls>>(emptyMap())

    // W142: in-chat Mode picks waiting for their session row, and the confirmed ones for the new-chat preferences. Guarded by lock.
    private val confirmedModeChannel = kotlinx.coroutines.channels.Channel<ConfirmedMode>(kotlinx.coroutines.channels.Channel.UNLIMITED)
    override val confirmedModes: kotlinx.coroutines.flow.Flow<ConfirmedMode> = confirmedModeChannel.receiveAsFlow()
    private val modeMemory = LiveModeMemory(clock) { entryKey, mode ->
        socketOrigin?.let { confirmedModeChannel.trySend(ConfirmedMode(it, entryKey, mode)) }
    }
    // T7.2: provider-control snapshots received on the CURRENT socket (cleared with the live set).
    private val codexControlsState = MutableStateFlow<Map<String, ProviderControlsState<CodexSnapshot>>>(emptyMap())
    private val opencodeControlsState = MutableStateFlow<Map<String, ProviderControlsState<OpencodeSnapshot>>>(emptyMap())
    // T6.2: per-file git hunks (git-diff-file) and diff summaries (worktree-diff), per session.
    private val gitFileDiffsState = MutableStateFlow<Map<String, Map<String, ServerMessage.GitDiffFile>>>(emptyMap())
    private val worktreeDiffsState = MutableStateFlow<Map<String, JsonObject?>>(emptyMap())
    // T9.1: worktree-scripts snapshots and change-request replies, per session (the inspector reads both).
    private val worktreeScriptsState = MutableStateFlow<Map<String, JsonObject>>(emptyMap())
    private val changeRequestsState = MutableStateFlow<Map<String, ChangeRequestReading>>(emptyMap())
    // ta-coik.14: the latest worktree-logs reply per session (use-tether.ts:922-926).
    private val worktreeLogsState = MutableStateFlow<Map<String, WorktreeLogsReading>>(emptyMap())
    // T8.5: the console-wide metadata drafts (use-tether.ts:305), oldest first.
    private val metadataDraftsState = MutableStateFlow<List<PendingMetadataDraft>>(emptyList())
    // T8.5: the takeover briefs the server derived, by source session (use-tether.ts:322).
    private val handoffBriefsState = MutableStateFlow<Map<String, HandoffBriefReading>>(emptyMap())
    // L5: the (sessionId, path) pairs this client asked for; a git-diff-file reply for anything
    // else is dropped (a server cannot fill the card with hunks nobody requested).
    private val requestedGitFileDiffs = java.util.concurrent.ConcurrentHashMap.newKeySet<Pair<String, String>>()
    private val errorsFlow = MutableSharedFlow<String>(
        extraBufferCapacity = 64,
        onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST,
    )
    // T6.7: the server's own error text, cleaned, apart from the client's words (TetherClient.serverErrors).
    private val serverErrorsFlow = MutableSharedFlow<ServerErrorText>(
        extraBufferCapacity = 16,
        onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST,
    )
    private val configuredState = MutableStateFlow(false)
    private val signedOutReasonState = MutableStateFlow<SignedOutReason?>(null)
    // PK-5: whether the credential that [signedOutReasonState] ended was a pairing (device token).
    private val signedOutPairedState = MutableStateFlow(false)
    // PK-4: how the sign-in in force was made in this process (set when it is adopted).
    private val signInMethodState = MutableStateFlow<SignInMethod?>(null)
    private val serverUrlState = MutableStateFlow<String?>(null)
    private val nodesState = MutableStateFlow<List<NodeSummary>>(emptyList())
    private val nodeResultState = MutableStateFlow<NodeActionResult?>(null)
    private val eventLogState = MutableStateFlow(EventLog())

    override val nodes: StateFlow<List<NodeSummary>> = nodesState
    override val eventLog: StateFlow<EventLog> = eventLogState
    override val nodeResult: StateFlow<NodeActionResult?> = nodeResultState
    // T10.3: the console's own protocol version (its `ready`), for the Nodes panel's skew warning.
    private val snapshotSeqState = MutableStateFlow(0L)
    override val snapshotSeq: StateFlow<Long> = snapshotSeqState
    private val serverProtocolVersionState = MutableStateFlow<Int?>(null)
    override val serverProtocolVersion: StateFlow<Int?> = serverProtocolVersionState
    override val signedOutReason: StateFlow<SignedOutReason?> = signedOutReasonState
    override val signedOutPaired: StateFlow<Boolean> = signedOutPairedState
    override val signInMethod: StateFlow<SignInMethod?> = signInMethodState
    override val serverUrl: StateFlow<String?> = serverUrlState
    override val connection: StateFlow<ConnectionState> = connectionState
    override val sessions: StateFlow<List<AgentSession>> = sessionsState
    override val providers: StateFlow<List<ProviderInfo>> = providersState
    override val providerCatalog: StateFlow<List<ProviderCatalogEntry>> = providerCatalogState
    private val accountUsageFramesState = MutableStateFlow<Map<String, ServerMessage.AccountUsage>>(emptyMap())
    override val accountUsageFrames: StateFlow<Map<String, ServerMessage.AccountUsage>> = accountUsageFramesState
    override val providerCatalogLive: StateFlow<Boolean> = providerCatalogLiveState
    override val workspaceRoot: StateFlow<String?> = workspaceRootState
    override val hiddenAgentSessionCount: StateFlow<Int?> = hiddenAgentSessionCountState
    override val projections: StateFlow<Map<String, SessionProjection>> = sessionStore.projections
    override val projectionTrees: StateFlow<Map<String, JsObj>> = sessionStore.trees
    override val histories: StateFlow<List<HistorySession>> = historiesState
    override val directories: StateFlow<DirectoryListing?> = directoriesState
    override val browseStatus: StateFlow<BrowseStatus?> = browseStatusState
    override val workspaceSelect: StateFlow<WorkspaceSelectStatus?> = workspaceSelectState
    override val sessionControls: StateFlow<Map<String, ServerMessage.SessionControls>> = sessionControlsState
    override val codexControls: StateFlow<Map<String, ProviderControlsState<CodexSnapshot>>> = codexControlsState
    override val opencodeControls: StateFlow<Map<String, ProviderControlsState<OpencodeSnapshot>>> = opencodeControlsState
    override val gitFileDiffs: StateFlow<Map<String, Map<String, ServerMessage.GitDiffFile>>> = gitFileDiffsState
    override val worktreeDiffs: StateFlow<Map<String, JsonObject?>> = worktreeDiffsState
    override val worktreeScripts: StateFlow<Map<String, JsonObject>> = worktreeScriptsState
    override val changeRequests: StateFlow<Map<String, ChangeRequestReading>> = changeRequestsState
    override val worktreeLogs: StateFlow<Map<String, WorktreeLogsReading>> = worktreeLogsState
    override val metadataDrafts: StateFlow<List<PendingMetadataDraft>> = metadataDraftsState
    override val handoffBriefs: StateFlow<Map<String, HandoffBriefReading>> = handoffBriefsState
    override val errors: SharedFlow<String> = errorsFlow
    override val serverErrors: SharedFlow<ServerErrorText> = serverErrorsFlow

    // T6.7 r3: per session, the turn whose interrupt the server reported failed (TetherClient.failedInterrupts).
    private val failedInterruptsState = MutableStateFlow<Map<String, String>>(emptyMap())
    override val failedInterrupts: StateFlow<Map<String, String>> = failedInterruptsState
    override val configured: StateFlow<Boolean> = configuredState
    override val trimmedBefore: StateFlow<Map<String, Int>> = sessionStore.trimmedBefore

    private val liveSessionsState = MutableStateFlow<Set<String>>(emptySet())
    private val decidedState = MutableStateFlow<Set<String>>(emptySet())
    private val unconfirmedState = MutableStateFlow<Set<String>>(emptySet())
    private val consentOriginState = MutableStateFlow<String?>(null)
    override val unconfirmedRequests: StateFlow<Set<String>> = unconfirmedState
    override val consentOrigin: StateFlow<String?> = consentOriginState
    override val liveSessions: StateFlow<Set<String>> = liveSessionsState
    override val decidedRequests: StateFlow<Set<String>> = decidedState

    // T13.2 (SYNC_DESIGN §4.1): the freshness inputs no other flow carries. Written under [lock].
    // [attachedState] mirrors [attachedThisEpoch]; [savedCopiesState] = sessions with a copy in the
    // mirror (their persisted last_verified_at); [verifiedAtState] = this process's own verification
    // times (a snapshot that made a session live, or the moment a live session stopped being live).
    private val attachedState = MutableStateFlow<Set<String>>(emptySet())
    private val savedCopiesState = MutableStateFlow<Map<String, Long?>>(emptyMap())
    private val verifiedAtState = MutableStateFlow<Map<String, Long>>(emptyMap())

    private fun freshnessInputs() = com.tether.app.client.sync.FreshnessRules.Inputs(
        connected = connectionState.value == ConnectionState.Connected,
        listed = sessionsState.value.map { it.id },
        trees = sessionStore.trees.value,
        trimmedBefore = sessionStore.trimmedBefore.value,
        saved = savedCopiesState.value,
        attached = attachedState.value,
        live = liveSessionsState.value,
        verifiedAt = verifiedAtState.value,
    )

    /** T13.2 r3: this client derives [syncStates], so a session without an entry is never live. */
    override val reportsFreshness: Boolean = true

    /**
     * Derived, not stored: recomputed whenever any input changes. The consent gate never reads it
     * (it re-checks [liveThisEpoch] under the lock), so the one-dispatch lag of this derivation can
     * only delay an indicator, never let a decision through.
     */
    override val syncStates: StateFlow<Map<String, SessionSync>> = kotlinx.coroutines.flow.combine(
        listOf<kotlinx.coroutines.flow.Flow<Any?>>(
            connectionState, sessionsState, sessionStore.trees, sessionStore.trimmedBefore,
            savedCopiesState, attachedState, liveSessionsState, verifiedAtState,
        ),
    ) { com.tether.app.client.sync.FreshnessRules.derive(freshnessInputs()) }
        .stateIn(scope, kotlinx.coroutines.flow.SharingStarted.Eagerly, com.tether.app.client.sync.FreshnessRules.derive(freshnessInputs()))

    /** T13.2: [attachedThisEpoch] changed. Caller holds [lock]. */
    private fun publishAttachedLocked() {
        attachedState.value = attachedThisEpoch.toSet()
    }

    // T5.1 sidebar sync (SidebarSync.kt).
    private val sidebarSync = SidebarSync(now = { clock() })
    override val historiesByCwd: StateFlow<Map<String, List<HistorySession>>> = sidebarSync.historiesByCwd
    override val sessionOrders: StateFlow<Map<String, List<String>>> = sidebarSync.sessionOrders
    override val remoteSeen: StateFlow<Map<String, Long>> = sidebarSync.remoteSeen
    override val ownSeenReplies: StateFlow<Map<String, com.tether.app.protocol.helpers.NewSinceDivider.OwnSeenReply>> = sidebarSync.ownSeenReplies
    override val serverSettings: StateFlow<ServerMessage.ServerSettings?> = sidebarSync.serverSettings
    override val advancedSettings: StateFlow<ServerMessage.AdvancedSettings?> = sidebarSync.advancedSettings

    // T5.2: the unicast `created` reply to this socket's own create/resume (use-tether.ts:291).
    private val createdState = MutableStateFlow<CreatedReply?>(null)
    private var createdSeq = 0L
    override val createdSessions: StateFlow<CreatedReply?> = createdState

    // ta-8cv: the web's `createError` (use-tether.ts:300), and the live socket's epoch, published.
    private val createErrorsState = MutableStateFlow<CreateErrorReply?>(null)
    private var createErrorSeq = 0L
    override val createErrors: StateFlow<CreateErrorReply?> = createErrorsState
    private val linkEpochState = MutableStateFlow(0L)
    override val linkEpoch: StateFlow<Long> = linkEpochState

    // ta-8cv r2 (security F2): the same replies, never conflated away, and the recent create answers
    // by requestId (written under [lock] with the frame, before its socket can be reported gone).
    private val createdRepliesFlow = MutableSharedFlow<CreatedReply>(
        extraBufferCapacity = CREATE_REPLIES_BUFFERED,
        onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST,
    )
    override val createdReplies: Flow<CreatedReply> = createdRepliesFlow
    private val createErrorRepliesFlow = MutableSharedFlow<CreateErrorReply>(
        extraBufferCapacity = CREATE_REPLIES_BUFFERED,
        onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST,
    )
    override val createErrorReplies: Flow<CreateErrorReply> = createErrorRepliesFlow

    // ta-23f: every `worktree-source` of the live socket, stamped with its epoch (the composer matches its own).
    private val worktreeSourcesFlow = MutableSharedFlow<WorktreeSourceReply>(
        extraBufferCapacity = CREATE_REPLIES_BUFFERED,
        onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST,
    )
    override val worktreeSources: Flow<WorktreeSourceReply> = worktreeSourcesFlow

    // ta-m7ef (v143 r3, tether #241): End a session with the owner's teardown decision (EndSessionFlow.kt).
    // Passive: this client feeds it the `archive-preview` and `error` frames and the link, and it sends
    // through [sendArchiveInspect] / [sendKill], each under the client's own lock.
    private val endFlow = EndSessionFlow(
        transport = object : EndSessionFlow.EndTransport {
            override fun inspect(sessionId: String, requestId: String, expectedOrigin: String?): Boolean =
                sendArchiveInspect(sessionId, requestId, expectedOrigin)

            override fun kill(sessionId: String, teardownConsent: String?, expectedOrigin: String?) =
                sendKill(sessionId, teardownConsent, expectedOrigin)
        },
        worktreeOf = { id -> sessionsState.value.firstOrNull { it.id == id }?.worktree },
        nameOf = { id -> sessionsState.value.firstOrNull { it.id == id }?.name },
        latestErrorSeq = { createErrorSeq },
    )
    override val endConfirmation: StateFlow<EndConfirmation?> = endFlow.confirmation

    init {
        // A link that is not connected drops a pending End (use-end-session.ts: `connection !== "connected"`).
        scope.launch { connectionState.collect { endFlow.onLink(it == ConnectionState.Connected) } }
    }
    /** Guarded by [lock]; bounded (oldest dropped), emptied with the other per-server views. */
    private val createRepliesByRequest = LinkedHashMap<String, CreateReplyRecord>()

    // ta-2ew (R1): an answer recorded on another server is never returned, even in the window
    // between a sign-in switch moving the URL and clearServerViews emptying the record; r2: nor
    // while signed out.
    override fun createReply(requestId: String): CreateReplyRecord? = synchronized(lock) {
        createRepliesByRequest[requestId]?.takeIf { record -> record.origin?.let { originStandingLocked(it) } == OriginStanding.Configured }
    }

    override fun originStanding(origin: String): OriginStanding = synchronized(lock) { originStandingLocked(origin) }

    /**
     * ta-2ew r2 (security P4-1): a logout keeps the URL (the login screen's prefill), so the URL alone
     * does not make [origin] the server in force: a live credential does too. logout(), stop() and a
     * rejected credential null [credentialValue] under this lock; a sign-in sets it with the URL.
     * Caller holds [lock].
     */
    private fun originStandingLocked(origin: String): OriginStanding = when {
        credentialValue == null -> OriginStanding.SignedOut
        currentOriginLocked() == origin -> OriginStanding.Configured
        else -> OriginStanding.OtherServer
    }

    /** Caller holds [lock]. */
    private fun recordCreateReplyLocked(requestId: String, record: CreateReplyRecord) {
        createRepliesByRequest.remove(requestId)
        createRepliesByRequest[requestId] = record
        while (createRepliesByRequest.size > CREATE_REPLIES_REMEMBERED) createRepliesByRequest.remove(createRepliesByRequest.keys.first())
    }

    private val storedSettingsLoadedState = MutableStateFlow(false)
    override val storedSettingsLoaded: StateFlow<Boolean> = storedSettingsLoadedState
    private val sessionLoadedState = MutableStateFlow(false)
    override val sessionLoaded: StateFlow<Boolean> = sessionLoadedState

    // T5.3 search (SearchSync.kt): both searches' state, on the current handshaken socket.
    private val searchSync = SearchSync { message ->
        sendFrame(message).also { sent -> if (!sent) emitError(NodeRegistryRules.NOT_SENT_MESSAGE) }
    }
    override val searchResults: StateFlow<SearchResults> = searchSync.searchResults
    override val globalSearchResults: StateFlow<GlobalSearchResults> = searchSync.globalSearchResults

    // T9.3 scheduled actions (ScheduledActions.kt): fire-and-forget like the web's `send`, on the
    // current handshaken socket; an unsent frame says so, with the web's words.
    private val scheduledSync = ScheduledActionsSync { message ->
        sendFrame(message).also { sent -> if (!sent) emitError(NodeRegistryRules.NOT_SENT_MESSAGE) }
    }
    override val scheduledActions: StateFlow<ScheduledActionsState> = scheduledSync.state

    // T15.1 v131 Overview feed (OverviewSync.kt). Every call is made under [lock]; its frames go out
    // on the live, handshaken socket of that moment only ([sendOverviewLocked]).
    private val overviewSync = OverviewSync()
    override val overview: StateFlow<com.tether.app.protocol.overview.OverviewClientState> = overviewSync.state

    init {
        // One writer for all three, in this order: whoever sees storedSettingsLoaded sees the stored
        // server URL and sign-in state with it (T4.4 cold-start deep links).
        scope.launch {
            // ta-exi: never fatal (this runs on the app scope: an escape is a crash) and never
            // dead. A store that fails to read reads as signed out: the login screen, never a
            // signed-in UI the store can no longer back, and never a UI still waiting for the
            // first read. The server URL keeps its last stored value (a prefill, not a sign-in).
            // Then the collector resubscribes with a backoff, so a store that reads again
            // brings the stored sign-in back.
            while (true) {
                try {
                    combine(settings.baseUrl, settings.credential) { base, credential ->
                        base to (!base.isNullOrEmpty() && credential != null)
                    }.collect { (base, configured) ->
                        settingsBackoff.reset()
                        serverUrlState.value = base
                        configuredState.value = configured
                        storedSettingsLoadedState.value = true
                    }
                    return@launch
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    configuredState.value = false
                    storedSettingsLoadedState.value = true
                }
                delay(settingsBackoff.next())
            }
        }
    }

    // ------------------------------------------------------------------
    // Auth / lifecycle
    // ------------------------------------------------------------------

    override suspend fun login(baseUrl: String, password: String, username: String): LoginResult = withContext(Dispatchers.IO) {
        // ta-coik.1 r3: what this sign-in may still overtake (see [signInGeneration]).
        val generation = signInGenerationNow()
        val normalized = normalizeBaseUrl(baseUrl)
            ?: return@withContext LoginResult.Unreachable(tr("That server URL is not valid."))
        // ta-coik.1 r4: pending, as started now, until it ends (see [signInStarts]).
        val ticket = beginSignIn(normalized, generation)
        try {
            loginWith(normalized, password, username, ticket)
        } finally {
            endSignIn(ticket)
        }
    }

    private suspend fun loginWith(normalized: HttpUrl, password: String, username: String, ticket: SignInTicket): LoginResult = withContext(Dispatchers.IO) {
        if (blockedBeforeConnect(normalized)) return@withContext LoginResult.LocalNetworkBlocked

        // 1. Cheapest pre-flight: /healthz carries the native window unauthenticated.
        val health = try {
            probeHealth(normalized)
        } catch (e: IOException) {
            if (blockedAfterFailure(normalized, e)) return@withContext LoginResult.LocalNetworkBlocked
            return@withContext LoginResult.Unreachable(e.message ?: tr("The server could not be reached."))
        }
        // T10.6: a first-run server has no sign-in to offer (and no protocolVersion): the wizard, first.
        if (health.setupRequired) return@withContext LoginResult.SetupRequired
        health.incompatibility()?.let { return@withContext LoginResult.VersionMismatch(it) }

        // 2. Password login, the same JSON body the web's login form posts. A
        //    server without a configured username ignores the field.
        val body = buildJsonObject {
            put("username", JsonPrimitive(username))
            put("password", JsonPrimitive(password))
        }.toString()
        val loginResponse = try {
            authHttp.newCall(
                Request.Builder()
                    .url(normalized.resolve("/api/auth/login")!!)
                    .post(body.toRequestBody("application/json".toMediaType()))
                    .build(),
            ).execute()
        } catch (e: IOException) {
            if (blockedAfterFailure(normalized, e)) return@withContext LoginResult.LocalNetworkBlocked
            return@withContext LoginResult.Unreachable(e.message ?: tr("The server could not be reached."))
        }
        loginResponse.use { response ->
            when (response.code) {
                200 -> {
                    // ta-96z: either session cookie name (`__Host-` preferred), stored with the
                    // name it came under and sent back under that name alone.
                    val cookie = when (val issued = sessionCookieFrom(response.request.url, response.headers("set-cookie"))) {
                        is SessionCookieResult.Found -> issued.cookie
                        SessionCookieResult.Missing ->
                            return@withContext LoginResult.Unreachable(tr("The server did not return a session cookie."))
                        SessionCookieResult.Ambiguous ->
                            return@withContext LoginResult.Unreachable(tr("The server returned conflicting session cookies."))
                    }
                    // ta-jt9 I-3: the server has minted a session: adopt it whatever happens
                    // to the caller, or it is never stored nor revoked. ta-coik.1 r3: unless another
                    // sign-in or a sign-out came first; then it is revoked, not adopted.
                    val adopted = withContext(NonCancellable) { adoptCredential(normalized, cookie, ticket, method = SignInMethod.Password) }
                    return@withContext if (adopted) LoginResult.Success else LoginResult.Superseded
                }
                // Tether's own refusal is JSON `{error}` and never carries a challenge
                // header. Anything else is something in front of Tether (basic auth, a
                // proxy, an SSO gateway: Tether's README tells SSO setups to keep
                // /api/auth/login gated while /healthz and /api/auth/session are exempt)
                // and must not read as a wrong password (ta-s4r).
                401 -> {
                    val obj = parseJsonObject(response)
                    val error = obj.stringField("error")
                    return@withContext if (response.header("WWW-Authenticate") == null && error != null) {
                        LoginResult.BadPassword(error)
                    } else {
                        gatewayRefusal(response)
                    }
                }
                // lib/login-guard.mjs: failed attempts only, so a correct password
                // is never throttled.
                429 -> return@withContext LoginResult.RateLimited(
                    parseJsonField(response, "error") ?: tr("Too many attempts. Try again in a few minutes."),
                )
                403 -> {
                    val obj = parseJsonObject(response)
                    val error = obj.stringField("error")
                    return@withContext when {
                        obj.stringField("code") == "password_login_disabled" ->
                            LoginResult.PasswordDisabled(error ?: tr("Password sign-in is turned off for this console."))
                        // Not Tether's JSON: a gateway's refusal, reported as one.
                        error == null -> gatewayRefusal(response)
                        else -> LoginResult.Unreachable(error)
                    }
                }
                in 300..399 -> return@withContext LoginResult.Unreachable(REDIRECT_MESSAGE)
                else -> return@withContext LoginResult.Unreachable(tr("login returned HTTP {code}", "code" to response.code))
            }
        }
    }

    /**
     * T10.5 (use-login-flow.ts runPasskeyCeremony): three uncredentialed steps, each through [authHttp]
     * (never a redirect) to the server typed here and nowhere else.
     *  0. r2 (security F1): an https server, or nothing is sent at all.
     *  1. /healthz: the native window, as for a password.
     *  2. `POST /api/auth/passkey/login/options {}` (JSON, no Origin: a native caller, so the server
     *     issues the legacy cookie name the app reads) -> `{ challengeId, options }`. The options go to
     *     the authenticator ONLY when their rpId is this server's own host (ta-coik.1 r2: no parent;
     *     see Passkeys.kt), and with the canonical rpId that was checked ([PasskeyRules.ceremonyOptions]).
     *  3. `POST /api/auth/passkey/login/verify {challengeId, response}` -> 200 + the session cookie,
     *     adopted exactly like a password sign-in's (sealed by the store, sent with the console Origin).
     * Nothing is retried: a challenge is single use, and a dismissed prompt sends nothing more.
     * ta-coik.1: steps 0-2 are [passkeyLoginStart], step 3 [passkeyLoginFinish] (the autofill offer
     * runs them apart, as the web's conditional ceremony does).
     */
    override suspend fun passkeyLogin(baseUrl: String, passkeys: PasskeyAuthenticator): LoginResult = withContext(Dispatchers.IO) {
        // ta-coik.1 r4: the user started this sign-in now (the key), whatever the prompt takes.
        val ticket = normalizeBaseUrl(baseUrl)?.let { beginSignIn(it, signInGenerationNow()) }
        try {
            val request = when (val start = passkeyLoginStart(baseUrl, passkeys.available)) {
                is PasskeyLoginStart.Ready -> start.request
                is PasskeyLoginStart.Refused -> return@withContext start.result
            }
            // The ceremony (the authenticator moves to the main thread itself).
            finishPasskey(request, passkeys.authenticate(request.requestJson()), checkNotNull(ticket))
        } finally {
            ticket?.let(::endSignIn)
        }
    }

    override suspend fun passkeyLoginStart(baseUrl: String): PasskeyLoginStart = passkeyLoginStart(baseUrl, available = true)

    private suspend fun passkeyLoginStart(baseUrl: String, available: Boolean): PasskeyLoginStart = withContext(Dispatchers.IO) {
        fun refused(result: LoginResult) = PasskeyLoginStart.Refused(result)
        // ta-coik.1 r3: read when the sign-in begins and carried to its finish (see [signInGeneration]).
        val generation = signInGenerationNow()
        val normalized = normalizeBaseUrl(baseUrl)
            ?: return@withContext refused(LoginResult.Unreachable(tr("That server URL is not valid.")))
        // r2 (security F1): https only, decided before anything is sent (see Passkeys.kt).
        if (!PasskeyRules.ceremonyAllowed(normalized)) return@withContext refused(LoginResult.PasskeyFailed(PasskeyLoginCopy.NEEDS_HTTPS))
        if (blockedBeforeConnect(normalized)) return@withContext refused(LoginResult.LocalNetworkBlocked)
        if (!available) return@withContext refused(LoginResult.PasskeyFailed(PasskeyLoginCopy.UNSUPPORTED))

        val health = try {
            probeHealth(normalized)
        } catch (e: IOException) {
            if (blockedAfterFailure(normalized, e)) return@withContext refused(LoginResult.LocalNetworkBlocked)
            return@withContext refused(LoginResult.Unreachable(e.message ?: tr("The server could not be reached.")))
        }
        if (health.setupRequired) return@withContext refused(LoginResult.SetupRequired)
        health.incompatibility()?.let { return@withContext refused(LoginResult.VersionMismatch(it)) }

        // 2. The challenge.
        val challenge = try {
            authHttp.newCall(
                Request.Builder()
                    .url(normalized.resolve(PASSKEY_LOGIN_OPTIONS_PATH)!!)
                    .post("{}".toRequestBody("application/json".toMediaType()))
                    .build(),
            ).execute().use { response ->
                when (response.code) {
                    200 -> readCappedJson(response)?.let { PasskeyRules.challenge(it, PasskeyPurpose.Login) }
                        ?: return@withContext refused(LoginResult.PasskeyFailed(PasskeyLoginCopy.UNREADABLE))
                    else -> return@withContext refused(passkeyRefusal(response))
                }
            }
        } catch (e: IOException) {
            if (blockedAfterFailure(normalized, e)) return@withContext refused(LoginResult.LocalNetworkBlocked)
            return@withContext refused(LoginResult.Unreachable(e.message ?: tr("The server could not be reached.")))
        }
        // The anti-relay guard: only this server's own host is ever asked for as the relying party (what
        // a browser's origin binding yields against a Tether console), under the spelling that was checked.
        val requestJson = PasskeyRules.ceremonyOptions(challenge, normalized)
            ?: return@withContext refused(LoginResult.PasskeyFailed(PasskeyLoginCopy.WRONG_RP))
        PasskeyLoginStart.Ready(PasskeyLoginRequest(normalized, challenge.challengeId, requestJson, generation))
    }

    /**
     * ta-coik.1 r4: an autofill pick. The user starts this sign-in by picking (arming the offer started
     * nothing), so it takes its start number now; the generation is the armed request's, so a sign-out
     * since the offer was armed still refuses it.
     */
    override suspend fun passkeyLoginFinish(request: PasskeyLoginRequest, ceremony: PasskeyCeremony): LoginResult = withContext(Dispatchers.IO) {
        val ticket = beginSignIn(request.server, request.generation)
        try {
            finishPasskey(request, ceremony, ticket)
        } finally {
            endSignIn(ticket)
        }
    }

    private suspend fun finishPasskey(request: PasskeyLoginRequest, ceremony: PasskeyCeremony, ticket: SignInTicket): LoginResult = withContext(Dispatchers.IO) {
        val normalized = request.server
        val answer = when (ceremony) {
            is PasskeyCeremony.Done -> PasskeyRules.response(ceremony)
                ?: return@withContext LoginResult.PasskeyFailed(PasskeyLoginCopy.UNREADABLE_ANSWER)
            PasskeyCeremony.Dismissed -> return@withContext LoginResult.PasskeyDismissed
            PasskeyCeremony.NoCredential -> return@withContext LoginResult.PasskeyFailed(PasskeyLoginCopy.NO_CREDENTIAL)
            PasskeyCeremony.Unsupported -> return@withContext LoginResult.PasskeyFailed(PasskeyLoginCopy.UNSUPPORTED)
            PasskeyCeremony.Duplicate, PasskeyCeremony.Failed -> return@withContext LoginResult.PasskeyFailed(PasskeyLoginCopy.FAILED)
        }
        // r2 (security F1), held: a request is only ever minted for https, so the answer only goes over https.
        if (!PasskeyRules.ceremonyAllowed(normalized)) return@withContext LoginResult.PasskeyFailed(PasskeyLoginCopy.NEEDS_HTTPS)

        // 3. The signed answer.
        val body = buildJsonObject {
            put("challengeId", JsonPrimitive(request.challengeId))
            put("response", answer)
        }.toString()
        try {
            authHttp.newCall(
                Request.Builder()
                    .url(normalized.resolve(PASSKEY_LOGIN_VERIFY_PATH)!!)
                    .post(body.toRequestBody("application/json".toMediaType()))
                    .build(),
            ).execute().use { response ->
                if (response.code != 200) return@withContext passkeyRefusal(response)
                val cookie = when (val issued = sessionCookieFrom(response.request.url, response.headers("set-cookie"))) {
                    is SessionCookieResult.Found -> issued.cookie
                    SessionCookieResult.Missing -> return@withContext LoginResult.Unreachable(tr("The server did not return a session cookie."))
                    SessionCookieResult.Ambiguous -> return@withContext LoginResult.Unreachable(tr("The server returned conflicting session cookies."))
                }
                // ta-jt9 I-3, as for a password: a minted session is adopted whatever happens to the caller,
                // ta-coik.1 r3: unless another sign-in or a sign-out came first since the challenge was asked.
                val adopted = withContext(NonCancellable) { adoptCredential(normalized, cookie, ticket, method = SignInMethod.Passkey) }
                if (adopted) LoginResult.Success else LoginResult.Superseded
            }
        } catch (e: IOException) {
            if (blockedAfterFailure(normalized, e)) return@withContext LoginResult.LocalNetworkBlocked
            LoginResult.Unreachable(e.message ?: tr("The server could not be reached."))
        }
    }

    /**
     * A passkey route that did not answer 200: Tether's own `{error}` (400 "No passkey is registered on
     * this console." / needs HTTPS, 401 "That passkey could not be verified.", 429) as the web shows it;
     * a 401/403 that is not Tether's is a gateway in front of it (T1.4's rule); a redirect is not followed.
     */
    private fun passkeyRefusal(response: Response): LoginResult {
        if (response.code in 300..399) return LoginResult.Unreachable(REDIRECT_MESSAGE)
        val obj = readCappedJson(response)
        val error = obj.stringField("error")?.let { TextCut.cut(it, DeviceSecurityJson.MAX_ERROR) }?.takeIf { it.isNotBlank() }
        return when {
            (response.code == 401 || response.code == 403) && (error == null || response.header("WWW-Authenticate") != null) -> gatewayRefusal(response)
            response.code == 429 -> LoginResult.RateLimited(error ?: tr("Too many attempts. Try again in a few minutes."))
            error != null && response.code in 400..499 -> LoginResult.PasskeyFailed(error)
            else -> LoginResult.Unreachable(tr("passkey sign-in returned HTTP {code}", "code" to response.code))
        }
    }

    /** A JSON body read up to [PASSKEY_BODY_CAP] bytes (nothing past it is buffered) and no deeper than the frame cap; null otherwise. */
    private fun readCappedJson(response: Response): JsonObject? = try {
        val source = response.body.source()
        if (response.body.contentLength() > PASSKEY_BODY_CAP || source.request(PASSKEY_BODY_CAP + 1)) {
            null
        } else {
            val text = source.buffer.readUtf8()
            if (ServerMessage.nestsDeeperThan(text, ServerMessage.MAX_FRAME_DEPTH)) null
            else com.tether.app.protocol.TetherJson.parseToJsonElement(text) as? JsonObject
        }
    } catch (_: Exception) {
        null
    }

    override suspend fun pair(baseUrl: String, code: String, label: String): PairResult = withContext(Dispatchers.IO) {
        // ta-coik.1 r3: what this sign-in may still overtake (see [signInGeneration]).
        val generation = signInGenerationNow()
        val normalized = normalizeBaseUrl(baseUrl)
            ?: return@withContext PairResult.Unreachable(tr("That server URL is not valid."))
        // ta-coik.1 r4: pending, as started now, until it ends (see [signInStarts]).
        val ticket = beginSignIn(normalized, generation)
        try {
            pairWith(normalized, code, label, ticket)
        } finally {
            endSignIn(ticket)
        }
    }

    private suspend fun pairWith(normalized: HttpUrl, code: String, label: String, ticket: SignInTicket): PairResult = withContext(Dispatchers.IO) {
        if (blockedBeforeConnect(normalized)) return@withContext PairResult.LocalNetworkBlocked
        // Trim only. Case folding, separator stripping and U→V are the server's
        // job (lib/device-tokens.mjs normalizePairingCode) — a second copy here
        // could only drift out of agreement with it.
        val typedCode = code.trim()
        if (typedCode.isEmpty()) {
            return@withContext PairResult.Rejected(tr("Enter the pairing code shown in your browser."))
        }

        // 1. /healthz doubles as the capability probe: `pairing: true` is how a
        //    native client learns this server can pair at all (it is deliberately
        //    NOT part of PROTOCOL_VERSION).
        val health = try {
            probeHealth(normalized)
        } catch (e: IOException) {
            if (blockedAfterFailure(normalized, e)) return@withContext PairResult.LocalNetworkBlocked
            return@withContext PairResult.Unreachable(e.message ?: tr("The server could not be reached."))
        }
        if (health.setupRequired) return@withContext PairResult.SetupRequired
        health.incompatibility()?.let { return@withContext PairResult.VersionMismatch(it) }
        if (!health.pairing) {
            return@withContext PairResult.NotSupported(
                tr("This server does not support device pairing. Update the server, or connect with the password."),
            )
        }

        // 2. Claim the code. This endpoint needs NO prior credential — the
        //    short-lived single-use code IS the credential.
        val body = buildJsonObject {
            put("code", JsonPrimitive(typedCode))
            put("label", JsonPrimitive(label))
        }.toString()
        val claimResponse = try {
            authHttp.newCall(
                Request.Builder()
                    .url(normalized.resolve("/api/devices/claim")!!)
                    .post(body.toRequestBody("application/json".toMediaType()))
                    .build(),
            ).execute()
        } catch (e: IOException) {
            if (blockedAfterFailure(normalized, e)) return@withContext PairResult.LocalNetworkBlocked
            return@withContext PairResult.Unreachable(e.message ?: tr("The server could not be reached."))
        }
        claimResponse.use { response ->
            when (response.code) {
                200 -> {
                    val claimed = parseJsonObject(response)
                    val token = claimed?.get("token")?.let { (it as? JsonPrimitive)?.content }
                    if (token.isNullOrEmpty()) {
                        return@withContext PairResult.Unreachable(tr("The server did not return a device token."))
                    }
                    // ta-coik.1 r3: the device the token is, so a token that is not adopted can revoke itself.
                    val deviceId = (claimed?.get("device") as? JsonObject).stringField("id")
                    // ta-jt9 I-3: the single-use code is spent: a token not adopted now is orphaned.
                    // ta-coik.1 r3: unless another sign-in or a sign-out came first; then it is revoked.
                    val adopted = withContext(NonCancellable) {
                        adoptCredential(normalized, Credential.DeviceToken(token), ticket, deviceId, SignInMethod.Pairing)
                    }
                    return@withContext if (adopted) PairResult.Success else PairResult.Superseded
                }
                // One message for unknown / expired / already-claimed: the server
                // deliberately does not distinguish them, so neither do we.
                401 -> return@withContext PairResult.Rejected(
                    parseJsonField(response, "error") ?: tr("That pairing code is not valid or has expired."),
                )
                429 -> return@withContext PairResult.RateLimited(
                    parseJsonField(response, "error") ?: tr("Too many pairing attempts. Try again in a few minutes."),
                )
                // DeviceTokenError (e.g. the device limit): the server's message says why.
                409 -> return@withContext PairResult.Rejected(
                    parseJsonField(response, "error") ?: tr("The server could not pair this device."),
                )
                in 300..399 -> return@withContext PairResult.Unreachable(REDIRECT_MESSAGE)
                else -> return@withContext PairResult.Unreachable(tr("claim returned HTTP {code}", "code" to response.code))
            }
        }
    }

    private fun signInGenerationNow(): Long = synchronized(lock) { signInGeneration }

    /** ta-coik.1 r4: one sign-in the user started: its start number, target origin and generation. */
    private class SignInTicket(val start: Long, val origin: String, val generation: Long)

    private fun beginSignIn(server: HttpUrl, generation: Long): SignInTicket = synchronized(lock) {
        val ticket = SignInTicket(++signInStarts, serverOrigin(server.toString()) ?: server.toString(), generation)
        pendingSignIns[ticket.start] = ticket.origin
        ticket
    }

    private fun endSignIn(ticket: SignInTicket) {
        synchronized(lock) { pendingSignIns.remove(ticket.start) }
    }

    /** ta-coik.1 r4: a sign-in started after [ticket], to another server, is still pending. Caller holds [lock]. */
    private fun overtakenLocked(ticket: SignInTicket): Boolean =
        pendingSignIns.any { (start, origin) -> start > ticket.start && origin != ticket.origin }

    /**
     * Persist a freshly-obtained credential and (re)start the connection loop, ta-coik.1 r3: only if no
     * other sign-in was adopted and no sign-out happened since this sign-in began ([SignInTicket.generation],
     * read then), and r4: no sign-in started after it, to another server, is still pending
     * ([overtakenLocked]). One adoption at a time ([adoptMutex]), so the store and memory never hold two different
     * sign-ins. True when adopted. Otherwise the credential the server minted is revoked there, best
     * effort ([revokeSuperseded]): never kept, never left alive unheld (ta-jt9 I-3). [deviceId] names a
     * device token's device (pair()), for that revoke.
     */
    private suspend fun adoptCredential(
        base: HttpUrl,
        credential: Credential,
        ticket: SignInTicket,
        deviceId: String? = null,
        method: SignInMethod,
    ): Boolean {
        val adopted = adoptMutex.withLock { adoptIfCurrent(base, credential, ticket, method) }
        if (!adopted) revokeSuperseded(base, credential, deviceId)
        return adopted
    }

    /** One try of a take-back of a store write: true = it ran (whatever it answered), false = it threw. */
    private suspend fun takeBack(back: suspend () -> Boolean): Boolean = try {
        back()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    /** [adoptCredential]'s body, under [adoptMutex]. */
    private suspend fun adoptIfCurrent(base: HttpUrl, credential: Credential, ticket: SignInTicket, method: SignInMethod): Boolean {
        // ta-coik.1 r3: claimed under the lock, before anything is written: any other sign-in that began
        // at [generation] is late from here on, and a sign-out from here on moves the generation again.
        var wipeAtClaim = 0L
        val claimed = synchronized(lock) {
            if (signInGeneration != ticket.generation) return false
            // ta-coik.1 r4: a newer sign-in to another server is still running: it decides.
            if (overtakenLocked(ticket)) return false
            // ta-uchk L3: the stop() count as of the claim: a stop() after it wiped the store this
            // attempt reads its "previous server" from, so a take-back must not put that server back.
            wipeAtClaim = pendingWipe
            ++signInGeneration
        }
        // ta-jt9 L-A2: the boot purge decides on the store as the boot found it, so no sign-in
        // may write the store (or bind the mirror) before it has decided and wiped.
        if (!awaitBootPurge()) {
            // It failed or is overdue, and this sign-in is about to change the store it decides
            // on: a late decision could then keep the previous sign-in's copy for the next boot.
            // So that copy is shredded now (the mirror is off for this process), off this
            // thread but BEFORE setServer (ta-jt9 L-2): a death right after the new credential
            // is sealed must not find the old copy readable, with a boot that reads Present.
            // Bounded: the key file goes first, so a shred stuck in the Keystore is unreadable.
            unbindMirrorForWipe()?.let { m ->
                val shred = scope.async(Dispatchers.IO) { runCatching { m.wipe() } }
                withTimeoutOrNull(mirrorBindTimeoutMs) { shred.await() }
            }
        }
        // ta-jt9 L-1: a sign-out's store clear still in flight would land after setServer and
        // delete this sign-in's credential. Bounded: a clear that never lands leaves it as before.
        withTimeoutOrNull(signOutClearWaitMs) { signOutClearsInFlight.first { it == 0 } }
        // Read BEFORE the URL moves: the server that unsent input filed before
        // the store was bound (a fresh process) was written for.
        // ta-coik.1 r4 (ta-5csf I2): whether it read, so a take-back below restores it only when known.
        var configuredBeforeRead = false
        val configuredBefore = try {
            settings.baseUrl.first().also { configuredBeforeRead = true }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        val stored = try {
            settings.setServer(base.toString().trimEnd('/'), credential)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // The store could not be written: this sign-in lives in memory for
            // this process only. The store deletes the old credential before it
            // moves the URL, so disk never pairs the new URL with the old one.
            false
        }
        var previous: WebSocket? = null
        var previousWasOpen = false
        var switch: OriginSwitch? = null
        var tookBack: WebSocket? = null
        var undone = false
        val signedOutMeanwhile = synchronized(lock) {
            // ta-coik.1 r3: a sign-out (logout(), stop()) while the store was written: the user's
            // sign-out stands. Nothing goes into memory; the store write is taken back below.
            if (signInGeneration != claimed) {
                // ta-uchk L1: the credential this attempt wrote is the one the user's sign-out forgot.
                // Recorded as forgotten at once (a start() never adopts it from the store, however it
                // read, even when the take-back below fails) and the epoch moved (a start() already
                // reading its snapshot adopts nothing). A start() that got in between the sign-out and
                // this point may have loaded it into memory from the store: that is undone here, the
                // socket it opened included.
                forgottenCredential = credential
                signOutEpoch++
                if (credentialValue == credential) {
                    credentialValue = null
                    if (serverOrigin(baseUrlValue?.toString().orEmpty()) == serverOrigin(base.toString())) baseUrlValue = null
                    adoptedFromStore = null
                    stopped = true
                    cancelTimersLocked()
                    endConnectAttemptsLocked()
                    tookBack = detachSocketLocked()
                    undone = true
                    connectionState.value = ConnectionState.Disconnected
                }
                return@synchronized true
            }
            // Whatever socket is still bound belongs to the PREVIOUS sign-in
            // (possibly another server): let it go now, or connectNow() would
            // keep using it and a node-add would hand a peer bearer to the old
            // server. Its listener is retired, so none of its late frames land.
            previousWasOpen = socketOpen
            previous = detachSocketLocked()
            cancelTimersLocked()
            // An auth probe of the previous sign-in may still be in flight: it
            // is now stale (does nothing when it returns) and no longer owns
            // the connect slot, so this sign-in connects at once.
            endConnectAttemptsLocked()
            baseUrlValue = base
            credentialValue = credential
            // ta-jt9 round 3: the store holds the new credential now, so the forgotten one is
            // not kept in memory for the life of the process (nor matched later).
            if (stored) forgottenCredential = null
            stopped = false
            // A fresh login is a user action: it also clears a version halt.
            versionHalt = null
            backoff.reset()
            // Same origin (a re-login): nothing changes. Another origin: the
            // unsent input and every per-server state of the previous one are
            // set aside / cleared HERE, in the same critical section that
            // moves the URL, so no connection to the new server can see them.
            switch = followServerLocked(fallbackOwner = serverOrigin(configuredBefore), adoptUnbound = false)
            // ta-coik.17 r3 (security F3): a sign-in drops the providers queue and write in flight
            // here, in the section that moves the URL, not later with the sign-in views.
            sidebarSync.providersOutbox.reset()
            false
        }
        if (signedOutMeanwhile) {
            // Only this credential is taken back (compare-and-clear): never a newer one. ta-coik.1 r4
            // (ta-5csf I2): with it the URL it moved, back to the one stored before (when that read).
            tookBack?.cancel()
            if (undone) {
                // ta-uchk L1: the early start() had put the credential in memory: nothing of it shows.
                clearSignInViews()
                if (synchronized(lock) { credentialValue == null }) enterAuthRequired()
            }
            if (stored) {
                // ta-uchk L3: a stop() since the claim wiped the store, the URL it held included: there is
                // no previous server to put back, only the credential (and the URL it wrote) to drop.
                val wiped = synchronized(lock) { pendingWipe != wipeAtClaim }
                val back: suspend () -> Boolean = {
                    if (configuredBeforeRead || wiped) settings.revertServerIf(credential, if (wiped) null else configuredBefore)
                    else settings.clearCredentialIf(credential)
                }
                // ta-uchk L4: a failed take-back is tried once more; failing again, the credential stays
                // recorded as forgotten for the life of this process (a start() never adopts it).
                if (!takeBack(back) && !takeBack(back)) synchronized(lock) { forgottenCredential = credential }
            }
            // ta-uchk L1: after the take-back (the wipe asks the store whether a credential is still kept).
            if (undone) wipeMirror()
            return false
        }
        if (switch != null) raceHook?.invoke(RacePoint.ServerMoved, null)
        if (previousWasOpen) previous?.close(1000, "signed in again") else previous?.cancel()
        signedOutReasonState.value = null
        signedOutPairedState.value = false
        signInMethodState.value = method
        // A new sign-in (possibly to another server): its hello brings its own list.
        clearSignInViews()
        switch?.let(::completeOriginSwitch)
        // T13.1 L1 test seam: the server just switched and the mirror is not re-bound yet.
        if (switch != null) raceHook?.invoke(RacePoint.OriginSwitched, null)
        // The new origin's own unsent input, before the connection comes up.
        bindPendingToCurrentServer()
        start()
        raceHook?.invoke(RacePoint.SignInStarted, null)
        // Connect if start() has not got there yet, but never probe: the lock
        // above let every earlier socket go, so an open one is this sign-in's
        // own, possibly still before its ready, and a ping would go out ahead
        // of the hello (ta-cdh).
        reconnectIfIdle(probeOpen = false)
        return true
    }

    /**
     * ta-coik.1 r3: a sign-in that was not adopted ([adoptCredential]) was still minted on the server:
     * revoke it there, as a sign-out would, so it neither signs anyone in nor lives on unheld (ta-jt9
     * I-3). A cookie: `POST /api/auth/logout` with that cookie (and the console Origin). A device token:
     * `DELETE /api/devices/<id>` with that token (owner-grade since tether ta-drm), when the claim named
     * its device. Only to the server that minted it; best effort, bounded by [LOGOUT_CALL_TIMEOUT_MS].
     */
    private suspend fun revokeSuperseded(base: HttpUrl, credential: Credential, deviceId: String?) {
        if (blockedBeforeConnect(base)) return
        val request = when (credential) {
            is Credential.Cookie -> Request.Builder()
                .url(base.resolve("/api/auth/logout")!!)
                .post(ByteArray(0).toRequestBody("application/json".toMediaType()))
            is Credential.DeviceToken -> {
                // ta-uchk L2: a claim answer without a usable device id is not the end of it: the server
                // marks the device of the calling token (`current`) in its device list, so the id is asked
                // there, with this token. Still none: logged, and nothing more can be revoked from here.
                val id = deviceId?.takeIf { SUPERSEDED_DEVICE_ID.matches(it) } ?: currentDeviceId(base, credential)
                if (id == null) {
                    trace.mark("revoke-no-device-id")
                    return
                }
                Request.Builder()
                    .url(base.newBuilder().encodedPath("/").query(null).fragment(null).addPathSegment("api").addPathSegment("devices").addPathSegment(id).build())
                    .delete()
            }
        }.authorize(credential, base).build()
        // ta-uchk L2: done only on a 2xx; a failed call (any other status, or no answer) is tried once more.
        for (attempt in 0..1) {
            if (attempt > 0) delay(revokeRetryMs)
            val done = withContext(Dispatchers.IO) {
                try {
                    authHttp.newBuilder()
                        .callTimeout(LOGOUT_CALL_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                        .build()
                        .newCall(request)
                        .execute()
                        .use { it.isSuccessful }
                } catch (_: IOException) {
                    false
                }
            }
            if (done) return
        }
        trace.mark("revoke-failed")
    }

    /** ta-uchk L2: the id of the device [credential] (a device token) belongs to, from `GET /api/devices` (`current`); null if unknown. */
    private suspend fun currentDeviceId(base: HttpUrl, credential: Credential): String? = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(base.newBuilder().encodedPath("/").query(null).fragment(null).addPathSegment("api").addPathSegment("devices").build())
                .get()
                .authorize(credential, base)
                .build()
            authHttp.newBuilder().callTimeout(LOGOUT_CALL_TIMEOUT_MS, TimeUnit.MILLISECONDS).build().newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                (parseJsonObject(response)?.get("devices") as? kotlinx.serialization.json.JsonArray)
                    ?.mapNotNull { it as? JsonObject }
                    ?.firstOrNull { (it["current"] as? JsonPrimitive)?.content == "true" }
                    ?.let { it.stringField("id") }
                    ?.takeIf { SUPERSEDED_DEVICE_ID.matches(it) }
            }
        } catch (_: IOException) {
            null
        }
    }

    /** The canonical origin of the server in force. Caller holds [lock]. */
    private fun currentOriginLocked(): String? = baseUrlValue?.let { serverOrigin(it.toString()) }

    /** A store set aside for [SetAsideStore]'s origin; [cleared] are its tombstones. */
    private class SetAsideStore(val store: PendingStore, val cleared: List<String>, val parked: List<PendingInput.ParkedRecord>)

    /**
     * What an origin switch leaves to do outside the lock: persist [write] (the
     * set-aside store, into its own origin's slot) and tell the user.
     */
    private class OriginSwitch(val write: SetAsideWrite?, val discarded: Int, val target: String)

    private class SetAsideWrite(
        val origin: String,
        val version: Long,
        val wipe: Long,
        val store: PendingStore,
        val cleared: List<String>,
        // The store was not merged with its origin's slot yet: merge on write.
        val mergeWithDisk: Boolean,
        val parked: List<PendingInput.ParkedRecord>,
    )

    /**
     * Make the pending store and the per-server state belong to the server in
     * force. Caller holds [lock]; returns the follow-up for
     * [completeOriginSwitch], or null when nothing changed.
     *
     * - Same origin: nothing changes (T1.3 unchanged: a re-login keeps it all).
     * - Unbound store ([pendingOrigin] null): it belongs to [fallbackOwner], the
     *   server configured when it was filed. With none known, [adoptUnbound]
     *   decides: start() binds a fresh process to its configured server
     *   (T1.3's cold-start merge); a sign-in DISCARDS it (with a notice)
     *   instead of guessing: it was never proven to be the new server's.
     * - Another origin: the store is set aside under its owner (never
     *   replayed here), and subscriptions, cursors, reconciled sessions,
     *   tombstones and attached sessions are cleared. [pendingLoaded] drops,
     *   so nothing drains until the new origin's slot is merged in.
     */
    private fun followServerLocked(fallbackOwner: String?, adoptUnbound: Boolean): OriginSwitch? {
        val target = currentOriginLocked() ?: return null
        val owner = pendingOrigin ?: fallbackOwner
        if (owner == target || (owner == null && adoptUnbound)) {
            pendingOrigin = target
            return null
        }
        val store = PendingInput.resetInFlight(pendingStore)
        val cleared = clearedKeys.toList()
        var write: SetAsideWrite? = null
        var discarded = 0
        if (owner != null) {
            if (pendingLoaded || store.records.isNotEmpty() || parked.isNotEmpty()) {
                val prior = setAside[owner]
                val keptCleared = ((prior?.cleared ?: emptyList()) + cleared).distinct().takeLast(PendingInput.MAX_TOMBSTONES)
                val kept = if (prior == null) store else PendingInput.mergeStores(store, prior.store, keptCleared)
                val keptParked = (prior?.parked.orEmpty() + parked.values).associateBy { it.record.key }.values.toList()
                setAside[owner] = SetAsideStore(kept, keptCleared, keptParked)
                pendingVersion++
                write = SetAsideWrite(owner, pendingVersion, pendingWipe, kept, keptCleared, mergeWithDisk = !pendingLoaded, parked = keptParked)
            }
        } else {
            discarded = store.records.size
        }
        pendingStore = PendingInput.emptyStore()
        clearedKeys = LinkedHashSet()
        pendingLoaded = false
        pendingOrigin = target
        // ta-coik.19: another server's failed sends must never show (the web's live for one server),
        // nor any computed for it that is still on its way to [recordFailed] (r2).
        clearFailedSendsLocked()
        clearServerStateLocked()
        // The mirror is still bound to the origin just left: nothing may hydrate from it or
        // write to it until the new origin's bind (bindMirrorToCurrentServer) (L1).
        mirrorOrigin = null
        mirrorGeneration++
        return OriginSwitch(write, discarded, target)
    }

    /** Everything that is per server and not the pending store. Caller holds [lock]. */
    private fun clearServerStateLocked() {
        subscribed.clear()
        retention.clear()
        cursorsWithoutTree.clear()
        // ta-2vm7: the projections and their adapters (each pins its last tree) go with the server's
        // state: a sign-out must free what a signed-in session held, not leave it until the next switch.
        sessionStore.clearViews()
        tracker.clear()
        reconciledSessions.clear()
        attachedThisEpoch.clear()
        publishAttachedLocked()
        clearLiveLocked()
        verifiedAtState.value = emptyMap()
        decidedState.value = emptySet()
        unconfirmedState.value = emptySet()
        consentOriginState.value = null
        clearMirrorStateLocked()
    }

    /** T6.3: [sessionId] is (or is no longer) confirmed on the current socket. Caller holds [lock]. */
    private fun setLiveLocked(sessionId: String, live: Boolean) {
        val changed = if (live) liveThisEpoch.add(sessionId) else liveThisEpoch.remove(sessionId)
        if (!changed) return
        // T13.2: confirmed now, or current until now (it stops being live here).
        verifiedAtState.value = verifiedAtState.value + (sessionId to clock())
        liveSessionsState.value = liveThisEpoch.toSet()
    }

    /** T6.3: nothing is live (the socket, its epoch or the server went). Caller holds [lock]. */
    private fun clearLiveLocked() {
        // T7.2: a provider-control snapshot names one engine read on one socket; an action is never
        // bound to a snapshot from a socket that went.
        if (codexControlsState.value.isNotEmpty()) codexControlsState.value = emptyMap()
        if (opencodeControlsState.value.isNotEmpty()) opencodeControlsState.value = emptyMap()
        if (liveThisEpoch.isEmpty()) return
        // T13.2: a live copy was current as of the last frame the socket delivered (every event
        // before it arrived, in order), not as of whenever the drop was noticed.
        val until = lastInboundAt.takeIf { it > 0 }?.coerceAtMost(clock()) ?: clock()
        verifiedAtState.value = verifiedAtState.value + liveThisEpoch.associateWith { until }
        liveThisEpoch.clear()
        liveSessionsState.value = emptySet()
    }

    /** The in-memory T13.1 hydration state: per server, like the cursors. Caller holds [lock]. */
    private fun clearMirrorStateLocked() {
        seededFromMirror.clear()
        lastOpenedAt.clear()
        sessionStore.clearMirrorState()
        savedCopiesState.value = emptyMap()
    }

    /** T13.2: [sessionId]'s saved copy is gone (dropped, corrupt, or unreadable). Caller holds [lock]. */
    private fun forgetSavedCopyLocked(sessionId: String) {
        if (savedCopiesState.value.containsKey(sessionId)) savedCopiesState.value = savedCopiesState.value - sessionId
    }

    /** The published per-server views: another server's sessions must never show. */
    private fun clearServerViews() {
        sessionsState.value = emptyList()
        synchronized(lock) { listedSessionIds.clear() }
        providersState.value = emptyList()
        // ta-895: the catalog, its stamp and its liveness go together, under the lock.
        synchronized(lock) {
            providerCatalogState.value = emptyList()
            catalogEpoch = -1L
            catalogOrigin = null
            providerCatalogLiveState.value = false
        }
        accountUsageFramesState.value = emptyMap()
        workspaceRootState.value = null
        hiddenAgentSessionCountState.value = null
        synchronized(lock) { sessionStore.clearViews() }
        historiesState.value = emptyList()
        directoriesState.value = null
        // T8.2: another server's folder navigation and workspace intent do not carry over.
        synchronized(lock) {
            clearBrowseLocked()
            workspaceIntent = null
            discoverWatch = emptyList()
            discoverLastSeen = emptyMap()
            publishWorkspaceSelectLocked()
        }
        sessionControlsState.value = emptyMap()
        gitFileDiffsState.value = emptyMap()
        worktreeDiffsState.value = emptyMap()
        worktreeScriptsState.value = emptyMap()
        changeRequestsState.value = emptyMap()
        worktreeLogsState.value = emptyMap()
        failedInterruptsState.value = emptyMap()
        synchronized(lock) { steerSessions.clear() }
        queueSteerStatesFlow.value = emptyMap()
        requestedGitFileDiffs.clear()
        sidebarSync.clear()
        createdState.value = null
        createErrorsState.value = null
        synchronized(lock) { createRepliesByRequest.clear() }
        searchSync.clear()
        scheduledSync.clear()
        // T15.1: another server's overview must never show, and its subscription does not carry over.
        synchronized(lock) { overviewSync.clear() }
    }

    /** The outside-the-lock half of an origin switch: views, the set-aside write, the notice. */
    private fun completeOriginSwitch(switch: OriginSwitch) {
        clearServerViews()
        // A2 (R4): background uploads for the server just left are cancelled (a set-aside record's photos with them:
        // it is kept as text and, if its server is signed in to again, said to have failed to upload).
        attachmentUploads?.cancelOtherOrigins(switch.target)
        switch.write?.let { write ->
            persistSetAside(write)
            val count = write.store.records.size
            if (count > 0) {
                emitError(setAsideNotice(count, displayHost(write.origin, versus = switch.target)))
            }
        }
        if (switch.discarded > 0) {
            emitError(unknownServerDiscardedNotice(switch.discarded))
        }
    }


    /**
     * Merge the persisted slot of the current origin into the pending store
     * (once per binding): what this process holds wins, then a store set aside
     * earlier in this process (exact), then the disk copy (restored records
     * count as possibly transmitted, T1.3). A no-op when already loaded, when
     * no server is configured, or when the server changed while reading (the
     * newer binding loads its own). Checks the unattributed 0.6.0 slot once.
     */
    private suspend fun bindPendingToCurrentServer() {
        bindMirrorToCurrentServer()
        val (target, checkUnattributed) = synchronized(lock) {
            val check = !unattributedChecked
            unattributedChecked = true
            val current = currentOriginLocked()
            (if (current == null || pendingLoaded || pendingOrigin != current) null else current) to check
        }
        // Checked once per binding until it is gone, with or without a server
        // configured: it can never be sent, so the user is told once (with the
        // first text, to retype it) and only THEN is it deleted. A payload that
        // cannot be fully read is kept (inert), never deleted unseen.
        if (checkUnattributed && !settleUnattributed()) {
            synchronized(lock) { unattributedChecked = false }
        }
        pruneExpiredSlots()
        val origin = target ?: return
        // A stop() whose disk wipe has not landed yet: what is there is dead.
        val raw = if (synchronized(lock) { wipeLanded != pendingWipe }) null else readQuietly { settings.readPendingInput(origin) }
        // W129: a key whose text is already in a draft (the process ended before the record was dropped) is never sent again.
        val stored = try {
            refusedDrafts?.refusedKeys(origin).orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptySet()
        }
        var photoLost = GivenUp.NONE
        var parkedLost = GivenUp.NONE
        var parkedKept = GivenUp.NONE
        val expired = synchronized(lock) {
            if (pendingLoaded || pendingOrigin != origin || currentOriginLocked() != origin) return
            val restore = restorePendingLocked(raw, setAside.remove(origin), stored)
            photoLost = givenUpLocked(restore.lost)
            val (lost, whole) = restore.parked.partition { it.lost }
            parkedLost = givenUpLocked(lost.map { it.record })
            parkedKept = givenUpLocked(whole.map { it.record })
            givenUpLocked(restore.expired)
        }
        if (expired.records.isNotEmpty()) emitError(undeliveredMessage(expired.records))
        // A1: a record whose spooled photos are gone keeps its words as a failed bubble (never sent without them).
        recordFailed(photoLost, FailedSendReason.PhotoLost)
        // ta-coik.19: as the web's first sweep would (use-tether.ts 90fbb9f :1300-1304), failed bubbles.
        recordFailed(expired)
        recordFailed(parkedLost, FailedSendReason.PhotoLost)
        recordFailed(parkedKept)
        persistPending()
        parkArchivedPending()
        attachPendingSessionsThenDrain()
    }

    /**
     * The unattributed 0.6.0 slot: told, then deleted. True = settled (gone,
     * absent, or unreadable and kept for good); false = retry at the next
     * binding (nobody observed the notice yet, or the store failed).
     */
    private suspend fun settleUnattributed(): Boolean {
        val raw = try {
            settings.readUnattributedPendingInput()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return false
        } ?: return true
        val count = PendingInput.persistedRecordCount(raw) ?: return true
        val records = PendingInput.fromPersisted(raw).records
        if (records.size != count) return true
        if (records.isNotEmpty() && !deliverNotice(unattributedMessage(records))) return false
        return try {
            settings.removeUnattributedPendingInput()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false // shown again by the next binding: a repeat, never a loss
        }
    }

    /**
     * A one-time notice whose data is deleted right after: emitted only when
     * someone observes [errors] (the flow has no replay, so an emission with no
     * collector is lost). False = not delivered: keep the data and try again
     * later, e.g. on a start with the UI up rather than a headless one. The
     * ViewModel subscribes before it starts the client, so on an app start this
     * delivers at once.
     */
    private fun deliverNotice(message: String): Boolean {
        if (errorsFlow.subscriptionCount.value == 0) return false
        return errorsFlow.tryEmit(message)
    }

    private fun unattributedMessage(records: List<PendingRecord>): String {
        val first = records.first().text
        val preview = if (first.length > 120) first.take(120) + "…" else first
        return unattributedNotice(records.size, preview)
    }

    /**
     * Slots are never wiped by logout; this is what bounds them. A slot of any
     * origin other than the bound one (and with no store set aside in this
     * process) whose records have ALL expired by the T1.3 rules, or that holds
     * none, is deleted, with the undelivered notice for what it held. Only a
     * slot that was READ and fully UNDERSTOOD is ever deleted: a read error, a
     * payload of an unknown shape or version, or records dropped as malformed
     * keep it. A slot with records is deleted only once its notice was
     * delivered ([deliverNotice]). Runs on every binding (start / sign-in),
     * serialized with the pending writes.
     */
    private fun pruneExpiredSlots() {
        scope.launch {
            persistMutex.withLock {
                val origins = try {
                    settings.pendingInputOrigins()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    return@withLock
                }
                for (origin in origins) {
                    if (synchronized(lock) { pruneSkippedLocked(origin) }) continue
                    val raw = try {
                        settings.readPendingInput(origin)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        continue // unreadable: kept
                    } ?: continue
                    val count = PendingInput.persistedRecordCount(raw) ?: continue // not understood: kept
                    val store = PendingInput.fromPersisted(raw)
                    if (store.records.size != count) continue // malformed records: kept
                    val expiry = PendingInput.expireRecords(store, clock())
                    if (expiry.store.records.isNotEmpty() || PendingInput.hasParked(raw)) continue
                    if (synchronized(lock) { pruneSkippedLocked(origin) }) continue
                    if (expiry.unsent.isNotEmpty()) {
                        val n = expiry.unsent.size
                        val first = expiry.unsent.first().text
                        val preview = if (first.length > 120) first.take(120) + "…" else first
                        val delivered = deliverNotice(expiredNotice(n, displayHost(origin), preview))
                        if (!delivered) continue // kept until someone can be told
                    }
                    try {
                        settings.removePendingInput(origin)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        continue // told again next time: a repeat, never a loss
                    }
                }
                sweepSpool() // startup sweep: files no record references, and the pruned slots' files
            }
        }
    }

    /** The bound origin, a store set aside in memory, or a wipe in progress: not pruned. Caller holds [lock]. */
    private fun pruneSkippedLocked(origin: String): Boolean =
        origin == pendingOrigin || origin in setAside || wipeLanded != pendingWipe

    /** An unreadable store is "nothing there", never a failed start or sign-in. */
    private suspend fun readQuietly(read: suspend () -> String?): String? = try {
        read()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /**
     * T13.1: bind the mirror to the origin in force (once per origin; a new origin's bind
     * deletes the previous origin's DB). Runs before the first connect of a binding, so the
     * mirror is open before any frame of that origin arrives.
     */
    private suspend fun bindMirrorToCurrentServer() {
        if (mirrorLink == null || !awaitBootPurge()) return
        val link = mirrorLink ?: return
        var generation = 0L
        val origin = synchronized(lock) {
            val current = currentOriginLocked() ?: return
            // No credential (signed out, revoked, or a cold start after either): the saved copy
            // of the last sign-in must not be shown or kept. Purge instead of binding (M1).
            if (credentialValue == null) null else {
                if (current == mirrorOrigin) return
                mirrorOrigin = current
                generation = ++mirrorGeneration
                current
            }
        }
        if (origin == null) {
            wipeMirror()
            return
        }
        // Bounded (M2): a writer that is stuck or dead must never hang a start or a sign-in.
        val index = withTimeoutOrNull(mirrorBindTimeoutMs) { link.mirror.bind(origin) }
        if (index == null) {
            // Unavailable (Keystore) or no answer in time: no mirror for this process. Unless a
            // wipe or a switch already superseded this bind (ta-hra L-2): its null says nothing
            // about the binding in force now.
            synchronized(lock) {
                if (mirrorGeneration != generation) return
                if (mirrorOrigin == origin) mirrorOrigin = null
                mirrorGeneration++
            }
            mirrorLink = null
            return
        }
        applyMirrorIndex(origin, generation, index)
    }

    /**
     * Cold start (§2.4): publish the mirrored session list at once (a live `ready` replaces
     * it) and seed [tracker] with the persisted cursors, so the ready re-attach asks for a delta
     * and a mirror at head gets the stateless reply. Projections are hydrated lazily
     * ([requestHydration]).
     */
    private fun applyMirrorIndex(origin: String, generation: Long, index: MirrorIndex) {
        val sessions = index.sessions.filter { !it.goneFromServer }.mapNotNull { MirrorLink.decodeSession(it.json) }
        synchronized(lock) {
            // Only into the binding that asked (ta-hra L-2): a late pre-wipe bind never publishes
            // the old sign-in's list or cursors into a new binding of the same origin.
            if (mirrorOrigin != origin || currentOriginLocked() != origin || mirrorGeneration != generation) return
            // A row the server no longer has is not re-attached (the server refuses it: a toast).
            val gone = index.sessions.filter { it.goneFromServer }.mapTo(HashSet()) { it.sessionId }
            for ((sessionId, cursor) in index.cursors) {
                if (sessionId in gone) continue
                if (tracker.cursorFor(sessionId) != null) continue
                tracker.seed(sessionId, cursor)
                seededFromMirror.add(sessionId)
            }
            for (stored in index.sessions) stored.lastOpenedAt?.let { lastOpenedAt.putIfAbsent(stored.sessionId, it) }
            // T13.2: what offline reading can show before any hydration (§4.1 Saved vs NotDownloaded).
            if (index.saved.isNotEmpty()) savedCopiesState.value = index.saved + savedCopiesState.value
            if (sessionsState.value.isEmpty() && sessions.isNotEmpty()) {
                sessionsState.value = sessions.sortedByDescending { it.updatedAt }
                sessions.mapTo(listedSessionIds) { it.id }
            }
        }
    }

    /**
     * §3.1 rule 1a: the afterSeq of an attach. Null (a FULL attach) while [sessionId] holds a
     * pending record with tries > 0: only a snapshot WITH state may authorise its redelivery
     * (reconcile, then reconciledSessions), and a cursor at head would get a stateless reply
     * and strand it until it expires. Records with only tries == 0 keep the cursor. Caller
     * holds [lock].
     */
    private fun afterSeqForLocked(sessionId: String): Long? {
        if (pendingStore.records.any { it.sessionId == sessionId && it.tries > 0 }) return null
        return tracker.cursorFor(sessionId)
    }

    /**
     * Lazy hydration (§2.4): [sessionId]'s mirrored base + details + tail, folded and
     * published, when it has no projection yet. The mirror read is enqueued in the same
     * critical section that starts buffering the session's live events, so nothing is folded
     * twice or lost. A no-op without a mirror, or once tried in this binding.
     */
    private fun requestHydration(sessionId: String) {
        val link = mirrorLink ?: return
        val generation: Long
        val (origin, read) = synchronized(lock) {
            val origin = mirrorOrigin ?: return
            // The mirror is bound to the server in force, not one a sign-in just left (L1).
            if (origin != currentOriginLocked()) return
            // ta-2vm7: only a session kept in memory reads its saved copy (a cold start loads none).
            if (!retention.isRetained(sessionId)) return
            if (!sessionStore.beginHydration(sessionId)) return
            generation = mirrorGeneration
            origin to link.mirror.hydrateAsync(origin, sessionId)
        }
        scope.launch {
            // Bounded: a writer that is stuck (not dead) must not leave the session blank. A read
            // that does not land in time is treated as "no saved copy" (then recovered below).
            val result = withTimeoutOrNull(mirrorHydrateTimeoutMs) { read.await() } ?: Hydration.None
            val built = (result as? Hydration.Loaded)?.session?.let { session ->
                try {
                    session to MirrorLink.rebuild(session)
                } catch (_: RuntimeException) {
                    null // the reducer is the arbiter (§10 C5): drop it, full attach
                }
            }
            completeHydration(origin, generation, sessionId, result, built?.first, built?.second)
        }
    }

    private fun completeHydration(
        origin: String,
        generation: Long,
        sessionId: String,
        result: Hydration,
        session: com.tether.app.mirror.HydratedSession?,
        rebuilt: JsObj?,
    ) {
        var fullAttachOn: WebSocket? = null
        synchronized(lock) {
            // A sign-out, re-bind or origin switch since: this read belongs to a binding that is
            // gone, even if the same origin is bound again (L1). Nothing of it is used; but a
            // session left with a cursor, no tree and no read in flight would stay blank, so it
            // gets a full attach (defensive: wipe and switch forget restored cursors already).
            if (mirrorOrigin != origin || currentOriginLocked() != origin || mirrorGeneration != generation) {
                if (!sessionStore.has(sessionId) && !sessionStore.isHydrating(sessionId) && tracker.cursorFor(sessionId) != null) {
                    tracker.forget(sessionId)
                    seededFromMirror.remove(sessionId)
                    setLiveLocked(sessionId, false)
                    if (sessionId in attachedThisEpoch && socketOpen && handshakeDone) fullAttachOn = socket
                }
                return@synchronized
            }
            when (val outcome = sessionStore.completeHydration(sessionId, session, rebuilt)) {
                // A snapshot with state won, or a projection exists already.
                SessionStore.HydrationOutcome.Cancelled -> return
                SessionStore.HydrationOutcome.Failed -> {
                    // T13.2: whatever the index said, there is no copy this process can show.
                    forgetSavedCopyLocked(sessionId)
                    // No saved copy and no cursor: nothing to recover (the attach is a full one).
                    // A cursor with no tree, though (restored from the mirror, possibly confirmed by
                    // a stateless reply, and the read came back empty: a dead or stuck writer), would
                    // leave the session blank for the whole process: recover it like a corrupt copy.
                    // Keyed on the cursor, not seededFromMirror: a stateless reply removes the
                    // session from that set before the read lands.
                    if (result is Hydration.None && tracker.cursorFor(sessionId) == null) return
                    // Unreadable or unfoldable (Corrupt, or a fold throw): the saved copy goes, and
                    // the restored cursor with it, so the attach is a FULL one.
                    mirrorLink?.drop(origin, sessionId)
                    tracker.forget(sessionId)
                    seededFromMirror.remove(sessionId)
                    sessionStore.forgetMirrored(sessionId)
                    forgetSavedCopyLocked(sessionId)
                    setLiveLocked(sessionId, false)
                    if (sessionId in attachedThisEpoch && socketOpen && handshakeDone && socketOrigin == origin) fullAttachOn = socket
                }
                is SessionStore.HydrationOutcome.Ready -> {
                    // T13.2: the copy's own verification time, unless the index already said.
                    if (!savedCopiesState.value.containsKey(sessionId)) savedCopiesState.value = savedCopiesState.value + (sessionId to session?.lastVerifiedAt)
                    sessionStore.setTrimmedBefore(sessionId, session?.trimmedBefore)
                    sessionStore.publish(sessionId, outcome.tree, sessionStore.adapt(sessionId, outcome.tree))
                }
            }
        }
        fullAttachOn?.let { sendFrameOn(it, ClientMessage.Attach(sessionId, null)) }
    }

    /**
     * T13.1 (SYNC_DESIGN §8.3): logout / revocation. The mirror DB and its data key (and the
     * Keystore key wrapping it) are destroyed: a signed-out or revoked device keeps no
     * transcripts. Unsent input is not in the mirror and is untouched.
     */
    private fun wipeMirror() {
        // The keys are shredded on THIS thread before it returns; the writer deletes the files.
        unbindMirrorForWipe()?.wipe()
    }

    /**
     * ta-jt9 L-A: a boot with no stored credential purges the mirror, whether or not anything
     * calls [start]. The app starts the client only once it is configured (UiRoot), so the
     * purge in [bindMirrorToCurrentServer] never ran on a signed-out boot: a process that died
     * between logout's clearCredential and its shred (or lost the credential another way) kept
     * a readable mirror, and a later sign-in to the same server bound it and read the previous
     * sign-in's index. Once per process, on IO (the shred is a Keystore call).
     */
    private suspend fun purgeMirrorIfSignedOut() {
        // ta-jt9 L-A1: only a store that holds NO credential. A transient Keystore error reads
        // as "no credential" through [SettingsStore.credential] but keeps the sealed credential
        // for a retry: that user is still signed in, and their copy is kept. A read that throws
        // is undecided too (the caller then keeps the mirror off for this process).
        if (settings.storedCredentialState() != StoredCredentialState.Absent) return
        // Checked and unbound in ONE critical section: a credential adopted since (a sign-in, or
        // a start()) owns the mirror now, and its own bind decides.
        val mirror = synchronized(lock) { if (credentialValue != null) null else unbindMirrorForWipe() } ?: return
        mirror.wipe()
    }

    /**
     * ta-jt9 L-A2: no sign-in and no mirror bind before the boot purge has decided (and, if it
     * purged, wiped): otherwise a sign-in racing it binds, and reads, the copy it was about to
     * shred. Bounded like a bind (M2). Undecided in time, or not at all (an error), means no
     * mirror in this process, so nothing can read a copy nobody decided on. True = go ahead.
     *
     * The bound holds only for the wait here. A purge stuck inside the store's own mutex (a
     * Keystore hang while it loads the credential) also holds every other store call, the
     * sign-in's own setServer included, and nothing here can bound that (ta-jt9 I-2).
     */
    private suspend fun awaitBootPurge(): Boolean {
        val decided = withTimeoutOrNull(mirrorBindTimeoutMs) { bootPurge.await() } ?: false
        if (!decided) mirrorLink = null
        return decided
    }

    /** A sign-out's store clear has landed (or failed): see [signOutClearsInFlight]. */
    private fun signOutClearDone() {
        synchronized(lock) {
            signOutClearsInFlight.value--
            signOutEpoch++
        }
    }

    /** [wipeMirror]'s client half: unbind at once. Returns the mirror to wipe (null = none). */
    private fun unbindMirrorForWipe(): JournalMirror? {
        val mirror = mirrorForWipe ?: return null
        synchronized(lock) {
            mirrorOrigin = null
            mirrorGeneration++
            // Cursors restored from the wiped copy are not ours to delta-attach from any more.
            for (sessionId in seededFromMirror) tracker.forget(sessionId)
            clearMirrorStateLocked()
        }
        return mirror
    }

    /** The origin of [webSocket] when it is the current socket. Caller holds [lock]. */
    private fun mirrorOriginLocked(): String? = if (mirrorLink == null) null else socketOrigin

    /**
     * ta-dl4: a session the server listed or this client subscribed to (an open session is both);
     * the per-session inspector replies ([worktreeScripts], [changeRequests], [worktreeLogs]) keep only these, so a
     * flood of server-sent ids cannot grow them. Caller holds [lock].
     */
    private fun knownSessionLocked(sessionId: String): Boolean = sessionId in listedSessionIds || sessionId in subscribed

    /**
     * [mirrorOriginLocked], for a frame about [sessionId]: null unless the session is listed,
     * subscribed, holds pending input or was restored from the mirror (L3). Caller holds [lock].
     */
    private fun mirrorOriginForLocked(sessionId: String): String? {
        val origin = mirrorOriginLocked() ?: return null
        val known = sessionId in listedSessionIds || sessionId in subscribed || sessionId in seededFromMirror ||
            pendingStore.records.any { it.sessionId == sessionId }
        return if (known) origin else null
    }

    /**
     * After a late binding (the socket was already live): attach the sessions
     * with pending input that this epoch has not attached yet, then drain, all
     * on the socket that is live now and only if it is the store's origin.
     */
    private fun attachPendingSessionsThenDrain() {
        val ws: WebSocket
        val toAttach: List<Pair<String, Long?>>
        synchronized(lock) {
            if (!pendingLoaded || !socketOpen || !handshakeDone || pendingOrigin != socketOrigin) return
            ws = socket ?: return
            toAttach = pendingStore.records.map { it.sessionId }.distinct()
                .filter { attachedThisEpoch.add(it) }
                .map { it to afterSeqForLocked(it) }
            publishAttachedLocked()
        }
        for ((sessionId, afterSeq) in toAttach) {
            sendFrameOn(ws, ClientMessage.Attach(sessionId, afterSeq))
            requestHydration(sessionId)
        }
        drainPending()
    }

    /** What the client holds per session, counted: for tests and diagnostics only (ta-2vm7). */
    internal data class MemoryCensus(
        val trees: Int,
        val projections: Int,
        val adapters: Int,
        val cursors: Set<String>,
        val subscribed: Set<String>,
        val attached: Set<String>,
        val live: Set<String>,
    )

    internal fun memoryCensus(): MemoryCensus = synchronized(lock) {
        MemoryCensus(
            trees = sessionStore.trees.value.size,
            projections = sessionStore.projections.value.size,
            adapters = sessionStore.adapterCount(),
            cursors = tracker.attachedSessions(),
            subscribed = subscribed.toSet(),
            attached = attachedThisEpoch.toSet(),
            live = liveThisEpoch.toSet(),
        )
    }

    override fun trimMemory(level: Int) {
        // RUNNING_LOW (10) and every level above it (critical, UI hidden, background, moderate, complete):
        // keep the open session, let the rest go. RUNNING_MODERATE (5) asks for nothing yet.
        if (level < TRIM_MEMORY_RUNNING_LOW) return
        synchronized(lock) { releaseLocked(retention.trim()) }
    }

    /**
     * ta-2vm7: each of [sessionIds] leaves memory: its projection, typed twin and adapter, its cursor
     * (so the next attach asks for everything: a cursor at head would be answered with no state and
     * leave the reopened session blank), its subscription, its attach on this socket and its live
     * flag. Nothing is sent: the web never detaches either. Frames about the session that the sidebar,
     * overview and notifications read (they carry no tree) are not affected. Caller holds [lock].
     */
    private fun releaseLocked(sessionIds: List<String>) {
        if (sessionIds.isEmpty()) return
        for (id in sessionIds) {
            sessionStore.release(id)
            subscribed.remove(id)
            seededFromMirror.remove(id)
            if (holdsInputLocked(id)) {
                // Its input is still to be acknowledged: the cursor and the attach stay, so a live ack lands.
                cursorsWithoutTree.add(id)
            } else {
                tracker.forget(id)
                attachedThisEpoch.remove(id)
            }
            openedAt.remove(id)
            deferredAttach?.let { it.ids.remove(id); it.snapshotted.remove(id) }
            setLiveLocked(id, false)
        }
        publishAttachedLocked()
    }

    override fun start() {
        trace.begin("start")
        val startEpoch = synchronized(lock) {
            // Deliberately NOT clearing versionHalt: start() re-runs on every
            // activity (re)creation, which is not a decision to retry.
            stopped = false
            if (sweeperJob?.isActive != true) {
                sweeperJob = scope.launch { sweeperLoop() }
            }
            signOutEpoch
        }
        scope.launch {
            // ONE snapshot of (URL, credential): two separate reads could straddle
            // a server switch and pair URL A with credential B. Whichever
            // credential the install holds — a password cookie from a pre-pairing
            // version still resolves here, so upgrading never logs anyone out.
            val session = readSessionForStart()
            trace.mark("settings-read")
            if (session == null) {
                // ta-exi: the store did not read (after a short retry). Fail closed: nothing is
                // adopted from it, not the server either, and nothing is bound to it. Only a pair
                // already in memory (a sign-in in this process that no sign-out has undone) keeps
                // connecting; otherwise the login screen shows (no signed-out reason: no server
                // said anything). The next start() reads again.
                val connect = synchronized(lock) {
                    val signedIn = baseUrlValue != null && credentialValue != null
                    if (!signedIn) enterAuthRequired()
                    signedIn
                }
                if (connect) connectNow()
                return@launch
            }
            var bindHolder: Any? = null
            val switch = synchronized(lock) {
                val base = session.baseUrl?.toHttpUrlOrNull()
                if (signOutEpoch != startEpoch || signOutClearsInFlight.value > 0 ||
                    (session.credential != null && session.credential == forgottenCredential)
                ) {
                    // ta-jt9 L-B: signed out since this start() began, or (L-B1) the snapshot
                    // holds the credential a sign-out just forgot, read before the store's clear
                    // landed, whenever this start() began, or (L-1) a sign-out's clear is still in
                    // flight. Adopt nothing from it (not the server either, after a stop()), or
                    // the sign-out would be undone in memory.
                } else if (credentialValue == null && session.credential != null && base != null) {
                    // Adopted as a pair, never the credential under another URL.
                    baseUrlValue = base
                    credentialValue = session.credential
                    adoptedFromStore = session.credential
                } else if (baseUrlValue == null && base != null) {
                    baseUrlValue = base
                }
                settingsLoaded = true
                // ta-coik.36: held in the SAME critical section that adopts the pair, so no connect
                // (this one's, or a lifecycle signal's) can open a socket between the adoption and
                // the local bind below without seeing it.
                bindHolder = acquireLocalBindLocked()
                // The first start of a process binds the store (and whatever was
                // filed before it) to the configured server; a server that
                // changed under a bound store is an origin switch.
                followServerLocked(fallbackOwner = null, adoptUnbound = true)
            }
            // Kept ordering 1: an origin switch is completed (views cleared, the old origin's input
            // set aside) before anything of the new origin is bound or connected.
            // From here the hold is released in the finally, whatever happens.
            var connectedEarly = false
            try {
                switch?.let(::completeOriginSwitch)
                sessionLoadedState.value = true
                // ta-coik.36: the connect starts NOW, alongside the local bind below, instead of after
                // it (before: settings -> saved-copy bind -> pending read -> probe; now: settings ->
                // probe || saved-copy bind + pending read). Only a probe goes out here: the socket is
                // held at the gate ([awaitLocalBind]). A signed-out store has nothing to connect with
                // (and its bind is the purge): it keeps the old order.
                // Kept ordering 2: the socket is not opened (so no frame of the origin arrives, none
                // is written to the mirror, no cursor is asked for) before the mirror is bound to THIS
                // origin and its cursors are seeded, or the ready's attach would be a full one and its
                // frames would miss the saved copy.
                // Kept ordering 3: nothing is resent (drain / re-attach of pending input) before the
                // unsent input is restored: both run on a socket that only exists after the gate, and
                // bindPendingToCurrentServer() itself attaches and drains once restored.
                // Kept ordering 4: a credential the probe finds dead wipes the mirror
                // (handleCredentialRejected), even while the bind runs: its generation check (L-2)
                // keeps a late bind from publishing the dead sign-in's list, and the bind's own
                // credential check wipes it again.
                val canConnect = synchronized(lock) { baseUrlValue != null && credentialValue != null }
                // ta-rv0o 1k: only a connect that actually began counts. One that returned because the
                // client is halted (background-suspended, version-halted) did nothing: it is tried again
                // after the bind (and a halt that lifts meanwhile connects on its own signal: the
                // foreground signal and retryConnection() both call connectNow()).
                if (canConnect) connectedEarly = connectNow()
                // Restore before the first drain or write (an unreadable store is
                // "nothing to redeliver", never a failed start).
                bindPendingToCurrentServer()
                trace.mark("saved-copy-bound")
            } finally {
                synchronized(lock) { bindHolder?.let(::releaseLocalBindLocked) }
            }
            if (baseUrlValue == null || credentialValue == null) {
                enterAuthRequired()
            } else if (!connectedEarly) {
                connectNow()
            }
        }
    }

    /**
     * ta-coik.36: the socket waits here for [localBindsInFlight] to drain (see there). Every holder
     * releases in a finally and the binds inside are bounded (M2), except the unsent-input read, so
     * ta-rv0o 1l: the wait is bounded too. False = it timed out ([failClosedOnBindTimeout]).
     */
    private suspend fun awaitLocalBind(): Boolean {
        if (localBindsInFlight.value == 0) return true
        // The holders this wait is for: only these are let go on a timeout (a start() that began later is
        // not hung yet).
        val waitedFor = synchronized(lock) { localBindHolders.toList() }
        if (waitedFor.isEmpty()) return true
        val ended = withTimeoutOrNull(localBindTimeoutMs) { localBindsInFlight.first { it == 0 }; true } ?: false
        if (!ended) {
            // ta-huo3: whoever still holds the gate after the timeout is hung. Its hold ends here, or every
            // later connect (a fresh sign-in's) would wait out the timeout again behind it.
            synchronized(lock) { waitedFor.forEach(::releaseLocalBindLocked) }
        }
        return ended
    }

    override fun stop() {
        val ws = synchronized(lock) {
            stopped = true
            versionHalt = null
            cancelTimersLocked()
            backgroundTask?.cancel()
            backgroundTask = null
            sweeperJob?.cancel()
            sweeperJob = null
            baseUrlValue = null
            credentialValue?.let { forgottenCredential = it }
            credentialValue = null
            signOutEpoch++
            // ta-coik.1 r3: no sign-in begun before this sign-out is adopted after it.
            signInGeneration++
            signOutClearsInFlight.value++
            // A probe in flight is over: its verdict does nothing and it keeps no
            // slot. (A start() before the async settings.clear() lands does NOT
            // reload the forgotten credential, ta-jt9 L-B1: only a sign-in does.)
            endConnectAttemptsLocked()
            // The store's disk copy goes with settings.clear() below; the
            // memory goes too, set-aside stores included, so nothing of this
            // configuration can be replayed after a later sign-in.
            val dropped = pendingStore.records.size
            pendingStore = PendingInput.emptyStore()
            // ta-coik.19: and the failed bubbles, which carry this configuration's words.
            clearFailedSendsLocked()
            clearedKeys = LinkedHashSet()
            pendingLoaded = false
            pendingOrigin = null
            setAside.clear()
            pendingWipe++
            clearServerStateLocked()
            // ta-2ew r2 (security P4-2): no create answer outlives the sign-out, even if the store's
            // clear fails and the next sign-in to the same server is not seen as a switch.
            createRepliesByRequest.clear()
            detachSocketLocked() to dropped
        }.let { (socketGone, dropped) ->
            if (dropped > 0) {
                emitError(signOutDroppedNotice(dropped))
            }
            socketGone
        }
        // stop() is a deliberate end by the app, not a failure: a clean close, cut after the grace.
        ws?.closeLink(1000, "app stopped")
        // A2 (R4): a sign-out cancels every background upload and deletes the photos' spooled bytes.
        attachmentUploads?.cancelAll()
        clearSignInViews()
        wipeMirror()
        // PK-4: a sign-out ends the sign-in this process made.
        signInMethodState.value = null
        connectionState.value = ConnectionState.Disconnected
        // stop() is logout: drop the persisted base URL + credential so the UI's
        // `configured` flow flips false and the setup screen returns. A later
        // successful login()/pair() resets `stopped` and restarts the loop.
        // Serialized with the pending writes (it queues on the lock at once, so
        // no write queued after this call lands before it, and none queued
        // before it resurrects anything: they find the store unloaded).
        val wipe = synchronized(lock) { pendingWipe }
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                persistMutex.withLock {
                    // ta-8lg: never fatal (this runs on the app scope: an escape is a crash). The
                    // store retries its own delete and falls back to a tombstone; one more attempt
                    // here covers a store that threw before getting that far (as logoutNow() does),
                    // since a clear that never lands lets the next process sign back in. Only a
                    // clear that returned is a landed wipe: until then the disk slots stay dead.
                    if (clearSettingsQuietly() || clearSettingsQuietly()) {
                        synchronized(lock) { if (wipe > wipeLanded) wipeLanded = wipe }
                        sweepSpool()
                    }
                }
            } finally {
                // ta-jt9 L-B1 / L-1: a start() that began after the first bump may have read the
                // store before this clear; the epoch moves again once it has landed (or failed).
                signOutClearDone()
            }
        }
    }

    /**
     * start()'s snapshot, tried [SETTINGS_READ_ATTEMPTS] times [settingsReadRetryMs] apart (a
     * transient I/O error). Null = the store did not read: never a partial or guessed snapshot.
     */
    private suspend fun readSessionForStart(): Session? {
        repeat(SETTINGS_READ_ATTEMPTS) { attempt ->
            if (attempt > 0) delay(settingsReadRetryMs)
            try {
                return settings.session()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Tried again, then null.
            }
        }
        return null
    }

    /** stop()'s store clear: true = it landed. A failure is reported only by the result. */
    private suspend fun clearSettingsQuietly(): Boolean = try {
        settings.clear()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    /**
     * ta-hra M-1: once begun, a logout runs to the end even if its caller is cancelled (the UI
     * calls it from viewModelScope, which may be cleared mid-wipe): otherwise the saved
     * credential, the push unregister and the server revoke could be skipped and the next
     * start() would sign back in. Every step is bounded (the wipe never waits for the writer;
     * the hook and the revoke have [LOGOUT_CALL_TIMEOUT_MS]).
     */
    override suspend fun logout(): LogoutResult = withContext(NonCancellable) { logoutNow() }

    private suspend fun logoutNow(): LogoutResult {
        val base: HttpUrl?
        val credential: Credential?
        val ws: WebSocket?
        synchronized(lock) {
            stopped = true
            versionHalt = null
            cancelTimersLocked()
            backgroundTask?.cancel()
            backgroundTask = null
            base = baseUrlValue
            credential = credentialValue
            credentialValue = null
            signOutEpoch++
            // ta-coik.1 r3: no sign-in begun before this sign-out is adopted after it.
            signInGeneration++
            signOutClearsInFlight.value++
            if (credential != null) forgottenCredential = credential
            ws = detachSocketLocked()
            // Nothing is connected from here on: never Connected while signing out.
            connectionState.value = ConnectionState.Disconnected
            endConnectAttemptsLocked()
            // T6.3: nothing is live and nothing is shown as decided once signed out (the detach
            // cleared the live set and consentOrigin). The in-memory ledger itself is kept: a
            // re-sign-in in this process must still never send a decision twice (at most once).
            decidedState.value = emptySet()
            unconfirmedState.value = emptySet()
            // ta-2ew (R2): no create answer outlives the sign-out (the URL stays, so a sign-in to the
            // same server is no switch, and the filter alone would return it again then).
            createRepliesByRequest.clear()
            // ta-2vm7: the projections go with the sign-out (their adapters each pin a tree), and with
            // them the cursors and subscriptions that describe them: a re-sign-in attaches afresh.
            subscribed.clear()
            retention.clear()
            cursorsWithoutTree.clear()
            sessionStore.clearViews()
            tracker.clear()
        }
        ws?.close(1000, "logout")
        // ta-2ew r2 (security P4-3): the latest replies go with the record; the seq counters keep
        // rising, so a reply after the next sign-in is still newer than any seen before.
        createdState.value = null
        createErrorsState.value = null
        clearSignInViews()
        val mirror = unbindMirrorForWipe()

        // 1. Forget locally FIRST: whatever happens next, this phone is signed out.
        //    The server URL stays (login-screen prefill). Before the mirror's shred too
        //    (ta-hra I-9): a death between the two must not leave a credential that re-signs
        //    in; with no credential, the next start purges whatever of the mirror is left.
        // The store retries its own delete and falls back to a tombstone; one
        // more attempt here covers a store that threw before getting that far.
        // ta-exi: runCatching also takes a CancellationException, on purpose: this runs only
        // NonCancellable (logout()), so one is the store's own, never this logout's (as the hook's,
        // ta-jt9 L-C); rethrowing it would end the logout here, skipping the shred and the revoke (M-1).
        try {
            if (runCatching { settings.clearCredential() }.isFailure) {
                runCatching { settings.clearCredential() }
            }
        } finally {
            // ta-jt9 L-B1 / L-1: again once the store is clear (see stop()).
            signOutClearDone()
        }
        // The shred runs off the caller's thread (ta-hra R3: the UI calls logout from
        // viewModelScope, on main; the Keystore delete is an IPC), but it is awaited: logout
        // still returns only after the keys are gone (M1).
        mirror?.let { withContext(Dispatchers.IO) { it.wipe() } }
        synchronized(lock) {
            // ta-jt9 I-C: only if nobody signed in while the shred ran: a sign-in adopted since
            // owns the state (Connecting / Connected), and this logout must not overwrite it.
            if (credentialValue == null) {
                // A user logout is not a server verdict: no "session expired" copy.
                signedOutReasonState.value = null
                signedOutPairedState.value = false
                signInMethodState.value = null
                enterAuthRequired()
            }
        }

        if (base == null || credential == null) return LogoutResult.LocalOnly

        // 2. Integrator hook (push unregister for a device token), bounded.
        try {
            withTimeoutOrNull(LOGOUT_CALL_TIMEOUT_MS) { onLogout(base.toString().trimEnd('/'), credential) }
        } catch (_: CancellationException) {
            // ta-jt9 L-C: never this logout's own (it runs NonCancellable, and withTimeoutOrNull
            // keeps its own timeout): the hook's, e.g. a cancelled Firebase Task. Best effort like
            // any other failure, so the server revoke below still runs.
        } catch (_: Exception) {
            // Best effort.
        }

        // 3. Cookie: revoke server-side (/api/auth/logout revokes cookie sessions only).
        //    Device token: not revoked here. Since tether ta-drm a device token is owner-grade
        //    and may call the device routes (DELETE /api/devices/<id>, as a superseded pairing
        //    does, see revokeSuperseded), but the store keeps no device id, and the web's sign-out
        //    revokes no device either; the owner removes a device in Settings > Devices.
        if (credential !is Credential.Cookie) return LogoutResult.LocalOnly
        if (blockedBeforeConnect(base)) return LogoutResult.ServerNotReached
        return withContext(Dispatchers.IO) {
            try {
                authHttp.newBuilder()
                    .callTimeout(LOGOUT_CALL_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                    .build()
                    .newCall(
                        Request.Builder()
                            .url(base.resolve("/api/auth/logout")!!)
                            .authorize(credential, base)
                            .post(ByteArray(0).toRequestBody("application/json".toMediaType()))
                            .build(),
                    ).execute().use { response ->
                        if (response.isSuccessful) LogoutResult.Revoked else LogoutResult.ServerNotReached
                    }
            } catch (_: IOException) {
                LogoutResult.ServerNotReached
            }
        }
    }

    /**
     * T10.6: `/healthz` says `setupRequired: true` (no credential sent, nothing else read): this is a
     * first-run server, and the wizard is where it goes. False for anything else, including a failed probe.
     */
    override suspend fun setupRequired(baseUrl: String): Boolean = withContext(Dispatchers.IO) {
        val normalized = normalizeBaseUrl(baseUrl) ?: return@withContext false
        if (blockedBeforeConnect(normalized)) return@withContext false
        try {
            // Unauthenticated, as login()'s own probe of a server just typed: no other server's credential.
            authHttp.newCall(Request.Builder().url(normalized.resolve("/healthz")!!).build()).execute().use { response ->
                response.isSuccessful && parseJsonObject(response)?.get("setupRequired")?.jsonPrimitive?.content == "true"
            }
        } catch (_: IOException) {
            false
        }
    }

    /** T10.6: the wizard's one HTTP seam for [baseUrl] (no credential: setup mode has none); null for a bad URL. */
    override fun setupApi(baseUrl: String): SetupApi? {
        val normalized = normalizeBaseUrl(baseUrl) ?: return null
        return HttpSetupApi(
            http = authHttp,
            base = normalized,
            blockedBefore = ::blockedBeforeConnect,
            blockedAfter = ::blockedAfterFailure,
        )
    }

    override suspend fun signInRequirements(baseUrl: String): SignInRequirements? = withContext(Dispatchers.IO) {
        val normalized = normalizeBaseUrl(baseUrl) ?: return@withContext null
        if (blockedBeforeConnect(normalized)) return@withContext null
        try {
            // Deliberately WITHOUT a credential: this is the login screen asking
            // what a sign-in needs, possibly of a server we hold nothing for.
            authHttp.newCall(Request.Builder().url(normalized.resolve("/api/auth/session")!!).build())
                .execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    val obj = parseJsonObject(response) ?: return@use null
                    fun flag(name: String) = obj[name]?.jsonPrimitive?.content
                    SignInRequirements(
                        usernameRequired = flag("usernameRequired") == "true",
                        // Absent = older server = password on (web: `!== false`).
                        passwordLoginEnabled = flag("passwordLoginEnabled") != "false",
                        passkeyCount = flag("passkeyCount")?.toIntOrNull(),
                        passkeysUsable = flag("passkeysUsable") == "true",
                    )
                }
        } catch (_: IOException) {
            null
        }
    }

    override suspend fun listSignInSessions(): SignInSessionsResult =
        ownerGradeCall("GET", listOf("api", "auth", "sessions")) { obj ->
            val list = (obj?.get("sessions") as? JsonArray).orEmpty().mapNotNull { element ->
                val record = element as? JsonObject ?: return@mapNotNull null
                val id = (record["id"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return@mapNotNull null
                fun num(name: String) = (record[name] as? JsonPrimitive)?.content?.toDoubleOrNull()?.toLong() ?: 0L
                val method = (record["method"] as? JsonPrimitive)?.content
                SignInSession(
                    id = id,
                    method = if (method == "passkey" || method == "service" || method == "app-passkey") method else "password",
                    createdAt = num("createdAt"),
                    lastSeenAt = num("lastSeenAt"),
                    expiresAt = num("expiresAt"),
                    userAgent = (record["userAgent"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: "",
                    current = (record["current"] as? JsonPrimitive)?.content == "true",
                )
            }
            SignInSessionsResult.Sessions(list)
        }

    /**
     * GET /api/stats (log-dialog.tsx refreshStats). Any credential the socket uses is accepted:
     * the route sits behind the ordinary /api/ gate, not the owner-grade one.
     */
    override suspend fun fetchStats(): StatsResult = withContext(Dispatchers.IO) {
        val (base, credential) = synchronized(lock) { baseUrlValue to credentialValue }
        if (base == null || credential == null) return@withContext StatsResult.Failed(STATS_FALLBACK_ERROR)
        if (blockedBeforeConnect(base)) return@withContext StatsResult.Failed(tr("Local network access is blocked."))
        val url = base.newBuilder().encodedPath("/").addPathSegment("api").addPathSegment("stats").build()
        val request = Request.Builder().url(url).authorize(credential, base).header("Cache-Control", "no-store").get().build()
        try {
            authHttp.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use StatsResult.Failed(tr("stats request failed ({code})", "code" to response.code))
                parseJsonObject(response)?.let { StatsResult.Loaded(ServerStats.fromJson(it)) }
                    ?: StatsResult.Failed(STATS_FALLBACK_ERROR)
            }
        } catch (_: IOException) {
            StatsResult.Failed(STATS_FALLBACK_ERROR)
        }
    }

    override suspend fun revokeSignInSession(id: String): SignInSessionsResult =
        ownerGradeCall("DELETE", listOf("api", "auth", "sessions", id)) { SignInSessionsResult.Revoked(1) }

    override suspend fun revokeOtherSignInSessions(): SignInSessionsResult =
        ownerGradeCall("DELETE", listOf("api", "auth", "sessions")) { obj ->
            SignInSessionsResult.Revoked((obj?.get("revoked") as? JsonPrimitive)?.content?.toIntOrNull() ?: 0)
        }

    /**
     * An owner-grade route (server `requireOwnerGrade`). A device token is
     * refused locally — the server would answer 403 by design, so the token is
     * not even sent. [segments] are path segments (encoded by HttpUrl).
     */
    private suspend fun ownerGradeCall(
        method: String,
        segments: List<String>,
        onSuccess: (JsonObject?) -> SignInSessionsResult,
    ): SignInSessionsResult = withContext(Dispatchers.IO) {
        val (base, credential) = synchronized(lock) { baseUrlValue to credentialValue }
        if (base == null || credential == null) return@withContext SignInSessionsResult.NotSignedIn
        if (credential !is Credential.Cookie) return@withContext SignInSessionsResult.OwnerGradeRequired
        if (blockedBeforeConnect(base)) return@withContext SignInSessionsResult.Failed(tr("Local network access is blocked."))
        val url = base.newBuilder().encodedPath("/").apply { segments.forEach { addPathSegment(it) } }.build()
        val request = Request.Builder().url(url).authorize(credential, base)
            .apply { if (method == "DELETE") delete() else get() }
            .build()
        try {
            authHttp.newCall(request).execute().use { response ->
                when (response.code) {
                    in 200..299 -> onSuccess(parseJsonObject(response))
                    401 -> SignInSessionsResult.NotSignedIn
                    403 -> SignInSessionsResult.OwnerGradeRequired
                    404 -> SignInSessionsResult.NotFound
                    else -> SignInSessionsResult.Failed(
                        parseJsonField(response, "error") ?: tr("The server answered HTTP {code}.", "code" to response.code),
                    )
                }
            }
        } catch (_: IOException) {
            SignInSessionsResult.Failed(tr("The server could not be reached."))
        }
    }

    override fun reconnectIfIdle() = reconnectIfIdle(probeOpen = true)

    /** [probeOpen] false: an open socket is left alone (see adoptCredential). */
    private fun reconnectIfIdle(probeOpen: Boolean) {
        val probe = synchronized(lock) {
            if (haltedLocked()) return
            when {
                // An OPEN socket cannot be trusted after a wake or a network
                // change (the half-open case): probe it instead (web #135).
                socketOpen -> if (probeOpen) true else return
                // An upgrade / auth probe is already in flight.
                connecting || socket != null -> return
                else -> {
                    reconnectTask?.cancel()
                    reconnectTask = null
                    false
                }
            }
        }
        if (probe) probeLink() else connectNow()
    }

    override fun setAppForeground(foreground: Boolean) {
        if (foreground) {
            trace.begin("resume")
            var stale: WebSocket? = null
            var verify = false
            var fresh = false
            var abandoned: WebSocket? = null
            val resume = synchronized(lock) {
                inForeground = true
                backgroundTask?.cancel()
                backgroundTask = null
                // W7 H1: a live READY socket is watched again from the return (a replaced one re-arms at its ready).
                if (socketOpen && handshakeDone) armHeartbeatLocked()
                val wasSuspended = backgroundSuspended
                backgroundSuspended = false
                if (wasSuspended) backoff.reset()
                // R1: long enough away that the server's heartbeat has ended the link.
                val away = backgroundedAt?.let { clock() - it }
                backgroundedAt = null
                // ta-nl5m, the decision table for an open socket after BACKGROUND_REPLACE_AFTER_MS or more
                // away: the server's heartbeat (a WS ping every 30 s, the socket ended at the next tick)
                // reached us less than BACKGROUND_WIRE_FRESH_MS ago -> the process was not frozen and the
                // server cannot have dropped the link: it is kept and verified with a short ping
                // (RESUME_PING_TIMEOUT_MS); nothing was missed on a live socket, so nothing re-attaches.
                // Nothing for that long -> frozen (R1): replaced at once, no ping wait.
                if (!wasSuspended && socketOpen && away != null && away >= ConnectionTimings.BACKGROUND_REPLACE_AFTER_MS) {
                    if (clock() - lastWireInboundAt >= ConnectionTimings.BACKGROUND_WIRE_FRESH_MS) stale = socket else verify = true
                }
                // ta-nl5m: no live link to keep after a long absence. Whatever a connect attempt began before
                // the app left (a probe on a pooled connection a gateway dropped meanwhile, an upgrade, a
                // backoff wait run up in the background) is let go, and a fresh attempt starts now: it must
                // not wait for the old one to fail and then for a backoff the absence ran up.
                val longAway = away != null && away >= ConnectionTimings.BACKGROUND_REPLACE_AFTER_MS
                if (!haltedLocked() && (wasSuspended || stale != null || (longAway && !socketOpen))) {
                    fresh = true
                    resumeRetryLeft = true
                    if (!socketOpen && (connecting || socket != null)) {
                        endConnectAttemptsLocked()
                        abandoned = detachSocketLocked()
                    }
                    reconnectTask?.cancel()
                    reconnectTask = null
                }
                wasSuspended
            }
            if (fresh) {
                // Idle pooled connections were made before the absence: a request reusing a dead one waits
                // out the read timeout (as on a network change). The pool is shared; only idle ones go.
                // tth-1om0: off this thread (main), and not waited for: see retireLinkConnections.
                retireLinkConnections(abandoned)
            }
            // Web visibilitychange -> reconnectIfIdle: ping an open socket,
            // reconnect a dead one immediately.
            when {
                resume || (fresh && stale == null) -> {
                    trace.mark("reconnect")
                    connectNow()
                }
                stale != null -> {
                    trace.mark("replace-socket")
                    replaceSocketNow(stale!!, LinkClose.ReplaceResume)
                }
                verify -> {
                    trace.mark("verify-socket")
                    probeLink(timeoutMs = ConnectionTimings.RESUME_PING_TIMEOUT_MS, supersede = true)
                }
                else -> reconnectIfIdle()
            }
            return
        }
        synchronized(lock) {
            inForeground = false
            resumeRetryLeft = false
            cancelHeartbeatLocked()
            if (backgroundedAt == null) backgroundedAt = clock()
            backgroundTask?.cancel()
            backgroundTask = scheduler.schedule(ConnectionTimings.BACKGROUND_GRACE_MS) { suspendForBackground() }
        }
    }

    override fun onDefaultNetworkChanged() {
        trace.begin("network")
        // ta-coik.32 (R4): pooled connections were made on the previous network. A request reusing
        // one would write into a dead socket and wait out the read timeout (10 s), so they go now
        // (a browser drops its sockets on a network change too). Idle ones only; the pool is shared.
        var abandoned: WebSocket? = null
        val stale = synchronized(lock) {
            // Halted (signed out, stopped, suspended): nothing reconnects, but what the old network made is still let go.
            if (haltedLocked()) {
                retireLinkConnections(null)
                return
            }
            if (socketOpen) return@synchronized socket
            // A probe or an upgrade still in flight on the previous network is abandoned (it does
            // nothing once stale), as is a backoff wait: a new attempt starts now.
            if (connecting || socket != null) {
                endConnectAttemptsLocked()
                abandoned = detachSocketLocked()
            }
            reconnectTask?.cancel()
            reconnectTask = null
            null
        }
        // tth-1om0: the eviction and the cancel are off this (connectivity) thread; see retireLinkConnections.
        retireLinkConnections(abandoned)
        if (stale != null) replaceSocketNow(stale, LinkClose.ReplaceNetwork) else connectNow()
    }

    /**
     * ta-coik.32 (R1): [ws] is presumed dead (another network, or a long absence): it is let go and a
     * new link is opened at once, with no ping wait and no backoff. Its late callbacks find it retired.
     */
    private fun replaceSocketNow(ws: WebSocket, cause: LinkClose) {
        val halted = synchronized(lock) {
            if (socket !== ws) return
            detachSocketLocked()
            connecting = false
            reconnectTask?.cancel()
            reconnectTask = null
            haltedLocked()
        }
        // Let go, so closed on every path (halted or not): a close frame naming the cause, then cut.
        ws.closeLink(cause)
        if (halted) return
        connectionState.value = ConnectionState.Disconnected
        connectNow()
    }

    /** Grace period over: close the socket and stop reconnecting until foreground. */
    private fun suspendForBackground() {
        val ws: WebSocket?
        val publish: Boolean
        val wasOpen: Boolean
        synchronized(lock) {
            backgroundTask = null
            if (inForeground || backgroundSuspended) return
            backgroundSuspended = true
            cancelTimersLocked()
            // An auth probe still in flight sees the suspension and gives up by
            // itself (connectNow/openSocket); an upgrade in flight ends here.
            wasOpen = socketOpen
            ws = detachSocketLocked()
            publish = !stopped && versionHalt == null
        }
        if (wasOpen) ws?.close(1000, "app in background") else ws?.cancel()
        if (publish) connectionState.value = ConnectionState.Disconnected
    }

    override fun retryConnection() {
        synchronized(lock) {
            if (stopped) return
            versionHalt = null
            backoff.reset()
            reconnectTask?.cancel()
            reconnectTask = null
        }
        connectNow()
    }

    // ------------------------------------------------------------------
    // Connection loop
    // ------------------------------------------------------------------

    /**
     * Every connect attempt in flight becomes stale and the connect slot is free
     * (sign-in, stop, logout). Caller holds [lock].
     */
    private fun endConnectAttemptsLocked() {
        connectGeneration++
        connecting = false
        // Its verdict would be ignored: the request itself goes too (it fails at once, as stale).
        probeCall?.cancel()
        probeCall = null
    }

    /** The attempt started in [generation] was ended since: it must do nothing. Caller holds [lock]. */
    private fun staleLocked(generation: Long): Boolean = generation != connectGeneration

    /** Anything that forbids connecting right now. Caller holds [lock]. */
    private fun haltedLocked(): Boolean = stopped || versionHalt != null || backgroundSuspended

    /** Caller holds [lock]. */
    private fun cancelTimersLocked() {
        reconnectTask?.cancel()
        reconnectTask = null
        pingTask?.cancel()
        pingTask = null
        cancelHeartbeatLocked()
    }

    private fun cancelHeartbeatLocked() {
        heartbeatTask?.cancel()
        heartbeatTask = null
    }

    /**
     * W7 H1: (re)arms the one heartbeat run for the current socket: only while the app is in front and the
     * link is READY (handshake done). Idempotent: whatever was pending is cancelled first, so there is never
     * more than one. Caller holds [lock].
     */
    private fun armHeartbeatLocked(delayMs: Long = ConnectionTimings.HEARTBEAT_INTERVAL_MS) {
        cancelHeartbeatLocked()
        val ws = socket ?: return
        if (!inForeground || !socketOpen || !handshakeDone || haltedLocked()) return
        heartbeatTask = scheduler.scheduleHeartbeat(delayMs) { runHeartbeat(ws) }
    }

    /**
     * One heartbeat run (R-B3). Quiet q = now - lastInboundAt. q >= interval: probe unless one is outstanding
     * (that probe's own deadline decides), look again in an interval. Otherwise send nothing and look again
     * when the link will have been quiet an interval (at least [ConnectionTimings.HEARTBEAT_MIN_RESCHEDULE_MS]).
     * The probe is the existing [probeLink] (never superseding, no new reconnect path, no resend).
     */
    private fun runHeartbeat(ws: WebSocket) {
        var probe = false
        synchronized(lock) {
            heartbeatTask = null
            if (socket !== ws || !socketOpen || !handshakeDone || !inForeground || haltedLocked()) return
            val quiet = clock() - lastInboundAt
            val next = if (quiet >= ConnectionTimings.HEARTBEAT_INTERVAL_MS) {
                probe = pingTask == null
                ConnectionTimings.HEARTBEAT_INTERVAL_MS
            } else {
                maxOf(ConnectionTimings.HEARTBEAT_INTERVAL_MS - quiet, ConnectionTimings.HEARTBEAT_MIN_RESCHEDULE_MS)
            }
            heartbeatTask = scheduler.scheduleHeartbeat(next) { runHeartbeat(ws) }
        }
        if (probe) probeLink(ConnectionTimings.PING_TIMEOUT_MS, supersede = false)
    }

    /**
     * Forget the current socket (the caller closes it). Its listener is retired,
     * so a late onOpen can never re-adopt it; an upgrade still in flight ends
     * the connect attempt. Caller holds [lock].
     */
    private fun detachSocketLocked(): WebSocket? {
        val ws = socket
        // An upgrade still in flight (bound or not yet) ends the connect attempt.
        if (!socketOpen && (ws != null || socketListener != null)) connecting = false
        socketListener?.retired = true
        socketListener = null
        socket = null
        socketOrigin = null
        socketOpen = false
        handshakeDone = false
        supervisorDownState.value = false
        settleGitWaitersLocked(GitPanelApi.DROPPED_TEXT)
        // R3: a re-attach still waiting belongs to this socket; the next one re-attaches on its ready.
        deferredAttach?.timer?.cancel()
        deferredAttach = null
        rewatchOnSnapshot = null
        // ta-coik.19: with the link down every unresolved send reads "waiting for link".
        publishPendingSends()
        // T8.2: likewise a workspace intent reads "couldn't open — retrying" (describeIntent: no socket).
        publishWorkspaceSelectLocked()
        clearLiveLocked()
        modeMemory.clear()
        // ta-895: the catalog the socket delivered is no longer the live one.
        providerCatalogLiveState.value = false
        // T15.1 (use-tether.ts:1212): the overview stays on screen, marked stale; the wish waits for the next ready.
        overviewSync.onSocketGone()
        consentOriginState.value = null
        pingTask?.cancel()
        pingTask = null
        cancelHeartbeatLocked()
        // Replies to node requests can only come on the socket that carried them:
        // every waiter ends now instead of at its timeout. Safe under the lock,
        // because a waiter resumes on Dispatchers.Default (nodeRequest), never
        // inline on this thread.
        if (nodeRequests.isNotEmpty()) {
            val lost = nodeRequests.values.toList()
            nodeRequests.clear()
            lost.forEach { it.complete(NodeRequestOutcome.LinkLost) }
        }
        return ws
    }

    /**
     * Starts a connect attempt. False only when nothing was started because the client is halted
     * ([haltedLocked]) or has no pair to connect with; true when one began or is already underway.
     */
    private fun connectNow(): Boolean {
        val base: HttpUrl
        val credential: Credential
        val generation: Long
        synchronized(lock) {
            if (haltedLocked()) return false
            if (connecting || socket != null) return true
            val b = baseUrlValue
            val c = credentialValue
            if (b == null || c == null) {
                // Before start() read the settings (e.g. an early lifecycle
                // signal) "no credential" is not known yet: stay quiet.
                if (settingsLoaded) enterAuthRequired()
                return false
            }
            connecting = true
            base = b
            credential = c
            generation = connectGeneration
        }
        if (blockedBeforeConnect(base)) {
            // Check before any local-network access (the documented pattern).
            // No reconnect is scheduled, because it could only fail the same way.
            // reconnectIfIdle() re-evaluates once access is granted.
            synchronized(lock) { connecting = false }
            connectionState.value = ConnectionState.LocalNetworkBlocked
            return true
        }
        connectionState.value = ConnectionState.Connecting
        trace.mark("probe-sent")
        scope.launch(Dispatchers.IO) {
            // §5.3: check auth before each connect.
            val verdict = try {
                authProbe(base, credential, generation)
            } catch (e: IOException) {
                // Ended since (its call is cancelled then): no trace, no lookup, nothing.
                if (synchronized(lock) { staleLocked(generation) }) return@launch
                trace.mark("probe-failed")
                val blocked = blockedAfterFailure(base, e)
                val restricted = localNetworkAccess.isRestricted()
                val (halted, suspect) = synchronized(lock) {
                    // Ended since (sign-in / stop / logout): touch nothing.
                    if (staleLocked(generation)) return@launch
                    connecting = false
                    // T0.6: while the OS restricts local-network traffic, a run of
                    // connect TIMEOUTS (the documented TCP signature of the block)
                    // is treated as the block even when the host does not look
                    // local. A refused connection or an HTTP error proves the path
                    // works, so it breaks the run.
                    consecutiveTimeouts = if (restricted && isTimeout(e)) consecutiveTimeouts + 1 else 0
                    haltedLocked() to (consecutiveTimeouts >= ConnectionTimings.LOCAL_NETWORK_SUSPECT_TIMEOUTS)
                }
                if (halted) return@launch
                if (blocked || suspect) {
                    // Same as above: no reconnect loop against a blocked network.
                    connectionState.value = ConnectionState.LocalNetworkBlocked
                    return@launch
                }
                connectionState.value = ConnectionState.Disconnected
                // ta-nl5m: the first failure of a return's fresh attempt retries at once, then backoff.
                scheduleReconnect(delayMs = if (consumeResumeRetry()) 0 else null)
                return@launch
            }
            synchronized(lock) {
                // Ended since (login()/pair()/stop()/logout() while this probe
                // was in flight): never act on the verdict, and above all never
                // open a socket with a credential that is no longer in force.
                if (staleLocked(generation)) return@launch
                consecutiveTimeouts = 0
            }
            raceHook?.invoke(RacePoint.VerdictChecked, verdict)
            trace.mark("probe-answered")
            when (verdict) {
                ProbeVerdict.Authenticated -> {
                    // ta-coik.36: the probe may have been sent while start() was still binding the
                    // saved copy and the unsent input; the socket is not opened before they are.
                    if (!awaitLocalBind() && failClosedOnBindTimeout(base, credential, generation)) return@launch
                    openSocket(base, credential, generation)
                }
                ProbeVerdict.Rejected -> handleCredentialRejected(
                    credential,
                    if (credential is Credential.Cookie) SignedOutReason.SessionExpired else SignedOutReason.DeviceUnpaired,
                    generation,
                )
                ProbeVerdict.Refused -> {
                    // A gateway, not Tether, said no: keep the credential (it may be
                    // fine once the probe gets through) and wait for a user action,
                    // a network change or the next foreground — no timer loop.
                    val current = synchronized(lock) {
                        // Staleness is re-checked in the SAME critical section that
                        // releases the slot: a sign-in / stop / logout since the
                        // check above started a newer attempt, whose slot this
                        // verdict must not free.
                        if (staleLocked(generation)) return@launch
                        connecting = false
                        credentialValue === credential && !haltedLocked()
                    }
                    if (current) {
                        // State first: an observer that sees the reason must see the settled state.
                        enterAuthRequired()
                        signedOutReasonState.value = SignedOutReason.GatewayRefused
                    }
                }
            }
        }
        return true
    }

    /**
     * ta-rv0o 1l: the local-bind gate timed out ([awaitLocalBind]) for the attempt of [generation]. True =
     * the attempt is over and nothing may be opened. When the pair in force is the one start() adopted
     * from the store (not one a sign-in in this process brought), it is let go again and the login screen
     * shows: the end state of a settings read that failed (see start(): nothing adopted, nothing bound,
     * no signed-out reason, the next start() reads again), never a connect on a pair the bind never
     * finished with. A sign-in's own pair connects on (false), as it does when the store does not read.
     */
    private fun failClosedOnBindTimeout(base: HttpUrl, credential: Credential, generation: Long): Boolean {
        synchronized(lock) {
            if (staleLocked(generation)) return true
            if (credentialValue !== credential || adoptedFromStore !== credential) return false
            endConnectAttemptsLocked()
            credentialValue = null
            if (baseUrlValue == base) baseUrlValue = null
            adoptedFromStore = null
        }
        enterAuthRequired()
        return true
    }

    /**
     * Tether itself says [credential] is no longer valid (auth probe
     * `authenticated:false`, close 4001/4002): terminal. Forget the credential,
     * keep the server URL, land on the login screen with [reason]. A no-op when a
     * different credential has been adopted since (a login racing the probe) or,
     * for a probe verdict, when its attempt [generation] ended since; then the
     * connect slot belongs to the newer attempt and is left alone. Unsent input
     * is kept: a re-login to the same origin delivers it (T1.3).
     */
    private fun handleCredentialRejected(credential: Credential, reason: SignedOutReason, generation: Long? = null) {
        val ws = synchronized(lock) {
            if (generation != null && staleLocked(generation)) return
            if (credentialValue !== credential) return
            // Every attempt still in flight for this dead credential is over.
            endConnectAttemptsLocked()
            stopped = true
            cancelTimersLocked()
            credentialValue = null
            signOutEpoch++
            signOutClearsInFlight.value++
            forgottenCredential = credential
            detachSocketLocked()
        }
        ws?.cancel()
        clearSignInViews()
        // A dead credential (4001/4002 revocation, or the probe's authenticated:false): the
        // device must not keep transcripts it can no longer prove it may read (§8.3).
        wipeMirror()
        // State first: an observer that sees the reason must see the settled state.
        enterAuthRequired()
        // PK-5: before the reason, so a screen that sees the reason sees which credential it ended.
        signedOutPairedState.value = credential is Credential.DeviceToken
        signInMethodState.value = null
        signedOutReasonState.value = reason
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                // Only if the store still holds THIS credential: never wipe a
                // newer login that landed while this verdict was in flight. One
                // compare-and-clear under the store's own lock (ta-jt9 L-X): a
                // separate read then clear could delete that newer login's.
                settings.clearCredentialIf(credential)
            } catch (e: CancellationException) {
                // ta-exi: never swallowed (as stop()'s clearSettingsQuietly); the finally still runs.
                throw e
            } catch (_: Exception) {
                // Worst case the dead credential survives a restart; the next
                // probe rejects it again.
            } finally {
                // ta-jt9 L-B1 / L-1: again once the store is clear (see stop()).
                signOutClearDone()
            }
        }
    }

    private fun isTimeout(error: Throwable): Boolean {
        var e: Throwable? = error
        var depth = 0
        while (e != null && depth < 8) {
            if (e is SocketTimeoutException) return true
            e = e.cause
            depth++
        }
        return false
    }

    private enum class ProbeVerdict { Authenticated, Rejected, Refused }

    /**
     * `GET /api/auth/session` with the credential. Tether always answers 200 with
     * `{authenticated: bool}`, so only an explicit `false` from a Tether-shaped
     * body is a verdict on the credential. A redirect / 401 / 403 is something in
     * front of Tether refusing ([ProbeVerdict.Refused]). Anything else (5xx, a
     * body that is not Tether's) throws: transient, reconnect with backoff.
     */
    @Throws(IOException::class)
    private fun authProbe(base: HttpUrl, credential: Credential, generation: Long): ProbeVerdict {
        val request = Request.Builder()
            .url(base.resolve("/api/auth/session")!!)
            .authorize(credential, base)
            .build()
        val call = probeHttp.newCall(request)
        // Held while it runs, so the attempt's end (sign-in, stop, logout, network change) cancels it.
        synchronized(lock) { if (staleLocked(generation)) call.cancel() else probeCall = call }
        try {
            return verdictOf(call)
        } finally {
            synchronized(lock) { if (probeCall === call) probeCall = null }
        }
    }

    @Throws(IOException::class)
    private fun verdictOf(call: okhttp3.Call): ProbeVerdict {
        call.execute().use { response ->
            if (response.code in 300..399 || response.code == 401 || response.code == 403) return ProbeVerdict.Refused
            if (!response.isSuccessful) throw IOException("auth probe returned HTTP ${response.code}")
            val authenticated = parseJsonObject(response)?.get("authenticated") as? JsonPrimitive
            return when {
                authenticated == null || authenticated.isString -> throw IOException("auth probe answered without a verdict")
                authenticated.content == "true" -> ProbeVerdict.Authenticated
                authenticated.content == "false" -> ProbeVerdict.Rejected
                else -> throw IOException("auth probe answered without a verdict")
            }
        }
    }

    private fun openSocket(base: HttpUrl, credential: Credential, generation: Long) {
        // Origin's host(+port) MUST equal the Host header or the server
        // destroys the upgrade with a raw 401. OkHttp never sets it itself. An
        // IPv6 literal keeps its brackets: the server parses this as a URL.
        // Sent with either credential here (a cookie request carries it anyway).
        val request = Request.Builder()
            .url(base.resolve("/ws")!!)
            .authorize(credential, base)
            .header("Origin", consoleOrigin(base))
            .build()
        val listener = SocketListener()
        synchronized(lock) {
            // Ended since the probe (a sign-in / stop / logout in between): a
            // newer attempt owns the slot.
            if (staleLocked(generation)) return
            if (haltedLocked() || socket != null) {
                connecting = false
                return
            }
            // The listener is registered, the upgrade started and its socket
            // bound in ONE critical section: once stop() / logout() / a
            // sign-in has taken the lock no upgrade can start with the old
            // credential, and whichever of them comes next finds the socket
            // bound and cancels it (detachSocketLocked). connect() only
            // starts the call; the socket's callbacks run on its own threads and
            // wait for this lock, and bind the socket first if they win
            // (bindLocked is idempotent). The monitor is reentrant, so a
            // callback made inline would be safe too.
            socketListener = listener
            socketStartedAt = clock()
            lastPongWrittenAt = 0L
            socketOrigin = serverOrigin(base.toString())
            // No redirects on the credential-bearing upgrade either (see authHttp).
            // ta-coik.16: the app's own WebSocket on authHttp's upgrade (same TLS, same credential),
            // which sends a message the server takes (up to 32 MiB) in fragments; OkHttp's could not.
            listener.bindLocked(TetherWebSocket.connect(upgradeHttp, request, listener, onPing = { listener.onServerPing(it) }, onPongWritten = { listener.onPongWritten() }))
            trace.mark("upgrade-sent")
        }
    }

    /** True once per return from the background ([resumeRetryLeft]); spends it. Caller holds [lock]. */
    private fun consumeResumeRetryLocked(): Boolean {
        val left = resumeRetryLeft && inForeground
        resumeRetryLeft = false
        return left
    }

    private fun consumeResumeRetry(): Boolean = synchronized(lock) { consumeResumeRetryLocked() }

    /** The next attempt after [Backoff.next] (or [delayMs], R2's one immediate attempt) — never a fixed-rate or tight loop. */
    private fun scheduleReconnect(delayMs: Long? = null) {
        synchronized(lock) {
            if (haltedLocked()) return
            reconnectTask?.cancel()
            reconnectTask = scheduler.schedule(delayMs ?: backoff.next()) {
                synchronized(lock) { reconnectTask = null }
                connectNow()
            }
        }
    }

    /**
     * App-level liveness probe (v105 `ping`, web issue #135): if NOTHING arrives
     * within [ConnectionTimings.PING_TIMEOUT_MS] of the ping the socket is
     * half-open (OPEN over dead TCP), so it is dropped and the reconnect path
     * takes over. Any inbound frame counts, not only the pong. One probe at a time, except that
     * ta-nl5m's resume probe ([supersede], deadline [timeoutMs] = [ConnectionTimings.RESUME_PING_TIMEOUT_MS])
     * takes over a longer probe still pending from before the app left, so that one cannot swallow it.
     */
    private fun probeLink(timeoutMs: Long = ConnectionTimings.PING_TIMEOUT_MS, supersede: Boolean = false) {
        val ws: WebSocket
        val sentAt: Long
        synchronized(lock) {
            if (!socketOpen) return
            if (pingTask != null) {
                if (!supersede) return
                pingTask?.cancel()
                pingTask = null
            }
            ws = socket ?: return
            sentAt = clock()
            if (!ws.send(ClientMessage.Ping(nonce = UUID.randomUUID().toString()).encode())) return
            trace.mark("ping-sent")
            pingTask = scheduler.schedule(timeoutMs) {
                val dead = synchronized(lock) {
                    pingTask = null
                    socket === ws && socketOpen && lastInboundAt < sentAt
                }
                if (dead) dropSocket(ws, if (supersede) LinkClose.ResumePingTimeout else LinkClose.ProbeTimeout)
            }
        }
    }

    /** Tests only: the server's WebSocket ping reaches the current socket's reader. */
    internal fun serverPingForTest() {
        val ws = synchronized(lock) { socket } ?: return
        socketListener?.onServerPing(ws)
    }

    /** Tests only: when the current socket's last pong was written (0 = none). */
    internal fun lastPongWrittenAtForTest(): Long = lastPongWrittenAt

    /** Tests only: when the last server FRAME arrived (the stamp a WebSocket ping must not move). */
    internal fun lastServerFrameAtForTest(): Long = lastInboundAt

    /** Force a presumed-dead socket down and hand over to the reconnect path. */
    private fun dropSocket(ws: WebSocket, cause: LinkClose) {
        ws.closeLink(cause)
        // The close ends the socket (a cancel after the grace) and normally reports onFailure, but do not depend on it.
        handleSocketGone(ws)
    }

    private inner class SocketListener : WebSocketListener() {
        /** Set (under lock) once the client let go of this socket. */
        var retired = false

        /**
         * The current listener's socket becomes [socket] at its FIRST sign of life,
         * whichever comes first: a callback or newWebSocket() returning. True when
         * [webSocket] is the client's current socket. Caller holds [lock].
         */
        fun bindLocked(webSocket: WebSocket): Boolean {
            if (retired) return false
            if (this === socketListener && socket == null) socket = webSocket
            return socket === webSocket
        }

        override fun onOpen(webSocket: WebSocket, response: Response) {
            val reject = synchronized(lock) {
                if (retired || haltedLocked() || !bindLocked(webSocket)) {
                    if (!retired && this === socketListener) connecting = false
                    retired = true
                    return@synchronized true
                }
                socket = webSocket
                socketListener = this
                socketOpen = true
                handshakeDone = false
                connecting = false
                // A new epoch: nothing is attached on this socket yet.
                epoch++
                // ta-8cv: a create in flight on the previous socket is over; one composed there is refused.
                linkEpochState.value = epoch
                // ta-895: and no catalog of this socket is in yet.
                providerCatalogLiveState.value = false
                attachedThisEpoch.clear()
                // T6.7: interrupts sent on the previous socket are answered there, if at all.
                interruptsBound.clear()
                publishAttachedLocked()
                clearLiveLocked()
                // A probe from the previous socket must not judge this one.
                pingTask?.cancel()
                pingTask = null
                // §5.4: do NOT drain pending sends; reset in-flight and wait for ready.
                reconciledSessions.clear()
                tracker.clearResyncFlags()
                lastInboundAt = clock()
                lastWireInboundAt = lastInboundAt
                // ta-nl5m: a link opened: the return's one free retry is no longer owed.
                resumeRetryLeft = false
                // use-tether.ts 90fbb9f :727-729: everything is back to `waiting` until reconcile
                // (the assignment republishes the rows, now on an open socket).
                pendingStore = PendingInput.resetInFlight(pendingStore)
                // T8.2 (use-tether.ts 90fbb9f :730-740): a new socket proves nothing about the
                // workspace intent's `discover` (the ready redelivers it), and a stale "couldn't load
                // this folder" does not survive into a live link.
                workspaceIntent = PendingWorkspace.resetInFlight(workspaceIntent)
                publishWorkspaceSelectLocked()
                clearBrowseLocked()
                false
            }
            if (reject) webSocket.closeLink(LinkClose.Superseded) else trace.mark("socket-open")
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            if (!synchronized(lock) { bindLocked(webSocket) }) return
            // Stamped before parsing: even an undecodable frame proves traffic.
            lastInboundAt = clock()
            lastWireInboundAt = lastInboundAt
            val message = ServerMessage.parse(text)
            inboundChars = text.length
            raceHook?.invoke(RacePoint.FrameAdmitted, message)
            handleFrame(webSocket, message)
            raceHook?.invoke(RacePoint.FrameHandled, message)
        }

        /** ta-nl5m: a WebSocket ping from the server (its heartbeat) reached this socket's reader. */
        fun onServerPing(webSocket: WebSocket) {
            if (synchronized(lock) { bindLocked(webSocket) }) {
                val at = clock()
                lastWireInboundAt = at
                lastServerPingAt = at
            }
        }

        /** W7 H2: the fork wrote a pong (writer thread, no lock taken here). A retired socket's late write is ignored. */
        fun onPongWritten() {
            if (!retired) lastPongWrittenAt = clock()
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            synchronized(lock) { bindLocked(webSocket) }
            webSocket.close(1000, null)
            raceHook?.invoke(RacePoint.SocketClosing, webSocket)
            if (code == CLOSE_DEVICE_REVOKED || code == CLOSE_SESSION_REVOKED) handleRevokedClose(webSocket, code)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            val current = synchronized(lock) { bindLocked(webSocket) }
            logSocketLoss("closed", null, code, reason, stale = !current)
            if (code == CLOSE_DEVICE_REVOKED || code == CLOSE_SESSION_REVOKED) {
                handleRevokedClose(webSocket, code)
                return
            }
            handleSocketGone(webSocket)
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            val current = synchronized(lock) { bindLocked(webSocket) }
            logSocketLoss("failure", t, null, null, stale = !current)
            handleSocketGone(webSocket)
        }
    }

    /**
     * Close code 4001 = this device was revoked (Settings → Paired devices); 4002 = the
     * cookie session was revoked (signed out elsewhere / "sign out everywhere").
     * Terminal, NOT a transient drop: the stored credential is dead, so
     * reconnecting with it would only spin. Drop the credential and fall back to
     * the login/pairing screen (the base URL survives — only the credential is gone).
     */
    private fun handleRevokedClose(webSocket: WebSocket, code: Int) {
        val credential = synchronized(lock) {
            // onClosing then onClosed both carry the code; the first one through
            // wins and clears `socket`, so the second is a no-op.
            if (socket !== webSocket) return
            credentialValue
        } ?: return
        val reason = if (code == CLOSE_DEVICE_REVOKED) SignedOutReason.DeviceUnpaired else SignedOutReason.SessionExpired
        handleCredentialRejected(credential, reason)
        emitError(
            if (reason == SignedOutReason.DeviceUnpaired) {
                tr("This device was unpaired from the server. Pair it again to reconnect.")
            } else {
                tr("You were signed out of this server. Sign in again to reconnect.")
            },
        )
    }

    /**
     * tth-dywx (#4): the one diagnostic line per socket loss. Fixed fields only: the exception CLASS
     * (never its message, which can carry a host), the close code, the server's reason cut to 64
     * printable ASCII characters (it is server text: no injected log line), and ages in ms.
     */
    private fun logSocketLoss(kind: String, t: Throwable?, code: Int?, reason: String?, stale: Boolean) {
        runCatching {
            val now = clock()
            val (foreground, probePending) = synchronized(lock) { inForeground to (pingTask != null) }
            fun since(at: Long) = if (at == 0L) "none" else (now - at).toString()
            val cleanReason = reason?.filter { it.code in 0x20..0x7e }?.take(64) ?: ""
            // A callback of a socket already replaced: the stamps are the NEW socket's, so they are omitted.
            val ages = if (stale) "stale=true" else
                "age=${since(socketStartedAt)} inbound=${since(lastWireInboundAt)} ping=${since(lastServerPingAt)} pong=${since(lastPongWrittenAt)}"
            linkLog(
                "socket-lost kind=$kind ex=${t?.javaClass?.simpleName ?: "-"} code=${code ?: "-"} reason=\"$cleanReason\" " +
                    "$ages fg=$foreground probe=$probePending",
            )
        }
    }

    private fun handleSocketGone(webSocket: WebSocket) {
        val immediate = synchronized(lock) {
            if (socket !== webSocket) return
            // ta-coik.32 (R2): a link that worked (handshaken, and alive long enough that a server
            // accepting then dropping cannot make this a loop) is replaced at once while the app is in
            // front; any attempt after that backs off as before. The web waits a fixed 1.8 s.
            val worked = handshakeDone && clock() - handshakeAt >= ConnectionTimings.IMMEDIATE_RECONNECT_MIN_LIFETIME_MS
            detachSocketLocked()
            connecting = false
            if (haltedLocked()) return
            // ta-nl5m: so is the first failure of a return's fresh attempt (an upgrade that fails).
            (worked && inForeground) || consumeResumeRetryLocked()
        }
        connectionState.value = ConnectionState.Disconnected
        failForkOnLinkLoss()
        failSideChatsOnLinkLoss()
        trace.mark(if (immediate) "socket-lost reconnect-now" else "socket-lost backoff")
        if (immediate) scheduleReconnect(delayMs = 0) else scheduleReconnect()
    }

    // ------------------------------------------------------------------
    // Frame handling
    // ------------------------------------------------------------------

    private fun handleFrame(webSocket: WebSocket, message: ServerMessage) {
        if (gitFrame(webSocket, message)) return
        when (message) {
            is ServerMessage.Ready -> onReady(webSocket, message)
            is ServerMessage.VersionMismatch -> haltForVersion(Compatibility.fromMismatch(message))
            // Liveness confirmed: lastInboundAt was stamped for this frame already,
            // so an outstanding probe sees the link alive. Nothing else to do.
            is ServerMessage.Pong -> Unit
            is ServerMessage.Created -> ifCurrent(webSocket) {
                upsertSessionLocked(message.session)
                // W110 U3 (use-tether.ts :1257-1264): a side chat opens in its panel; the main view does not move to it.
                val sideChatSource = message.requestId?.let { sideChatRequests.remove(it) }
                if (message.requestId != null && sideChatSource != null) {
                    sideChatReplyFlow.value = SideChatReply(message.requestId!!, sideChatSource, message.session.id, null)
                    return@ifCurrent
                }
                createdSeq += 1
                // ta-2ew (R1): stamped with the server this socket was opened for, now, with the frame.
                val reply = CreatedReply(message.session, createdSeq, message.requestId, epoch, socketOrigin)
                settleForkCreated(message.requestId)
                createdState.value = reply
                createdRepliesFlow.tryEmit(reply)
                message.requestId?.let {
                    recordCreateReplyLocked(it, CreateReplyRecord.Created(reply))
                    // use-tether.ts:871-872: a succeeded handover request can no longer be refused; forget its ids.
                    synchronized(handoverIdLock) { handoverComposerIds.remove(it); handoverAbandonedIds.remove(it) }
                }
            }
            is ServerMessage.SessionUpdate -> {
                if (message.session.runtimeArchived) {
                    if (synchronized(lock) { socket === webSocket }) parkArchivedPending(also = message.session.id)
                }
                ifCurrent(webSocket) {
                    upsertSessionLocked(message.session)
                    modeMemory.row(message.session)
                }
            }
            is ServerMessage.Histories -> ifCurrent(webSocket) {
                historiesState.value = message.sessions
                sidebarSync.onFrame(message)
                // T8.2 (use-tether.ts 90fbb9f :874-882): a `histories` echoing the workspace intent's
                // requestId proves its subscription landed; matched on the token alone.
                val confirm = PendingWorkspace.confirmIntent(workspaceIntent, message.requestId?.let(::JsStr))
                if (confirm["confirmed"] == com.tether.app.protocol.tree.JsBool.TRUE) {
                    workspaceIntent = confirm["intent"].takeIf { it != com.tether.app.protocol.tree.JsNull }
                    publishWorkspaceSelectLocked()
                }
            }
            // T5.1: v67 order, v63 seen, v50/v128 server settings (SidebarSync.kt); ta-t7l: v16 advanced settings.
            // ta-q6p: v84 the custom-providers registry (SidebarSync.kt, dropped with the settings frames).
            is ServerMessage.SessionOrder, is ServerMessage.Seen, is ServerMessage.ServerSettings, is ServerMessage.AdvancedSettings,
            is ServerMessage.ArchiveStaleResult ->
                ifCurrent(webSocket) { sidebarSync.onFrame(message) }
            // r2 (security F1): stamped with this socket's epoch: a list from before a reconnect is never written back.
            is ServerMessage.Providers -> ifCurrent(webSocket) {
                sidebarSync.onProviders(message, epoch)
                flushProvidersLocked(webSocket)
            }
            // ta-q6p: v74 `acp-agents` is retired server-side (887c222 never sends it): decoded, routed nowhere.
            is ServerMessage.AcpAgents -> Unit
            // v144: the answer to a credential write (matched by requestId; never a toast, the dialog shows it).
            is ServerMessage.ServerSettingsResult -> onServerSettingsResult(webSocket, message)
            // T8.2 (use-tether.ts 90fbb9f :905-917): a reply naming a superseded browse is dropped; an
            // uncorrelated one (create-folder, the intent's plain browse, the ready's) still lands.
            is ServerMessage.Directories -> ifCurrent(webSocket) {
                val requestId = message.requestId
                if (requestId == null || requestId == browseRequestId) {
                    directoriesState.value = message.listing
                    if (requestId != null) clearBrowseLocked()
                }
            }
            // v171: the answer to this socket's `browser-profiles`; only the call carrying its requestId resolves.
            is ServerMessage.BrowserProfiles -> ifCurrent(webSocket) {
                browserProfileWaiters.remove(message.requestId)?.complete(
                    BrowserProfilesReply(message.ok, message.code, message.error, message.profiles),
                )
            }
            // T5.3: the two search replies (SearchSync.kt drops a superseded global one).
            is ServerMessage.SearchResults, is ServerMessage.GlobalSearchResults ->
                ifCurrent(webSocket) { searchSync.onFrame(message) }
            // T9.3: use-tether.ts:885-887 — the snapshot / broadcast replaces both lists.
            is ServerMessage.ScheduledActions -> ifCurrent(webSocket) { scheduledSync.onFrame(message) }
            // T15.1: use-tether.ts:1010-1017 — fold; out of step re-subscribes on THIS socket only.
            is ServerMessage.OverviewSnapshot, is ServerMessage.OverviewDelta -> ifCurrent(webSocket) {
                overviewSync.onFrame(message, clock(), socketOrigin) { sendOverviewLocked(webSocket, it) }
            }
            is ServerMessage.Snapshot -> onSnapshot(webSocket, message)
            is ServerMessage.Event -> onEvent(webSocket, message)
            is ServerMessage.TurnsDetail -> onTurnsDetail(webSocket, message)
            is ServerMessage.InterruptResult -> onInterruptResult(webSocket, message)
            is ServerMessage.QueueSteerResult -> onQueueSteerResult(webSocket, message)
            is ServerMessage.StopBackgroundResult -> onStopBackgroundResult(webSocket, message)
            is ServerMessage.RestartEngineResult -> onRestartEngineResult(webSocket, message)
            is ServerMessage.StopSessionProgramsResult -> onStopSessionProgramsResult(webSocket, message)
            is ServerMessage.SupervisorStatus -> ifCurrent(webSocket) {
                when (message.state) {
                    "down" -> supervisorDownState.value = true
                    "up" -> supervisorDownState.value = false
                }
            }
            is ServerMessage.ErrorFrame -> {
                // W142: a refused Mode pick is never remembered.
                message.requestId?.let { ifCurrent(webSocket) { modeMemory.refused(it) } }
                // W110 (use-tether.ts :1777-1785): a refused `session-fork` echoes its requestId; the confirmation shows it, nothing else.
                // W110 U3 (use-tether.ts :1789-1795): a refused `side-chat-open` echoes its requestId; the panel shows it, nothing else does.
                val sideChatSource = message.requestId?.let { sideChatRequests.remove(it) }
                if (message.requestId != null && sideChatSource != null) {
                    sideChatReplyFlow.value = SideChatReply(message.requestId!!, sideChatSource, null, ForkActions.sideChatErrorText(message.code, message.message))
                    return
                }
                if (takeForkRefusal(message)) return
                if (takeSlashRefusal(webSocket, message)) return
                // v154: `supervisor_down` naming a pending send / queue-add is FINAL for it: failed at once, text
                // kept, never redelivered (the record leaves the store and its key is tombstoned).
                if (message.code == ERROR_CODE_SUPERVISOR_DOWN) refuseSupervisorDown(webSocket, message.recordKey)
                // Every error of the live link is shown, as the web does (use-tether.ts setError),
                // T6.7: cleaned and attributed to the server; one that echoes a node request's
                // requestId also ends that request.
                // v150 (#273, use-tether.ts:1241-1250): a handover refusal reads as its operator sentence, and
                // signals the device to drop its requested flag; every other error stays verbatim.
                // v151 (use-tether.ts:1247-1265, wave-check W34 #2): a requestId this client sent routes FIRST:
                // (i) a Stop's refusal reads the stop copy and keeps the claims; (ii) an abandoned composer's reads
                // "Couldn't hand over: ..." and drops the claim; (iii) a live composer's is inline only (no toast) and
                // drops the claim; (iv) anything else is the v150 reading.
                // v175: a refusal echoing a proposal frame's requestId is inline on its card, never a toast.
                // v194: a refused answer to a request no turn owns leaves it pending; drop the claim so its card opens again.
                message.requestId?.let { reopenSessionConsent(webSocket, it) }
                val proposalRefusal = message.requestId?.let { takeProposalRefusal(it, message.message) } == true
                val route = if (proposalRefusal) null else message.requestId?.let(::takeHandoverRoute)
                val refusalCode = Handover.parseRefusal(message.message)?.code
                if (!proposalRefusal) when (route) {
                    is HandoverRoute.Stop -> {
                        emitServerErrorIfCurrent(webSocket, Handover.stopRefusalCopy(refusalCode))
                        handoverStopRefusalsFlow.tryEmit(route.sessionId)
                    }
                    HandoverRoute.Abandoned -> {
                        emitServerErrorIfCurrent(webSocket, Handover.refusalCopy(refusalCode))
                        handoverRefusalsFlow.tryEmit(Unit)
                    }
                    HandoverRoute.Composer -> handoverRefusalsFlow.tryEmit(Unit)
                    // use-tether.ts :1860-1863: a refused Fork again / keep / close (no requestId) reads as the plain fork sentence.
                    // v201: a create refused for its first command reads as the box says it, in the app's language.
                    null -> if (message.requestId != null && message.sessionId == null && message.code?.startsWith("slash_") == true) {
                        val words = SlashReasons.newChat(message.code!!, LabelText.label(message.commandName), message.control)
                        emitServerErrorIfCurrent(webSocket, words ?: message.message)
                    } else if (message.code == "archived_saved") {
                        // GH #350: an archived chat's edit that was kept, worded here by its code.
                        emitServerErrorIfCurrent(webSocket, tr("Saved. Reopen the chat to send."))
                    } else if (message.requestId == null && ForkActions.readsAsForkSentence(message.code)) {
                        emitServerErrorIfCurrent(webSocket, ForkActions.errorText(message.code, message.message))
                    } else {
                        val reading = Handover.readError(message.message, handoverRequestedAt, clock(), Handover.v151(serverProtocolVersionState.value))
                        if (emitServerErrorIfCurrent(webSocket, reading.text) && reading.refusal) handoverRefusalsFlow.tryEmit(Unit)
                    }
                }
                // ta-8cv: use-tether.ts:1201 setCreateError — every error, with its echo; the draft
                // composer acts only on the one that names its in-flight create.
                var errorReply: CreateErrorReply? = null
                ifCurrent(webSocket) {
                    createErrorSeq += 1
                    val reply = CreateErrorReply(
                        LabelText.error(message.message), createErrorSeq, message.requestId, epoch, socketOrigin,
                        code = message.code, commandName = LabelText.label(message.commandName), control = message.control,
                    )
                    createErrorsState.value = reply
                    createErrorRepliesFlow.tryEmit(reply)
                    message.requestId?.let { recordCreateReplyLocked(it, CreateReplyRecord.Failed(reply)) }
                    errorReply = reply
                }
                // ta-m7ef: a refusal of the pending `archive-inspect` ends its check (outside the lock).
                errorReply?.let(endFlow::onError)
                // T10.3 r2 (security F3): only an error of the CURRENT socket ends a node request,
                // checked and ended in one step under the lock, as onNodeResult does.
                message.requestId?.let { completeNodeRequestOn(webSocket, it, NodeRequestOutcome.ServerError(message.message)) }
            }
            // ta-23f (v98): use-tether.ts:916 setWorktreeSource, here stamped with this socket and its echo;
            // the draft composer takes only the reply to its own inspect (DraftComposerModel.onWorktreeSource).
            is ServerMessage.WorktreeSource -> ifCurrent(webSocket) {
                worktreeSourcesFlow.tryEmit(WorktreeSourceReply(WorktreeSourceInfo.parse(message.info), message.requestId, epoch))
            }
            // ta-m7ef (v143 r3): the answer to the pending End's `archive-inspect` (use-tether.ts archivePreviewReply),
            // taken only from the live socket and only when it echoes the pending check's own requestId.
            is ServerMessage.ArchivePreview -> {
                val reply = synchronized(lock) {
                    if (socket !== webSocket) null
                    else ArchivePreviewReply(message.sessionId, message.preview?.let(TeardownPreview::parse), message.malformed, message.requestId, epoch)
                }
                reply?.let(endFlow::onPreview)
            }
            // v109: the registry is replaced wholesale (use-tether.ts setNodes).
            is ServerMessage.Nodes -> ifCurrent(webSocket) { nodesState.value = message.nodes }
            is ServerMessage.NodeResult -> onNodeResult(webSocket, message)
            // use-tether.ts:1047: every batch folds into the one log (seq dedupe, bootId restart).
            is ServerMessage.Log -> ifCurrent(webSocket) { eventLogState.update { it.accept(message) } }
            // T7.3: use-tether.ts:1129 — the catalog is replaced wholesale (the `@` Agents read it).
            // ta-895: stamped with the socket that delivered it (the New session picker's profile rows).
            // ta-2uq: a push (every catalog change is broadcast) replaces it too, so an open model
            // browser follows it; the rows it shows settled end their refresh's flight.
            is ServerMessage.ProvidersSnapshot -> ifCurrent(webSocket) {
                val entries = ProviderCatalogEntry.parse(message.entries).fromServer(serverProtocolVersionState.value)
                providerCatalogState.value = entries
                catalogEpoch = epoch
                catalogOrigin = socketOrigin
                providerCatalogLiveState.value = socketOrigin != null
            }
            is ServerMessage.SessionControls -> ifCurrent(webSocket) {
                sessionControlsState.value = sessionControlsState.value + (message.sessionId to message)
            }
            // AND-USG (use-tether.ts, GH #346): the newest frame per account; an older stamp never replaces a held one.
            is ServerMessage.AccountUsage -> ifCurrent(webSocket) {
                accountUsageFramesState.update { held -> AccountUsageFrames.hold(held, message) }
            }
            // T7.2: use-tether.ts:1076-1111. A snapshot replaces the catalog and ends "busy"; a result
            // keeps the snapshot and shows its message. Display state only: nothing here sends.
            is ServerMessage.CodexControls -> ifCurrent(webSocket) {
                synchronized(lock) {
                    val current = codexControlsState.value[message.sessionId]
                    codexControlsState.value = codexControlsState.value +
                        (message.sessionId to ProviderControlsState(CodexSnapshot.parse(message.snapshot), false, current?.message))
                }
            }
            is ServerMessage.CodexControlResult -> ifCurrent(webSocket) {
                synchronized(lock) {
                    if (!message.ok) modeMemory.controlFailed(message.sessionId)
                    val current = codexControlsState.value[message.sessionId]
                    codexControlsState.value = codexControlsState.value +
                        (message.sessionId to ProviderControlsState(current?.snapshot, false, LabelText.clean(message.message, MAX_CONTROL_MESSAGE)))
                }
            }
            is ServerMessage.OpencodeControls -> ifCurrent(webSocket) {
                synchronized(lock) {
                    val current = opencodeControlsState.value[message.sessionId]
                    opencodeControlsState.value = opencodeControlsState.value +
                        (message.sessionId to ProviderControlsState(OpencodeSnapshot.parse(message.snapshot), false, current?.message))
                }
            }
            is ServerMessage.OpencodeControlResult -> ifCurrent(webSocket) {
                synchronized(lock) {
                    if (!message.ok) modeMemory.controlFailed(message.sessionId)
                    val current = opencodeControlsState.value[message.sessionId]
                    opencodeControlsState.value = opencodeControlsState.value +
                        (message.sessionId to ProviderControlsState(current?.snapshot, false, LabelText.clean(message.message, MAX_CONTROL_MESSAGE)))
                }
            }
            // T6.2: use-tether.ts:909-921. A fresh summary drops the session's cached hunks.
            is ServerMessage.WorktreeDiff -> ifCurrent(webSocket) {
                worktreeDiffsState.value = worktreeDiffsState.value + (message.sessionId to message.diff)
                if (gitFileDiffsState.value.containsKey(message.sessionId)) {
                    gitFileDiffsState.value = gitFileDiffsState.value + (message.sessionId to emptyMap())
                }
            }
            // T9.1: use-tether.ts:918-921 (keyed by the snapshot's own sessionId) and 940-941.
            // ta-dl4: kept only for a known session (the L3 rule), so server-sent ids cannot grow them.
            is ServerMessage.WorktreeScripts -> ifCurrent(webSocket) {
                val id = (message.snapshot["sessionId"] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content
                if (!id.isNullOrEmpty() && knownSessionLocked(id)) worktreeScriptsState.value = worktreeScriptsState.value + (id to message.snapshot)
            }
            is ServerMessage.ChangeRequest -> ifCurrent(webSocket) {
                if (knownSessionLocked(message.sessionId)) {
                    changeRequestsState.value = changeRequestsState.value + (message.sessionId to ChangeRequestReading(message.changeRequest, message.unknown))
                }
            }
            // ta-coik.14: use-tether.ts:922-926, one reply per session (the last one wins); ta-dl4's rule.
            is ServerMessage.WorktreeLogs -> ifCurrent(webSocket) {
                if (knownSessionLocked(message.sessionId)) {
                    val lines = message.lines.takeLast(MAX_WORKTREE_LOG_LINES).map { it.take(MAX_WORKTREE_LOG_LINE_CHARS) }
                    worktreeLogsState.value = worktreeLogsState.value +
                        (message.sessionId to WorktreeLogsReading(message.name, lines, message.dropped))
                }
            }
            // T8.5: use-tether.ts:1171-1193, both replies into the one bounded list.
            // T8.5: use-tether.ts:1194-1198, keyed by sourceId so a second request replaces the first.
            is ServerMessage.HandoffBrief -> ifCurrent(webSocket) {
                handoffBriefsState.update { it + (message.sourceId to HandoffBriefReading(message.sourceId, message.brief, message.markdown, message.instruction)) }
            }
            is ServerMessage.MetadataDraftResult -> ifCurrent(webSocket) { addMetadataDraft(PendingMetadataDraft(message.requestId, message.result)) }
            is ServerMessage.MetadataDraftError -> ifCurrent(webSocket) {
                addMetadataDraft(PendingMetadataDraft(message.requestId, com.tether.app.protocol.MetadataDraft.Failure(message.error)))
            }
            is ServerMessage.GitDiffFile -> ifCurrent(webSocket) {
                if (!requestedGitFileDiffs.remove(message.sessionId to message.path)) return@ifCurrent
                val current = gitFileDiffsState.value
                gitFileDiffsState.value = current + (message.sessionId to ((current[message.sessionId] ?: emptyMap()) + (message.path to message)))
            }
            // T1.1 modeled the full v129 union; frames this client does not act on
            // yet (and Unknown) stay inert, exactly as before.
            else -> Unit
        }
    }

    /**
     * Handshake: `ready` (the server's first frame) -> `hello` -> attach. The
     * native window replaces the old strict `protocolVersion` equality: a server
     * whose ready has no `nativeProtocolFloor` (v128 and older) or whose window
     * excludes this app halts here; otherwise the `hello` reply is authoritative
     * (a later `version_mismatch` still halts).
     */
    private fun onReady(webSocket: WebSocket, message: ServerMessage.Ready) {
        trace.mark("ready")
        // The hello goes out first, before any other frame of this epoch. It is
        // sent directly: ordinary frames wait for handshakeDone.
        webSocket.send(ClientMessage.Hello(PROTOCOL_VERSION, HELLO_CLIENT_ANDROID).encode())
        Compatibility.evaluate(message.protocolVersion, message.nativeProtocolFloor)?.let {
            haltForVersion(it)
            return
        }
        // §5.5: re-attach every subscribed session and every session that has
        // pending outbound input, from its last good cursor.
        val toAttach: List<Pair<String, Long?>>
        val deferredHydration: List<String>
        synchronized(lock) {
            if (socket !== webSocket) return
            // Published under the same check: a late ready of a socket let go
            // (another server's) can never show its sessions.
            // Moved BEFORE the list so a collector that sees the new list always reads the new count.
            snapshotSeqState.value += 1
            // v175: a press in flight when the link dropped is settled by the replayed state; its refusals stay.
            proposalLocalState.update { current -> current.filterValues { it.refusal != null } }
            // tth-w641: a chat opened from the archived list is not in this list; the open one stays.
            val sent = message.sessions.mapTo(HashSet()) { it.id }
            val kept = sessionsState.value.filter {
                it.id !in sent && it.id in adoptedArchived && (it.id in subscribed || it.id == focusSessionId)
            }
            val listed = message.sessions + kept
            sessionsState.value = listed.sortedByDescending { it.updatedAt }
            listedSessionIds.clear()
            listed.mapTo(listedSessionIds) { it.id }
            // ta-dl4: a session the server no longer lists (and this client is not subscribed to)
            // drops its inspector replies.
            worktreeScriptsState.value = worktreeScriptsState.value.filterKeys(::knownSessionLocked)
            changeRequestsState.value = changeRequestsState.value.filterKeys(::knownSessionLocked)
            worktreeLogsState.value = worktreeLogsState.value.filterKeys(::knownSessionLocked)
            mirrorOriginLocked()?.let { mirrorLink?.sessions(it, listed, full = true) }
            providersState.value = message.providers
            workspaceRootState.value = message.workspaceRoot
            hiddenAgentSessionCountState.value = message.hiddenAgentSessionCount
            serverProtocolVersionState.value = message.protocolVersion
            // A reply cannot arrive on a new socket: both reply maps start over at every hello (use-tether.ts:1194-1197).
            backgroundStopRepliesFlow.value = BackgroundStopReplies(backgroundStopRepliesFlow.value.epoch + 1)
            restartEngineRepliesFlow.value = RestartReplies(restartEngineRepliesFlow.value.epoch + 1)
            handshakeDone = true
            handshakeAt = clock()
            // W7 H1 (R-N3): the link is READY: from here a quiet link is probed while the app is in front.
            armHeartbeatLocked()
            consentOriginState.value = socketOrigin
            publishConsentLocked()
            // A handshake the server accepted is the success that resets backoff.
            backoff.reset()
            val ids = LinkedHashSet<String>()
            // ta-2vm7: what is re-attached is what is kept in memory (the open session and the few before
            // it, at a cold start the ones the last process had open last) and the sessions holding input
            // (below). Every other cursor restored from the mirror is left alone: that session keeps its
            // saved copy until it is opened. The web re-attaches the mounted chat and the sessions with
            // pending input only (use-tether.ts :826-831).
            retention.adopt(recentMirrorSessionsLocked().asReversed()).let(::releaseLocked)
            ids.addAll(subscribed)
            ids.addAll(tracker.attachedSessions().filter { it !in seededFromMirror })
            ids.addAll(seededFromMirror)
            ids.retainAll { retention.isRetained(it) }
            // Only what this server lists (or the open session) is attached; a mirror id the
            // server no longer has would be refused with "That session no longer exists." Pending
            // input (added below) stays exempt.
            ids.retainAll { it in listedSessionIds || it in subscribed }
            seededFromMirror.retainAll(listedSessionIds)
            // Only the store of THIS socket's server: another origin's session
            // ids never reach it (ta-s8q).
            if (pendingOrigin != null && pendingOrigin == socketOrigin) pendingStore.records.mapTo(ids) { it.sessionId }
            // Claimed for this epoch under the lock: an attach() racing this
            // handler (from any thread) is then a no-op instead of a second
            // attach (T0.3 verify).
            attachedThisEpoch.addAll(ids)
            publishAttachedLocked()
            // ta-coik.32 (R3): the open chat (listed by this ready) goes first, with the sessions
            // holding input (their redelivery waits for nothing new); every other one waits for the
            // open chat's snapshot, then goes in the order they were last opened, and the open chat is
            // attached once more, last, so the server watches it. Nothing is dropped.
            deferredAttach?.timer?.cancel()
            deferredAttach = null
            rewatchOnSnapshot = null
            val focus = focusSessionId?.takeIf { it in ids && it in listedSessionIds }
            val first = if (focus == null) {
                ids.toList()
            } else {
                val holding = if (pendingOrigin != null && pendingOrigin == socketOrigin) pendingStore.records.mapTo(HashSet()) { it.sessionId } else emptySet()
                listOf(focus) + ids.filter { it != focus && it in holding }
            }
            if (focus != null) {
                val later = ids.filter { it !in first }.withIndex()
                    .sortedWith(compareByDescending<IndexedValue<String>> { openedAt[it.value] ?: Long.MIN_VALUE }.thenBy { it.index })
                    .map { it.value }
                if (later.isNotEmpty() || first.size > 1) {
                    val waiting = DeferredAttach(webSocket, focus, later.toMutableList(), rewatch = true)
                    waiting.timer = scheduler.schedule(ConnectionTimings.DEFERRED_ATTACH_MAX_WAIT_MS) { releaseDeferredAttach(webSocket) }
                    deferredAttach = waiting
                }
            }
            toAttach = first.map { it to afterSeqForLocked(it) }
            deferredHydration = ids.filter { it !in first }
        }
        parkArchivedPending()
        // On THIS socket only: if it is gone by now, the next one re-attaches.
        for ((sessionId, afterSeq) in toAttach) {
            sendFrameOn(webSocket, ClientMessage.Attach(sessionId, afterSeq))
            requestHydration(sessionId)
        }
        // The saved copies of the sessions whose attach waits are read now all the same.
        deferredHydration.forEach(::requestHydration)
        message.workspaceRoot?.let {
            sendFrameOn(webSocket, ClientMessage.Browse(it))
            sendFrameOn(webSocket, ClientMessage.Discover(it))
        }
        // T15.1 (use-tether.ts:802-807): a new socket starts unsubscribed; a standing Overview wish
        // is replaced from a fresh snapshot before any delta is trusted. On THIS socket only.
        synchronized(lock) { if (socket === webSocket) overviewSync.onReady({ sendOverviewLocked(webSocket, it) }, com.tether.app.protocol.office.officeSupported(serverProtocolVersionState.value)) }
        // ta-q6p r2 (security F1): a registry asked for in this sign-in is asked for again on every
        // new socket, so the list a write is built from is always this socket's. On THIS socket only.
        if (synchronized(lock) { socket === webSocket && providersWanted }) sendFrameOn(webSocket, ClientMessage.ProvidersRequest)
        // ta-2uq (use-tether.ts:798-800): the pre-session catalog for the new-session composer, asked
        // for on every new socket; later changes arrive as the server's pushes. On THIS socket only.
        sendFrameOn(webSocket, ClientMessage.ProvidersSnapshotRequest)
        // T9.3 (use-tether.ts:801): the scheduled actions snapshot, asked for on every new socket;
        // later changes arrive as the server's broadcasts. On THIS socket only.
        sendFrameOn(webSocket, ClientMessage.ScheduledActionsRequest)
        // T8.2 (use-tether.ts 90fbb9f :826-831): redeliver the workspace intent with its requestId
        // (a no-op when none is outstanding). On THIS socket only.
        drainWorkspaceIntent(webSocket)
        // Fresh input filed while the socket was not yet live goes out now, right
        // after the re-attach; an already-transmitted record still waits for its
        // session's snapshot.
        drainPending()
        // Published only once the handshake frames are on the wire: whatever a
        // caller sends after observing Connected is ordered after the re-attach.
        connectionState.value = ConnectionState.Connected
        trace.mark("connected")
    }

    /**
     * §3.1 rule 5, bounded by memory (ta-2vm7): the mirror-restored sessions most recently opened, as
     * many as the retained set has room for. Caller holds [lock].
     */
    private fun recentMirrorSessionsLocked(): List<String> {
        if (seededFromMirror.isEmpty()) return emptyList()
        return seededFromMirror.filter { lastOpenedAt.containsKey(it) && !retention.isRetained(it) }
            .sortedByDescending { lastOpenedAt.getValue(it) }
            .take(retention.room())
    }

    /** Outside the native window: terminal until retryConnection() (user action). */
    private fun haltForVersion(incompatibility: Incompatibility) {
        val ws = synchronized(lock) {
            versionHalt = incompatibility
            cancelTimersLocked()
            detachSocketLocked()
        }
        connectionState.value = ConnectionState.VersionMismatch(incompatibility)
        ws?.close(1000, null)
    }

    /**
     * Snapshot semantics exactly as use-tether.ts: the cursor ALWAYS moves to
     * `throughSeq` and a pending gap resync clears — including a `reset`
     * (cursor was ahead of the journal: throughSeq may be lower) and the v115
     * stateless reply (cursor already at head: no `state`, nothing changed).
     * Only a snapshot WITH state replaces the projection, reconciles pending
     * input and authorises redelivery for its session on this connection.
     * `trimmedBefore` (v115 bounded snapshot) is recorded per session.
     */
    private fun onSnapshot(webSocket: WebSocket, message: ServerMessage.Snapshot) {
        applySnapshot(webSocket, message)
        // R3: the open chat is in: the rest of this socket's re-attach goes out now.
        var rewatch: ClientMessage.Attach? = null
        val release = synchronized(lock) {
            if (socket !== webSocket) return@synchronized false
            val waiting = deferredAttach
            if (waiting != null && waiting.socket === webSocket) {
                waiting.snapshotted.add(message.sessionId)
                return@synchronized waiting.focus == message.sessionId
            }
            // Released by its timer meanwhile: the open chat goes again now that its state is in.
            val pending = rewatchOnSnapshot
            if (pending != null && pending.first === webSocket && pending.second == message.sessionId) {
                rewatchOnSnapshot = null
                rewatch = ClientMessage.Attach(message.sessionId, tracker.cursorFor(message.sessionId))
            }
            false
        }
        rewatch?.let { sendFrameOn(webSocket, it) }
        if (release) {
            trace.mark("open-chat-snapshot")
            releaseDeferredAttach(webSocket)
        }
    }

    /**
     * ta-coik.32 (R3): the re-attach that waited for the open chat's snapshot (or for
     * [ConnectionTimings.DEFERRED_ATTACH_MAX_WAIT_MS]), on [webSocket] only. The open chat goes again
     * last, from its cursor (a stateless reply when nothing changed), so the server watches it; after
     * a timeout without its snapshot that would fetch its state twice, so it waits for that snapshot.
     */
    private fun releaseDeferredAttach(webSocket: WebSocket) {
        val frames = synchronized(lock) {
            val waiting = deferredAttach ?: return
            if (waiting.socket !== webSocket) return
            deferredAttach = null
            waiting.timer?.cancel()
            if (socket !== webSocket || !socketOpen || !handshakeDone) return
            val out = waiting.ids.map { ClientMessage.Attach(it, afterSeqForLocked(it)) }.toMutableList()
            if (waiting.rewatch) {
                if (waiting.focus in waiting.snapshotted) {
                    out += ClientMessage.Attach(waiting.focus, tracker.cursorFor(waiting.focus))
                } else {
                    rewatchOnSnapshot = webSocket to waiting.focus
                }
            }
            out
        }
        frames.forEach { sendFrameOn(webSocket, it) }
    }

    private fun applySnapshot(webSocket: WebSocket, message: ServerMessage.Snapshot) {
        // A frame of a socket let go meanwhile (a sign-in to another server)
        // must not seed a cursor or authorise redelivery on the next one.
        var shown: JsObj? = message.state
        var unretained = false
        val current = synchronized(lock) {
            if (socket !== webSocket) return@synchronized false
            // ta-2vm7: a snapshot for a session that is not kept in memory (an unasked follow-up, or the
            // reply for a session that only holds input) is never published, and leaves no cursor behind:
            // a cursor with no tree would answer the next open with no state and leave it blank.
            if (!retention.isRetained(message.sessionId)) {
                unretained = true
                mirrorOriginForLocked(message.sessionId)?.let { mirrorLink?.snapshot(it, message) }
                seededFromMirror.remove(message.sessionId)
                if (message.sessionId in attachedThisEpoch && holdsInputLocked(message.sessionId)) {
                    // Asked for by the re-attach of a session holding input: its cursor lets the live
                    // acknowledgement of that input land; the state below only reconciles it.
                    tracker.onSnapshot(message.sessionId, message.throughSeq)
                    cursorsWithoutTree.add(message.sessionId)
                } else {
                    tracker.forget(message.sessionId)
                    cursorsWithoutTree.remove(message.sessionId)
                    if (attachedThisEpoch.remove(message.sessionId)) publishAttachedLocked()
                }
                setLiveLocked(message.sessionId, false)
                return@synchronized true
            }
            tracker.onSnapshot(message.sessionId, message.throughSeq)
            mirrorOriginForLocked(message.sessionId)?.let { mirrorLink?.snapshot(it, message) }
            seededFromMirror.remove(message.sessionId)
            val state = message.state
            // A state wins over a saved copy still being read and re-bases the tail; details of
            // turns it still trims stay spliced, exactly as the mirror keeps them.
            if (state != null && mirrorLink != null) shown = sessionStore.rebase(message.sessionId, state, message.trimmedBefore)
            // T6.3: a stateless reply proves the copy held here is at head, so it is live now; a
            // state is live once it is published below (never the copy it replaces).
            if (!message.hasState && message.sessionId in attachedThisEpoch) setLiveLocked(message.sessionId, true)
            true
        }
        if (!current) return
        if (!message.hasState) return
        // The tree is the source of truth and is always kept: live events fold onto it.
        // A state whose required session fields the legacy typed model cannot read
        // leaves no typed projection (the screens show nothing rather than a diverged
        // base); pending input still reconciles against the tree, as on the web.
        val tree = message.state
        val published = shown
        val typed = if (unretained) null else published?.let { sessionStore.adapt(message.sessionId, it) }
        val wrote = unretained || ifCurrent(webSocket) {
            // ta-2vm7: its weight counts against the budget first; the oldest sessions beyond it go (this
            // one too, if it is the oldest and not open).
            releaseLocked(retention.resize(message.sessionId, inboundChars * SessionRetention.HEAP_PER_JSON_CHAR))
            if (retention.isRetained(message.sessionId)) {
                sessionStore.setTrimmedBefore(message.sessionId, message.trimmedBefore)
                if (published != null) sessionStore.publish(message.sessionId, published, typed)
                // SYNC_DESIGN §4.1: only a session attached on THIS socket becomes live (never one the
                // server pushed a snapshot for unasked).
                if (message.sessionId in attachedThisEpoch) setLiveLocked(message.sessionId, true)
            }
        }
        if (!wrote || tree == null) return
        // use-tether.ts:953-984 — the DURABLE acknowledgement, read off the raw
        // journal-folded state exactly as the web does (not the typed view): a key it
        // contains was accepted, whatever it lacks was not and is redelivered below.
        val changed = synchronized(lock) {
            if (socket !== webSocket) return
            val result = PendingInput.reconcileWithSnapshot(pendingStore, message.sessionId, tree)
            var next = result.store
            forgetLocked(result.cleared)
            // Only now is redelivery for this session safe on this connection.
            reconciledSessions.add(message.sessionId)
            // use-tether.ts:975 — never redeliver a key already cleared (tombstoned).
            var discarded = false
            for (record in next.records.filter { it.key in clearedKeys }) {
                next = PendingInput.discardKey(next, record.key).store
                discarded = true
            }
            // ta-coik.19: assigned once, so the chat's rows never show the half-reconciled store.
            pendingStore = next
            result.cleared.isNotEmpty() || discarded
        }
        if (changed) persistPending()
        drainPending()
        // ta-coik.19 (use-tether.ts 90fbb9f :1006-1008): a key this snapshot proves was accepted takes
        // back any failed bubble left from an earlier local give-up.
        retractFailed(PendingInput.acceptedKeys(tree))
    }

    private fun onEvent(webSocket: WebSocket, message: ServerMessage.Event) {
        val event = message.event
        var buffered = false
        var resyncAfter: Long? = null
        var seqlessCleared: CompletableDeferred<Unit>? = null
        val decision = synchronized(lock) {
            // A let-go socket's event: dropped (its cursor and acks are not ours).
            if (socket !== webSocket) return
            val kept = retention.isRetained(message.sessionId)
            var raw = tracker.onEvent(message.sessionId, event.seq, canSend = socketOpen)
            // ta-2vm7: a gap on a session that is not kept in memory (a cursor restored from the mirror
            // and never opened) is not worth an attach, whose snapshot would put its tree back: it
            // forgets the cursor and waits for its next open, which attaches in full.
            if (raw is CursorTracker.Decision.Resync && !kept && message.sessionId !in cursorsWithoutTree) {
                tracker.forget(message.sessionId)
                seededFromMirror.remove(message.sessionId)
                raw = CursorTracker.Decision.AwaitSnapshot
            }
            raw.also { decision ->
                // Only what the cursor folds is mirrored, in frame order (§2.3).
                if (decision == CursorTracker.Decision.Fold) {
                    seqlessCleared = mirrorOriginForLocked(message.sessionId)?.let { mirrorLink?.event(it, message.sessionId, event) }
                    // ta-2vm7: tail counts and weight only for a session kept in memory.
                    if (kept) releaseLocked(retention.grew(message.sessionId, inboundChars * SessionRetention.HEAP_PER_JSON_CHAR))
                    if (kept && event.seq != null && mirrorLink != null) sessionStore.countTail(message.sessionId)
                    // Its saved copy is being read: fold this on top of it when it lands.
                    // ta-705 (4): the JsonElement -> JsObj walk happens only for an event that is
                    // really buffered; every other event is converted once, after the lock (below).
                    if (mirrorLink != null) buffered = sessionStore.bufferIfHydrating(message.sessionId) { eventTreeOf(event.raw) }
                }
                // §3.1 rule 1a applies to the gap resync too (on a gap the cursor is decision.afterSeq).
                if (decision is CursorTracker.Decision.Resync) {
                    resyncAfter = afterSeqForLocked(message.sessionId)
                    // T6.3: events are missing until the resync snapshot lands.
                    setLiveLocked(message.sessionId, false)
                }
            }
        }
        when (decision) {
            CursorTracker.Decision.Ignore,
            CursorTracker.Decision.Drop,
            CursorTracker.Decision.AwaitSnapshot,
            -> return
            is CursorTracker.Decision.Resync -> {
                sendFrameOn(webSocket, ClientMessage.Attach(message.sessionId, resyncAfter))
                return
            }
            CursorTracker.Decision.Fold -> Unit
        }
        // A seqless fold (impossible at v129, §2.3) is shown only once the mirror no longer
        // claims to cover this session: a death right after it then refetches instead of
        // restoring a copy without it. Bounded, so a stuck disk cannot wedge the socket.
        seqlessCleared?.let { cleared ->
            kotlinx.coroutines.runBlocking { withTimeoutOrNull(SEQLESS_CLEAR_WAIT_MS) { cleared.await() } }
        }
        // Live acknowledgement — key alone, never kind.
        val ackedKey = when (event.type) {
            "turn_started" -> event.raw.str("idempotencyKey")
            "queued_message_added" -> event.raw.str("queueId")
            // v155 (delivery L1, D-L141-6 (2)): a steered delivery is the row's acceptance — key alone, same rule.
            "queued_message_delivered" -> event.raw.str("queueId")
            // v192 (W122 OCB-C): a steer OpenCode accepted behind a parked form is the engine's (sent once, never re-sent): same rule.
            "queued_message_deferred" -> event.raw.str("queueId")
            else -> null
        }
        if (ackedKey != null) {
            // use-tether.ts:1022-1040 — acked on the turn STARTING: whatever the turn's
            // outcome later (completed, interrupted, outcome_unknown) it is never re-sent.
            val removed = synchronized(lock) {
                if (socket !== webSocket) return
                val result = PendingInput.ackKey(pendingStore, ackedKey)
                pendingStore = result.store
                if (result.removed) forgetLocked(listOf(ackedKey))
                result.removed
            }
            if (removed) persistPending()
            // ta-coik.19 (use-tether.ts 90fbb9f :1064-1067): even when the record was already gone
            // (given up on locally before this ack), its failed bubble is false now: take it back.
            retractFailed(listOf(ackedKey))
        }
        if (buffered) return
        val tree = synchronized(lock) { sessionStore.tree(message.sessionId) } ?: return
        val closingId = closingRequestId(event)?.takeIf { requestPendingIn(tree, it) }
        val next = try {
            reduce(tree, eventTreeOf(event.raw))
        } catch (e: RuntimeException) {
            // The fold is a line port of events.mjs and, like it, assumes the server's full
            // projection shape (a JS reduce throws on the same malformed base). Never let that
            // take down the socket thread: drop the diverged base and ask for a FULL snapshot
            // (no afterSeq — a cursor-at-head attach would come back stateless).
            val current = ifCurrent(webSocket) { dropForFullResyncLocked(message.sessionId) }
            if (current) sendFrameOn(webSocket, ClientMessage.Attach(message.sessionId, null))
            return
        }
        // tth-9hvv (#5, C2): a closing event that left its request pending was dropped by the fold guard.
        if (closingId != null && requestPendingIn(next, closingId) && healDroppedClose(webSocket, message.sessionId)) return
        // An unchanged projection is the same object (T2.1 Revision 6): nothing to publish.
        var stored = next
        if (next !== tree) {
            raceHook?.invoke(RacePoint.EventFolded, message.sessionId)
            val typed = sessionStore.adapt(message.sessionId, next)
            // ta-2vm7: released (the UI opened other sessions) since the tree was read: nothing to publish,
            // or one orphan tree and adapter would be put back.
            ifCurrent(webSocket) {
                if (retention.isRetained(message.sessionId)) {
                    stored = sessionStore.publish(message.sessionId, next, typed)
                } else {
                    sessionStore.release(message.sessionId)
                }
            }
        }
        // Low-1 (r4): the checkpoint is of the tree that was STORED (the capped one), the object
        // checkpointDue compares against, so a cap never makes checkpoints skip.
        event.seq?.let { seq -> maybeCheckpoint(webSocket, message.sessionId, seq, event.type, stored) }
    }

    /**
     * §2.4 local checkpoint: once the tail since the base passes [JournalMirror.checkpointEvery]
     * events (or [JournalMirror.checkpointAtTurnEnd] at a `turn_end`), the folded [tree] through
     * [seq] becomes the mirrored base. The mirror accepts it only if its cursor is exactly [seq]
     * (so a tree that folded anything the DB does not hold is never stored).
     */
    private fun maybeCheckpoint(webSocket: WebSocket, sessionId: String, seq: Long, type: String, tree: JsObj) {
        val link = mirrorLink ?: return
        ifCurrent(webSocket) {
            val origin = mirrorOriginLocked() ?: return@ifCurrent
            if (!sessionStore.checkpointDue(sessionId, type, tree, link.mirror.checkpointEvery, link.mirror.checkpointAtTurnEnd)) return@ifCurrent
            link.mirror.checkpoint(origin, sessionId, seq, tree)
        }
    }

    /**
     * v115 lazy-loaded turns (use-tether.ts `turns-detail`): the full turn projections
     * replace the trimmed stubs in `turnsById`; nothing else changes. Ignored for a
     * session with no projection yet.
     */
    private fun onTurnsDetail(webSocket: WebSocket, message: ServerMessage.TurnsDetail) {
        val tree = synchronized(lock) { sessionStore.tree(message.sessionId) } ?: return
        val turnsById = tree["turnsById"] as? JsObj ?: JsObj.EMPTY
        val next = tree.put("turnsById", turnsById.spread(message.turns))
        val typed = sessionStore.adapt(message.sessionId, next)
        ifCurrent(webSocket) {
            // ta-2vm7: released since (budget, trim): the details have nowhere to go.
            releaseLocked(retention.grew(message.sessionId, inboundChars * SessionRetention.HEAP_PER_JSON_CHAR))
            if (!retention.isRetained(message.sessionId)) return@ifCurrent
            sessionStore.publish(message.sessionId, next, typed)
            mirrorOriginForLocked(message.sessionId)?.let { mirrorLink?.turnsDetail(it, message.sessionId, message.turns, tree) }
            if (mirrorLink != null) sessionStore.addDetails(message.sessionId, message.turns)
        }
    }

    /**
     * A FULL resync's local half (the reducer-throw recovery, and the consent refusals of tth-9hvv):
     * drop the session's diverged base so the next `Attach(id, null)` rebuilds it from a full
     * snapshot (a cursor-at-head attach would come back stateless). Caller holds [lock]. The consent
     * ledger is untouched: nothing about an answer is resent after a resync.
     */
    private fun dropForFullResyncLocked(sessionId: String) {
        sessionStore.drop(sessionId)
        setLiveLocked(sessionId, false)
        // The reducer is the arbiter (§10 C5): the mirrored base goes too.
        mirrorOriginLocked()?.let { mirrorLink?.drop(it, sessionId) }
        forgetSavedCopyLocked(sessionId)
    }

    /** When each session last had a consent-refusal or dropped-close full resync ([clock]): the shared 10 s debounce. */
    private val lastConsentResyncAt = HashMap<String, Long>()

    /**
     * tth-9hvv (#5): the ONE debounced full-resync claim, shared by the consent refusals and the
     * dropped-close heal ([healDroppedClose]), so both draw on the same per-session 10 s window.
     * Returns the live, handshaken socket to send `Attach(id, null)` on (the store already dropped),
     * or null when there is none or the session was resynced within the window. Caller holds [lock].
     */
    private fun claimFullResyncLocked(sessionId: String): WebSocket? {
        val ws = socket
        val now = clock()
        val last = lastConsentResyncAt[sessionId]
        if (ws == null || !socketOpen || !handshakeDone || (last != null && now - last in 0 until CONSENT_RESYNC_DEBOUNCE_MS)) return null
        lastConsentResyncAt[sessionId] = now
        dropForFullResyncLocked(sessionId)
        return ws
    }

    /** The request id a closing event names (question_resolved / question_cancelled / approval_resolved / approval_expired), else null. */
    private fun closingRequestId(event: com.tether.app.protocol.AgentEvent): String? = when (event.type) {
        "question_resolved", "question_cancelled", "approval_resolved", "approval_expired", "session_request_closed" -> event.raw.str("requestId")
        else -> null
    }

    private fun requestPendingIn(tree: JsObj?, requestId: String): Boolean =
        ConsentGuard.pendingQuestion(tree, requestId) != null || ConsentGuard.pendingApproval(tree, requestId) != null

    /**
     * tth-9hvv (#5, C2): a closing event for a request that was pending before the fold and still is
     * after it was dropped by the reducer's turn guard (the cursor has already moved past it, so a
     * cursor attach would come back stateless). Ask for ONE full resync of a kept session; never
     * resend anything. Returns true when the event's tree must not be used.
     */
    private fun healDroppedClose(webSocket: WebSocket, sessionId: String): Boolean {
        val resyncWs = synchronized(lock) {
            if (socket !== webSocket || !retention.isRetained(sessionId)) null else claimFullResyncLocked(sessionId)
        }
        if (resyncWs != null) sendFrameOn(resyncWs, ClientMessage.Attach(sessionId, null))
        return resyncWs != null
    }


    /**
     * Run [write] (a write of the published per-server state) under [lock], and
     * only while [webSocket] is still the current socket: a frame that passed
     * the listener's check just before a sign-in switch (and is still being
     * handled) must not repopulate what the switch cleared. True = written.
     */
    private inline fun ifCurrent(webSocket: WebSocket, write: () -> Unit): Boolean = synchronized(lock) {
        if (socket !== webSocket) return@synchronized false
        write()
        true
    }

    /** Caller holds [lock] (see [ifCurrent]). */
    private fun upsertSessionLocked(session: AgentSession) {
        sessionsState.value = (listOf(session) + sessionsState.value.filter { it.id != session.id })
            .sortedByDescending { it.updatedAt }
        listedSessionIds.add(session.id)
        mirrorOriginLocked()?.let { mirrorLink?.sessions(it, listOf(session), full = false) }
    }

    // tth-w641, guarded by [lock]: chats opened from the archived list.
    private val adoptedArchived = HashSet<String>()

    override fun adoptArchived(session: AgentSession) {
        synchronized(lock) {
            adoptedArchived.add(session.id)
            if (sessionsState.value.none { it.id == session.id }) upsertSessionLocked(session)
        }
        parkArchivedPending()
    }

    /** Caller holds [lock]. */
    private fun archivedLocked(sessionId: String): Boolean = sessionsState.value.any { it.id == sessionId && it.runtimeArchived }

    /**
     * tth-w641: an archived session refuses every send, so its records can never be accepted. They are not dropped: each
     * leaves the pending store for [parked] and shows as a "Not delivered" message to read, copy and dismiss. [also] is a
     * session the server just said is archived, before the list shows it.
     */
    private fun parkArchivedPending(also: String? = null) {
        val given = synchronized(lock) {
            val records = pendingStore.records.filter {
                it.key !in refusing && (it.sessionId == also || archivedLocked(it.sessionId))
            }
            if (records.isEmpty()) return
            forgetLocked(records.map { it.key })
            for (record in records) {
                attachmentUploads?.release(record.key)
                parked[record.key] = PendingInput.ParkedRecord(record)
                pendingStore = PendingInput.discardKey(pendingStore, record.key).store
            }
            givenUpLocked(records)
        }
        recordFailed(given)
        persistPending()
    }

    // ------------------------------------------------------------------
    // Durable send (§5.6)
    // ------------------------------------------------------------------

    override fun send(sessionId: String, text: String, attachments: List<Attachment>) {
        // T7.4: a message with attachments goes through [sendAttachments] alone (its gates, the
        // frame bound, and the web's rollback when it does not reach the wire).
        if (attachments.isNotEmpty()) {
            emitError(ATTACHMENTS_NOT_SENT_COPY)
            return
        }
        recordAndDrain(PendingInput.KIND_SEND, sessionId, text)
    }

    override fun sendAttachments(
        sessionId: String,
        text: String,
        attachments: List<Attachment>,
        mention: com.tether.app.protocol.DelegateMention?,
        expectedOrigin: String?,
        expectedEpoch: Long?,
        context: com.tether.app.protocol.MessageContext?,
    ): AttachmentSendResult = sendWithUploads(sessionId, text, attachments, emptyList(), mention, expectedOrigin, expectedEpoch, context)

    override fun sendUploaded(
        sessionId: String,
        text: String,
        attachments: List<Attachment>,
        uploadIds: List<String>,
        mention: com.tether.app.protocol.DelegateMention?,
        expectedOrigin: String?,
        expectedEpoch: Long?,
        context: com.tether.app.protocol.MessageContext?,
    ): AttachmentSendResult = sendWithUploads(sessionId, text, attachments, uploadIds, mention, expectedOrigin, expectedEpoch, context)

    private fun sendWithUploads(
        sessionId: String,
        text: String,
        attachments: List<Attachment>,
        requestedUploadIds: List<String>,
        mention: com.tether.app.protocol.DelegateMention?,
        expectedOrigin: String?,
        expectedEpoch: Long?,
        requestedContext: com.tether.app.protocol.MessageContext?,
    ): AttachmentSendResult {
        if (attachments.isEmpty()) return AttachmentSendResult.Empty
        // W110 (lib/protocol.ts :1236-1237): a v183 `context` never goes to a server below 183.
        val context = requestedContext?.takeIf { messageContextSupported(serverProtocolVersionState.value) }
        if (sessionId.isEmpty()) return AttachmentSendResult.Locked
        // A2: ids only when there is a ledger and every attachment was uploaded at pick (the ledger re-checks the
        // origin and session when it binds them below); anything else is the inline frame, never both.
        val hub = attachmentUploads
        val uploadIds = if (hub != null && requestedUploadIds.size == attachments.size) requestedUploadIds else emptyList()
        // The frame is built and measured before the lock is taken (it can be megabytes); nothing in
        // it depends on the state the lock guards, and the key is fresh.
        val key = PendingInput.newKey()
        // A3: a running turn QUEUES the photos (one `queue-add` carrying ids, never a `send`, never inline bytes: R2).
        // This is read once here to build the frame and decided again under the lock below.
        val queueHint = turnRunning(sessionId)
        if (queueHint && (uploadIds.isEmpty() || mention != null)) return AttachmentSendResult.NotQueueable
        val frame = if (queueHint) {
            ClientMessage.QueueAdd(sessionId, key, text, uploadIds, context).encode()
        } else if (uploadIds.isEmpty()) {
            ClientMessage.Send(sessionId, text, key, attachments, mention, context = context).encode()
        } else {
            ClientMessage.Send(sessionId, text, key, null, mention, uploadIds, context).encode()
        }
        val frameBytes = AttachmentFrame.utf8Length(frame)
        if (frameBytes > AttachmentFrame.MAX_SEND_FRAME_BYTES) return AttachmentSendResult.TooLarge
        var evicted = GivenUp.NONE
        val result = synchronized(lock) {
            val link = AttachmentLink(
                socketBound = socket != null,
                socketOrigin = socketOrigin,
                socketOpen = socketOpen,
                handshakeDone = handshakeDone,
                pendingLoaded = pendingLoaded,
                halted = haltedLocked(),
                pendingOrigin = pendingOrigin,
            )
            attachmentLinkRefusal(link, expectedOrigin)?.let { return@synchronized it }
            // ta-2ew (R3): a first message bound to its create's socket goes on that socket only.
            if (expectedEpoch != null && expectedEpoch != epoch) return@synchronized AttachmentSendResult.NotConnected
            val ws = socket ?: return@synchronized AttachmentSendResult.NotConnected
            // ta-coik.25: nothing about the session's liveness, listing, read-only or handed-off
            // state refuses (an archived one is filed and parked below): the web's filePending puts the send on any open socket (use-tether.ts
            // 90fbb9f :643-695), a session whose snapshot has not landed included, and the server
            // answers a refusal with an `error`. Only what the web's composer decides stays: `busy`
            // is the projection's activeTurnId (chat-view.tsx :1968, :3238-3241), and a delegate
            // mention must still be offered (T7.3).
            val session = sessionsState.value.firstOrNull { it.id == sessionId }
            val queue = turnRunning(sessionId)
            // A3: a queued message needs ids (R2: no inline queue-add, an old server cannot take them) and carries no mention.
            if (queue && (uploadIds.isEmpty() || mention != null)) return@synchronized AttachmentSendResult.NotQueueable
            val kind = if (queue) PendingInput.KIND_QUEUE else PendingInput.KIND_SEND
            if (mention != null && session != null && !CommandGuard.mentionOffered(session, mention, providerCatalogState.value)) return@synchronized AttachmentSendResult.NotOffered
            // ta-coik.3 (use-tether.ts filePending :643-695): filed in the pending store under the key
            // the frame carries, then ONE drain puts every sendable record on the wire oldest-first, so
            // an earlier message to this session that may go now goes ahead of it (no app-only
            // refusal while one waits). The record keeps its attachments in memory only
            // (without an [attachmentSpool] toPersistable leaves out every record that carries them, as the
            // web's does; with one their bytes are spooled to app-private storage by the next persist), and it is
            // redelivered like any record: after its session's snapshot is reconciled on a new
            // connection, under the same key, until MAX_TRIES / MAX_AGE_MS (expireRecords).
            val added = PendingInput.addRecord(pendingStore, key, kind, sessionId, text, clock(), attachments, mention, context)
            // A2: bind the uploaded photos to this record (a refusal = they are not this message's: it goes inline).
            val bound = uploadIds.isNotEmpty() && hub!!.bind(uploadIds, key, kind, expectedOrigin ?: socketOrigin, sessionId)
            // A3: a queue-add whose photos could not be bound is withdrawn, never sent inline.
            if (queue && !bound) {
                pendingStore = PendingInput.discardKey(added.store, key).store
                forgetLocked(listOf(key))
                return@synchronized AttachmentSendResult.NotLive
            }
            // tth-w641: an archived chat gets nothing on the wire. The message is filed, then parked below as "Not delivered".
            if (archivedLocked(sessionId)) {
                forgetLocked(added.evicted.map { it.key })
                evicted = givenUpLocked(added.evicted)
                pendingStore = added.store
                return@synchronized AttachmentSendResult.Sent
            }
            val inlineFrame = if (uploadIds.isEmpty()) frame else ClientMessage.Send(sessionId, text, key, attachments, mention, context = context).encode()
            val drain = PendingInput.sendableRecords(added.store, reconciledSessions).filter { it.key !in refusing && !archivedLocked(it.sessionId) }.mapNotNull { record ->
                // Not bound to uploads: the inline frame built above. Bound: whatever its uploads allow now.
                if (record.key == key && !bound) return@mapNotNull record.key to inlineFrame
                frameForRecord(record)?.let { record.key to it.encode() }
            }
            // The socket closes rather than queue past its bound (TetherWebSocket.MAX_QUEUE_BYTES):
            // frames that would pass it now are not handed over, and nothing is filed. Frames sent
            // outside this lock can still grow the queue before the sends below (rare): the socket
            // then refuses, closing.
            attachmentQueueRefusal(ws.queueSize(), drain.sumOf { AttachmentFrame.utf8Length(it.second) })?.let { return@synchronized it }
            forgetLocked(added.evicted.map { it.key })
            evicted = givenUpLocked(added.evicted)
            val sent = ArrayList<String>()
            for ((recordKey, encoded) in drain) {
                if (!ws.send(encoded)) break
                sent += recordKey
            }
            // ta-coik.19: the store is assigned once, so the chat never shows a bubble for a send
            // the rollback below withdraws (use-tether.ts 90fbb9f :677-683: no bubble for it).
            val marked = PendingInput.markSent(added.store, sent, clock())
            // A2: this message's photos are still uploading: it is held in the store (never sent half-way), and
            // goes out by id when they are stored (or is given up on if one fails).
            // tth-xyp9: a photo that already failed at pick time is held too, so [failUploads] below turns it into
            // the failed-upload bubble (reason + Retry) - never NotConnected, which the composer words as a link problem.
            val held = bound && key !in sent && hub!!.gate(key).let { it is UploadGate.Waiting || it is UploadGate.Failed }
            if (key !in sent && !held) {
                if (bound) hub!!.unbind(key)
                // The web's rollback: a record with attachments that did not reach the wire is
                // withdrawn (the composer keeps the text and the files), never left to deliver later.
                pendingStore = PendingInput.discardKey(marked, key).store
                forgetLocked(listOf(key))
                return@synchronized AttachmentSendResult.NotConnected
            }
            pendingStore = marked
            AttachmentSendResult.Sent
        }
        if (evicted.records.isNotEmpty()) emitError(queueFullNotice(evicted.records.size))
        // ta-coik.19 (use-tether.ts 90fbb9f :648): surfaced as failed bubbles, not dropped silently.
        recordFailed(evicted)
        if (result == AttachmentSendResult.Sent) parkArchivedPending()
        if (result == AttachmentSendResult.Sent || result == AttachmentSendResult.NotConnected) persistPending()
        if (result == AttachmentSendResult.Sent && uploadIds.isNotEmpty()) failUploads()
        // Web #135: an attachment frame is large and never persisted, so a half-open socket
        // swallowing it is the worst case — probe right away.
        if (result == AttachmentSendResult.Sent) probeLink()
        return result
    }

    /** A3: the session's projection has an open turn (the web's `busy`: chat-view.tsx :1968). */
    private fun turnRunning(sessionId: String): Boolean = sessionStore.tree(sessionId)?.get("activeTurnId") is JsStr

    override fun queueAdd(sessionId: String, text: String) {
        recordAndDrain(PendingInput.KIND_QUEUE, sessionId, text)
    }

    override fun sendWithContext(sessionId: String, text: String, context: com.tether.app.protocol.MessageContext?) {
        recordAndDrain(PendingInput.KIND_SEND, sessionId, text, context = context)
    }

    override fun queueAddWithContext(sessionId: String, text: String, context: com.tether.app.protocol.MessageContext?) {
        recordAndDrain(PendingInput.KIND_QUEUE, sessionId, text, context = context)
    }

    /**
     * ta-8cv r2 (security F1): the draft composer's first message, recorded in the SAME step that
     * checks, under the lock, that the outbox, the live socket and [expectedOrigin] are one server and
     * the socket is still the create's ([expectedEpoch]); a sign-in switch (login / pair, on IO)
     * therefore cannot slip between the check and the record and file it in another server's outbox.
     */
    override fun sendFirst(sessionId: String, text: String, expectedOrigin: String, expectedEpoch: Long, key: String?): Boolean {
        var evicted = GivenUp.NONE
        val recorded = synchronized(lock) {
            if (pendingOrigin != expectedOrigin || socketOrigin != expectedOrigin || socket == null) return@synchronized false
            if (epoch != expectedEpoch || haltedLocked()) return@synchronized false
            val session = sessionsState.value.firstOrNull { it.id == sessionId } ?: return@synchronized false
            if (session.readOnly || !session.handedOffTo.isNullOrEmpty()) return@synchronized false
            evicted = recordLocked(PendingInput.KIND_SEND, sessionId, text, null, null, key = key)
            true
        }
        if (recorded) afterRecord(evicted)
        return recorded
    }

    /**
     * T7.3: a delegated send (v103 `send.mention`), recorded like any send (use-tether.ts sendText with a
     * mention is the same durable path). r2: in ONE step under the lock, the same one that records it:
     * drawn for the server the outbox belongs to ([expectedOrigin] = [pendingOrigin], and the socket's,
     * when there is one: a switch can never slip between the check and the record); the session listed
     * and neither read-only nor handed off (the web's composer locks; in an archived session the record is parked, never
     * sent); the mention one the catalog that server pushed
     * offers it. Otherwise nothing is recorded.
     */
    override fun sendDelegated(sessionId: String, text: String, attachments: List<Attachment>, mention: com.tether.app.protocol.DelegateMention, expectedOrigin: String?): MentionResult {
        // T7.4: a delegation that carries attachments is [sendAttachments]'s (never the outbox's).
        if (attachments.isNotEmpty()) {
            emitError(ATTACHMENTS_NOT_SENT_COPY)
            return MentionResult.Locked
        }
        var evicted = GivenUp.NONE
        val result = synchronized(lock) {
            val owner = pendingOrigin
            // ta-coik.69: a delegation drawn with no server recorded (expectedOrigin null: offline) is recorded in
            // the outbox that is bound to a server (the web's filePending queues on any socket state); only a
            // key drawn for a DIFFERENT server, an unbound outbox, or a socket of another server refuses.
            if (owner == null || (expectedOrigin != null && owner != expectedOrigin) || (socketOrigin != null && socketOrigin != owner)) return@synchronized MentionResult.NotLive
            val session = sessionsState.value.firstOrNull { it.id == sessionId } ?: return@synchronized MentionResult.Locked
            if (session.readOnly || !session.handedOffTo.isNullOrEmpty()) return@synchronized MentionResult.Locked
            if (!CommandGuard.mentionOffered(session, mention, providerCatalogState.value)) return@synchronized MentionResult.NotOffered
            evicted = recordLocked(PendingInput.KIND_SEND, sessionId, text, null, mention)
            MentionResult.Sent
        }
        if (result != MentionResult.Sent) return result
        afterRecord(evicted)
        return result
    }

    /** use-tether.ts:630 filePending: mint, record, persist, then one drain puts it on the wire. */
    private fun recordAndDrain(
        kind: String,
        sessionId: String,
        text: String,
        attachments: List<Attachment>? = null,
        mention: com.tether.app.protocol.DelegateMention? = null,
        context: com.tether.app.protocol.MessageContext? = null,
    ) {
        val evicted = synchronized(lock) { recordLocked(kind, sessionId, text, attachments, mention, context) }
        afterRecord(evicted)
    }

    /** Mint a key and file the record in the pending store. Caller holds [lock]; returns the evicted records. */
    private fun recordLocked(
        kind: String,
        sessionId: String,
        text: String,
        attachments: List<Attachment>?,
        mention: com.tether.app.protocol.DelegateMention?,
        context: com.tether.app.protocol.MessageContext? = null,
        /** v201: the key `create.firstSlash` already named; null mints one. */
        key: String? = null,
    ): GivenUp {
        val result = PendingInput.addRecord(pendingStore, key ?: PendingInput.newKey(), kind, sessionId, text, clock(), attachments, mention, context)
        pendingStore = result.store
        forgetLocked(result.evicted.map { it.key })
        return givenUpLocked(result.evicted)
    }

    /** The outside-the-lock half of a record: the eviction notice, the persist, one drain. */
    private fun afterRecord(evicted: GivenUp) {
        if (evicted.records.isNotEmpty()) {
            emitError(queueFullNotice(evicted.records.size))
        }
        // ta-coik.19 (use-tether.ts 90fbb9f :648): surfaced as failed bubbles, not dropped silently.
        recordFailed(evicted)
        persistPending()
        drainPending()
    }

    // use-tether.ts:1583-1600 — both withdrawal paths reconcile the pending store FIRST:
    // the server no-ops a queue-edit / queue-remove for a queueId it never accepted.
    override fun queueEdit(sessionId: String, queueId: String, text: String) {
        val changed = synchronized(lock) {
            val next = PendingInput.editText(pendingStore, queueId, text)
            (next !== pendingStore).also { pendingStore = next }
        }
        if (changed) persistPending()
        val frame = if (releasesAsStored(sessionId, queueId, text)) {
            ClientMessage.QueueEdit(sessionId, queueId, release = true)
        } else {
            ClientMessage.QueueEdit(sessionId, queueId, text)
        }
        sendFrame(frame)
    }

    /**
     * tth-w641: "Send again" on a held row whose text is as stored sends `release`, not the text. No protocol number names the
     * servers that read `release`, so it is used only where the text form cannot serve: a row a reopen held (only such a server
     * writes that reason), and a stored text every server refuses (empty: a message of only files; or over the frame's cap).
     * Every other held row keeps the text form, which old and new servers both release.
     */
    private fun releasesAsStored(sessionId: String, queueId: String, text: String): Boolean {
        val row = sessionStore.projections.value[sessionId]?.queuedMessages?.firstOrNull { it.queueId == queueId } ?: return false
        if (!row.held || row.text != text) return false
        return row.isReopenHeld || text.isEmpty() || text.toByteArray(Charsets.UTF_8).size > QUEUE_TEXT_MAX_BYTES
    }

    override fun queueRemove(sessionId: String, queueId: String) {
        val discarded = synchronized(lock) {
            val result = PendingInput.discardKey(pendingStore, queueId)
            if (result.removed) forgetLocked(listOf(queueId))
            pendingStore = result.store
            result.removed
        }
        if (discarded) persistPending()
        sendFrame(ClientMessage.QueueRemove(sessionId, queueId))
    }

    /**
     * use-tether.ts:570 drainPending: everything [PendingInput.sendableRecords] lets
     * out over THIS connection, oldest-first, each under its own record key — so a
     * redelivery is always the SAME idempotencyKey / queueId (server dedupe,
     * session-manager.mjs:2520) and never a second new turn. Waits for the
     * handshake and for the persisted store to be restored. Only on a socket
     * opened for the store's own origin, and only on the socket the frames were
     * computed for: if it goes meanwhile, the frames are dropped (they count as
     * one attempt and wait for that origin's next snapshot), never handed to
     * whatever socket is live next (ta-s8q).
     */
    private fun drainPending() {
        failUploads()
        // A send filed for a chat already archived never waits to go out after a Reopen.
        parkArchivedPending()
        val ws: WebSocket
        val frames: List<ClientMessage>
        val records: List<PendingRecord>
        synchronized(lock) {
            if (!pendingLoaded || !socketOpen || !handshakeDone) return
            if (pendingOrigin == null || pendingOrigin != socketOrigin) return
            ws = socket ?: return
            // A2: a record whose photos are still uploading is held (no frame), not marked as tried.
            val sendable = PendingInput.sendableRecords(pendingStore, reconciledSessions)
                .filter { it.key !in refusing && !archivedLocked(it.sessionId) }
                .mapNotNull { record -> frameForRecord(record)?.let { record to it } }
            if (sendable.isEmpty()) return
            pendingStore = PendingInput.markSent(pendingStore, sendable.map { it.first.key }, clock())
            frames = sendable.map { it.second }
            records = sendable.map { it.first }
        }
        raceHook?.invoke(RacePoint.DrainComputed, frames)
        for ((record, frame) in records.zip(frames)) sendRecordOn(ws, record, frame)
        persistPending()
    }

    /** [sendFrameOn] for a pending record: one an archive parked (or anything else dropped) since the drain read it stays. */
    private fun sendRecordOn(expected: WebSocket, record: PendingRecord, message: ClientMessage) {
        val text = message.encode()
        synchronized(lock) {
            if (socket !== expected || !socketOpen || !handshakeDone) return
            if (archivedLocked(record.sessionId) || pendingStore.records.none { it.key == record.key }) return
            sendLocked(expected, message, text)
        }
    }

    /**
     * The frame a pending record goes out as, under its own key (a redelivery is the SAME key), or null while it
     * must be held: its photos are still uploading (A2), or one failed (that record is given up on by
     * [failUploads], never sent). A record whose uploads are all stored carries `attachmentIds` and NO inline
     * bytes; one whose server has no upload route (R2, an idle send only) goes inline as it always did.
     */
    private fun frameForRecord(record: PendingRecord): ClientMessage? {
        val gate = attachmentUploads?.gate(record.key) ?: UploadGate.None
        // W110 (lib/protocol.ts :1236-1237): a v183 `context` never goes to a server below 183, a redelivery included.
        val context = record.context?.takeIf { messageContextSupported(serverProtocolVersionState.value) }
        return when (gate) {
            UploadGate.Waiting, is UploadGate.Failed -> null
            is UploadGate.Ready ->
                if (record.kind == PendingInput.KIND_SEND) ClientMessage.Send(record.sessionId, record.text, record.key, null, record.mention, gate.ids, context)
                else ClientMessage.QueueAdd(record.sessionId, record.key, record.text, gate.ids, context)
            UploadGate.Inline, UploadGate.None ->
                if (record.kind == PendingInput.KIND_SEND) {
                    ClientMessage.Send(record.sessionId, record.text, record.key, record.attachments, record.mention, context = context)
                } else {
                    ClientMessage.QueueAdd(record.sessionId, record.key, record.text, context = context)
                }
        }
    }

    /**
     * A2: a record whose photo failed to upload for good is withdrawn from the store (never sent without its
     * photos, never retried automatically) and shown as a failed bubble that says why; the composer's text is
     * in the bubble. Nothing is sent. Cheap when no upload is bound.
     */
    private fun failUploads() {
        val hub = attachmentUploads ?: return
        val details = HashMap<String, Pair<String, Boolean>>()
        val gone = synchronized(lock) {
            if (!pendingLoaded) return
            val bad = pendingStore.records.mapNotNull { r -> (hub.gate(r.key) as? UploadGate.Failed)?.let { r to it } }
            if (bad.isEmpty()) return
            var store = pendingStore
            for ((record, failed) in bad) {
                store = PendingInput.discardKey(store, record.key).store
                details[record.key] = failed.reason to failed.retryable
            }
            pendingStore = store
            forgetLocked(bad.map { it.first.key })
            givenUpLocked(bad.map { it.first })
        }
        recordFailed(gone, FailedSendReason.Upload, details)
        persistPending()
    }

    private suspend fun sweeperLoop() {
        while (scope.isActive) {
            delay(sweepIntervalMs)
            if (synchronized(lock) { stopped }) continue
            val now = clock()
            // Half-open detection: socket OPEN + oldest in-flight record older
            // than 8 s + no inbound frame of ANY kind for 8 s -> force-close.
            val toCancel = synchronized(lock) {
                // T8.2 (use-tether.ts 90fbb9f :1273-1285): an unconfirmed workspace intent is the
                // same evidence as an unacknowledged prompt.
                val oldestInFlight = maxOf(
                    PendingInput.oldestInFlightAge(pendingStore, now).toDouble(),
                    PendingWorkspace.inFlightAge(workspaceIntent, now.toDouble()),
                )
                if (
                    socketOpen &&
                    oldestInFlight > PendingInput.UNACKED_CLOSE_MS &&
                    now - lastInboundAt > PendingInput.UNACKED_CLOSE_MS
                ) {
                    socket
                } else {
                    null
                }
            }
            toCancel?.let { dropSocket(it, LinkClose.HalfOpen) }
            // T8.2 (:1286-1294): a single lost `discover` on a live link is redelivered once it has
            // gone unconfirmed past the watchdog window (an idempotent read subscription).
            val redeliverOn = synchronized(lock) {
                val ws = socket
                if (ws != null && socketOpen && PendingWorkspace.isDrainDue(workspaceIntent, now.toDouble())) {
                    workspaceIntent = PendingWorkspace.resetInFlight(workspaceIntent)
                    ws
                } else {
                    null
                }
            }
            redeliverOn?.let { drainWorkspaceIntent(it) }
            val unsent = synchronized(lock) {
                val result = PendingInput.expireRecords(pendingStore, now)
                pendingStore = result.store
                forgetLocked(result.unsent.map { it.key })
                givenUpLocked(result.unsent)
            }
            if (unsent.records.isNotEmpty()) {
                emitError(undeliveredMessage(unsent.records))
                // ta-coik.19 (use-tether.ts 90fbb9f :1304): render as failed bubbles, not just a banner.
                recordFailed(unsent)
                persistPending()
            }
            drainPending()
            // ta-coik.19 (use-tether.ts 90fbb9f :1316): promote `sending` -> `waiting for link` as the
            // watchdog window elapses with no inbound frame.
            synchronized(lock) { publishPendingSends() }
            // T8.2 (:1317): promote `opening` -> `stalled` (couldn't open — retrying) likewise.
            synchronized(lock) { publishWorkspaceSelectLocked() }
        }
    }

    /**
     * T8.2 (use-tether.ts 90fbb9f :431-441 syncWorkspaceSelect): the picker's view of the workspace
     * intent, from the slot and the link. Equal statuses publish nothing. Caller holds [lock].
     */
    private fun publishWorkspaceSelectLocked() {
        val described = PendingWorkspace.describeIntent(
            workspaceIntent,
            JsObj.of(
                "now" to js(clock()),
                "socketOpen" to js(socketOpen),
                "lastServerFrameAt" to js(lastInboundAt),
            ),
        )
        workspaceSelectState.value = described?.let {
            WorkspaceSelectStatus(
                cwd = (it["cwd"] as? JsStr)?.value.orEmpty(),
                requestId = (it["requestId"] as? JsStr)?.value.orEmpty(),
                phase = if ((it["phase"] as? JsStr)?.value == "opening") WorkspaceSelectStatus.Phase.Opening else WorkspaceSelectStatus.Phase.Stalled,
            )
        }
    }

    /**
     * T8.2 (use-tether.ts 90fbb9f :604-621 drainWorkspaceIntent): (re)transmit the intent on [webSocket]
     * once it is the live, handshaken socket — a plain `browse` (the shared listing stays fresh) and
     * the correlated `discover` with the latest watch set — then probe the link, since a send on a
     * half-open socket succeeds silently. Nothing outstanding, or not live: nothing is sent.
     */
    private fun drainWorkspaceIntent(webSocket: WebSocket): Boolean {
        synchronized(lock) {
            val intent = workspaceIntent ?: return false
            if (socket !== webSocket || !socketOpen || !handshakeDone) return false
            val cwd = (intent["cwd"] as? JsStr)?.value ?: return false
            val requestId = (intent["requestId"] as? JsStr)?.value ?: return false
            val watch = LinkedHashSet<String>().apply { add(cwd); addAll(discoverWatch) }.toList()
            if (!webSocket.send(ClientMessage.Browse(cwd).encode())) return false
            if (!webSocket.send(ClientMessage.Discover(cwd, discoverLastSeen, watch, requestId).encode())) return false
            workspaceIntent = PendingWorkspace.markSent(intent, clock().toDouble())
            publishWorkspaceSelectLocked()
        }
        probeLink()
        return true
    }

    /** T8.2: no folder navigation outstanding (its timer cancelled, its status gone). Caller holds [lock]. */
    private fun clearBrowseLocked() {
        browseTimer?.cancel()
        browseTimer = null
        browseRequestId = null
        browseStatusState.value = null
    }

    /**
     * ta-coik.19 (use-tether.ts 90fbb9f :409-424 syncPendingState): recompute the chat's send rows
     * from the store and the link (open socket, last inbound frame). Equal rows publish nothing.
     */
    private fun publishPendingSends() {
        val hub = attachmentUploads
        val uploading = HashMap<String, Int>()
        if (hub != null) for (r in pendingStore.records) hub.percentFor(r.key)?.let { uploading[r.key] = it }
        val rows = PendingInput.describePending(pendingStore, clock(), socketOpen, lastInboundAt, uploading)
        val kept = keptKeysLocked()
        pendingSendsState.value = rows.map { row -> row.copy(keptOnDevice = row.key in kept) }
    }

    // ta-delivery §4.1d A.1: the per-record fact "kept on this device". Guarded by [lock]. Recomputed only when the
    // STORED messages change (the store's identity), never on an upload-progress tick or a link change.
    private var keptCacheStore: PendingStore? = null
    private var keptCacheFailed = false
    private var keptCacheDropped: Set<String> = emptySet()
    private var keptCacheKeys: Set<String> = emptySet()

    // Set in both write catch blocks, cleared by a write that succeeds: after a failed write nothing is kept.
    private var lastWriteFailed = false

    // Keys the last SUCCESSFUL current-slot write left out although the projection had taken them (a spool I/O error).
    private var droppedByWrite: Set<String> = emptySet()

    /** Caller holds [lock]. The keys the slot holds or would hold now (empty after a failed write). */
    private fun keptKeysLocked(): Set<String> {
        if (lastWriteFailed) return emptySet()
        if (keptCacheStore !== pendingStore || keptCacheFailed != lastWriteFailed || keptCacheDropped !== droppedByWrite) {
            keptCacheKeys = PendingInput.keptKeys(pendingStore, clearedKeys, attachmentSpool) - droppedByWrite
            keptCacheStore = pendingStore
            keptCacheFailed = lastWriteFailed
            keptCacheDropped = droppedByWrite
        }
        return keptCacheKeys
    }

    /** A slot write threw (true) or succeeded (false): the rows are re-published when the fact changed. */
    private fun noteWrite(failed: Boolean, dropped: Set<String>? = null) {
        synchronized(lock) {
            val before = lastWriteFailed to droppedByWrite
            lastWriteFailed = failed
            if (dropped != null) droppedByWrite = dropped
            if (before != (lastWriteFailed to droppedByWrite)) publishPendingSends()
        }
    }

    /**
     * ta-coik.19 r2: records given up on, with the [failedGeneration] they were computed under (taken
     * in the same locked section that removed them from the store).
     */
    private class GivenUp(val records: List<PendingRecord>, val generation: Long) {
        companion object {
            val NONE = GivenUp(emptyList(), -1L)
        }
    }

    /** Caller holds [lock]. */
    private fun givenUpLocked(records: List<PendingRecord>): GivenUp =
        if (records.isEmpty()) GivenUp.NONE else GivenUp(records, failedGeneration)

    /**
     * ta-coik.19 (use-tether.ts 90fbb9f :450-471 recordFailed): sends given up on, as failed bubbles.
     * r2: published only while the server they were given up on is still the one in force: a switch
     * (or a sign-out) after they were computed, and before this runs, moves [failedGeneration] and
     * they are never shown on the next server's chat.
     */
    private fun recordFailed(
        givenUp: GivenUp,
        reason: FailedSendReason = FailedSendReason.Expired,
        details: Map<String, Pair<String, Boolean>> = emptyMap(),
    ) {
        if (givenUp.records.isEmpty()) return
        raceHook?.invoke(RacePoint.FailedComputed, givenUp.records)
        synchronized(lock) {
            if (givenUp.generation != failedGeneration) return
            val before = failedSendsState.value.mapTo(HashSet()) { it.key }
            updateFailed { PendingInput.recordFailed(it, givenUp.records, reason, details, keep = parked.keys) }
            // tth-87eo: only a row that was really added AND shows Send again keeps its bytes (a row that is not there, or
            // one already failed, keeps what it had); the bound then runs on this write's total.
            if (retainedFailed.retainNew(before, failedSendsState.value, givenUp.records)) reconcileRetainedLocked()
        }
    }

    /**
     * W129 (use-tether.ts, `slash_*`): a slash command refused at admission. Its text is stored as that chat's draft, then
     * the record leaves the pending store (so no drain sends it again) and the text is handed to [refusedCommands]. A draft
     * that cannot be written keeps the record. False (the error reads as any other) without a record.
     */
    private fun takeSlashRefusal(webSocket: WebSocket, message: ServerMessage.ErrorFrame): Boolean {
        val code = message.code?.takeIf { it.startsWith("slash_") } ?: return false
        val sessionId = message.sessionId ?: return false
        val key = message.recordKey ?: return false
        var refused: RefusedCommand? = null
        var handled = false
        ifCurrent(webSocket) {
            val record = pendingStore.records.firstOrNull { it.key == key && it.sessionId == sessionId } ?: return@ifCurrent
            val origin = socketOrigin ?: return@ifCurrent
            handled = true
            if (!refusing.add(key)) return@ifCurrent
            refused = RefusedCommand(sessionId, record.text, origin, code, LabelText.label(message.commandName), LabelText.error(message.message))
        }
        val command = refused ?: return handled
        refusals.trySend(command to key)
        return true
    }

    // Guarded by [lock]: the refused keys whose text is being stored. Held: no drain sends them meanwhile.
    private val refusing = HashSet<String>()

    /** W129: one worker, so refused texts reach the draft store in the order they were refused. */
    private val refusals: kotlinx.coroutines.channels.Channel<Pair<RefusedCommand, String>> by lazy {
        kotlinx.coroutines.channels.Channel<Pair<RefusedCommand, String>>(kotlinx.coroutines.channels.Channel.UNLIMITED).also { queue ->
            scope.launch { for ((command, key) in queue) storeRefusal(command, key) }
        }
    }

    /** The record leaves the pending store only once its text is in the draft; a failed write is said once and tried again. */
    private suspend fun storeRefusal(command: RefusedCommand, key: String) {
        var wait = REFUSAL_RETRY_MS
        while (true) {
            try {
                refusedDrafts?.appendRefused(command.origin, command.sessionId, key, command.text)
                break
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (wait == REFUSAL_RETRY_MS) emitError(tr("The refused command's text could not be saved on this device yet. It stays queued here and is tried again."))
                delay(wait)
                wait = (wait * 2).coerceAtMost(REFUSAL_RETRY_MAX_MS)
            }
        }
        synchronized(lock) {
            refusing.remove(key)
            pendingStore = PendingInput.discardKey(pendingStore, key).store
            forgetLocked(listOf(key))
        }
        persistPending()
        refusedCommandChannel.trySend(command)
    }

    /** v154: the pending record [key] is refused as `supervisor_down` on [webSocket]: failed now, never redelivered. */
    private fun refuseSupervisorDown(webSocket: WebSocket, key: String?) {
        if (key == null) return
        var refused = GivenUp.NONE
        ifCurrent(webSocket) {
            val record = pendingStore.records.firstOrNull { it.key == key } ?: return@ifCurrent
            pendingStore = PendingInput.discardKey(pendingStore, key).store
            forgetLocked(listOf(key))
            refused = givenUpLocked(listOf(record))
        }
        if (refused.records.isEmpty()) return
        recordFailed(refused, FailedSendReason.SupervisorDown)
        persistPending()
    }

    /**
     * ta-coik.19 (use-tether.ts 90fbb9f :479-497 retractFailed): a key the server proves it accepted
     * (a live ack, or a journal-folded snapshot) takes back its "Not delivered" bubble, which would
     * otherwise be false: the record can be given up on locally after the server did journal it.
     */
    private fun retractFailed(keys: Collection<String>) {
        if (keys.isEmpty()) return
        val set = keys as? Set<String> ?: keys.toHashSet()
        updateFailed { current -> current.filter { it.key !in set }.takeIf { it.size != current.size } ?: current }
        unpark(set)
    }

    /** tth-w641: these keys are no longer parked: their slot entries go with the next write. */
    private fun unpark(keys: Collection<String>) {
        val changed = synchronized(lock) { keys.count { parked.remove(it) != null } > 0 }
        if (changed) persistPending()
    }

    /** ta-coik.19 r2: drop every failed bubble and retire their generation. Caller holds [lock]. */
    private fun clearFailedSendsLocked() {
        failedGeneration++
        parked.clear()
        updateFailed { emptyList() }
    }

    // tth-87eo (AW.5): the attachment bytes of failed rows that show Send again, in memory beside failedSendsState.
    // Guarded by [lock]. EVERY write to failedSendsState goes through [updateFailed], so release follows the row.
    private val retainedFailed = RetainedAttachments()

    /** Test seam (tth-87eo): the raw bytes the failed rows retain right now. */
    internal val retainedFailedBytes: Long get() = synchronized(lock) { retainedFailed.totalBytes }

    /** Every write to [failedSendsState] (any exit of a row: Send again, Dismiss, retraction, clear, archive drop, fall-off). */
    private fun updateFailed(transform: (List<FailedSend>) -> List<FailedSend>) {
        synchronized(lock) {
            failedSendsState.update(transform)
            reconcileRetainedLocked()
        }
    }

    /** Caller holds [lock]: prune the bytes to the rows that are there, then apply the one-message bound; a row the bound released loses Send again for good. */
    private fun reconcileRetainedLocked() {
        val released = retainedFailed.reconcile(failedSendsState.value.mapTo(HashSet()) { it.key })
        if (released.isEmpty()) return
        failedSendsState.update { rows -> rows.map { if (it.key in released) it.copy(canSendAgain = false, released = true) else it } }
    }

    /**
     * ta-delivery A9: files the failed bubble's text again under its ORIGINAL key (T5 dedupes a key the server already
     * accepted, a send and a queue-add alike) and drains. The failed row is taken out in the SAME locked step, so a second tap
     * finds nothing. Kind is decided now, not at failure: a running turn queues.
     */
    override fun sendAgain(key: String) {
        var evicted = GivenUp.NONE
        val filed = synchronized(lock) {
            if (!pendingLoaded || haltedLocked()) return@synchronized false
            val row = failedSendsState.value.firstOrNull { it.key == key && it.canSendAgain } ?: return@synchronized false
            if (pendingStore.records.any { it.key == key }) return@synchronized false
            if (sessionsState.value.any { it.id == row.sessionId && it.runtimeArchived }) return@synchronized false
            // A parked delegation goes again as one: a `send` with its mention (a queue-add carries none).
            val mention = parked[key]?.record?.mention
            val running = turnRunning(row.sessionId)
            // A running turn takes no delegated files (as [sendWithUploads]): the row stays.
            if (mention != null && running && row.attachmentCount > 0) return@synchronized false
            val kind = if (running && mention == null) PendingInput.KIND_QUEUE else PendingInput.KIND_SEND
            // A parked reply is filed again with what it answers.
            val context = parked[key]?.record?.context
            // tth-87eo: the retained bytes go back into the new record, which follows the spool rules like any send.
            val attachments = if (row.attachmentCount > 0) retainedFailed.take(key)?.takeIf { it.isNotEmpty() } else null
            if (row.attachmentCount > 0 && attachments == null) return@synchronized false
            if (attachments != null) {
                val hub = attachmentUploads
                val origin = pendingOrigin
                // The old record's ledger rows (failed or stored) go: the key's gate reads only the new uploads.
                hub?.release(key)
                val ids = if (hub == null || origin == null) emptyList() else attachments.map { a ->
                    val raw = runCatching { java.util.Base64.getDecoder().decode(a.data) }.getOrNull()
                    raw?.let { hub.begin(origin, row.sessionId, a.name, a.mediaType, it) }
                }
                val begun = ids.isNotEmpty() && ids.all { it != null }
                // A queue-add carries uploaded ids only (R2): without them it cannot go, and the row stays (bytes put back).
                if (!begun && kind == PendingInput.KIND_QUEUE) {
                    ids.filterNotNull().forEach { hub?.cancelStaged(it) }
                    retainedFailed.retain(key, attachments)
                    return@synchronized false
                }
                val result = PendingInput.addRecord(pendingStore, key, kind, row.sessionId, row.text, clock(), attachments, mention, context)
                if (begun) {
                    // A partial begin (some null) cannot be bound: those that started are cancelled, the record goes inline.
                    if (!hub!!.bind(ids.filterNotNull(), key, kind, origin, row.sessionId)) ids.filterNotNull().forEach { hub.cancelStaged(it) }
                } else {
                    ids.filterNotNull().forEach { hub?.cancelStaged(it) }
                }
                pendingStore = result.store
                clearedKeys.remove(key)
                forgetLocked(result.evicted.map { it.key })
                evicted = givenUpLocked(result.evicted)
                updateFailed { current -> current.filter { it.key != key } }
                return@synchronized true
            }
            val result = PendingInput.addRecord(pendingStore, key, kind, row.sessionId, row.text, clock(), null, mention, context)
            pendingStore = result.store
            clearedKeys.remove(key)
            forgetLocked(result.evicted.map { it.key })
            evicted = givenUpLocked(result.evicted)
            updateFailed { current -> current.filter { it.key != key } }
            true
        }
        if (filed) {
            unpark(listOf(key))
            afterRecord(evicted)
        }
    }

    override fun dismissFailedSend(key: String) {
        updateFailed { current -> current.filter { it.key != key }.takeIf { it.size != current.size } ?: current }
        unpark(listOf(key))
    }

    private fun undeliveredMessage(unsent: List<PendingRecord>): String {
        val first = unsent.first()
        val preview = if (first.text.length > 120) first.text.take(120) + "…" else first.text
        // ta-coik.3: a message given up on with its attachments says so (the web's failed bubble
        // carries the attachment count, use-tether.ts recordFailed).
        val files = first.attachments?.size ?: 0
        if (unsent.size == 1 && files > 0) {
            return undeliveredWithFilesNotice(files, preview)
        }
        return undeliveredNotice(unsent.size, preview)
    }

    /**
     * Cold start (use-tether.ts:1225-1232): adopt the tombstones, then union the
     * persisted records under what this process already holds, never adopting a
     * cleared key. Restored records count as possibly transmitted
     * ([PendingInput.restoredFromPreviousProcess]). A store this process set
     * aside for the same origin ([overlay]) sits between the two: it is exact
     * (a record it holds with tries 0 was never transmitted), so it keeps its
     * counts and attachments. The T1.3 expiry (age, retry cap) runs right here,
     * in the same critical section, so nothing past it can drain first
     * (sendableRecords itself has no age check). Caller holds [lock]; [raw] is
     * [pendingOrigin]'s slot. Returns the expired records, for the notice.
     */
    private class Restore(val expired: List<PendingRecord>, val lost: List<PendingRecord>, val parked: List<PendingInput.ParkedRecord>)

    private fun restorePendingLocked(raw: String?, overlay: SetAsideStore?, refusedStored: Set<String> = emptySet()): Restore {
        val persistedCleared = PendingInput.clearedFromPersisted(raw)
        val cleared = LinkedHashSet(persistedCleared)
        overlay?.let { cleared.addAll(it.cleared) }
        cleared.addAll(clearedKeys)
        cleared.addAll(refusedStored)
        // tth-w641: parked records come back as parked, never as something to send. What memory holds wins.
        val held = (PendingInput.parkedFromPersisted(raw, attachmentSpool) + overlay?.parked.orEmpty() + parked.values)
            .associateBy { it.record.key }
        parked.clear()
        parked.putAll(held)
        cleared.addAll(held.keys)
        clearedKeys = LinkedHashSet(cleared.toList().takeLast(PendingInput.MAX_TOMBSTONES))
        var mine = pendingStore
        if (overlay != null) mine = PendingInput.mergeStores(mine, overlay.store, clearedKeys)
        val disk = fromDiskWithLost(raw)
        forgetLocked(disk.lost.map { it.key })
        val restored = PendingInput.restoredFromPreviousProcess(disk.store, clock())
        var live = PendingInput.mergeStores(mine, restored, clearedKeys)
        // An archived session's records are parked before the age rule: a parked row never falls off the failed list.
        val archived = live.records.filter { it.key !in refusing && archivedLocked(it.sessionId) }
        forgetLocked(archived.map { it.key })
        for (record in archived) {
            attachmentUploads?.release(record.key)
            parked[record.key] = PendingInput.ParkedRecord(record)
            live = PendingInput.discardKey(live, record.key).store
        }
        val expiry = PendingInput.expireRecords(live, clock())
        // ta-coik.19: assigned once, so the expired records never show as pending first.
        pendingStore = expiry.store
        forgetLocked(expiry.unsent.map { it.key })
        pendingLoaded = true
        return Restore(expiry.unsent, disk.lost, parked.values.toList())
    }

    /** use-tether.ts:360 forget: tombstone removed keys, oldest falling off first. Caller holds [lock]. */
    private fun forgetLocked(keys: Collection<String>) {
        if (keys.isEmpty()) return
        clearedKeys.addAll(keys)
        if (clearedKeys.size > PendingInput.MAX_TOMBSTONES) {
            clearedKeys = LinkedHashSet(clearedKeys.toList().takeLast(PendingInput.MAX_TOMBSTONES))
        }
    }

    private val persistMutex = Mutex()

    // Guarded by persistMutex: the version each origin's slot holds.
    private val persistedVersions = HashMap<String, Long>()

    /**
     * Write the store after EVERY change, into its own origin's slot. One
     * DataStore edit replaces the whole payload atomically (temp file +
     * rename), so a crash mid-write leaves the previous complete store, never a
     * torn one. Writes are serialized and conflated: each writes the newest
     * version of the store AND its origin as they are when it runs (so a write
     * queued before a sign-in switch writes nothing of the old store into the
     * new slot), and an older snapshot can never land after a newer one in the
     * same slot (which could resurrect an acked record or drop a new one).
     */
    private fun persistPending() {
        synchronized(lock) {
            if (!pendingLoaded) return
            pendingVersion++
        }
        scope.launch {
            persistMutex.withLock {
                val snapshot = synchronized(lock) {
                    val origin = pendingOrigin
                    if (!pendingLoaded || origin == null) return@withLock
                    PersistSnapshot(origin, pendingVersion, pendingStore, clearedKeys.toList(), parked.values.toList())
                }
                if (snapshot.version <= (persistedVersions[snapshot.origin] ?: 0L)) return@withLock
                try {
                    val payload = PendingInput.withParked(
                        PendingInput.toPersistable(snapshot.store, snapshot.cleared, attachmentSpool),
                        snapshot.parked,
                        attachmentSpool,
                    )
                    settings.writePendingInput(snapshot.origin, payload)
                    persistedVersions[snapshot.origin] = snapshot.version
                    noteWrite(false, snapshot.store.records.map { it.key }.toSet() - PendingInput.persistedKeys(payload))
                    sweepSpool()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    noteWrite(true)
                    // A failed write must never break sending; the in-memory store
                    // still redelivers for the life of the process.
                }
            }
        }
    }

    private fun fromDiskWithLost(raw: String?): PendingInput.Restored {
        val spool = attachmentSpool ?: return PendingInput.Restored(PendingInput.fromPersisted(raw), emptyList())
        return PendingInput.fromPersistedWithLost(raw, spool)
    }

    /**
     * Delete every spooled file no record references (delivered, discarded, expired, wiped, or left by
     * a crash). Referenced = any record in a disk slot, in memory, or in a set-aside store; an
     * unreadable slot aborts the sweep (kept, never deleted unseen). Caller holds [persistMutex], so
     * no persist can land a slot between the read and the delete.
     */
    private suspend fun sweepSpool() {
        val spool = attachmentSpool
        val hub = attachmentUploads
        if ((spool == null || spool.isEmpty()) && (hub == null || hub.isEmpty())) return
        try {
            val keys = HashSet<String>()
            for (origin in settings.pendingInputOrigins()) keys += PendingInput.persistedKeys(settings.readPendingInput(origin))
            keys += PendingInput.persistedKeys(settings.readUnattributedPendingInput())
            synchronized(lock) {
                pendingStore.records.mapTo(keys) { it.key }
                keys.addAll(parked.keys)
                for (aside in setAside.values) {
                    aside.store.records.mapTo(keys) { it.key }
                    aside.parked.mapTo(keys) { it.record.key }
                }
            }
            spool?.sweep(keys)
            // A2: an upload lives exactly as long as the record that owns it (deleted after the server acknowledged
            // the send / queue-add, or the record was given up on), never when the upload merely ended.
            hub?.sweepBound(keys)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Unreadable: nothing is deleted; the next sweep tries again.
        }
    }

    private class PersistSnapshot(
        val origin: String,
        val version: Long,
        val store: PendingStore,
        val cleared: List<String>,
        val parked: List<PendingInput.ParkedRecord>,
    )

    /**
     * Persist a store set aside by an origin switch into ITS origin's slot, in
     * the same serialized, versioned order as [persistPending]. A store that
     * was never merged with its slot (filed before the process bound it) is
     * merged with it here, never written over it. Skipped once stop() wiped
     * everything after the switch.
     */
    private fun persistSetAside(write: SetAsideWrite) {
        scope.launch {
            persistMutex.withLock {
                if (synchronized(lock) { pendingWipe } != write.wipe) return@withLock
                if (write.version <= (persistedVersions[write.origin] ?: 0L)) return@withLock
                try {
                    var store = write.store
                    var cleared = write.cleared
                    var carry = emptyList<JsObj>()
                    var keptParked = write.parked
                    if (write.mergeWithDisk) {
                        val raw = settings.readPendingInput(write.origin)
                        cleared = (PendingInput.clearedFromPersisted(raw) + cleared).distinct()
                            .takeLast(PendingInput.MAX_TOMBSTONES)
                        // That server is not the one in force, so a record whose photos are gone cannot show a
                        // failed bubble here: it stays in its slot, and its own restore shows it.
                        val disk = fromDiskWithLost(raw)
                        carry = disk.lostRaw
                        store = PendingInput.mergeStores(store, disk.store, cleared)
                        keptParked = (PendingInput.parkedFromPersisted(raw, attachmentSpool) + keptParked)
                            .associateBy { it.record.key }.values.toList()
                    }
                    val payload = PendingInput.toPersistable(store, cleared, attachmentSpool, carry)
                    settings.writePendingInput(write.origin, PendingInput.withParked(payload, keptParked, attachmentSpool))
                    persistedVersions[write.origin] = write.version
                    noteWrite(false)
                    sweepSpool()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    noteWrite(true)
                    // The set-aside copy in memory still holds for this process.
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // T11.1 workspace files (/api/files/*)
    // ------------------------------------------------------------------

    /**
     * Over [authHttp] (never follows a redirect), with the server and the credential read
     * together under [lock] for each call: a call can only ever carry a credential to the origin
     * it was adopted for, whatever sign-in happens in between.
     */
    override val files: WorkspaceFiles = HttpWorkspaceFiles(authHttp, authority = {
        val (base, credential) = synchronized(lock) { baseUrlValue to credentialValue }
        when {
            base == null || credential == null -> FilesAuthority.SignedOut
            blockedBeforeConnect(base) -> FilesAuthority.LocalNetworkBlocked
            else -> FilesAuthority.Paired(base) { request -> request.authorize(credential, base) }
        }
    })

    /** A2: the background upload's network half: [authHttp] (never follows a redirect) and the same per-call (server, credential) read as [files]. */
    private suspend fun uploadAuthority(): UploadAuthority {
        if (!storedSettingsLoadedState.value) {
            withTimeoutOrNull(UPLOAD_SETTINGS_WAIT_MS) { storedSettingsLoadedState.first { it } } ?: return UploadAuthority.NotReady
        }
        val (base, credential) = synchronized(lock) { baseUrlValue to credentialValue }
        return when {
            base == null || credential == null -> UploadAuthority.SignedOut
            blockedBeforeConnect(base) -> UploadAuthority.LocalNetworkBlocked
            else -> serverOrigin(base.toString())?.let { origin -> UploadAuthority.Paired(origin, base) { request -> request.authorize(credential, base) } } ?: UploadAuthority.SignedOut
        }
    }

    init {
        attachmentUploads?.let { hub ->
            hub.bind(
                uploader = AttachmentUploader(authHttp),
                authority = ::uploadAuthority,
                onChange = { scope.launch { drainPending(); synchronized(lock) { publishPendingSends() } } },
            )
            // The percent shown on a held message follows the upload.
            scope.launch { hub.progress.collect { synchronized(lock) { publishPendingSends() } } }
        }
    }

    /** T6.2: `/api/tool-media/…`, over [authHttp] with the same per-call (server, credential) read as [files]. */
    override val toolMedia: ToolMediaSource = HttpToolMedia(authHttp, authority = {
        val (base, credential) = synchronized(lock) { baseUrlValue to credentialValue }
        when {
            base == null || credential == null -> FilesAuthority.SignedOut
            blockedBeforeConnect(base) -> FilesAuthority.LocalNetworkBlocked
            else -> FilesAuthority.Paired(base) { request -> request.authorize(credential, base) }
        }
    })

    /**
     * T15.3: `/api/overview/host` and `/api/overview/usage`, over [authHttp] with the same per-call
     * (server, credential) read as [files]: a reading can only be asked of, and tagged with, the
     * origin its credential belongs to.
     */
    override val overviewMetrics: OverviewMetricsSource = HttpOverviewMetrics(authHttp, authority = {
        val (base, credential) = synchronized(lock) { baseUrlValue to credentialValue }
        when {
            base == null || credential == null -> FilesAuthority.SignedOut
            blockedBeforeConnect(base) -> FilesAuthority.LocalNetworkBlocked
            else -> FilesAuthority.Paired(base) { request -> request.authorize(credential, base) }
        }
    })

    /**
     * ta-9q2: Settings' Claude accounts (`GET /api/claude-accounts`, `/sync`, `/<id>/status`), over
     * [authHttp] with the same per-call (server, credential) read as [files]. GET only: the
     * owner-grade writes are [claudeAccountActions] (ta-7rh), never this reader.
     */
    override val claudeAccounts: ClaudeAccountsSource = HttpClaudeAccounts(authHttp, authority = {
        val (base, credential) = synchronized(lock) { baseUrlValue to credentialValue }
        when {
            base == null || credential == null -> FilesAuthority.SignedOut
            blockedBeforeConnect(base) -> FilesAuthority.LocalNetworkBlocked
            else -> FilesAuthority.Paired(base) { request -> request.authorize(credential, base) }
        }
    })

    /**
     * T9.2: the Usage page and the Accounts dialog with their two reset actions, over [authHttp]
     * ([FixedRouteHttp]) with the same per-call (server, credential) read as [files].
     */
    override val usage: UsageSource = HttpUsage(authHttp, authority = {
        val (base, credential) = synchronized(lock) { baseUrlValue to credentialValue }
        when {
            base == null || credential == null -> FilesAuthority.SignedOut
            blockedBeforeConnect(base) -> FilesAuthority.LocalNetworkBlocked
            else -> FilesAuthority.Paired(base) { request -> request.authorize(credential, base) }
        }
    })

    override val archived: ArchivedSource = HttpArchived(authHttp, authority = {
        val (base, credential) = synchronized(lock) { baseUrlValue to credentialValue }
        when {
            base == null || credential == null -> FilesAuthority.SignedOut
            blockedBeforeConnect(base) -> FilesAuthority.LocalNetworkBlocked
            else -> FilesAuthority.Paired(base) { request -> request.authorize(credential, base) }
        }
    })

    /**
     * ta-coik.2: a worktree service's "Open", over [authHttp] (the 303 is read, never followed) with
     * the same per-call (server, credential) read as [files].
     */
    override val serviceOpen: ServiceOpenSource = HttpServiceOpen(authHttp, authority = {
        val (base, credential) = synchronized(lock) { baseUrlValue to credentialValue }
        when {
            base == null || credential == null -> FilesAuthority.SignedOut
            blockedBeforeConnect(base) -> FilesAuthority.LocalNetworkBlocked
            else -> FilesAuthority.Paired(base) { request -> request.authorize(credential, base) }
        }
    })

    /**
     * T8.6: `/ws-browser?sessionId=<id>`, authenticated exactly as [openSocket]'s `/ws` upgrade
     * (server.mjs 90fbb9f :8745-8765 checks both the same way): the same credential and console
     * Origin, the same [TetherWebSocket] transport on [authHttp] (no redirects), with the server and
     * the credential read together under [lock] so the socket can only carry a credential to its own
     * origin.
     */
    override val browserSockets: BrowserSocketOpener = BrowserSocketOpener { sessionId, listener ->
        val (base, credential) = synchronized(lock) { baseUrlValue to credentialValue }
        when {
            base == null || credential == null -> BrowserSocketOpen.Refused(BrowserSocketOpener.SIGNED_OUT)
            blockedBeforeConnect(base) -> BrowserSocketOpen.Refused(BrowserSocketOpener.LOCAL_NETWORK)
            else -> {
                val url = base.resolve(BrowserSocketOpener.PATH)!!.newBuilder().addQueryParameter("sessionId", sessionId).build()
                val request = Request.Builder()
                    .url(url)
                    .authorize(credential, base)
                    .header("Origin", consoleOrigin(base))
                    .build()
                BrowserSocketOpen.Opened(OkHttpBrowserSocket.connect(authHttp, request, listener))
            }
        }
    }

    /**
     * ta-7rh: the Claude account changes, over [authHttp] with the same per-call (server, credential)
     * read as [claudeAccounts]; each call is made only when that server is the one the screen names.
     */
    override val claudeAccountActions: ClaudeAccountActions = HttpClaudeAccountActions(authHttp, authority = {
        val (base, credential) = synchronized(lock) { baseUrlValue to credentialValue }
        when {
            base == null || credential == null -> FilesAuthority.SignedOut
            blockedBeforeConnect(base) -> FilesAuthority.LocalNetworkBlocked
            else -> FilesAuthority.Paired(base) { request -> request.authorize(credential, base) }
        }
    })

    /** tth-7k0g: shared setup, over the same per-call (server, credential) read as [claudeAccountActions]. */
    override val claudeSetup: ClaudeSetupApi = HttpClaudeSetup(authHttp, authority = {
        val (base, credential) = synchronized(lock) { baseUrlValue to credentialValue }
        when {
            base == null || credential == null -> FilesAuthority.SignedOut
            blockedBeforeConnect(base) -> FilesAuthority.LocalNetworkBlocked
            else -> FilesAuthority.Paired(base) { request -> request.authorize(credential, base) }
        }
    })

    /** The one-year token routes, over the same per-call (server, credential) read as [claudeAccountActions]. */
    override val claudeYearTokens: ClaudeYearTokenActions = HttpClaudeYearTokenActions(authHttp, authority = {
        val (base, credential) = synchronized(lock) { baseUrlValue to credentialValue }
        when {
            base == null || credential == null -> FilesAuthority.SignedOut
            blockedBeforeConnect(base) -> FilesAuthority.LocalNetworkBlocked
            else -> FilesAuthority.Paired(base) { request -> request.authorize(credential, base) }
        }
    })

    /**
     * ta-coik.21: Settings' GitHub connection, over [authHttp] with the same per-call (server,
     * credential) read as [claudeAccountActions]; each call is made only when that server is the one
     * the screen names.
     */
    override val githubConnection: GitHubConnectionSource = HttpGitHubConnection(authHttp, authority = {
        val (base, credential) = synchronized(lock) { baseUrlValue to credentialValue }
        when {
            base == null || credential == null -> FilesAuthority.SignedOut
            blockedBeforeConnect(base) -> FilesAuthority.LocalNetworkBlocked
            else -> FilesAuthority.Paired(base) { request -> request.authorize(credential, base) }
        }
    })

    /** Settings' Browser section, over the same per-call (server, credential) read as [githubConnection]. */
    override val browserRuntime: BrowserRuntimeSource = HttpBrowserRuntime(authHttp, authority = {
        val (base, credential) = synchronized(lock) { baseUrlValue to credentialValue }
        when {
            base == null || credential == null -> FilesAuthority.SignedOut
            blockedBeforeConnect(base) -> FilesAuthority.LocalNetworkBlocked
            else -> FilesAuthority.Paired(base) { request -> request.authorize(credential, base) }
        }
    })

    /** Settings' Providers section (HTTP providers routes), over the same per-call (server, credential) read. */
    override val providerCli: ProviderCliSource = HttpProviderCli(authHttp, authority = {
        val (base, credential) = synchronized(lock) { baseUrlValue to credentialValue }
        when {
            base == null || credential == null -> FilesAuthority.SignedOut
            blockedBeforeConnect(base) -> FilesAuthority.LocalNetworkBlocked
            else -> FilesAuthority.Paired(base) { request -> request.authorize(credential, base) }
        }
    })

    /** The Tether server update: one controller for the app run, over the same per-call (server, credential) read as [browserRuntime]. */
    override val serverUpdate: ServerUpdateController = ServerUpdateController(
        HttpServerUpdate(authHttp, authority = {
            val (base, credential) = synchronized(lock) { baseUrlValue to credentialValue }
            when {
                base == null || credential == null -> FilesAuthority.SignedOut
                blockedBeforeConnect(base) -> FilesAuthority.LocalNetworkBlocked
                else -> FilesAuthority.Paired(base) { request -> request.authorize(credential, base) }
            }
        }),
        origin = { synchronized(lock) { baseUrlValue to credentialValue }.let { (base, credential) -> if (base == null || credential == null) null else serverOrigin(base.toString()) } },
        scope = scope,
        identity = { synchronized(lock) { baseUrlValue?.toString() to credentialValue } },
    )

    /**
     * T8.4: the GitHub issues / pull requests reads, over [authHttp] with the same per-call (server,
     * credential) read as [githubConnection]; each call is made only when that server is the one the
     * screen names.
     */
    override val githubWork: GitHubWorkSource = HttpGitHubWork(authHttp, authority = {
        val (base, credential) = synchronized(lock) { baseUrlValue to credentialValue }
        when {
            base == null || credential == null -> FilesAuthority.SignedOut
            blockedBeforeConnect(base) -> FilesAuthority.LocalNetworkBlocked
            else -> FilesAuthority.Paired(base) { request -> request.authorize(credential, base) }
        }
    })

    /** W129: the new-chat "/" list, over [authHttp] with the same per-call (server, credential) read as [githubWork]. */
    override val newChatSlash: NewChatSlashSource = HttpNewChatSlash(authHttp, authority = {
        val (base, credential) = synchronized(lock) { baseUrlValue to credentialValue }
        when {
            base == null || credential == null -> FilesAuthority.SignedOut
            blockedBeforeConnect(base) -> FilesAuthority.LocalNetworkBlocked
            else -> FilesAuthority.Paired(base) { request -> request.authorize(credential, base) }
        }
    })

    /**
     * T10.4: Settings → Devices, over [authHttp] with the same per-call (server, credential) read as
     * [files], plus which kind of sign-in that credential is (read in the same lock, so the two
     * always agree). Each call goes only to the server the screen names. r2 (security F2): each call
     * carries a handle on its credential; when the screen learns that credential is dead (this phone
     * revoked), [handleCredentialRejected] signs out at once, and only if it is still the one in force.
     */
    override val deviceSecurity: DeviceSecuritySource = HttpDeviceSecurity(authHttp, onRejected = { handle ->
        val credential = handle.credential as? Credential
        if (credential != null) {
            // Off the caller's thread (the screen calls from main): the mirror's shred is a Keystore call.
            scope.launch(Dispatchers.IO) {
                handleCredentialRejected(credential, if (credential is Credential.Cookie) SignedOutReason.SessionExpired else SignedOutReason.DeviceUnpaired)
            }
        }
    }, authority = {
        val (base, credential) = synchronized(lock) { baseUrlValue to credentialValue }
        val files = when {
            base == null || credential == null -> FilesAuthority.SignedOut
            blockedBeforeConnect(base) -> FilesAuthority.LocalNetworkBlocked
            else -> FilesAuthority.Paired(base) { request -> request.authorize(credential, base) }
        }
        SecurityAuthority(
            files,
            when (credential) {
                is Credential.DeviceToken -> AppSignIn.DeviceToken
                is Credential.Cookie -> AppSignIn.SessionCookie
                null -> null
            },
            credential?.let(::SignInHandle),
        )
    })

    // ------------------------------------------------------------------
    // Fire-and-forget commands
    // ------------------------------------------------------------------

    /**
     * Subscribe [sessionId] and attach it: the UI opened it. ta-coik.39: every call on a live
     * socket sends an `attach`, also for a session attached on it already (from its cursor), as the
     * web does on every open, so the server watches the chat on screen. Before the handshake it only
     * subscribes; the ready handler attaches it (after `hello`).
     */
    override fun attach(sessionId: String) {
        attachNow(sessionId, expectedOrigin = null)
    }

    override fun attachMounted(sessionId: String) {
        attachNow(sessionId, expectedOrigin = null, mounted = true)
    }

    /**
     * ta-2ew (R1): the check that [origin] is the server in force and the subscription are one step
     * under the lock, and the `attach` frame goes on the socket of that step only ([sendFrameOn]): a
     * sign-in switch either comes first (refused here) or after (its clear drops the subscription,
     * and the frame is never handed to the next server's socket).
     */
    override fun attachIfConfigured(sessionId: String, origin: String): Boolean = attachNow(sessionId, expectedOrigin = origin)

    /**
     * [attach]; with [expectedOrigin], only while it is the configured server (false: nothing done).
     * [mounted] ([attachMounted]): the chat view mounted, so a session attached already goes again
     * even when the last attach on the socket was its own.
     */
    private fun attachNow(sessionId: String, expectedOrigin: String?, mounted: Boolean = false): Boolean {
        var on: WebSocket? = null
        var release: WebSocket? = null
        val afterSeq = synchronized(lock) {
            if (expectedOrigin != null && originStandingLocked(expectedOrigin) != OriginStanding.Configured) return false
            on = socket
            subscribed.add(sessionId)
            // ta-2vm7: the open one and the few before it stay in memory; the oldest beyond them go.
            releaseLocked(retention.open(sessionId))
            // A cursor kept for input only (no tree): this open needs everything, so a fresh attach in full.
            if (cursorsWithoutTree.remove(sessionId)) {
                tracker.forget(sessionId)
                attachedThisEpoch.remove(sessionId)
            }
            // §3.1 rule 5: "most recently opened" orders the capped ready re-attach.
            mirrorOrigin?.let { origin ->
                mirrorLink?.opened(origin, sessionId)
                lastOpenedAt[sessionId] = clock()
            }
            // R3: the chat the UI opens is the focus. During a deferred re-attach it becomes the
            // one the rest waits for and the one attached again last (so the server watches it),
            // whether it was waiting (it goes now), never attached on this socket (likewise) or
            // attached already; once its snapshot is in, the rest goes.
            focusSessionId = sessionId
            openedAt[sessionId] = clock()
            val live = socketOpen && handshakeDone
            val waiting = deferredAttach?.takeIf { live && it.socket === socket }
            val wasWaiting = waiting != null && waiting.ids.remove(sessionId)
            if (waiting != null && waiting.focus != sessionId) {
                waiting.focus = sessionId
                if (sessionId in waiting.snapshotted) release = waiting.socket
            }
            // Claimed by the ready already when it was waiting; otherwise claimed now.
            val send = live && (wasWaiting || attachedThisEpoch.add(sessionId))
            // ta-coik.39: attached already on this socket, it goes again all the same when another
            // session was attached after it, as the web sends an attach on every open of a chat
            // (use-tether.ts 90fbb9f :1568, ChatView mount per session) and the server watches the
            // LAST session a socket attached (server.mjs :9609): updates of hidden sessions (:5087)
            // and the read-only watch refresh (:10745) follow the chat on screen. From its cursor, as
            // the web (afterSeq = cursor): a stateless reply when nothing changed. Not while a
            // deferral waits (its rewatch attaches the focus last), nor while the timer's rewatch of
            // this very chat waits for its first snapshot (it goes then), nor, unless its chat view
            // [mounted] (the web attaches on every mount), when the last attach on this socket was
            // this chat already (a re-selection while the chat stays on screen: the web sends
            // nothing). Decided and sent in one step under the lock, so no other attach slips between.
            val ws = socket
            val watched = lastAttachSent?.takeIf { it.first === ws }?.second
            if (live && !send && ws != null && waiting == null && rewatchOnSnapshot?.second != sessionId && (mounted || watched != sessionId)) {
                val frame = ClientMessage.Attach(sessionId, tracker.cursorFor(sessionId))
                sendLocked(ws, frame, frame.encode())
            }
            // Released by its timer earlier: the open chat is this one now, never the one left.
            if (rewatchOnSnapshot?.second != sessionId || send) rewatchOnSnapshot = null
            if (!send) {
                // Offline, attached already (re-attached above if need be) or waiting for the
                // deferral's rewatch: the saved copy, if there is one (§4.2).
                null
            } else {
                publishAttachedLocked()
                afterSeqForLocked(sessionId) to true
            }
        }
        requestHydration(sessionId)
        if (afterSeq != null) {
            val frame = ClientMessage.Attach(sessionId, afterSeq.first)
            // The socket that was live in the step above, never a later one (a replacement re-attaches
            // the subscription on its own ready).
            if (expectedOrigin == null) sendFrame(frame) else on?.let { sendFrameOn(it, frame) }
        }
        // The new focus's snapshot was in already: nothing left to wait for.
        release?.let(::releaseDeferredAttach)
        return true
    }

    /**
     * T13.2 r2: the one path an INTERRUPT takes to the wire. Under the lock, in order: a live,
     * handshaken socket of a running (not halted) client; the key drawn for THIS server
     * ([expectedOrigin] = the socket's origin); ta-coik.22: NOT the session's liveness on this socket
     * (the web sends whenever its socket is open, use-tether.ts 90fbb9f :1653; the server answers a
     * refusal with an `error`, shown); listed, and neither read-only nor handed off (fail closed: the
     * web draws no composer there); T6.7: the key's turn
     * ([expectedTurnId]) still the open active turn of the session's current projection (the
     * reducer's own [isOpenCurrentTurn]); then enqueued on that socket. Nothing is retried, held or
     * persisted.
     */
    override fun interrupt(sessionId: String, expectedOrigin: String?, expectedTurnId: String): InterruptResult =
        interrupt(sessionId, expectedOrigin, expectedTurnId, stopBackground = false)

    override fun interrupt(sessionId: String, expectedOrigin: String?, expectedTurnId: String, stopBackground: Boolean): InterruptResult =
        interrupt(sessionId, expectedOrigin, expectedTurnId, stopBackground, null)

    override fun interrupt(sessionId: String, expectedOrigin: String?, expectedTurnId: String, stopBackground: Boolean, queueId: String?): InterruptResult {
        if (sessionId.isEmpty()) return InterruptResult.Locked
        val result = synchronized(lock) {
            val ws = socket
            val origin = socketOrigin
            if (ws == null || origin == null || !socketOpen || !handshakeDone || haltedLocked()) return@synchronized InterruptResult.NotConnected
            // ta-coik.69: null = drawn with no server recorded: never "another server"; only a recorded DIFFERENT origin refuses.
            if (expectedOrigin != null && expectedOrigin != origin) return@synchronized InterruptResult.NotLive
            val session = sessionsState.value.firstOrNull { it.id == sessionId } ?: return@synchronized InterruptResult.Locked
            if (session.readOnly || !session.handedOffTo.isNullOrEmpty()) return@synchronized InterruptResult.Locked
            // T6.7: the frame names no turn, so the server would stop whichever one runs now.
            if (!isCurrentTurn(sessionStore.tree(sessionId), expectedTurnId)) return@synchronized InterruptResult.NotCurrentTurn
            // v156: `stopBackground` rides the frame only to a server that speaks it (tether lib/protocol-schema-lu.ts:296), read under the lock.
            val alsoStop = stopBackground && QueueWait.stopBackgroundSupported(serverProtocolVersionState.value)
            // v165: the row that is sent next rides the frame only to a server that speaks it; below 165 this is a plain interrupt.
            val rowId = queueId?.takeIf { QueueWait.steerSupported(serverProtocolVersionState.value) }
            if (!ws.send(ClientMessage.Interrupt(sessionId, alsoStop, rowId).encode())) return@synchronized InterruptResult.NotConnected
            val bound = interruptsBound.getOrPut(sessionId) { ArrayDeque() }
            if (bound.size >= INTERRUPTS_REMEMBERED) bound.removeFirst()
            bound.addLast(expectedTurnId)
            InterruptResult.Sent
        }
        if (result == InterruptResult.NotConnected) emitError(LINK_RECONNECTING)
        return result
    }

    private val queueSteerStatesFlow = MutableStateFlow<Map<String, QueueRowSteer>>(emptyMap())
    override val queueSteerStates: StateFlow<Map<String, QueueRowSteer>> = queueSteerStatesFlow

    /** queueId -> sessionId of the Steer presses in flight or refused, so [forgetQueueSteer] and an answer find their rows. Guarded by [lock]. */
    private val steerSessions = HashMap<String, String>()

    /** requestId -> the call waiting for its `browser_profiles` reply. Guarded by [lock]. */
    private val browserProfileWaiters = HashMap<String, CompletableDeferred<BrowserProfilesReply>>()
    internal var browserProfileRequestIds: () -> String = { UUID.randomUUID().toString() }
    internal var browserProfilesTimeoutMs: Long = BROWSER_PROFILES_TIMEOUT_MS

    override suspend fun browserProfiles(request: BrowserProfilesRequest): BrowserProfilesReply {
        val requestId = browserProfileRequestIds()
        val waiter = CompletableDeferred<BrowserProfilesReply>()
        val sent = synchronized(lock) {
            val ws = (if (socketOpen && handshakeDone && !haltedLocked()) socket else null) ?: return@synchronized false
            browserProfileWaiters[requestId] = waiter
            ws.send(request.frame(requestId).encode())
        }
        if (!sent) {
            synchronized(lock) { browserProfileWaiters.remove(requestId) }
            return BrowserProfilesReply.NotSent
        }
        try {
            return withTimeoutOrNull(browserProfilesTimeoutMs) { waiter.await() } ?: BrowserProfilesReply.Unavailable
        } finally {
            synchronized(lock) { browserProfileWaiters.remove(requestId) }
        }
    }

    // Git panel (v177, GH #311) ------------------------------------------------------------------------------------------

    /** One call waiting for its answer: [fail] builds the refusal-shaped stand-in for the same frame type. */
    private class GitWaiter(val answer: CompletableDeferred<Any>, val fail: (String) -> Any)

    /** requestId -> the git call waiting for its reply (and the draft call, keyed the same way). Guarded by [lock]. */
    private val gitWaiters = HashMap<String, GitWaiter>()
    private val gitDraftWaiters = HashMap<String, CompletableDeferred<GitDraftReply>>()
    internal var gitRequestIds: () -> String = { "gp-" + UUID.randomUUID().toString() }
    internal var gitReadTimeoutMs: Long = 30_000L
    internal var gitDraftTimeoutMs: Long = 120_000L

    /** Caller holds [lock]. The link went down: every call in flight ends with [text]. */
    private fun settleGitWaitersLocked(text: String) {
        if (gitWaiters.isEmpty() && gitDraftWaiters.isEmpty()) return
        for (waiter in gitWaiters.values) waiter.answer.complete(waiter.fail(text))
        gitWaiters.clear()
        for (waiter in gitDraftWaiters.values) waiter.complete(GitDraftReply.Failed(text))
        gitDraftWaiters.clear()
    }

    /**
     * The frames the panel's calls wait on: the four answers (settled by their requestId only, so a reply for another request is
     * ignored), an `error` that echoes a git request's id (a refusal: owner grade, malformed), and the draft's own reply. True when
     * the frame is the panel's and nothing else reads it.
     */
    private fun gitFrame(webSocket: WebSocket, message: ServerMessage): Boolean {
        val requestId = when (message) {
            is ServerMessage.GitStatus -> message.requestId
            is ServerMessage.GitBranches -> message.requestId
            is ServerMessage.GitHunks -> message.requestId
            is ServerMessage.GitResult -> message.requestId
            else -> null
        }
        if (message is ServerMessage.GitStatus || message is ServerMessage.GitBranches || message is ServerMessage.GitHunks || message is ServerMessage.GitResult) {
            ifCurrent(webSocket) { requestId?.let { gitWaiters.remove(it) }?.answer?.complete(message) }
            return true
        }
        if (message is ServerMessage.ErrorFrame) {
            val id = message.requestId ?: return false
            var taken = false
            ifCurrent(webSocket) { gitWaiters.remove(id)?.let { it.answer.complete(it.fail(message.message)); taken = true } }
            return taken
        }
        if (message is ServerMessage.MetadataDraftResult || message is ServerMessage.MetadataDraftError) {
            val id = if (message is ServerMessage.MetadataDraftResult) message.requestId else (message as ServerMessage.MetadataDraftError).requestId
            var taken = false
            ifCurrent(webSocket) {
                val waiter = gitDraftWaiters.remove(id) ?: return@ifCurrent
                taken = true
                waiter.complete(
                    when (message) {
                        is ServerMessage.MetadataDraftResult -> (message.result as? com.tether.app.protocol.MetadataDraft.CommitMessage)?.let { GitDraftReply.Text(it.text) }
                            ?: GitDraftReply.Failed((message.result as? com.tether.app.protocol.MetadataDraft.Failure)?.error ?: tr("The draft could not be generated."))
                        is ServerMessage.MetadataDraftError -> GitDraftReply.Failed(message.error)
                        else -> GitDraftReply.Failed(tr("The draft could not be generated."))
                    },
                )
            }
            return taken
        }
        return false
    }

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T : Any> gitCall(frame: ClientMessage, requestId: String, readTimeoutMs: Long?, fail: (String) -> T): T {
        val answer = CompletableDeferred<Any>()
        val sent = synchronized(lock) {
            val ws = (if (socketOpen && handshakeDone && !haltedLocked()) socket else null) ?: return@synchronized false
            gitWaiters[requestId] = GitWaiter(answer, fail)
            ws.send(frame.encode())
        }
        if (!sent) {
            synchronized(lock) { gitWaiters.remove(requestId) }
            return fail(GitPanelApi.NOT_SENT_TEXT)
        }
        try {
            return if (readTimeoutMs == null) {
                answer.await() as T
            } else {
                (withTimeoutOrNull(readTimeoutMs) { answer.await() } as T?) ?: fail(GitPanelApi.TIMED_OUT_TEXT)
            }
        } finally {
            synchronized(lock) { gitWaiters.remove(requestId) }
        }
    }

    override fun gitPanel(sessionId: String): GitPanelApi = object : GitPanelApi {
        override suspend fun status(): ServerMessage.GitStatus {
            val id = gitRequestIds()
            return gitCall(ClientMessage.GitStatusRequest(sessionId, id), id, gitReadTimeoutMs) { ServerMessage.GitStatus(sessionId, id, ok = false, message = it) }
        }

        override suspend fun branches(): ServerMessage.GitBranches {
            val id = gitRequestIds()
            return gitCall(ClientMessage.GitBranchesRequest(sessionId, id), id, gitReadTimeoutMs) { ServerMessage.GitBranches(sessionId, id, ok = false, message = it) }
        }

        override suspend fun hunks(path: String, side: String, limit: Int?): ServerMessage.GitHunks {
            val id = gitRequestIds()
            return gitCall(ClientMessage.GitHunksRequest(sessionId, path, side, limit, id), id, gitReadTimeoutMs) { ServerMessage.GitHunks(sessionId, id, ok = false, message = it) }
        }

        // A write waits for its answer: hooks may run tests.
        override suspend fun write(fields: GitWriteFields, requestId: String): ServerMessage.GitResult =
            gitCall(fields.frame(sessionId, requestId), requestId, null) { ServerMessage.GitResult(sessionId, requestId, ok = false, message = it) }

        override fun stop(requestId: String) {
            sendFrame(ClientMessage.GitStop(sessionId, requestId))
        }

        override suspend fun draftCommitMessage(): GitDraftReply {
            val id = draftRequestIds()
            val waiter = CompletableDeferred<GitDraftReply>()
            val sent = synchronized(lock) {
                val ws = (if (socketOpen && handshakeDone && !haltedLocked()) socket else null) ?: return@synchronized false
                gitDraftWaiters[id] = waiter
                ws.send(ClientMessage.MetadataDraftRequest(id, "commitMessage", sessionId).encode())
            }
            if (!sent) {
                synchronized(lock) { gitDraftWaiters.remove(id) }
                return GitDraftReply.Failed(GitPanelApi.NOT_SENT_TEXT)
            }
            try {
                return withTimeoutOrNull(gitDraftTimeoutMs) { waiter.await() } ?: GitDraftReply.Failed(tr("The draft took too long."))
            } finally {
                synchronized(lock) { gitDraftWaiters.remove(id) }
            }
        }
    }

    override fun queueSteer(sessionId: String, queueId: String): Boolean {
        if (sessionId.isEmpty() || queueId.isEmpty()) return false
        synchronized(lock) {
            // Below 165 the server has no such frame: nothing is sent, as before this feature.
            if (!QueueWait.steerSupported(serverProtocolVersionState.value)) return false
            val ws = (if (socketOpen && handshakeDone && !haltedLocked()) socket else null) ?: return false
            if (!ws.send(ClientMessage.QueueSteer(sessionId, queueId).encode())) return false
            steerSessions[queueId] = sessionId
            queueSteerStatesFlow.value = queueSteerStatesFlow.value + (queueId to QueueRowSteer.Pending)
        }
        return true
    }

    private val backgroundStopRepliesFlow = MutableStateFlow(BackgroundStopReplies())
    override val backgroundStopReplies: StateFlow<BackgroundStopReplies> = backgroundStopRepliesFlow
    private val restartEngineRepliesFlow = MutableStateFlow(RestartReplies())
    override val restartEngineReplies: StateFlow<RestartReplies> = restartEngineRepliesFlow

    override fun stopBackground(sessionId: String, target: BackgroundStopTarget): Boolean {
        if (sessionId.isEmpty()) return false
        synchronized(lock) {
            if (!BackgroundWork.stopBackgroundFrameSupported(serverProtocolVersionState.value)) return false
            val ws = (if (socketOpen && handshakeDone && !haltedLocked()) socket else null) ?: return false
            return ws.send(ClientMessage.StopBackground(sessionId, target).encode())
        }
    }

    override fun restartEngine(sessionId: String, force: Boolean, dryRun: Boolean): Boolean {
        if (sessionId.isEmpty()) return false
        synchronized(lock) {
            val protocol = serverProtocolVersionState.value
            if (protocol == null || protocol < RestartEngineUi.RESTART_ENGINE_MIN_PROTOCOL) return false
            val ws = (if (socketOpen && handshakeDone && !haltedLocked()) socket else null) ?: return false
            return ws.send(ClientMessage.RestartEngine(sessionId, force, dryRun).encode())
        }
    }

    /** W122 DMN-4A: the request id of each stop-programs request (tests pin it). */
    internal var stopProgramsRequestIds: () -> String = { "sp-" + UUID.randomUUID().toString() }
    private val stopProgramsWaiting = HashMap<String, CompletableDeferred<ServerMessage.StopSessionProgramsResult>>()

    /**
     * W122 DMN-4A (lib/stop-programs-ui.ts `stopProgramsRequest` / `createStopProgramsRequester`): sends the frame ONCE and returns the
     * reply that echoes its requestId, or null when the server is below v193, there is no live handshaken socket, the frame could not be
     * sent, or no reply came within [timeoutMs]. The timeout only forgets the request: nothing is ever re-sent, and a later reply is dropped.
     */
    override suspend fun stopSessionPrograms(
        sessionId: String,
        dryRun: Boolean,
        force: Boolean,
        expect: List<com.tether.app.protocol.StopProgramId>?,
        timeoutMs: Long,
    ): ServerMessage.StopSessionProgramsResult? {
        if (sessionId.isEmpty()) return null
        val waiter = CompletableDeferred<ServerMessage.StopSessionProgramsResult>()
        val requestId: String
        synchronized(lock) {
            val protocol = serverProtocolVersionState.value
            if (protocol == null || protocol < StopProgramsUi.STOP_PROGRAMS_MIN_PROTOCOL) return null
            val ws = (if (socketOpen && handshakeDone && !haltedLocked()) socket else null) ?: return null
            requestId = stopProgramsRequestIds()
            stopProgramsWaiting[requestId] = waiter
            if (!ws.send(ClientMessage.StopSessionPrograms(sessionId, requestId, dryRun = dryRun, force = force, expect = expect).encode())) {
                stopProgramsWaiting.remove(requestId)
                return null
            }
        }
        return try {
            withTimeoutOrNull(timeoutMs) { waiter.await() }
        } finally {
            synchronized(lock) { stopProgramsWaiting.remove(requestId) }
        }
    }

    /** `stop_session_programs_result` (requester only): settles the waiting request with that requestId; one after its timeout is dropped. */
    private fun onStopSessionProgramsResult(webSocket: WebSocket, message: ServerMessage.StopSessionProgramsResult) {
        synchronized(lock) {
            if (socket !== webSocket) return
            val id = message.requestId ?: return
            stopProgramsWaiting.remove(id)?.complete(message)
        }
    }

    /** `stop_background_result`: stored per `"$sessionId|$rowKey"` with `n` += 1; a reply on a socket that is no longer current is dropped. */
    private fun onStopBackgroundResult(webSocket: WebSocket, message: ServerMessage.StopBackgroundResult) {
        synchronized(lock) {
            if (socket !== webSocket) return
            val key = "${message.sessionId}|${BackgroundWork.key(message.target)}"
            val current = backgroundStopRepliesFlow.value
            val n = (current.byKey[key]?.n ?: 0) + 1
            backgroundStopRepliesFlow.value = current.copy(byKey = current.byKey + (key to BackgroundStopReply(message.status, message.error?.takeIf { it.isNotEmpty() }, n)))
        }
    }

    /** `restart_engine_result`: stored per session with `n` += 1; dropped when its socket is no longer current. */
    private fun onRestartEngineResult(webSocket: WebSocket, message: ServerMessage.RestartEngineResult) {
        synchronized(lock) {
            if (socket !== webSocket) return
            val current = restartEngineRepliesFlow.value
            val n = (current.bySession[message.sessionId]?.n ?: 0) + 1
            val reply = RestartEngineUi.Reply(
                restarted = message.restarted,
                reason = message.reason,
                turnActive = message.turnActive,
                error = message.error,
                counts = RestartEngineUi.Counts(message.killedSubagents, message.killedBackgroundTasks, message.killedBackgroundTerminals),
                dryRun = message.dryRun,
            )
            restartEngineRepliesFlow.value = current.copy(bySession = current.bySession + (message.sessionId to RestartReply(reply, n)))
        }
    }

    override fun forgetQueueSteer(sessionId: String) {
        synchronized(lock) {
            val gone = steerSessions.filterValues { it == sessionId }.keys
            if (gone.isEmpty()) return
            gone.forEach(steerSessions::remove)
            queueSteerStatesFlow.value = queueSteerStatesFlow.value - gone
        }
    }

    /**
     * `queue_steer_result`: `not_steerable` marks the row refused (it stays queued and never interrupts by itself); `steered`
     * (the row leaves through the journal events), `uncertain` (the journal holds the row) and `unavailable` (or a status this app
     * does not know) clear the pending mark and change nothing else.
     */
    private fun onQueueSteerResult(webSocket: WebSocket, message: ServerMessage.QueueSteerResult) {
        synchronized(lock) {
            if (socket !== webSocket) return
            when (QueueSteerStatus.of(message.status)) {
                QueueSteerStatus.NotSteerable -> {
                    steerSessions[message.queueId] = message.sessionId
                    queueSteerStatesFlow.value = queueSteerStatesFlow.value + (message.queueId to QueueRowSteer.Refused)
                }
                else -> {
                    steerSessions.remove(message.queueId)
                    queueSteerStatesFlow.value = queueSteerStatesFlow.value - message.queueId
                }
            }
        }
    }

    /** T6.7: [turnId] is [tree]'s open active turn (`activeTurnId`, its status not "done"). */
    private fun isCurrentTurn(tree: JsObj?, turnId: String): Boolean =
        tree != null && turnId.isNotEmpty() && isOpenCurrentTurn(tree, JsStr(turnId))

    /**
     * T6.7: per session, the turns this socket's sent interrupts were bound to, oldest first (bounded;
     * a new socket starts clean). An `interrupt_result` that names another turn means the server
     * stopped a turn that began after the tap: said, never acted on. Guarded by [lock].
     */
    private val interruptsBound = HashMap<String, ArrayDeque<String>>()

    /**
     * `interrupt_result` (use-tether.ts:1163-1170): `cancel_requested` / `turn_end` carry the state,
     * so only a failure is shown (the server's text, cleaned and attributed); `no_active_turn` is a
     * stale tap, not a fault. T6.7: a `requested` for a turn other than the one the tap was bound to
     * is said in the client's words.
     */
    private fun onInterruptResult(webSocket: WebSocket, message: ServerMessage.InterruptResult) {
        var reachedLater = false
        if (message.status == "failed") {
            // r2: checked current and emitted in one step (a socket let go in between says nothing).
            if (!emitServerErrorIfCurrent(webSocket, message.error, fallback = INTERRUPT_NOT_DELIVERED)) return
            // r3: the turn stays "cancelling"; its interrupt controls unlock so the operator can retry.
            message.turnId?.takeIf { it.isNotEmpty() }?.let { turnId ->
                synchronized(lock) {
                    if (socket === webSocket && message.sessionId.isNotEmpty()) failedInterruptsState.value = failedInterruptsState.value + (message.sessionId to turnId)
                }
            }
        }
        synchronized(lock) {
            if (socket !== webSocket) return
            val bound = interruptsBound[message.sessionId]
            if (bound != null && bound.isNotEmpty()) {
                val turnId = message.turnId
                if (turnId == null || !bound.remove(turnId)) {
                    bound.removeFirst()
                    reachedLater = message.status == "requested" && turnId != null
                }
                if (bound.isEmpty()) interruptsBound.remove(message.sessionId)
            }
        }
        if (reachedLater) emitError(INTERRUPT_REACHED_LATER_TURN)
    }

    /**
     * T6.7: a server's error text, cleaned ([LabelText.error]) and kept apart from the client's own
     * words ([TetherClient.serverErrors]); nothing visible left: the client's [fallback], if any.
     * r2: only while [webSocket] is the current socket, checked and emitted under [lock] in one step
     * (no window for a server switch between them), and tagged with that socket's origin. False when
     * the socket was already let go (nothing emitted).
     */
    private fun emitServerErrorIfCurrent(webSocket: WebSocket, text: String?, fallback: String? = null): Boolean =
        synchronized(lock) {
            val origin = socketOrigin
            if (socket !== webSocket || origin == null) return@synchronized false
            val cleaned = LabelText.error(text)
            if (cleaned.isNotEmpty()) serverErrorsFlow.tryEmit(ServerErrorText(cleaned, origin)) else fallback?.let(::emitError)
            true
        }

    override fun fetchTurns(sessionId: String, fromIndex: Int, toIndex: Int) {
        sendFrame(ClientMessage.FetchTurns(sessionId, fromIndex, toIndex))
    }

    override fun approval(
        sessionId: String,
        requestId: String,
        expectedFingerprint: String,
        choiceId: String?,
        decision: String?,
        grantedPermissions: GrantedPermissions?,
    ): ConsentResult {
        // The wire type refuses both-or-neither and a grant without a choice; refuse before it throws.
        if ((choiceId == null) == (decision == null) || (grantedPermissions != null && choiceId == null)) {
            emitError(tr("Your decision was not sent. Pick an option and try again."))
            return ConsentResult.InvalidChoice
        }
        val message = ClientMessage.Approval(sessionId, requestId, choiceId, decision, grantedPermissions)
        return transmitConsent(sessionId, requestId, expectedFingerprint, "decision", ConsentGuard::pendingApproval) { _, request ->
            ConsentGuard.checkApproval(request, choiceId, decision, grantedPermissions) ?: message
        }
    }

    override fun answerQuestion(
        sessionId: String,
        requestId: String,
        expectedFingerprint: String,
        picks: List<ConsentGuard.QuestionPick>,
        skipped: Set<Int>,
    ): ConsentResult =
        transmitConsent(sessionId, requestId, expectedFingerprint, "answer", ConsentGuard::pendingQuestion) { tree, request ->
            when {
                // An answer already on record (question_answered, from this or another device) closes it.
                ConsentGuard.isAnswered(tree, requestId) -> ConsentRefusal.Answered
                else -> if (ConsentGuard.isSessionRequest(tree, requestId)) {
                    ConsentGuard.sessionReply(request, picks, skipped)
                } else {
                    ConsentGuard.buildAnswers(request, picks, skipped)
                }?.let { reply ->
                    ClientMessage.Question(sessionId, requestId, reply.answers, reply.response)
                } ?: ConsentResult.InvalidChoice
            }
        }

    /**
     * T6.3 (SYNC_DESIGN §5.1 I2/I3, §5.4): the one path an operator decision takes to the wire.
     * Under the lock, in order: a live, handshaken socket (ta-coik.24 / ta-coik.26: nothing about the
     * session's liveness, listing, read-only or handed-off state, see below); the request pending in
     * the active turn with the SAME fingerprint the card
     * rendered (a re-raised or replaced request never matches); not already decided here; an offered
     * choice ([check]); then claimed in the ledger and enqueued on that socket. A frame the socket
     * refuses releases its claim (nothing left the device). Nothing is retried, held or persisted,
     * and nothing about the decision is logged.
     */
    private inline fun transmitConsent(
        sessionId: String,
        requestId: String,
        expectedFingerprint: String,
        /** The card's own noun for the operator's tap: "decision" (approval) or "answer" (question). */
        noun: String,
        pending: (JsObj?, String) -> JsObj?,
        /** The frame to send ([ClientMessage]), or the refusal ([ConsentResult], [ConsentRefusal]). */
        decide: (JsObj?, JsObj) -> Any,
    ): ConsentResult {
        var refusal: ConsentRefusal? = null
        val result = synchronized(lock) {
            val ws = socket
            val origin = socketOrigin
            if (ws == null || origin == null || !socketOpen || !handshakeDone) return@synchronized ConsentResult.NotConnected
            // ta-coik.24 / ta-coik.26: not the session's liveness, listing, read-only or handed-off
            // state: the web's `send` puts `approval` / `question` on any OPEN socket (use-tether.ts
            // 90fbb9f :337-344, :1667-1691) and its cards draw with no such check (chat-view.tsx
            // :3672-3678); the server answers a read-only or handed-off session's decision with an
            // `error`, shown. The request must still be the one the card drew, in the copy this
            // client holds (an absent projection has no pending request).
            val tree = sessionStore.tree(sessionId)
            val turnId = ConsentGuard.consentTurnId(tree, requestId) ?: run { refusal = ConsentRefusal.NoTurn; return@synchronized ConsentResult.NotPending }
            val request = pending(tree, requestId) ?: run { refusal = ConsentRefusal.NotOpen; return@synchronized ConsentResult.NotPending }
            val fingerprint = ConsentGuard.fingerprint(origin, turnId, request)
            if (fingerprint != expectedFingerprint) {
                refusal = ConsentRefusal.Drift
                return@synchronized ConsentResult.NotPending
            }
            val entry = ConsentLedger.Entry(origin, sessionId, turnId, requestId, fingerprint, epoch)
            if (consentLedger.contains(entry)) {
                refusal = ConsentRefusal.Decided
                return@synchronized ConsentResult.AlreadyDecided
            }
            val text = when (val decided = decide(tree, request)) {
                is ConsentRefusal -> { refusal = decided; return@synchronized ConsentResult.NotPending }
                is ConsentResult -> return@synchronized decided
                is ClientMessage -> decided.encode()
                else -> return@synchronized ConsentResult.InvalidChoice
            }
            if (!consentLedger.claim(entry, ::stillPendingLocked)) {
                refusal = ConsentRefusal.Decided
                return@synchronized ConsentResult.AlreadyDecided
            }
            if (!ws.send(text)) {
                consentLedger.release(entry)
                return@synchronized ConsentResult.NotConnected
            }
            publishConsentLocked()
            ConsentResult.Sent
        }
        // tth-9hvv (#5, C1): the answer's own frames (question_answered / question_resolved) come back
        // on this socket, so a downlink that is dead after the tap would leave the card on "Answer sent"
        // for good. Probe right away, as an attachment send does: a silent socket is dropped and the
        // reconnect's cursor attach (behind head) heals the tree. Nothing is resent.
        if (result == ConsentResult.Sent) probeLink()
        // use-tether.ts:325-328: the web's words when the link is down; the decision is not kept.
        if (result == ConsentResult.NotConnected) emitError(tr("The secure link is reconnecting. Your input was not sent."))
        refusal?.let { why ->
            // tth-9hvv (#5): the card on screen disagrees with this device's tree: ask for a FULL
            // snapshot (never a cursor attach, never a resend of the answer), at most once per
            // session per 10 s; the line says "Refreshing" only when this refusal issued it.
            if (why.resyncs) {
                val resyncWs = synchronized(lock) { claimFullResyncLocked(sessionId) }
                if (resyncWs != null) sendFrameOn(resyncWs, ClientMessage.Attach(sessionId, null))
                emitError(why.line(noun) + if (resyncWs != null) " " + tr("Refreshing this session.") else "")
            } else {
                emitError(why.line(noun))
            }
        }
        return result
    }

    /**
     * I1: may a ledger entry still be pending? Only entries of the current server can be checked
     * against a projection; any other server's are kept (treated as pending). Caller holds [lock].
     */
    private fun stillPendingLocked(entry: ConsentLedger.Entry): Boolean {
        if (entry.origin != socketOrigin) return true
        val tree = sessionStore.tree(entry.sessionId) ?: return true
        if (ConsentGuard.consentTurnId(tree, entry.requestId) != entry.activeTurnId) return false
        val request = ConsentGuard.pendingApproval(tree, entry.requestId) ?: ConsentGuard.pendingQuestion(tree, entry.requestId) ?: return false
        return ConsentGuard.fingerprint(entry.origin, entry.activeTurnId, request) == entry.fingerprint
    }

    private fun reopenSessionConsent(webSocket: WebSocket, requestId: String) {
        synchronized(lock) {
            if (socket !== webSocket) return
            val origin = socketOrigin ?: return
            if (consentLedger.releaseSessionRequest(origin, requestId)) publishConsentLocked()
        }
    }

    /** Publish the decided / unconfirmed keys of the current socket's server. Caller holds [lock]. */
    private fun publishConsentLocked() {
        val origin = if (handshakeDone) socketOrigin else null
        decidedState.value = consentLedger.keysFor(origin)
        unconfirmedState.value = consentLedger.unconfirmedFor(origin, epoch)
    }

    /**
     * T6.4: the one path a background command's STOP takes to the wire. Under the lock, in order: a
     * live, handshaken socket of a running (not halted) client; the key drawn for THIS server
     * ([expectedOrigin] = the socket's origin); the session listed (an unlisted session is refused:
     * fail closed); the session's current projection lists the command as running; then enqueued on
     * that socket. ta-coik.22: like the web's `sendDirect` (use-tether.ts 90fbb9f :1596-1618), not
     * gated on the session's liveness, read-only or handoff: the server's refusal comes back as an
     * `error` frame and is shown. Nothing is retried, held or persisted.
     */
    override fun stopCommand(sessionId: String, commandId: String, expectedOrigin: String?): StopCommandResult {
        if (sessionId.isEmpty() || commandId.isEmpty()) return StopCommandResult.NotRunning
        val result = synchronized(lock) {
            val ws = socket
            val origin = socketOrigin
            if (ws == null || origin == null || !socketOpen || !handshakeDone || haltedLocked()) return@synchronized StopCommandResult.NotConnected
            // Bound to the server that drew the row: a key composed for another origin never stops here.
            // ta-coik.69: null = drawn with no server recorded: never "another server"; only a recorded DIFFERENT origin refuses.
            if (expectedOrigin != null && expectedOrigin != origin) return@synchronized StopCommandResult.NotLive
            sessionsState.value.firstOrNull { it.id == sessionId } ?: return@synchronized StopCommandResult.Locked
            if (!isRunningCommand(sessionStore.tree(sessionId), commandId)) return@synchronized StopCommandResult.NotRunning
            if (!ws.send(ClientMessage.StopCommand(sessionId, commandId).encode())) return@synchronized StopCommandResult.NotConnected
            StopCommandResult.Sent
        }
        if (result == StopCommandResult.NotConnected) emitError(tr("The secure link is reconnecting. The command was not stopped."))
        return result
    }

    /**
     * T7.3: the one path a `!` command RUN takes to the wire. Under the lock, in order: a live,
     * handshaken socket of a running (not halted) client; the composer drawn for THIS server
     * ([expectedOrigin] = the socket's origin); ta-coik.22: not the session's liveness (the web's
     * `sendDirect` sends whenever its socket is open; a refusal comes back as a shown `error`); listed,
     * and neither read-only nor handed off (the web's composer locks; an archived session is the server's call); the provider offered command mode by the
     * server, a command of the right shape, and no running turn for a foreground run
     * ([CommandGuard.checkRun]); then enqueued on that socket with a fresh idempotency key. Nothing is
     * retried, held or persisted (use-tether.ts runCommand is a direct send too).
     */
    override fun runCommand(sessionId: String, command: String, background: Boolean, expectedOrigin: String?): RunCommandResult {
        if (sessionId.isEmpty()) return RunCommandResult.Locked
        val result = synchronized(lock) {
            val ws = socket
            val origin = socketOrigin
            if (ws == null || origin == null || !socketOpen || !handshakeDone || haltedLocked()) return@synchronized RunCommandResult.NotConnected
            // ta-coik.69: null = drawn with no server recorded: never "another server"; only a recorded DIFFERENT origin refuses.
            if (expectedOrigin != null && expectedOrigin != origin) return@synchronized RunCommandResult.NotLive
            val session = sessionsState.value.firstOrNull { it.id == sessionId } ?: return@synchronized RunCommandResult.Locked
            if (session.readOnly || !session.handedOffTo.isNullOrEmpty()) return@synchronized RunCommandResult.Locked
            CommandGuard.checkRun(session, providersState.value, sessionStore.tree(sessionId), command, background)?.let { return@synchronized it }
            val frame = ClientMessage.RunCommand(sessionId, command, PendingInput.newKey(), if (background) true else null)
            if (!ws.send(frame.encode())) return@synchronized RunCommandResult.NotConnected
            RunCommandResult.Sent
        }
        if (result == RunCommandResult.NotConnected) emitError(tr("Not connected — reconnecting. Try the command again in a moment."))
        return result
    }

    /**
     * T7.3: the one path a Background (Ctrl+B) takes to the wire, under [runCommand]'s link rules
     * (ta-coik.22: not gated on the session's liveness),
     * bound to the turn the key was drawn for: [expectedTurnId] must still be the session's open
     * FOREGROUND command turn in its current projection. Nothing is retried, held or persisted.
     */
    override fun backgroundCommand(sessionId: String, expectedOrigin: String?, expectedTurnId: String): BackgroundCommandResult {
        if (sessionId.isEmpty()) return BackgroundCommandResult.Locked
        val result = synchronized(lock) {
            val ws = socket
            val origin = socketOrigin
            if (ws == null || origin == null || !socketOpen || !handshakeDone || haltedLocked()) return@synchronized BackgroundCommandResult.NotConnected
            // ta-coik.69: null = drawn with no server recorded: never "another server"; only a recorded DIFFERENT origin refuses.
            if (expectedOrigin != null && expectedOrigin != origin) return@synchronized BackgroundCommandResult.NotLive
            val session = sessionsState.value.firstOrNull { it.id == sessionId } ?: return@synchronized BackgroundCommandResult.Locked
            if (session.readOnly || !session.handedOffTo.isNullOrEmpty()) return@synchronized BackgroundCommandResult.Locked
            CommandGuard.checkBackground(sessionStore.tree(sessionId), expectedTurnId)?.let { return@synchronized it }
            if (!ws.send(ClientMessage.BackgroundCommand(sessionId).encode())) return@synchronized BackgroundCommandResult.NotConnected
            BackgroundCommandResult.Sent
        }
        if (result == BackgroundCommandResult.NotConnected) emitError(tr("The secure link is reconnecting. The command was not moved to the background."))
        return result
    }

    /** T7.3: use-tether.ts:787 `providers-snapshot` (a read). */
    override fun requestProviderCatalog(): Boolean = sendFrame(ClientMessage.ProvidersSnapshotRequest)

    override fun refreshProviders(key: String, expectedEpoch: Long): ProviderRefreshResult = synchronized(lock) {
        val ws = socket
        if (ws == null || socketOrigin == null || !socketOpen || !handshakeDone || haltedLocked()) return@synchronized ProviderRefreshResult.NotConnected
        if (expectedEpoch != epoch) return@synchronized ProviderRefreshResult.NotConnected
        if (key.isEmpty() || key.length > NewSessionGuard.KEY_MAX) return@synchronized ProviderRefreshResult.NotOffered
        liveCatalogLocked()?.singleOrNull { it.key == key } ?: return@synchronized ProviderRefreshResult.NotOffered
        if (!ws.send(ClientMessage.RefreshProviders(listOf(key)).encode())) return@synchronized ProviderRefreshResult.NotConnected
        ProviderRefreshResult.Sent
    }

    /**
     * T6.6: the one path a notice's dismissal takes to the wire. Under the lock, in order: a live,
     * handshaken socket of a running (not halted) client; the X drawn for THIS server; the session
     * listed on it (read-only and handed-off sessions may dismiss: the server allows it). ta-coik.23:
     * not the session's liveness: the web's `send` puts `dismiss-notice` on any OPEN socket
     * (use-tether.ts 90fbb9f :337-344, :1657-1659) and a refusal comes back as a shown `error`; a bounded key the session's CURRENT projection still shows (the reducer's own
     * [projectionHasNoticeKey]); then enqueued on that socket. ta-coik.22: every tap is one frame, as
     * on the web (notice-dismiss-button.tsx 90fbb9f :12-20, no latch; the server's dismissal is
     * idempotent). Nothing is retried, held or persisted.
     */
    override fun dismissNotice(sessionId: String, dismissKey: String, expectedOrigin: String?): NoticeResult {
        if (sessionId.isEmpty() || dismissKey.isEmpty() || dismissKey.length > DISMISS_KEY_MAX) return NoticeResult.NotShown
        val result = synchronized(lock) {
            val ws = socket
            val origin = socketOrigin
            if (ws == null || origin == null || !socketOpen || !handshakeDone || haltedLocked()) return@synchronized NoticeResult.NotConnected
            // ta-coik.69: null = drawn with no server recorded: never "another server"; only a recorded DIFFERENT origin refuses.
            if (expectedOrigin != null && expectedOrigin != origin) return@synchronized NoticeResult.NotLive
            sessionsState.value.firstOrNull { it.id == sessionId } ?: return@synchronized NoticeResult.Locked
            if (!projectionHasNoticeKey(sessionStore.tree(sessionId), dismissKey)) return@synchronized NoticeResult.NotShown
            if (!ws.send(ClientMessage.DismissNotice(sessionId, dismissKey).encode())) return@synchronized NoticeResult.NotConnected
            NoticeResult.Sent
        }
        if (result == NoticeResult.NotConnected) emitError(tr("The secure link is reconnecting. The notice was not dismissed."))
        return result
    }

    /** `backgroundCommands` holds [commandId] with status "running" (the fold's own projection). */
    private fun isRunningCommand(tree: JsObj?, commandId: String): Boolean =
        (tree?.get("backgroundCommands") as? JsArr)?.any { value ->
            val command = value as? JsObj
            (command?.get("commandId") as? JsStr)?.value == commandId &&
                (command["status"] as? JsStr)?.value == "running"
        } == true

    /**
     * ta-895 / ta-8cv: the one path a new session takes to the wire. Under the lock, in order: a
     * live, handshaken socket of a running (not halted) client, the one the draft was composed on
     * ([NewSessionRequest.linkEpoch]); the row drawn for THIS server ([expectedOrigin] = the
     * socket's origin); the row resolved again against the catalog THIS socket delivered, or, with
     * none in, the base providers its `ready` listed, and the web's frame built on it
     * ([NewSessionGuard.resolve], [CreateFrame.build]); then `create` enqueued on that socket.
     * Nothing is retried, held or persisted (never the outbox).
     */
    override fun createNewSession(request: NewSessionRequest, expectedOrigin: String?): NewSessionResult {
        val result = synchronized(lock) {
            val ws = socket
            val origin = socketOrigin
            if (ws == null || origin == null || !socketOpen || !handshakeDone || haltedLocked()) return@synchronized NewSessionResult.NotConnected
            if (request.linkEpoch != epoch) return@synchronized NewSessionResult.NotConnected
            // ta-coik.69: null = drawn with no server recorded: never "another server"; only a recorded DIFFERENT origin refuses.
            if (expectedOrigin != null && expectedOrigin != origin) return@synchronized NewSessionResult.NotLive
            val frame = NewSessionGuard.resolve(request, liveCatalogLocked(), providersState.value) ?: return@synchronized NewSessionResult.NotOffered
            if (!ws.send(frame.encode())) return@synchronized NewSessionResult.NotConnected
            NewSessionResult.Sent
        }
        if (result == NewSessionResult.NotConnected) emitError(tr("The secure link is reconnecting. The session was not created."))
        return result
    }

    /**
     * ta-23f: `worktree-inspect` for the draft composer. Under the lock: a live, handshaken socket of a
     * running client, still the one the composer asked on ([expectedEpoch]); a non-empty [cwd]; a
     * [requestId] within the server's bound. A read: never queued, never resent.
     */
    override fun inspectWorktree(cwd: String, requestId: String, expectedEpoch: Long): Boolean {
        if (cwd.isEmpty() || cwd.length > WorktreeSourceInfo.MAX_PATH) return false
        if (requestId.isEmpty() || requestId.length > INSPECT_REQUEST_ID_MAX) return false
        return synchronized(lock) {
            val ws = socket
            if (ws == null || socketOrigin == null || !socketOpen || !handshakeDone || haltedLocked()) return@synchronized false
            if (expectedEpoch != epoch) return@synchronized false
            ws.send(ClientMessage.WorktreeInspect(cwd, requestId).encode())
        }
    }

    /**
     * ta-m7ef (v143): `worktree-inspect` carrying the intended create's `worktree` block (use-draft-composer.ts
     * submit, 1bf4a465): the same checks as [inspectWorktree]; the reply's `setupPreview` is for the ref that
     * create resolves.
     */
    override fun inspectSetup(cwd: String, worktree: com.tether.app.protocol.WorktreeCreateRequest, requestId: String, expectedEpoch: Long): Boolean {
        if (cwd.isEmpty() || cwd.length > WorktreeSourceInfo.MAX_PATH) return false
        if (requestId.isEmpty() || requestId.length > INSPECT_REQUEST_ID_MAX) return false
        return synchronized(lock) {
            val ws = socket
            if (ws == null || socketOrigin == null || !socketOpen || !handshakeDone || haltedLocked()) return@synchronized false
            if (expectedEpoch != epoch) return@synchronized false
            ws.send(ClientMessage.WorktreeInspect(cwd, requestId, worktree).encode())
        }
    }

    /** ta-895: [providerCatalogState] when the CURRENT socket delivered it, else null. Caller holds [lock]. */
    private fun liveCatalogLocked(): List<ProviderCatalogEntry>? {
        val origin = socketOrigin ?: return null
        if (catalogEpoch != epoch || catalogOrigin != origin) return null
        return providerCatalogState.value
    }

    override fun resumeHistory(historyId: String, cwd: String) {
        sendFrame(ClientMessage.Resume(historyId, cwd))
    }

    /** T5.2: use-tether.ts:1489-1495 — the profile rides along only when the history names one. */
    override fun resume(history: HistorySession): Boolean =
        sendFrame(ClientMessage.Resume(history.historyId, history.cwd, history.profileId?.takeIf { it.isNotEmpty() }))

    override fun discover(cwd: String) {
        sendFrame(ClientMessage.Discover(cwd))
    }

    override fun browse(cwd: String?) {
        val requestId = UUID.randomUUID().toString()
        synchronized(lock) {
            browseTimer?.cancel()
            browseTimer = null
            browseRequestId = requestId
            browseStatusState.value = BrowseStatus(requestId, cwd.orEmpty(), BrowseStatus.Phase.Loading)
        }
        val sent = sendFrame(ClientMessage.Browse(cwd, requestId))
        synchronized(lock) {
            if (browseRequestId != requestId) return
            if (!sent) {
                // The link is visibly down: the failure now, not after the timeout (:1478-1483).
                browseStatusState.value = BrowseStatus(requestId, cwd.orEmpty(), BrowseStatus.Phase.Error)
                return
            }
            browseTimer = scheduler.schedule(BROWSE_TIMEOUT_MS) {
                synchronized(lock) {
                    if (browseRequestId != requestId) return@synchronized
                    browseTimer = null
                    browseStatusState.value = browseStatusState.value
                        ?.takeIf { it.requestId == requestId }
                        ?.copy(phase = BrowseStatus.Phase.Error)
                        ?: browseStatusState.value
                }
            }
        }
    }

    /** T8.2 (use-tether.ts 90fbb9f :1514-1516): `create-folder`; a down link says so (the web's `send`). */
    override fun createFolder(cwd: String, name: String): Boolean =
        sendFrame(ClientMessage.CreateFolder(name, cwd)).also { sent -> if (!sent) emitError(LINK_RECONNECTING) }

    /** T8.2 (use-tether.ts 90fbb9f :1376-1384 selectWorkspace): a fresh durable intent, drained at once. */
    override fun activateWorkspace(cwd: String, lastSeen: Map<String, Long>, watch: List<String>): Boolean {
        val ws = synchronized(lock) {
            discoverWatch = watch
            discoverLastSeen = lastSeen
            workspaceIntent = PendingWorkspace.beginIntent(JsStr(cwd), JsStr(UUID.randomUUID().toString()), clock().toDouble())
            publishWorkspaceSelectLocked()
            socket
        }
        return ws != null && drainWorkspaceIntent(ws)
    }

    /**
     * T7.2: the one path a session control takes to the wire. Under the lock, in order: a live,
     * handshaken socket of a running (not halted) client; the control drawn for THIS server
     * ([expectedOrigin] = the socket's origin; null = drawn with no live socket, ta-coik.29: never "another
     * server"); ta-coik.23: not the session's liveness (the web's `send`
     * puts `rate-limit-resume` and every control on any OPEN socket, use-tether.ts 90fbb9f :337-344,
     * :1661-1665; a refusal comes back as a shown `error`); listed, and neither
     * read-only nor handed off (fail closed) — the exception (T6.6 r2, ta-coik.23 r2): every
     * `rate-limit-resume` action goes out on a read-only or handed-off session too, as on the web
     * ([SessionControlsGuard.allowedWhileReadOnly], [SessionControlsGuard.allowedWhileHandedOff]; the
     * server's read-only refusal comes back as a shown `error`); the value one the session's current state offers
     * ([SessionControlsGuard.check]); then enqueued on that
     * socket. Nothing is retried, held or persisted.
     */
    override fun sessionControl(sessionId: String, control: SessionControl, expectedOrigin: String?): ControlResult {
        if (sessionId.isEmpty()) return ControlResult.NotOffered
        val result = synchronized(lock) {
            val ws = socket
            val origin = socketOrigin
            if (ws == null || origin == null || !socketOpen || !handshakeDone || haltedLocked()) return@synchronized ControlResult.NotConnected
            // ta-coik.29: a key drawn while no socket was live (consentOrigin null: offline, nothing recorded)
            // belongs to no other server, so a tap on it in the first frame after the handshake sends, as the
            // web's `send` does on any open socket. Only a key drawn for a DIFFERENT server is refused.
            if (expectedOrigin != null && expectedOrigin != origin) return@synchronized ControlResult.NotLive
            val session = sessionsState.value.firstOrNull { it.id == sessionId } ?: return@synchronized ControlResult.Locked
            if (session.readOnly && !SessionControlsGuard.allowedWhileReadOnly(control)) return@synchronized ControlResult.Locked
            if (!session.handedOffTo.isNullOrEmpty() && !SessionControlsGuard.allowedWhileHandedOff(control)) return@synchronized ControlResult.Locked
            val codex = codexControlsState.value[sessionId]?.snapshot
            val opencode = opencodeControlsState.value[sessionId]?.snapshot
            SessionControlsGuard.check(session, sessionControlsState.value[sessionId], codex, opencode, control, sessionStore.tree(sessionId), serverProtocolVersionState.value)?.let { return@synchronized it }
            // W142: the server echoes a frame's requestId on an `error` refusal.
            val requestId = java.util.UUID.randomUUID().toString()
            val frame = when (val built = SessionControlsGuard.frame(sessionId, control, java.util.UUID.randomUUID().toString())) {
                is ClientMessage.SetMode -> built.copy(requestId = requestId)
                is ClientMessage.CodexControlAction -> built.copy(requestId = requestId)
                is ClientMessage.OpencodeControlAction -> built.copy(requestId = requestId)
                else -> built
            }
            if (!ws.send(frame.encode())) return@synchronized ControlResult.NotConnected
            modeMemory.sent(sessionId, control, requestId)
            // use-tether.ts executeCodexControl: the panel shows the action in flight until its result.
            if (SessionControlsGuard.isCodexAction(control)) {
                codexControlsState.value = codexControlsState.value + (sessionId to ProviderControlsState(codex, true, null))
            } else if (SessionControlsGuard.isOpencodeAction(control)) {
                opencodeControlsState.value = opencodeControlsState.value + (sessionId to ProviderControlsState(opencode, true, null))
            }
            ControlResult.Sent
        }
        if (result == ControlResult.NotConnected) emitError(tr("The secure link is reconnecting. The setting was not changed."))
        return result
    }

    /** T7.2: use-tether.ts:1693 requestCodexControls (a read). Busy until the snapshot lands. */
    override fun requestCodexControls(sessionId: String): Boolean = synchronized(lock) {
        val sent = sendFrame(ClientMessage.CodexControlsRequest(sessionId))
        val current = codexControlsState.value[sessionId]
        codexControlsState.value = codexControlsState.value +
            (sessionId to ProviderControlsState(current?.snapshot, sent, if (sent) null else tr("The provider catalogs were not requested.")))
        sent
    }

    override fun requestOpencodeControls(sessionId: String): Boolean = synchronized(lock) {
        val sent = sendFrame(ClientMessage.OpencodeControlsRequest(sessionId))
        val current = opencodeControlsState.value[sessionId]
        opencodeControlsState.value = opencodeControlsState.value +
            (sessionId to ProviderControlsState(current?.snapshot, sent, if (sent) null else tr("The provider catalogs were not requested.")))
        sent
    }

    override fun requestGitFileDiff(sessionId: String, path: String): Boolean {
        requestedGitFileDiffs.add(sessionId to path)
        return sendFrame(ClientMessage.GitDiffFileRequest(sessionId, path)).also { sent ->
            if (!sent) requestedGitFileDiffs.remove(sessionId to path)
        }
    }

    // ta-fg73: use-tether.ts:1520, :1530 go through the web's `send`, so a read not sent says so (337-341).
    override fun requestWorktreeDiff(sessionId: String): Boolean =
        sendFrame(ClientMessage.WorktreeDiffRequest(sessionId)).also { sent -> if (!sent) emitError(LINK_RECONNECTING) }

    override fun requestWorktreeScripts(sessionId: String): Boolean =
        sendFrame(ClientMessage.WorktreeScriptsRequest(sessionId)).also { sent -> if (!sent) emitError(LINK_RECONNECTING) }

    // ta-coik.18: the automatic read (dashboard.tsx:827) goes through the web's `send` too, so a
    // read not sent says so as the refresh does (use-tether.ts:337-341).
    override fun requestChangeRequest(sessionId: String, refresh: Boolean): Boolean =
        sendFrame(ClientMessage.ChangeRequestFetch(sessionId, refresh.takeIf { it })).also { sent ->
            if (!sent) emitError(LINK_RECONNECTING)
        }

    // ta-coik.14: use-tether.ts:1497-1505; a frame not sent says so, as the web's `send` does (337-341).
    override fun controlWorktreeScript(sessionId: String, name: String, action: String): Boolean =
        sendFrame(ClientMessage.WorktreeScript(sessionId, name, action)).also { sent -> if (!sent) emitError(LINK_RECONNECTING) }

    override fun requestWorktreeLogs(sessionId: String, name: String): Boolean =
        sendFrame(ClientMessage.WorktreeLogsRequest(sessionId, name)).also { sent -> if (!sent) emitError(LINK_RECONNECTING) }

    // T8.5: use-tether.ts:1867-1881. A fresh id per request; a frame not sent says so (337-341).
    override fun requestMetadataDraft(draftKind: String, sessionId: String): Boolean =
        sendFrame(ClientMessage.MetadataDraftRequest(draftRequestIds(), draftKind, sessionId)).also { sent -> if (!sent) emitError(LINK_RECONNECTING) }

    override fun dismissMetadataDraft(requestId: String) {
        metadataDraftsState.update { current -> current.filterNot { it.requestId == requestId } }
    }

    // T8.5: use-tether.ts:1889-1901. Fire-and-forget as the web's `send`; a frame not sent says so (337-341).
    override fun requestHandoffBrief(sourceId: String, targetId: String): Boolean =
        sendFrame(ClientMessage.HandoffBriefRequest(sourceId, targetId)).also { sent -> if (!sent) emitError(LINK_RECONNECTING) }

    /** use-tether.ts:1984-1987: the clock reading of the last handover-request that went out (never: far in the past). */
    @Volatile private var handoverRequestedAt = Long.MIN_VALUE / 2
    private val refusedCommandChannel = kotlinx.coroutines.channels.Channel<RefusedCommand>(kotlinx.coroutines.channels.Channel.UNLIMITED)
    override val refusedCommands: kotlinx.coroutines.flow.Flow<RefusedCommand> = refusedCommandChannel.receiveAsFlow()
    private val handoverRefusalsFlow = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
    override val handoverRefusals: SharedFlow<Unit> = handoverRefusalsFlow

    override fun handoverRequest(sessionId: String): Boolean {
        val sent = sendFrame(ClientMessage.HandoverRequest(sessionId))
        if (sent) handoverRequestedAt = clock() else emitError(LINK_RECONNECTING)
        return sent
    }

    /** What a refusal's echoed requestId was sent for (use-tether.ts handoverComposerRequestIdsRef and its two siblings). */
    private sealed interface HandoverRoute {
        data class Stop(val sessionId: String) : HandoverRoute
        data object Abandoned : HandoverRoute
        data object Composer : HandoverRoute
    }

    private val handoverComposerIds = LinkedHashSet<String>()
    private val handoverAbandonedIds = LinkedHashSet<String>()
    private val handoverStopIds = LinkedHashMap<String, String>()
    private val handoverStopRefusalsFlow = MutableSharedFlow<String>(extraBufferCapacity = 8)
    override val handoverStopRefusals: SharedFlow<String> = handoverStopRefusalsFlow

    /** Bounded: a successful request's id is never echoed, so the sets would otherwise only grow. */
    private fun <T> MutableCollection<T>.boundedAdd(value: T) {
        add(value)
        while (size > HANDOVER_ID_CAP) remove(first())
    }

    /** use-tether.ts:1264-1266 in the web's order: the composer id is consumed first, then the stop map, then the abandoned set. */
    private fun takeHandoverRoute(requestId: String): HandoverRoute? = synchronized(handoverIdLock) {
        val composer = handoverComposerIds.remove(requestId)
        val stop = handoverStopIds.remove(requestId)
        val abandoned = handoverAbandonedIds.remove(requestId)
        when {
            stop != null -> HandoverRoute.Stop(stop)
            abandoned -> HandoverRoute.Abandoned
            composer -> HandoverRoute.Composer
            else -> null
        }
    }

    private val handoverIdLock = Any()

    override fun handoverRequestWithSettings(sessionId: String, requestId: String, successor: JsonObject): Boolean {
        val sent = sendFrame(ClientMessage.HandoverRequest(sessionId, successor, requestId))
        if (sent) {
            handoverRequestedAt = clock()
            synchronized(handoverIdLock) { handoverComposerIds.boundedAdd(requestId) }
        }
        return sent
    }

    // v175: the proposal frames' own requestId map (a refusal routes by it) and the per-proposal local state the card reads.
    private val proposalRequests = LinkedHashMap<String, String>()
    private val proposalLocalState = MutableStateFlow<Map<String, ProposalLocalState>>(emptyMap())
    override val proposalLocal: StateFlow<Map<String, ProposalLocalState>> = proposalLocalState

    override fun sendProposal(frame: ClientMessage.ProposalFrame): Boolean {
        val requestId = frame.requestId ?: return false
        val sent = sendFrame(frame)
        if (sent) {
            synchronized(proposalRequests) {
                proposalRequests[requestId] = frame.proposalId
                while (proposalRequests.size > HANDOVER_ID_CAP) proposalRequests.remove(proposalRequests.keys.first())
            }
            proposalLocalState.update { it + (frame.proposalId to ProposalLocalState(frame.kind, requestId)) }
        } else {
            proposalLocalState.update { it + (frame.proposalId to ProposalLocalState(frame.kind, requestId, ProposalRefusal(null, LINK_RECONNECTING))) }
        }
        return sent
    }

    // W110 (v183 Fork from here, use-tether.ts f9ac19b4 :426-429, :1245-1248, :1778-1785, :1862-1869, :2556-2565).
    private val forkStateFlow = MutableStateFlow(ForkState())
    override val forkState: StateFlow<ForkState> = forkStateFlow
    private var forkRefusalSeq = 0L
    internal var forkRequestIds: () -> String = { UUID.randomUUID().toString() }

    override fun forkSession(sessionId: String, turnId: String): String? {
        if (!forkSupported(serverProtocolVersionState.value)) return null
        val request = ForkRequest(sessionId, turnId, forkRequestIds())
        var claimed = false
        forkStateFlow.update { current ->
            claimed = current.pending == null
            if (claimed) ForkState(pending = request, refusal = null) else current
        }
        if (!claimed) return null
        if (sendFrame(ClientMessage.SessionFork(sessionId, turnId, request.requestId))) return request.requestId
        forkStateFlow.update { current -> if (current.pending == request) current.copy(pending = null) else current }
        return null
    }

    /** A `created` echoing the fork's requestId ends it (the caller opens the session). */
    private fun settleForkCreated(requestId: String?) {
        if (requestId == null) return
        forkStateFlow.update { current -> if (current.pending?.requestId == requestId) current.copy(pending = null) else current }
    }

    /** True when [message] refuses this device's fork: it becomes the fork's refusal ("Could not fork: <reason>"), never a toast. */
    private fun takeForkRefusal(message: ServerMessage.ErrorFrame): Boolean {
        val requestId = message.requestId ?: return false
        var taken = false
        forkStateFlow.update { current ->
            val pending = current.pending?.takeIf { it.requestId == requestId }
            taken = pending != null
            if (pending == null) current
            else ForkState(pending = null, refusal = ForkRefusal(pending.sessionId, pending.turnId, ForkActions.errorText(message.code, message.message), nextForkRefusalSeq()))
        }
        return taken
    }

    /** The link dropped with a fork in flight: its `created` went to the lost socket, so the fork may still have been made. */
    private fun failForkOnLinkLoss() {
        forkStateFlow.update { current ->
            val pending = current.pending ?: return@update current
            ForkState(pending = null, refusal = ForkRefusal(pending.sessionId, pending.turnId, FORK_LINK_DROPPED_TEXT, nextForkRefusalSeq()))
        }
    }

    @Synchronized private fun nextForkRefusalSeq(): Long = ++forkRefusalSeq

    // W110 U2/U3 (use-tether.ts :2587-2597): Fork again, and the side chat frames (all gated on protocol >= 183).
    private val sideChatRequests = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val sideChatReplyFlow = MutableStateFlow<SideChatReply?>(null)
    override val sideChatReply: StateFlow<SideChatReply?> = sideChatReplyFlow
    internal var sideChatRequestIds: () -> String = { UUID.randomUUID().toString() }

    override fun forkAgain(sessionId: String): Boolean =
        forkSupported(serverProtocolVersionState.value) && sendFrame(ClientMessage.SessionForkAgain(sessionId))

    override fun openSideChat(sourceId: String): String? {
        if (!forkSupported(serverProtocolVersionState.value)) return null
        val requestId = sideChatRequestIds()
        sideChatRequests[requestId] = sourceId
        if (sendFrame(ClientMessage.SideChatOpen(sourceId, requestId))) return requestId
        sideChatRequests.remove(requestId)
        return null
    }

    override fun keepSideChat(sessionId: String): Boolean =
        forkSupported(serverProtocolVersionState.value) && sendFrame(ClientMessage.SideChatKeep(sessionId))

    override fun closeSideChat(sessionId: String): Boolean =
        forkSupported(serverProtocolVersionState.value) && sendFrame(ClientMessage.SideChatClose(sessionId))

    /** use-tether.ts :1888-1893: an open in flight loses its `created` with the link; Try again reuses the side chat. */
    private fun failSideChatsOnLinkLoss() {
        for ((requestId, sourceId) in sideChatRequests.entries.toList()) {
            sideChatReplyFlow.value = SideChatReply(requestId, sourceId, null, SIDE_CHAT_LINK_DROPPED)
        }
        sideChatRequests.clear()
    }

    /** True when [requestId] was a proposal frame's: its refusal is kept on the proposal's local state, nothing else shows it. */
    private fun takeProposalRefusal(requestId: String, message: String): Boolean {
        val proposalId = synchronized(proposalRequests) { proposalRequests.remove(requestId) } ?: return false
        val refusal = Proposals.parseRefusal(message)
        proposalLocalState.update { current ->
            val held = current[proposalId]?.takeIf { it.requestId == requestId } ?: return@update current
            current + (proposalId to held.copy(refusal = refusal))
        }
        return true
    }

    override fun abandonHandoverRequest(requestId: String) {
        synchronized(handoverIdLock) { if (handoverComposerIds.remove(requestId)) handoverAbandonedIds.boundedAdd(requestId) }
    }

    override fun handoverCancel(sessionId: String, requestId: String): Boolean {
        val sent = sendFrame(ClientMessage.HandoverCancel(sessionId, requestId))
        if (sent) synchronized(handoverIdLock) {
            handoverStopIds[requestId] = sessionId
            while (handoverStopIds.size > HANDOVER_ID_CAP) handoverStopIds.remove(handoverStopIds.keys.first())
        } else emitError(LINK_RECONNECTING)
        return sent
    }

    override fun handoff(sourceId: String, targetId: String, engineText: String): Boolean =
        sendFrame(ClientMessage.Handoff(sourceId, targetId, engineText)).also { sent -> if (!sent) emitError(LINK_RECONNECTING) }

    /** use-tether.ts:1906-1913: purely client-side. */
    override fun clearHandoffBrief(sourceId: String) {
        handoffBriefsState.update { it - sourceId }
    }

    /** use-tether.ts:1175-1185: replace any reply for the same id, append, keep the last [METADATA_DRAFT_LIMIT]. */
    private fun addMetadataDraft(draft: PendingMetadataDraft) {
        metadataDraftsState.update { current -> (current.filterNot { it.requestId == draft.requestId } + draft).takeLast(METADATA_DRAFT_LIMIT) }
    }

    override fun requestSessionControls(sessionId: String) {
        sendFrame(ClientMessage.SessionControlsRequest(sessionId))
    }

    override fun requestWarmSessionControls(sessionId: String) {
        sendFrame(ClientMessage.SessionControlsRequest(sessionId, warm = true))
    }

    override fun pin(sessionId: String, pinned: Boolean) {
        if (!sendFrame(ClientMessage.Pin(sessionId, pinned))) emitError(LINK_RECONNECTING)
    }

    override fun rename(sessionId: String, name: String) {
        if (!sendFrame(ClientMessage.Rename(sessionId, name))) emitError(LINK_RECONNECTING)
    }

    override fun archive(sessionId: String) {
        if (!sendFrame(ClientMessage.Archive(sessionId))) emitError(LINK_RECONNECTING)
    }

    /**
     * T13.2 r2: End session. Under the lock: a live, handshaken socket of a running (not halted)
     * client; the key drawn for THIS server (r3: [expectedOrigin] = the socket's origin, so an End
     * armed before a server switch never ends a same-id session on the new one). Nothing is retried,
     * held or persisted. ta-coik.23: a key drawn for another server says so in the link's words, as a
     * closed socket does, instead of nothing. ta-coik.24: neither the session's liveness nor its being
     * listed is checked: the web sends `kill` on any OPEN socket (dashboard.tsx 90fbb9f :1176, :1184,
     * :1533 through use-tether.ts :337-344), and the server answers a session it does not hold with a
     * shown `error` ("That session no longer exists.", server.mjs 90fbb9f :9602-9603).
     */
    override fun kill(sessionId: String, expectedOrigin: String?) = sendKill(sessionId, null, expectedOrigin)

    /** The one `kill` send ([kill], and the End flow with its `teardownConsent`), under the rules above. */
    private fun sendKill(sessionId: String, teardownConsent: String?, expectedOrigin: String?) {
        if (sessionId.isEmpty()) return
        val sent = synchronized(lock) {
            val ws = socket
            val origin = socketOrigin
            if (ws == null || origin == null || !socketOpen || !handshakeDone || haltedLocked()) return@synchronized false
            // ta-coik.69: null = drawn with no server recorded: never "another server"; only a recorded DIFFERENT origin refuses.
            if (expectedOrigin != null && expectedOrigin != origin) return@synchronized false
            ws.send(ClientMessage.Kill(sessionId, teardownConsent).encode())
        }
        if (sent == false) emitError(LINK_RECONNECTING)
    }

    /**
     * ta-m7ef (v143 r3): `archive-inspect` for the End flow. A read: the same gate as [kill] (a live handshaken
     * socket of the server that drew the End), never queued or resent. False when not sent (the link says so).
     */
    private fun sendArchiveInspect(sessionId: String, requestId: String, expectedOrigin: String?): Boolean {
        if (sessionId.isEmpty() || requestId.isEmpty() || requestId.length > INSPECT_REQUEST_ID_MAX) return false
        val sent = synchronized(lock) {
            val ws = socket
            val origin = socketOrigin
            if (ws == null || origin == null || !socketOpen || !handshakeDone || haltedLocked()) return@synchronized false
            // ta-coik.69: null = drawn with no server recorded: never "another server"; only a recorded DIFFERENT origin refuses.
            if (expectedOrigin != null && expectedOrigin != origin) return@synchronized false
            ws.send(ClientMessage.ArchiveInspect(sessionId, requestId).encode())
        }
        if (!sent) emitError(LINK_RECONNECTING)
        return sent
    }

    override fun endSession(sessionId: String, expectedOrigin: String?) = endFlow.end(sessionId, expectedOrigin)

    override fun runTeardown() = endFlow.runTeardown()

    override fun endWithoutTeardown() = endFlow.endWithoutTeardown()

    override fun cancelEnd() = endFlow.cancel()

    // T5.1 sidebar sync (SidebarSync.kt): the exact frames, sent on the current handshaken socket.
    override fun discoverWorkspace(cwd: String, lastSeen: Map<String, Long>, watch: List<String>): Boolean {
        // T8.2: the latest watch set, which a redelivered workspace intent carries (use-tether.ts watchedRef).
        synchronized(lock) {
            discoverWatch = watch
            discoverLastSeen = lastSeen
        }
        return sendFrame(SidebarSync.discover(cwd, lastSeen, watch))
    }

    override fun markSeen(historyId: String, seenAt: Long): Boolean = sendFrame(SidebarSync.markSeen(historyId, seenAt))

    override fun setSessionOrder(cwd: String, order: List<String>): Boolean =
        sendFrame(SidebarSync.setSessionOrder(cwd, order)).also { sent -> if (sent) sidebarSync.applyLocalOrder(cwd, order) }

    override fun requestServerSettings(): Boolean = sendFrame(ClientMessage.ServerSettingsRequest)

    override val archiveStale: StateFlow<ArchiveStaleReply?> = sidebarSync.archiveStale

    override fun requestArchiveStale(mode: String, days: Int, exceptSessionId: String?, origin: String?): Boolean {
        val frame = ClientMessage.ArchiveStale(mode, days, exceptSessionId?.takeIf { it.isNotEmpty() })
        return if (origin == null) sendFrame(frame) else sendFrameFor(origin, frame)
    }

    override fun clearArchiveStale() = sidebarSync.clearArchiveStale()

    override fun setPinnedWorkspaces(pinned: List<String>): Boolean = sendFrame(SidebarSync.setPinnedWorkspaces(pinned))

    override fun requestAdvancedSettings(): Boolean = sendFrame(ClientMessage.AdvancedSettingsRequest)

    // ta-coik.5: any key the web's tabs write, the engine cards' included (no confirmation, as on the web).
    override fun setServerSettings(patch: JsonObject, origin: String): Boolean =
        patch.isNotEmpty() && sendFrameFor(origin, ClientMessage.SetServerSettings(patch))

    /**
     * v144 (use-tether.ts:1940-1963): one credential write. The waiter is registered and the frame enqueued under
     * [lock] on the socket opened for [origin]; none open settles at once as NoReply. Only a `server-settings-result`
     * with the same requestId settles it (a foreign or absent id is ignored); otherwise the web's 20 s no-reply
     * window ends it. A socket closing mid-flight does NOT settle early (the web waits the window out). The waiter
     * is removed on every exit, including the caller's cancellation. The frame (and its secrets) is not referenced
     * after the send.
     */
    override suspend fun changeServerSecret(patch: JsonObject, currentPassword: String, origin: String): ServerSecretOutcome {
        val requestId = secretRequestIds()
        val waiter = CompletableDeferred<ServerSecretOutcome>()
        val text = ClientMessage.SetServerSettings(patch, currentPassword, requestId).encode()
        val sent = synchronized(lock) {
            val ws = (if (socketOpen && handshakeDone && socketOrigin == origin) socket else null)
            if (ws == null) {
                null
            } else {
                secretRequests[requestId] = waiter
                ws.send(text)
            }
        }
        if (sent != true) {
            synchronized(lock) { secretRequests.remove(requestId) }
            return ServerSecretOutcome.NoReply
        }
        val timeout = scheduler.schedule(secretRequestTimeoutMs) { waiter.complete(ServerSecretOutcome.NoReply) }
        try {
            return withContext(Dispatchers.Default) { waiter.await() }
        } finally {
            timeout.cancel()
            synchronized(lock) { secretRequests.remove(requestId) }
        }
    }

    /** v144: the credential writes waiting for their `server-settings-result`, by requestId (guarded by [lock]). */
    private val secretRequests = HashMap<String, CompletableDeferred<ServerSecretOutcome>>()

    /** Test seam: credential writes still waiting (must return to 0: nothing leaks). */
    internal fun pendingSecretRequestCount(): Int = synchronized(lock) { secretRequests.size }

    /** Test seam: each credential write's requestId (production: a fresh random UUID, 36 chars; the server's cap is 64). */
    @Volatile
    internal var secretRequestIds: () -> String = { UUID.randomUUID().toString() }

    /** Test seam: the no-reply window (production: the web's 20 s). */
    @Volatile
    internal var secretRequestTimeoutMs: Long = ServerSecretOutcome.NO_REPLY_TIMEOUT_MS

    private fun onServerSettingsResult(webSocket: WebSocket, message: ServerMessage.ServerSettingsResult) {
        val requestId = message.requestId ?: return
        val waiter = synchronized(lock) { if (socket !== webSocket) null else secretRequests.remove(requestId) } ?: return
        waiter.complete(
            if (message.ok) {
                ServerSecretOutcome.Saved
            } else {
                ServerSecretOutcome.Refused(
                    message.reason ?: ServerSecretOutcome.REFUSED_FALLBACK_REASON,
                    message.message ?: ServerSecretOutcome.REFUSED_FALLBACK_MESSAGE,
                )
            },
        )
    }

    override fun setAdvancedSettings(message: ClientMessage.SetAdvancedSettings, origin: String): Boolean = sendFrameFor(origin, message)

    override fun detectEngines(origin: String): Boolean = sendFrameFor(origin, ClientMessage.DetectEngines)

    override val serverSettingsReplies: StateFlow<Long> = sidebarSync.serverSettingsReplies

    override val providerProfiles: StateFlow<ProvidersList?> = sidebarSync.providerProfiles

    override fun requestProviders(): Boolean {
        synchronized(lock) { providersWanted = true }
        return sendFrame(ClientMessage.ProvidersRequest)
    }

    // ta-q6p: the choke point for set-providers, under the lock the frames are folded under, so no
    // broadcast lands between the check and the send. ta-coik.17 r2: one write in flight; an edit
    // made meanwhile (or built from a list a broadcast or a reconnect replaced) is never refused:
    // it is queued, shown at once, and sent rebuilt on the server's newest list once the write in
    // flight is answered ([ProvidersOutbox], [flushProvidersLocked]).
    override fun setProviders(write: ProvidersWrite, origin: String): ProvidersRefusal? {
        synchronized(lock) {
            val newest = sidebarSync.serverProviderProfiles.value ?: return ProvidersRefusal.NoList
            val ws = (if (socketOpen && handshakeDone && socketOrigin == origin) socket else null) ?: return ProvidersRefusal.NotConnected
            val outbox = sidebarSync.providersOutbox
            if (outbox.inFlight.overdue(newest)) ws.send(ClientMessage.ProvidersRequest.encode())
            when (val step = outbox.submit(write, newest, epoch, socketOrigin)) {
                is ProvidersOutbox.Step.Send -> sendProvidersLocked(ws, step.write, newest)
                is ProvidersOutbox.Step.Refused -> return step.reason
                ProvidersOutbox.Step.Queued, ProvidersOutbox.Step.NoChange -> Unit
            }
            sidebarSync.reshowProviders()
            return null
        }
    }

    /** Sends [write] on [ws] as the one write in flight; one the socket will not take goes back to the queue. Under [lock]. */
    private fun sendProvidersLocked(ws: WebSocket, write: ProvidersWrite, base: ProvidersList) {
        val outbox = sidebarSync.providersOutbox
        if (!ws.send(write.message.encode())) {
            outbox.unsent(write)
            return
        }
        outbox.sent(write, base)
        // r3: if no list containing it comes in time, ask for the list (the reply answers it).
        scheduler.schedule(outbox.inFlight.timeoutMs) { askForOverdueProviders() }
    }

    /** ta-coik.17 r2: after a `providers` frame: the write in flight answered, the queued edits go out as one write. Under [lock]. */
    private fun flushProvidersLocked(ws: WebSocket) {
        val newest = sidebarSync.serverProviderProfiles.value ?: return
        sidebarSync.providersOutbox.next(newest, epoch, socketOrigin)?.let { sendProvidersLocked(ws, it, newest) }
        sidebarSync.reshowProviders()
    }

    override fun providersWriteStatus(): ProvidersWriteStatus =
        synchronized(lock) { sidebarSync.providersOutbox.inFlight.status(sidebarSync.serverProviderProfiles.value) }

    /** r3: the sent write is overdue: ask this socket for the registry; the reply answers it. */
    private fun askForOverdueProviders() {
        synchronized(lock) {
            val ws = (if (socketOpen && handshakeDone) socket else null) ?: return
            if (sidebarSync.providersOutbox.inFlight.overdue(sidebarSync.serverProviderProfiles.value)) ws.send(ClientMessage.ProvidersRequest.encode())
        }
    }

    // ta-q6p r2: Settings asked for the registry in this sign-in: every handshake asks again. Guarded by [lock].
    private var providersWanted = false

    // T5.3 search (SearchSync.kt).
    override fun search(cwd: String, query: String): Boolean = searchSync.search(cwd, query)

    override fun clearSearchResults() = searchSync.clearSearchResults()

    override fun runGlobalSearch(params: GlobalSearchParams): Boolean = searchSync.runGlobalSearch(params)

    override fun clearGlobalSearch() = searchSync.clearGlobalSearch()

    // T9.3 scheduled actions (ScheduledActions.kt).
    override fun requestScheduledActions(): Boolean = scheduledSync.request()

    override fun createSchedule(schedule: com.tether.app.protocol.ScheduledActionInput): Boolean = scheduledSync.create(schedule)

    override fun updateSchedule(scheduleId: String, schedule: com.tether.app.protocol.ScheduledActionInput): Boolean =
        scheduledSync.update(scheduleId, schedule)

    override fun controlSchedule(scheduleId: String, action: String): Boolean = scheduledSync.control(scheduleId, action)

    override fun cancelScheduledContinuation(sessionId: String, resetsAt: Long): Boolean =
        scheduledSync.cancelContinuation(sessionId, resetsAt)

    // T15.1 v131 Overview feed (OverviewSync.kt): the only two frames it ever sends.
    override fun subscribeOverview(subscription: com.tether.app.protocol.overview.OverviewSubscription): Boolean =
        synchronized(lock) { overviewSync.subscribe(subscription) { sendOverviewLocked(socket, it) } }

    override fun unsubscribeOverview() = synchronized(lock) { overviewSync.unsubscribe { sendOverviewLocked(socket, it) } }

    /**
     * An Overview frame, on [expected] only while it is the current socket, open and past the
     * handshake (never on an un-handshaken socket, never on one that replaced it). Caller holds [lock].
     */
    private fun sendOverviewLocked(expected: WebSocket?, message: ClientMessage): Boolean {
        if (expected == null || socket !== expected || !socketOpen || !handshakeDone) return false
        return expected.send(message.encode())
    }

    // ------------------------------------------------------------------
    // v109 node registry
    // ------------------------------------------------------------------

    override suspend fun addNode(origin: String, credential: NodeCredential, label: String?, baseUrl: String?): NodeRequestOutcome =
        when (val fields = NodeRegistryRules.nodeAdd(credential, label, baseUrl)) {
            is NodeAddFields.Refused -> refuseNodeRequest(fields.message, fields.emit)
            // The frame (and the credential in it) is built inside the send and
            // not referenced after it: nothing here outlives ws.send().
            is NodeAddFields.Ok -> nodeRequest(origin) { requestId ->
                ClientMessage.NodeAdd(credential.value, fields.label, fields.baseUrl, requestId)
            }
        }

    override suspend fun removeNode(origin: String, nodeId: String): NodeRequestOutcome {
        NodeRegistryRules.nodeIdProblem("node-remove", nodeId)?.let { return refuseNodeRequest(it, emit = true) }
        return nodeRequest(origin) { requestId -> ClientMessage.NodeRemove(nodeId, requestId) }
    }

    override suspend fun probeNode(origin: String, nodeId: String): NodeRequestOutcome {
        NodeRegistryRules.nodeIdProblem("node-probe", nodeId)?.let { return refuseNodeRequest(it, emit = true) }
        return nodeRequest(origin) { requestId -> ClientMessage.NodeProbe(nodeId, requestId) }
    }

    private fun refuseNodeRequest(message: String, emit: Boolean): NodeRequestOutcome {
        if (emit) emitError(message)
        return NodeRequestOutcome.Invalid(message)
    }

    /**
     * One node request: a fresh requestId, ONE send on the live socket, then the
     * first of (its `node-result` / a correlated `error`, the socket going away,
     * the timeout). Never queued, never retried (use-tether.ts sends once too).
     * The waiter is always removed, including when the caller is cancelled.
     */
    private suspend fun nodeRequest(origin: String, build: (requestId: String) -> ClientMessage): NodeRequestOutcome {
        val requestId = nodeRequestIds()
        val waiter = CompletableDeferred<NodeRequestOutcome>()
        val sent = transmitNodeRequest(origin, requestId, waiter, build)
        if (sent == null) {
            emitError(NodeRegistryRules.NOT_SENT_MESSAGE)
            return NodeRequestOutcome.NotSent
        }
        val timeout = scheduler.schedule(nodeRequestTimeoutMs) { waiter.complete(NodeRequestOutcome.TimedOut) }
        try {
            if (!sent) {
                // OkHttp refused it (the socket is closing): nothing went out, unless
                // the link-loss path already settled this waiter.
                if (waiter.complete(NodeRequestOutcome.NotSent)) emitError(NodeRegistryRules.NOT_SENT_MESSAGE)
            }
            // Resumed on Default, never inline on the thread that completes the
            // waiter (which may hold [lock]: detachSocketLocked).
            return withContext(Dispatchers.Default) { waiter.await() }
        } finally {
            timeout.cancel()
            synchronized(lock) { nodeRequests.remove(requestId) }
        }
    }

    /**
     * Register [waiter] and enqueue the frame on the socket that is live RIGHT
     * NOW, both under [lock], so a sign-in / drop cannot slip in between the
     * check and the send (the frame would go to the old socket and the request
     * be reported lost). OkHttp's send() only enqueues: it neither blocks nor
     * calls back (probeLink sends under the lock the same way). Null = no live
     * socket (nothing registered); false = OkHttp refused it. Not a suspend
     * function: the encoded frame (node-add's credential) dies with this call.
     * T10.3: only a socket opened for [origin] (the server the caller drew its
     * screen from) counts as live: after a switch, the frame goes nowhere.
     */
    private fun transmitNodeRequest(
        origin: String,
        requestId: String,
        waiter: CompletableDeferred<NodeRequestOutcome>,
        build: (requestId: String) -> ClientMessage,
    ): Boolean? {
        val text = build(requestId).encode()
        synchronized(lock) {
            val ws = (if (socketOpen && handshakeDone && socketOrigin == origin) socket else null) ?: return null
            nodeRequests[requestId] = waiter
            return ws.send(text)
        }
    }

    /** `node-result`: always the new [nodeResult] (as on the web); also ends its own request, if still waiting. */
    private fun onNodeResult(webSocket: WebSocket, message: ServerMessage.NodeResult) {
        val result = NodeActionResult(message.ok, message.nodeId, message.message, clock())
        if (!ifCurrent(webSocket) { nodeResultState.value = result }) return
        message.requestId?.let { completeNodeRequestOn(webSocket, it, NodeRequestOutcome.Answered(result)) }
    }

    /**
     * Test seam for race windows that timing alone cannot force: invoked at each
     * [RacePoint] (a frame admitted by the listener's socket check and about to
     * be handled; pending frames computed and about to be sent; a probe verdict
     * past its staleness check and about to act; a sign-in past its start()
     * and about to kick the connection). Null in production.
     */
    @Volatile
    internal var raceHook: ((RacePoint, Any?) -> Unit)? = null

    /** Test seam: the bound on a hydration read (production: [MIRROR_HYDRATE_TIMEOUT_MS]). */
    @Volatile
    internal var mirrorHydrateTimeoutMs: Long = MIRROR_HYDRATE_TIMEOUT_MS

    /** Test seam: how long a sign-in waits for a sign-out's store clear to land (ta-jt9 L-1). */
    @Volatile
    internal var signOutClearWaitMs: Long = LOGOUT_CALL_TIMEOUT_MS

    /** Test seam: the pause between start()'s settings reads (production: [SETTINGS_READ_RETRY_MS]). */
    @Volatile
    internal var settingsReadRetryMs: Long = SETTINGS_READ_RETRY_MS

    /** Test seam: the bound on the local-bind gate (production: [LOCAL_BIND_TIMEOUT_MS]). */
    @Volatile
    internal var localBindTimeoutMs: Long = LOCAL_BIND_TIMEOUT_MS

    /** Test seam: the pause before a superseded sign-in's revoke is retried (production: [REVOKE_RETRY_MS]). */
    @Volatile
    internal var revokeRetryMs: Long = REVOKE_RETRY_MS

    /** Test probe (ta-705 (4)): conversions of an event's raw JSON that ran while [lock] was held. */
    internal val eventConversionsUnderLock = java.util.concurrent.atomic.AtomicInteger()

    /** The one place a folded event's wire JSON becomes a tree, so a test can see where it runs. */
    private fun eventTreeOf(raw: kotlinx.serialization.json.JsonObject): JsObj {
        if (Thread.holdsLock(lock)) eventConversionsUnderLock.incrementAndGet()
        return JsCodec.fromJson(raw) as JsObj
    }

    /** Test seam: the bound on a mirror bind (production: [MIRROR_BIND_TIMEOUT_MS]). */
    @Volatile
    internal var mirrorBindTimeoutMs: Long = MIRROR_BIND_TIMEOUT_MS

    // ta-jt9 L-A2: the boot purge's outcome (see [awaitBootPurge]); true = decided.
    private val bootPurge = CompletableDeferred<Boolean>()

    /** Test seam: the boot purge's outcome (true = decided, and wiped if it purged). */
    internal val bootPurgeOutcome: kotlinx.coroutines.Deferred<Boolean> get() = bootPurge

    init {
        // ta-jt9 L-A, whether or not anything calls start(). Declared after every property: the
        // coroutine may run on another thread before the constructor returns.
        if (mirrorForWipe == null) {
            bootPurge.complete(true)
        } else {
            scope.launch(Dispatchers.IO) {
                try {
                    purgeMirrorIfSignedOut()
                    bootPurge.complete(true)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Undecided: completed false below, so this process runs without a mirror.
                } finally {
                    bootPurge.complete(false)
                }
            }
        }
    }

    /** Test seam: node requests still waiting for an answer (must return to 0: nothing leaks). */
    internal fun pendingNodeRequestCount(): Int = synchronized(lock) { nodeRequests.size }

    /**
     * An unknown / already-settled requestId is ignored. T10.3 r2: only while [webSocket] is the
     * current socket (checked and removed under one lock), so a frame of a socket already let go
     * can never end a request of the one that replaced it.
     */
    private fun completeNodeRequestOn(webSocket: WebSocket, requestId: String, outcome: NodeRequestOutcome) {
        val waiter = synchronized(lock) { if (socket !== webSocket) null else nodeRequests.remove(requestId) } ?: return
        waiter.complete(outcome)
    }

    /** Test seam (T10.3 r2): each node request's id (production: a fresh random one). */
    @Volatile
    internal var nodeRequestIds: () -> String = { "node-" + UUID.randomUUID() }

    /** Test seam (T8.5): each metadata draft request's id (use-tether.ts:1873, a fresh UUID). */
    @Volatile
    internal var draftRequestIds: () -> String = { UUID.randomUUID().toString() }

    /**
     * Another server's registry and event log, or ones seen before a sign-out, must never show.
     * (The web reloads the page on every sign-in, which starts both over.)
     */
    private fun clearSignInViews() {
        // ta-t7l r2: the settings frames carry the server's password and proxy token in plaintext:
        // a sign-out (or a sign-in anew) drops them.
        sidebarSync.clearSettings()
        synchronized(lock) { providersWanted = false }
        nodesState.value = emptyList()
        nodeResultState.value = null
        serverProtocolVersionState.value = null
        // T8.5: the web's pendingDrafts start over with the page.
        metadataDraftsState.value = emptyList()
        handoffBriefsState.value = emptyMap()
        eventLogState.update { EventLog(generation = it.generation + 1) }
        // T15.1: signed out (Lock) or signed in anew: no overview data or subscription survives it.
        synchronized(lock) { overviewSync.clear() }
    }

    /**
     * ta-t7l r2: the one way into [ConnectionState.AuthRequired]. The settings frames (the server's
     * password and proxy token in plaintext) are dropped first: a client that may not read this
     * server any more holds nothing of its settings.
     */
    private fun enterAuthRequired() {
        sidebarSync.clearSettings()
        connectionState.value = ConnectionState.AuthRequired
    }

    /**
     * Ordinary frames go out only on a LIVE connection: open and past `ready` +
     * `hello`. Encoded outside the lock; enqueued under it, on the socket that
     * is live at that moment (see transmitNodeRequest).
     */
    private fun sendFrame(message: ClientMessage): Boolean {
        val text = message.encode()
        synchronized(lock) {
            val ws = (if (socketOpen && handshakeDone) socket else null) ?: return false
            return sendLocked(ws, message, text)
        }
    }

    /** [WebSocket.send] of [text] (= [message] encoded); an `attach` handed over is [lastAttachSent]. Caller holds [lock]. */
    private fun sendLocked(ws: WebSocket, message: ClientMessage, text: String): Boolean {
        val sent = ws.send(text)
        if (sent && message is ClientMessage.Attach) lastAttachSent = ws to message.sessionId
        return sent
    }

    /**
     * ta-t7l: [sendFrame], but only on a live socket opened for [origin] (checked under the lock
     * the send takes): a settings write drawn from one server is dropped after a switch.
     */
    private fun sendFrameFor(origin: String, message: ClientMessage): Boolean {
        val text = message.encode()
        synchronized(lock) {
            val ws = (if (socketOpen && handshakeDone && socketOrigin == origin) socket else null) ?: return false
            return sendLocked(ws, message, text)
        }
    }

    /**
     * [sendFrame], but only on [expected]: a frame computed for one socket (a
     * pending record, the attach of its session) is dropped rather than handed
     * to a socket that replaced it, possibly one to another server.
     */
    private fun sendFrameOn(expected: WebSocket, message: ClientMessage): Boolean {
        val text = message.encode()
        synchronized(lock) {
            if (socket !== expected || !socketOpen || !handshakeDone) return false
            return sendLocked(expected, message, text)
        }
    }

    private fun emitError(message: String) {
        errorsFlow.tryEmit(message)
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    /** The URL alone shows the server is local and the OS would block it: don't touch the network. */
    private fun blockedBeforeConnect(base: HttpUrl): Boolean =
        localNetworkAccess.isRestricted() && LocalNetworkHosts.isLocalHost(base.host)

    /**
     * A connect attempt failed at the transport level. Was it the local-network
     * block? Covers names that resolve to a LAN address (split-horizon DNS), which
     * [blockedBeforeConnect] cannot see. Resolves only when access is restricted
     * and the failure is a transport one, so it adds nothing to the normal path.
     * Must run off the main thread (every caller is on Dispatchers.IO).
     */
    private fun blockedAfterFailure(base: HttpUrl, error: IOException): Boolean {
        if (!localNetworkAccess.isRestricted() || !LocalNetworkDenial.isTransportFailure(error)) return false
        val targetIsLocal = LocalNetworkHosts.isLocalHost(base.host) || try {
            httpClient.dns.lookup(base.host).any { LocalNetworkHosts.isLocalAddress(it.address) }
        } catch (_: IOException) {
            false
        }
        return LocalNetworkDenial.isBlockedByPermission(restricted = true, targetIsLocal = targetIsLocal, error = error)
    }

    private fun normalizeBaseUrl(raw: String): HttpUrl? {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty()) return null
        val withScheme = if ("://" in trimmed) trimmed else "https://$trimmed"
        return withScheme.toHttpUrlOrNull()
    }

    /**
     * Attach whatever credential is in force. This is the ONLY place the two auth
     * modes differ, so nothing downstream has to know which one is in use.
     *
     * ta-41x: a session cookie is an ambient credential, and the server accepts a write made with
     * one only from its own origin (tether#216). So a cookie always travels with the [server]'s
     * [consoleOrigin], the same Origin the `/ws` upgrade sends: every cookie request looks like
     * the console's own, and none relies on the server's allowance for a request with no Origin.
     * [server] is the base the request is addressed to (every caller resolves its URL on it). A
     * device token is not ambient (no page can attach it) and is sent as before.
     */
    private fun Request.Builder.authorize(credential: Credential?, server: HttpUrl): Request.Builder = when (credential) {
        // ta-96z: ONE Cookie header, under the name the server issued this cookie as, and never
        // both names: one credential, presented exactly as it was issued.
        is Credential.Cookie -> header("Cookie", "${credential.name}=${credential.value}").header("Origin", consoleOrigin(server))
        is Credential.DeviceToken -> header("Authorization", "Bearer ${credential.value}")
        null -> this
    }

    /** What /healthz tells an unauthenticated client: the native window + pairing capability. */
    private class Health(
        val protocolVersion: Int?,
        val nativeProtocolFloor: Int?,
        val pairing: Boolean,
        /** T10.6: `setupRequired: true` (lib/setup-server.mjs :810-816): a first-run server, no sign-in yet. */
        val setupRequired: Boolean = false,
    ) {
        /**
         * No protocolVersion at all = a probe this client cannot read; the WS
         * handshake (ready + hello) decides then. Otherwise a missing floor is a
         * pre-v129 server, too old for this app.
         */
        fun incompatibility(): Incompatibility? =
            if (protocolVersion == null) null else Compatibility.evaluate(protocolVersion, nativeProtocolFloor)
    }

    @Throws(IOException::class)
    private fun probeHealth(base: HttpUrl): Health {
        // /healthz is unauthenticated, but send the credential when one exists:
        // a deployment that puts the probe behind its own gate still answers.
        // ONLY to the server that credential belongs to: login()/pair() probe a
        // server the user just typed, which must never see another one's cookie
        // or device token.
        val credential = synchronized(lock) {
            credentialValue?.takeIf { baseUrlValue?.let { sameOrigin(it, base) } == true }
        }
        val request = Request.Builder()
            .url(base.resolve("/healthz")!!)
            .authorize(credential, base)
            .build()
        authHttp.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException(tr("healthz returned HTTP {code}", "code" to response.code))
            val obj = parseJsonObject(response)
            return Health(
                protocolVersion = obj?.get("protocolVersion")?.jsonPrimitive?.content?.toIntOrNull(),
                nativeProtocolFloor = obj?.get("nativeProtocolFloor")?.jsonPrimitive?.content?.toIntOrNull(),
                // Absent flag = an older server, which cannot pair.
                pairing = obj?.get("pairing")?.jsonPrimitive?.content == "true",
                setupRequired = obj?.get("setupRequired")?.jsonPrimitive?.content == "true",
            )
        }
    }

    private fun sameOrigin(a: HttpUrl, b: HttpUrl): Boolean =
        a.scheme == b.scheme && a.host == b.host && a.port == b.port

    private fun parseJsonObject(response: Response): JsonObject? = try {
        val text = response.body.string()
        // T6.2: a deeply nested body would overflow the parser's stack (ServerMessage.MAX_FRAME_DEPTH).
        if (ServerMessage.nestsDeeperThan(text, ServerMessage.MAX_FRAME_DEPTH)) null
        else com.tether.app.protocol.TetherJson.parseToJsonElement(text) as? JsonObject
    } catch (_: Exception) {
        null
    }

    /** A string field of a JSON object; null when absent or not a string (never throws). */
    private fun JsonObject?.stringField(name: String): String? =
        (this?.get(name) as? JsonPrimitive)?.takeIf { it.isString }?.content

    /**
     * A login refusal that did not come from Tether, with what the screen may show to tell a
     * proxy from Tether in one try: the status, the auth scheme of any challenge (never the
     * realm) and the `Server` product, each only when it is a plain token. No body is kept.
     */
    private fun gatewayRefusal(response: Response): LoginResult.GatewayRefused = LoginResult.GatewayRefused(
        status = response.code,
        scheme = response.header("WWW-Authenticate")?.trim()?.substringBefore(' ')?.takeIf { AUTH_SCHEME.matches(it) },
        server = response.header("Server")?.trim()?.substringBefore(' ')?.takeIf { SERVER_PRODUCT.matches(it) },
    )

    private fun parseJsonField(response: Response, field: String): String? =
        parseJsonObject(response)?.get(field)?.jsonPrimitive?.content
}

/** v151: how many handover requestIds the client remembers for refusal routing (a successful request is never echoed). */
private const val HANDOVER_ID_CAP = 64
