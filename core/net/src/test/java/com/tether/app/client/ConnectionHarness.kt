package com.tether.app.client

import com.tether.app.client.sync.SessionRetention
import com.tether.app.protocol.TetherJson
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.fail

/**
 * Deterministic test [Scheduler]: nothing runs until the test fires it, so a
 * reconnect delay, a ping timeout or the background grace is an inspectable
 * value and a synchronous step, never a real sleep.
 */
class ManualScheduler : Scheduler {
    class Task(val delayMs: Long, private val body: () -> Unit, val heartbeat: Boolean = false) {
        @Volatile var cancelled = false
        @Volatile var fired = false
        fun fire() {
            check(!cancelled && !fired) { "task ($delayMs ms) is not pending" }
            fired = true
            body()
        }
    }

    private val tasks = mutableListOf<Task>()

    override fun schedule(delayMs: Long, task: () -> Unit): Cancellable = add(Task(delayMs, task))

    /** W7 H1 (R-N1): the foreground heartbeat is its own kind, so no test has to match a (variable) delay value. */
    override fun scheduleHeartbeat(delayMs: Long, task: () -> Unit): Cancellable = add(Task(delayMs, task, heartbeat = true))

    private fun add(t: Task): Cancellable {
        synchronized(tasks) { tasks += t }
        return Cancellable { t.cancelled = true }
    }

    /** Pending timers other than the heartbeat (which every ready foreground link now holds): see [pendingHeartbeats]. */
    fun pending(): List<Task> = synchronized(tasks) { tasks.filter { !it.cancelled && !it.fired && !it.heartbeat } }

    /** The heartbeat runs still pending: after any detach/background/stop there must be none, and never more than one. */
    fun pendingHeartbeats(): List<Task> = synchronized(tasks) { tasks.filter { !it.cancelled && !it.fired && it.heartbeat } }

    /** Every timer ever scheduled except the heartbeat's. */
    fun history(): List<Task> = synchronized(tasks) { tasks.filter { !it.heartbeat } }

    /** Waits (for client threads to get there, not for time) until a matching task is pending. Never the heartbeat. */
    fun await(predicate: (Long) -> Boolean): Task {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (System.nanoTime() < deadline) {
            pending().firstOrNull { predicate(it.delayMs) }?.let { return it }
            Thread.sleep(5)
        }
        fail("no pending task matched; pending=${pending().map { it.delayMs }}")
        error("unreachable")
    }
}

// R-N1: the heartbeat is excluded from [isReconnectDelay]'s callers structurally, not by delay: ManualScheduler.pending / await never return it.
/** Backoff delays with this base never collide with the ping (8 s) or grace (180 s) timers. */
fun testBackoff() = Backoff(baseMs = 1_100, capMs = 30_000, random = { 0.0 })

fun isReconnectDelay(ms: Long) = ms != ConnectionTimings.PING_TIMEOUT_MS && ms != ConnectionTimings.RESUME_PING_TIMEOUT_MS &&
    ms != ConnectionTimings.BACKGROUND_GRACE_MS &&
    ms != NodeRegistryRules.REQUEST_TIMEOUT_MS && ms != ConnectionTimings.DEFERRED_ATTACH_MAX_WAIT_MS

const val HEALTH_143 = """{"ok":true,"protocolVersion":143,"nativeProtocolFloor":129}"""

fun readyFrame(
    protocolVersion: Int = 143,
    floor: Int? = 129,
    workspaceRoot: String? = null,
): String = buildString {
    append("""{"type":"ready","protocolVersion":$protocolVersion,""")
    if (floor != null) append(""""nativeProtocolFloor":$floor,""")
    append(""""sessions":[],"providers":[],""")
    append(""""workspaceRoot":${if (workspaceRoot == null) "null" else "\"$workspaceRoot\""}}""")
}

/** [ConnectionHarness.frame]: no byte reached the server for this long = no frame is coming. */
const val FRAME_IDLE_SECONDS = 20L

/** [ConnectionHarness.frame]: a hang guard, whatever the progress. */
const val FRAME_HARD_CAP_SECONDS = 180L

/** A server socket factory whose accepted sockets add every byte read to [counter] (TLS wraps them unchanged). */
class CountingServerSocketFactory(private val counter: AtomicLong) : javax.net.ServerSocketFactory() {
    private inner class CountingSocket : java.net.Socket() {
        private val counted: java.io.InputStream by lazy {
            object : java.io.FilterInputStream(super@CountingSocket.getInputStream()) {
                override fun read(): Int = super.read().also { if (it >= 0) counter.incrementAndGet() }
                override fun read(b: ByteArray, off: Int, len: Int): Int =
                    super.read(b, off, len).also { if (it > 0) counter.addAndGet(it.toLong()) }
            }
        }

        override fun getInputStream(): java.io.InputStream = counted
    }

    private fun counting() = object : java.net.ServerSocket() {
        override fun accept(): java.net.Socket = CountingSocket().also { implAccept(it) }
    }

    override fun createServerSocket(): java.net.ServerSocket = counting()
    override fun createServerSocket(port: Int): java.net.ServerSocket = counting().apply { bind(java.net.InetSocketAddress(port)) }
    override fun createServerSocket(port: Int, backlog: Int): java.net.ServerSocket =
        counting().apply { bind(java.net.InetSocketAddress(port), backlog) }
    override fun createServerSocket(port: Int, backlog: Int, address: java.net.InetAddress?): java.net.ServerSocket =
        counting().apply { bind(java.net.InetSocketAddress(address, port), backlog) }
}

/**
 * A MockWebServer "Tether" plus a RealTetherClient on a [ManualScheduler] and a
 * manual clock. Frames the client sends land in [received] in wire order.
 */
class ConnectionHarness(
    /** The client's HTTP client (its connection pool is observable). */
    val http: OkHttpClient = OkHttpClient(),
) {
    /** Bytes the server has read off its accepted sockets (ta-wvz: [frame]'s progress signal). */
    val serverBytesRead = AtomicLong()

    val server = MockWebServer().apply { serverSocketFactory = CountingServerSocketFactory(serverBytesRead) }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val sockets = LinkedBlockingQueue<WebSocket>()
    val received = LinkedBlockingQueue<String>()
    val log = java.util.concurrent.ConcurrentLinkedQueue<String>()
    val serverCloses = LinkedBlockingQueue<Int>()
    val scheduler = ManualScheduler()
    val now = AtomicLong(1_000_000)
    lateinit var client: RealTetherClient

    /** tth-1om0: where the client closes pooled connections; null = the client's own default. */
    var ioDispatcher: kotlinx.coroutines.CoroutineDispatcher? = null

    /** tth-dywx: every TetherLink diagnostic line the client emitted, in order. */
    val linkLog = java.util.concurrent.ConcurrentLinkedQueue<String>()

    /** ta-coik.32: every TetherTiming line the client emitted, in order. */
    val timing = java.util.concurrent.ConcurrentLinkedQueue<String>()
    lateinit var settings: InMemorySettings

    /** Runs on the server's reader thread before a client frame is recorded (a test may block it). */
    @Volatile var onServerMessage: ((String) -> Unit)? = null

    /**
     * ta-2uq: every `ready` now asks for the catalog (`{"type":"providers-snapshot"}`, a read, as the
     * web does). Unless a test turns this off, that bare request is recorded in [catalogRequests]
     * instead of [received], so the suites that prove an exact frame order after the handshake keep
     * proving it; ProviderRefreshTransmissionTest asserts the request itself (in order, with this off).
     */
    @Volatile var separateCatalogRequests = true
    val catalogRequests = LinkedBlockingQueue<String>()

    /** T9.3: every `ready` also asks for the scheduled actions snapshot (a read); kept apart likewise. */
    @Volatile var separateScheduledRequests = true
    val scheduledRequests = LinkedBlockingQueue<String>()

    private val listener = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: okhttp3.Response) {
            sockets.put(webSocket)
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            log.add("${System.identityHashCode(webSocket)}:${text.take(40)}")
            onServerMessage?.invoke(text)
            if (separateCatalogRequests && text == READY_CATALOG_REQUEST) {
                catalogRequests.put(text)
            } else if (separateScheduledRequests && text == READY_SCHEDULED_REQUEST) {
                scheduledRequests.put(text)
            } else {
                received.put(text)
            }
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            serverCloses.put(code)
            webSocket.close(1000, null)
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: okhttp3.Response?) {
            serverCloses.put(-1)
        }
    }

    /** The next connect attempt: auth probe ok, then the WS upgrade. */
    fun enqueueConnect(probeDelayMs: Long = 0) {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody("""{"authenticated":true}""")
                .setHeadersDelay(probeDelayMs, TimeUnit.MILLISECONDS),
        )
        server.enqueue(MockResponse().withWebSocketUpgrade(listener))
    }

    /** The WS upgrade on its own (for a test that serves requests with its own dispatcher). */
    fun upgradeResponse(): MockResponse = MockResponse().withWebSocketUpgrade(listener)

    fun enqueueAuthFailure(code: Int = 500) {
        server.enqueue(MockResponse().setResponseCode(code).setBody("{}"))
    }

    fun newClient(
        backoff: Backoff = testBackoff(),
        configured: Boolean = true,
        deviceToken: String? = null,
        sweepIntervalMs: Long = 3_600_000,
        retentionBudgetBytes: Long? = null,
        retainedOthers: Int = SessionRetention.DEFAULT_OTHERS,
        refusedDrafts: com.tether.app.ui.prefs.DraftStore? = null,
    ): RealTetherClient {
        server.start()
        settings = if (deviceToken != null) {
            InMemorySettings(initialBaseUrl = server.url("/").toString().trimEnd('/'), initialDeviceToken = deviceToken)
        } else if (configured) {
            InMemorySettings(initialBaseUrl = server.url("/").toString().trimEnd('/'), initialCookie = "cookie")
        } else {
            InMemorySettings()
        }
        client = RealTetherClient(
            settings = settings,
            httpClient = http,
            timing = { timing.add(it) },
            linkLog = { linkLog.add(it) },
            scope = scope,
            clock = { now.get() },
            backoff = backoff,
            // The sweeper is not under test here (unless a test asks for it); keep it out of the way.
            sweepIntervalMs = sweepIntervalMs,
            scheduler = scheduler,
            retentionBudgetBytes = retentionBudgetBytes ?: (Runtime.getRuntime().maxMemory() / 4),
            retainedOthers = retainedOthers,
            ioDispatcher = ioDispatcher ?: kotlinx.coroutines.Dispatchers.IO,
            refusedDrafts = refusedDrafts,
        )
        return client
    }

    fun nextSocket(): WebSocket {
        val ws = sockets.poll(20, TimeUnit.SECONDS)
        assertNotNull("client never reached the ws upgrade", ws)
        return ws!!
    }

    /**
     * ta-wvz: the next client frame. The bound is on IDLENESS, not on the frame's size: it fails once
     * [FRAME_IDLE_SECONDS] pass with no byte reaching the server, and keeps waiting while a large
     * frame (a near-limit attachment send is ~32 MiB) is still arriving on a loaded box.
     */
    fun frame(): JsonObject {
        val hardDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(FRAME_HARD_CAP_SECONDS)
        var text: String? = null
        var seen = serverBytesRead.get()
        while (text == null && System.nanoTime() < hardDeadline) {
            text = received.poll(FRAME_IDLE_SECONDS, TimeUnit.SECONDS)
            val now = serverBytesRead.get()
            if (now == seen) break
            seen = now
        }
        assertNotNull(
            "expected a client frame; connection=${client.connection.value} " +
                "pending=${scheduler.pending().map { it.delayMs }} requests=${server.requestCount} log=${log.toList()}",
            text,
        )
        return TetherJson.parseToJsonElement(text!!) as JsonObject
    }

    fun expectFrame(type: String): JsonObject {
        val f = frame()
        assertEquals("unexpected frame $f", type, f.type())
        return f
    }

    /**
     * Ordering barrier from the client side: send a frame nobody else sends
     * and read up to it. Everything before it is returned — proof by wire
     * order that nothing else went out, with no timing involved.
     */
    fun framesUntilBarrier(): List<JsonObject> {
        client.pin("barrier-${now.get()}", true)
        val out = mutableListOf<JsonObject>()
        while (true) {
            val f = frame()
            if (f.type() == "pin" && f["sessionId"]!!.jsonPrimitive.content.startsWith("barrier-")) return out
            out += f
        }
    }

    /**
     * Ordering barrier from the server side: every frame sent on [ws] before
     * this one has been handled once the client shows the barrier session.
     */
    fun serverBarrier(ws: WebSocket) {
        val id = "barrier-${System.nanoTime()}"
        ws.send(
            """{"type":"created","session":{"id":"$id","provider":"claude","name":"b","cwd":"/w","status":"ready",
               "startedAt":1,"updatedAt":1,"endedAt":null,"exitCode":null,"pinned":false,"runtimeArchived":false,"mode":"headless"}}""",
        )
        await(client.sessions) { list -> list.any { it.id == id } }
    }

    /** ready -> hello, and the client reports Connected. */
    fun handshake(ws: WebSocket, ready: String = readyFrame()): JsonObject {
        ws.send(ready)
        val hello = expectFrame("hello")
        await(client.connection) { it == ConnectionState.Connected }
        return hello
    }

    fun <T> await(flow: StateFlow<T>, predicate: (T) -> Boolean): T =
        runBlocking { withTimeout(20_000) { flow.first(predicate) } }

    fun close() {
        if (::client.isInitialized) client.stop()
        while (true) {
            val ws = sockets.poll() ?: break
            // MockWebServer's server-side cancel() can NPE; close is enough here.
            runCatching { ws.close(1000, null) }
        }
        scope.cancel()
        server.shutdown()
    }
}

/**
 * ta-2uq: the bare catalog request every `ready` now sends. The suites with their own server
 * listeners leave it out of the frames they prove an exact order on (as [ConnectionHarness] does).
 */
const val READY_CATALOG_REQUEST = """{"type":"providers-snapshot"}"""

/** T9.3: the bare scheduled-actions request every `ready` sends (use-tether.ts:801), left out likewise. */
const val READY_SCHEDULED_REQUEST = """{"type":"scheduled-actions"}"""

/** One of the two bare reads every `ready` sends (the catalog, the scheduled actions). */
fun isReadyRead(text: String): Boolean = text == READY_CATALOG_REQUEST || text == READY_SCHEDULED_REQUEST

fun JsonObject.type(): String? = this["type"]?.jsonPrimitive?.content

fun snapshotFrame(
    sessionId: String,
    throughSeq: Long,
    state: String? = """{"tetherSessionId":"$sessionId","provider":"claude","cwd":"/w"}""",
    reset: Boolean = false,
    trimmedBefore: Int? = null,
): String = buildString {
    append("""{"type":"snapshot","sessionId":"$sessionId","throughSeq":$throughSeq""")
    if (state != null) append(""","state":$state""")
    if (reset) append(""","reset":true""")
    if (trimmedBefore != null) append(""","trimmedBefore":$trimmedBefore""")
    append("}")
}

fun turnStartedEvent(sessionId: String, turnId: String, seq: Long, key: String? = null): String =
    """{"type":"event","sessionId":"$sessionId","event":{"type":"turn_started","turnId":"$turnId",""" +
        (if (key != null) """"idempotencyKey":"$key",""" else "") +
        """"seq":$seq,"ts":$seq}}"""
