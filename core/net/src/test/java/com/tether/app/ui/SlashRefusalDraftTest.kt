package com.tether.app.ui

import androidx.lifecycle.viewModelScope
import com.tether.app.client.ChipKind
import com.tether.app.client.ConnectionHarness
import com.tether.app.client.ReplyChip
import com.tether.app.client.readyFrame
import com.tether.app.client.serverOrigin
import com.tether.app.client.snapshotFrame
import com.tether.app.ui.prefs.DataStoreDraftStore
import com.tether.app.ui.prefs.DraftStore
import com.tether.app.ui.prefs.appendRefusedText
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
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
    private val models = mutableListOf<TetherViewModel>()
    private val origin get() = serverOrigin(h.server.url("/").toString())!!

    @Before fun setUp() {
        Dispatchers.setMain(main)
        store = DataStoreDraftStore.create(File(tmp.root, DraftStore.FILE_NAME), CoroutineScope(Dispatchers.IO + storeJob))
        val client = h.newClient(refusedDrafts = store)
        h.enqueueConnect()
        client.start()
        ws = h.nextSocket()
        h.handshake(ws, readyFrame(protocolVersion = 200))
        client.attach("s1")
        h.expectFrame("attach")
        ws.send(snapshotFrame("s1", 1))
        h.await(client.projections) { it.containsKey("s1") }
    }

    @After fun tearDown() {
        // A view model left running outlives Dispatchers.resetMain() and fails whichever test comes next.
        runBlocking { models.forEach { it.viewModelScope.coroutineContext[Job]!!.cancelAndJoin() } }
        models.clear()
        h.close()
        runBlocking { storeJob.cancelAndJoin() }
        Dispatchers.resetMain()
        main.close()
    }

    /** Send [text] and have the server refuse it; returns once the pending record is gone (the draft is written by then). */
    private fun refused(text: String, sessionId: String = "s1") {
        h.client.send(sessionId, text)
        // Opening the chat in a view model attaches it too: read on to the send.
        var frame = h.frame()
        while (frame["type"]!!.jsonPrimitive.content != "send") frame = h.frame()
        val key = frame["idempotencyKey"]!!.jsonPrimitive.content
        ws.send("""{"type":"error","message":"x","code":"slash_terminal_only","params":{"name":"panel"},"sessionId":"$sessionId","idempotencyKey":"$key"}""")
        h.await(h.client.pendingSends) { pending -> pending.none { it.key == key } }
    }

    private fun <T> onMain(block: suspend () -> T): T = runBlocking { withContext(main) { block() } }

    private fun model() = onMain { TetherViewModel(h.client, store, monotonicClock = { 0 }) }.also { models += it }

    private fun stored(sessionId: String = "s1") = runBlocking { store.read(origin, sessionId) }

    private fun eventually(expected: String, read: () -> String) = runBlocking {
        // On a timeout the assertion below says what was read, and from which line.
        withTimeoutOrNull(10_000) { while (read() != expected) delay(20) }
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

    /** The next frame of [type]; what the view model sends on its own is read past. */
    private fun next(type: String) = generateSequence { h.frame() }.first { it["type"]!!.jsonPrimitive.content == type }

    /** Ask in side chat from "s1"; returns the open's requestId. */
    private fun ask(vm: TetherViewModel): String {
        onMain { vm.sideChat.ask("s1", ReplyChip("t1", "b1", "sel", ChipKind.Selection)) }
        return next("side-chat-open")["requestId"]!!.jsonPrimitive.content
    }

    /** The server answers the open with the Codex side chat "side-1", which the client then follows. */
    private fun opened(vm: TetherViewModel, requestId: String) {
        val session = """{"id":"side-1","provider":"codex","name":"n (side chat)","cwd":"/w","status":"ready","startedAt":1,"updatedAt":1,"endedAt":null,"exitCode":null,"pinned":false,"runtimeArchived":false,"mode":"headless"}"""
        ws.send("""{"type":"created","requestId":"$requestId","session":$session}""")
        h.await(vm.sideChat.reply) { it?.requestId == requestId }
        h.client.attach("side-1")
        ws.send(snapshotFrame("side-1", 1))
        h.await(h.client.projections) { it.containsKey("side-1") }
    }

    /** A composer on screen, wired as ChatScreen and Composer wire theirs: it opens on the draft, then takes what arrives. */
    private inner class Box(private val vm: TetherViewModel, private val id: String) {
        @Volatile var text = ""
        private val job: Job
        init {
            job = onMain {
                text = vm.loadedDraft(id).orEmpty()
                vm.viewModelScope.launch {
                    val stored = vm.awaitDraft(id)
                    if (stored.isNotEmpty()) text = stored
                    vm.composerInserts.filter { id in it }.mapNotNull { vm.takeComposerInsert(id) }.collect { arrival ->
                        text = arrival.refused.fold(text) { draft, entry -> appendRefusedText(draft, entry.text) }
                    }
                }
            }
        }
        fun type(more: String) = onMain {
            text += more
            vm.setDraft(id, text)
        }
        fun leave() = onMain { job.cancel() }
    }

    private fun mainChat(): Pair<TetherViewModel, Box> {
        val vm = model()
        onMain {
            vm.selectSession("s1")
            vm.chatViewShown("s1")
        }
        val box = Box(vm, "s1")
        box.type("main")
        return vm to box
    }

    /** Review 3: after a first Ask the side chat's id is only in the reply. */
    @Test
    fun aRefusalAfterTheFirstAskComesIntoTheSideChatsBoxAndTheNextKeyKeepsIt() {
        val (vm, main) = mainChat()
        opened(vm, ask(vm))
        val side = Box(vm, "side-1")
        refused("/btw a long question", "side-1")
        eventually("/btw a long question") { side.text }
        side.type("?")
        eventually("/btw a long question?") { stored("side-1") }
        assertEquals("main", main.text)
        assertEquals("main", stored())
    }

    /** A second Ask, before its answer and after it, keeps the same side chat on screen. */
    @Test
    fun aRefusalAroundASecondAskComesIntoTheSameBox() {
        val (vm, main) = mainChat()
        opened(vm, ask(vm))
        val side = Box(vm, "side-1")
        val second = ask(vm)
        refused("/screen", "side-1")
        eventually("/screen") { side.text }
        opened(vm, second)
        refused("/panel", "side-1")
        eventually("/screen\n/panel") { side.text }
        side.type("!")
        eventually("/screen\n/panel!") { stored("side-1") }
        assertEquals("main", main.text)
        assertEquals("main", stored())
    }

    /** The box is away for a moment (a remount, the browser pane over the sheet): the next one opens on the text, once. */
    @Test
    fun aRefusalWhileTheSideChatsBoxIsAwayIsInTheNextOne() {
        val (vm, main) = mainChat()
        opened(vm, ask(vm))
        Box(vm, "side-1").apply { type("") }.leave()
        refused("/panel", "side-1")
        eventually("/panel") { onMain { vm.loadedDraft("side-1").orEmpty() } }
        val again = Box(vm, "side-1")
        eventually("/panel") { again.text }
        again.type("!")
        eventually("/panel!") { stored("side-1") }
        assertEquals("main", main.text)
        assertEquals("main", stored())
    }

    /** Another session is on screen, so the side chat is not: the toast names the command, and its box has it later. */
    @Test
    fun aSideChatOfAnotherSessionIsNotOnScreen() {
        val (vm, main) = mainChat()
        opened(vm, ask(vm))
        Box(vm, "side-1").apply { type("") }.leave()
        main.leave()
        onMain {
            vm.selectSession("s2")
            vm.chatViewShown("s2")
        }
        refused("/panel", "side-1")
        val queued = com.tether.app.protocol.reduce.SlashReasons.queued("slash_terminal_only", "panel")
        runBlocking { withTimeout(10_000) { vm.activeToast.first { it == queued } } }
        eventually("/panel") { Box(vm, "side-1").text }
        assertEquals("main", stored())
    }

    /** The side chat ends between the send and its refusal: the text stays in that chat's own draft. */
    private fun refusedAfter(end: (TetherViewModel) -> Unit) {
        val (vm, main) = mainChat()
        opened(vm, ask(vm))
        Box(vm, "side-1").leave()
        h.client.send("side-1", "/panel")
        val key = next("send")["idempotencyKey"]!!.jsonPrimitive.content
        onMain { end(vm) }
        ws.send("""{"type":"error","message":"x","code":"slash_terminal_only","params":{"name":"panel"},"sessionId":"side-1","idempotencyKey":"$key"}""")
        eventually("/panel") { stored("side-1") }
        eventually("/panel") { onMain { vm.loadedDraft("side-1").orEmpty() } }
        assertEquals("main", main.text)
        assertEquals("main", stored())
    }

    @Test
    fun aRefusalAfterKeepStaysInTheKeptChatsDraft() = refusedAfter { it.sideChat.keep() }

    @Test
    fun aRefusalAfterCloseStaysInTheClosedChatsDraft() = refusedAfter { it.sideChat.close() }
}
