package com.tether.app.ui

import com.tether.app.client.ConnectionHarness
import com.tether.app.client.serverOrigin
import com.tether.app.client.snapshotFrame
import com.tether.app.ui.prefs.DataStoreDraftStore
import com.tether.app.ui.prefs.DraftStore
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.WebSocket
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * W129: the real client and the real view model together over one draft FILE. A refused command's text is written once, by
 * the client; the view model only shows it: on disk and in the field exactly once, whatever chat is on screen.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SlashRefusalDraftTest {
    @get:Rule val tmp = TemporaryFolder()

    private val h = ConnectionHarness()
    private val main = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val storeJob = Job()
    private lateinit var store: DraftStore
    private lateinit var ws: WebSocket
    private val origin get() = serverOrigin(h.server.url("/").toString())!!

    @Before fun setUp() {
        Dispatchers.setMain(main)
        store = DataStoreDraftStore.create(File(tmp.root, DraftStore.FILE_NAME), CoroutineScope(Dispatchers.IO + storeJob))
        val client = h.newClient(refusedDrafts = store)
        h.enqueueConnect()
        client.start()
        ws = h.nextSocket()
        h.handshake(ws)
        client.attach("s1")
        h.expectFrame("attach")
        ws.send(snapshotFrame("s1", 1))
        h.await(client.projections) { it.containsKey("s1") }
    }

    @After fun tearDown() {
        h.close()
        runBlocking { storeJob.cancelAndJoin() }
        Dispatchers.resetMain()
        main.close()
    }

    /** Send [text] and have the server refuse it; returns once the pending record is gone (the draft is written by then). */
    private fun refused(text: String) {
        h.client.send("s1", text)
        // Opening the chat in a view model attaches it too: read on to the send.
        var frame = h.frame()
        while (frame["type"]!!.jsonPrimitive.content != "send") frame = h.frame()
        val key = frame["idempotencyKey"]!!.jsonPrimitive.content
        ws.send("""{"type":"error","message":"x","code":"slash_terminal_only","params":{"name":"panel"},"sessionId":"s1","idempotencyKey":"$key"}""")
        h.await(h.client.pendingSends) { pending -> pending.none { it.key == key } }
    }

    private fun <T> onMain(block: suspend () -> T): T = runBlocking { withContext(main) { block() } }

    private fun model() = onMain { TetherViewModel(h.client, store, monotonicClock = { 0 }) }

    private fun stored() = runBlocking { store.read(origin, "s1") }

    private fun eventually(expected: String, read: () -> String) = runBlocking {
        withTimeout(10_000) { while (read() != expected) delay(20) }
        delay(300) // and stays so
        assertEquals(expected, read())
    }

    /** Review 2, input 1: two refusals with nobody looking, then a screen that had not loaded the draft. */
    @Test
    fun twoRefusalsBeforeTheDraftIsLoadedAreThereOnceEach() {
        refused("/screen")
        refused("/panel")
        val vm = model()
        eventually("/screen\n/panel") { stored() }
        assertEquals("/screen\n/panel", onMain { vm.awaitDraft("s1") })
        eventually("/screen\n/panel") { onMain { vm.loadedDraft("s1").orEmpty() } }
        assertEquals("/screen\n/panel", stored())
    }

    @Test
    fun aLoadedChatBehindAnotherScreenShowsTwoCommandsAndTwoIdenticalOnes() {
        val vm = model()
        onMain {
            vm.selectSession("s1")
            vm.chatViewShown("s1")
            vm.awaitDraft("s1")
            vm.setDraft("s1", "next")
            vm.chatViewShown(null) // Overview
        }
        eventually("next") { stored() }
        refused("/screen")
        refused("/panel")
        refused("/panel")
        val all = "next\n/screen\n/panel\n/panel"
        eventually(all) { onMain { vm.loadedDraft("s1").orEmpty() } }
        assertEquals(all, stored())
    }

    @Test
    fun theChatOnScreenGetsItOnceAndWhatIsTypedAfterwardsWins() {
        val vm = model()
        onMain {
            vm.selectSession("s1")
            vm.chatViewShown("s1")
            vm.awaitDraft("s1")
            vm.setDraft("s1", "abc")
        }
        refused("/panel")
        eventually("abc\n/panel") { stored() }
        // The composer has not taken it: what it types (without the refused text) keeps it in the file.
        onMain { vm.setDraft("s1", "abcd") }
        eventually("abcd\n/panel") { stored() }
        eventually("abcd\n/panel") { onMain { vm.loadedDraft("s1").orEmpty() } }
        assertEquals("abcd\n/panel", onMain { vm.awaitDraft("s1") })
        // Now it holds the text and erases it: gone for good.
        onMain { vm.setDraft("s1", "abcd") }
        eventually("abcd") { stored() }
        eventually("abcd") { onMain { vm.loadedDraft("s1").orEmpty() } }
    }
}
