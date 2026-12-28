package com.tether.app.client

import com.tether.app.ui.TetherViewModel
import com.tether.app.ui.prefs.DataStoreDraftStore
import com.tether.app.ui.prefs.DraftStore
import com.tether.app.ui.prefs.InMemoryDraftStore
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.WebSocket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** W129: the draft store's one append per key, and what the client does when a write fails or the process ends inside it. */
@OptIn(ExperimentalCoroutinesApi::class)
class SlashRefusalStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private val origin = serverOrigin("https://tether.test")!!

    private fun connect(h: ConnectionHarness, client: RealTetherClient): WebSocket {
        h.enqueueConnect()
        client.start()
        val ws = h.nextSocket()
        h.handshake(ws)
        client.attach("s1")
        h.expectFrame("attach")
        ws.send(snapshotFrame("s1", 1))
        h.await(client.projections) { it.containsKey("s1") }
        return ws
    }

    private fun originOf(h: ConnectionHarness) = serverOrigin(h.server.url("/").toString())!!

    private fun refuse(ws: WebSocket, key: String) =
        ws.send("""{"type":"error","message":"x","code":"slash_terminal_only","params":{"name":"panel"},"sessionId":"s1","idempotencyKey":"$key"}""")

    @Test
    fun oneAppendPerKeyInTheFileEvenAfterTheTextWasErased() = runBlocking {
        val job = Job()
        val store = DataStoreDraftStore.create(File(tmp.root, DraftStore.FILE_NAME), CoroutineScope(Dispatchers.IO + job))
        store.write(origin, "a", "next")
        assertTrue(store.appendRefused(origin, "a", "k1", "/panel"))
        assertTrue(store.appendRefused(origin, "a", "k2", "/panel"))
        assertFalse(store.appendRefused(origin, "a", "k1", "/panel"))
        assertEquals("next\n/panel\n/panel", store.read(origin, "a"))
        // A write from before either was seen keeps both; one from after the first keeps the second.
        store.edit(origin, "a", "nex", 0)
        assertEquals("nex\n/panel\n/panel", store.read(origin, "a"))
        store.edit(origin, "a", "ne", 1)
        assertEquals("ne\n/panel", store.read(origin, "a"))
        store.markShown(origin, "a", 2)
        store.write(origin, "a", "")
        assertEquals("", store.read(origin, "a"))
        assertFalse(store.appendRefused(origin, "a", "k1", "/panel"))
        assertEquals("", store.read(origin, "a"))
        assertEquals(setOf("k1", "k2"), store.refusedKeys(origin))
        job.cancelAndJoin()
    }

    @Test
    fun aFailedWriteKeepsTheRecordIsReportedAndIsTriedAgain() {
        val h = ConnectionHarness()
        try {
            val inner = InMemoryDraftStore()
            val failures = AtomicInteger(2)
            val drafts = object : DraftStore by inner {
                override suspend fun appendRefused(origin: String, sessionId: String, key: String, text: String): Boolean {
                    if (failures.getAndDecrement() > 0) throw IOException("No space left on device")
                    return inner.appendRefused(origin, sessionId, key, text)
                }
            }
            val client = h.newClient(refusedDrafts = drafts)
            val ws = connect(h, client)
            client.send("s1", "/panel")
            val key = h.expectFrame("send")["idempotencyKey"]!!.jsonPrimitive.content
            val error = CompletableDeferred<String>()
            val collector = CoroutineScope(Dispatchers.Unconfined)
            collector.launch { error.complete(client.errors.first()) }
            refuse(ws, key)
            h.await(client.pendingSends) { it.isEmpty() }
            assertTrue(runBlocking { withTimeout(5_000) { error.await() } }.contains("could not be saved"))
            assertEquals("/panel", runBlocking { inner.read(originOf(h), "s1") })
        } finally {
            h.close()
        }
    }

    @Test
    fun aRecordWhoseTextWasStoredBeforeTheProcessEndedIsNeverSentAgain() {
        val first = ConnectionHarness()
        val second = ConnectionHarness()
        try {
            val one = first.newClient()
            connect(first, one)
            one.send("s1", "/panel")
            val key = first.expectFrame("send")["idempotencyKey"]!!.jsonPrimitive.content
            var raw: String? = null
            runBlocking { withTimeout(5_000) { while (raw?.contains(key) != true) { raw = first.settings.readPendingInput(originOf(first)); kotlinx.coroutines.delay(20) } } }

            val drafts = InMemoryDraftStore()
            val two = second.newClient(refusedDrafts = drafts)
            val there = originOf(second)
            runBlocking {
                second.settings.writePendingInput(there, raw!!)
                drafts.appendRefused(there, "s1", key, "/panel")
                drafts.markShown(there, "s1", 1)
                drafts.write(there, "s1", "") // and the operator has erased it since
            }
            connect(second, two)
            assertEquals(emptyList<Any>(), second.framesUntilBarrier())
            assertTrue(two.pendingSends.value.isEmpty())
            assertEquals("", runBlocking { drafts.read(there, "s1") })
        } finally {
            first.close()
            second.close()
        }
    }

    @Test
    fun typingWhileTheDraftIsStillBeingReadKeepsTheRefusedText() {
        val main = StandardTestDispatcher()
        Dispatchers.setMain(main)
        try {
            runTest(main) {
                val inner = InMemoryDraftStore()
                val gate = CompletableDeferred<Unit>()
                val store = object : DraftStore by inner {
                    override suspend fun read(origin: String, sessionId: String): String {
                        gate.await()
                        return inner.read(origin, sessionId)
                    }
                }
                val client = object : com.tether.app.ui.StubClient() {
                    override val serverUrl = kotlinx.coroutines.flow.MutableStateFlow<String?>(origin)
                }
                val vm = TetherViewModel(client, store, monotonicClock = { testScheduler.currentTime })
                runCurrent()
                vm.loadDraft("a")
                runCurrent()
                inner.appendRefused(origin, "a", "k1", "/panel")
                vm.setDraft("a", "typed")
                runCurrent()
                assertEquals("typed\n/panel", inner.read(origin, "a"))
                gate.complete(Unit)
                runCurrent()
                assertEquals("typed\n/panel", vm.loadedDraft("a"))
                assertEquals("typed\n/panel", inner.read(origin, "a"))
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun aDraftThatCannotBeReadDoesNotEndTheApp() {
        val main = StandardTestDispatcher()
        Dispatchers.setMain(main)
        try {
            runTest(main) {
                var broken = true
                val inner = InMemoryDraftStore()
                inner.write(origin, "a", "kept")
                val store = object : DraftStore by inner {
                    override suspend fun read(origin: String, sessionId: String): String {
                        if (broken) throw IOException("unreadable")
                        return inner.read(origin, sessionId)
                    }
                }
                val client = object : com.tether.app.ui.StubClient() {
                    override val serverUrl = kotlinx.coroutines.flow.MutableStateFlow<String?>(origin)
                }
                val vm = TetherViewModel(client, store, monotonicClock = { testScheduler.currentTime })
                runCurrent()
                vm.loadDraft("a")
                runCurrent()
                broken = false
                vm.loadDraft("a")
                runCurrent()
                assertEquals("kept", vm.loadedDraft("a"))
            }
        } finally {
            Dispatchers.resetMain()
        }
    }
}
