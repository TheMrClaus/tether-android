package com.tether.app.ui

import com.tether.app.client.ConnectionState
import com.tether.app.client.RefusedCommand
import com.tether.app.client.serverOrigin
import com.tether.app.protocol.model.AgentSession
import com.tether.app.ui.prefs.DraftStore
import com.tether.app.ui.prefs.InMemoryDraftStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/** W129: where a refused slash command's text goes: the composer on screen, else the chat's stored draft, never over newer text. */
@OptIn(ExperimentalCoroutinesApi::class)
class TetherViewModelSlashTest {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)

    @After fun tearDown() = Dispatchers.resetMain()

    private val origin = serverOrigin("https://tether.test")!!

    private class Client(url: String) : StubClient() {
        override val sessions = MutableStateFlow<List<AgentSession>>(emptyList())
        override val connection = MutableStateFlow<ConnectionState>(ConnectionState.Connected)
        override val serverUrl = MutableStateFlow<String?>(url)
        val refused = Channel<RefusedCommand>(Channel.UNLIMITED)
        override val refusedCommands = refused.receiveAsFlow()
    }

    private fun refusal(sessionId: String, text: String = "/panel") =
        RefusedCommand(sessionId, text, origin, "slash_terminal_only", "panel", "server words")

    @Test
    fun aChatThatIsNotOnScreenGetsItInItsStoredDraftAfterWhatIsThere() = runTest(dispatcher) {
        val client = Client(origin)
        val store = InMemoryDraftStore()
        store.write(origin, "a", "next idea")
        val vm = TetherViewModel(client, store, monotonicClock = { testScheduler.currentTime })
        runCurrent()
        client.refused.trySend(refusal("a"))
        client.refused.trySend(refusal("a", "/panel again"))
        client.refused.trySend(refusal("b"))
        runCurrent()
        assertEquals("next idea\n/panel\n/panel again", store.read(origin, "a"))
        assertEquals("/panel", store.read(origin, "b"))
        assertEquals("next idea\n/panel\n/panel again", vm.loadedDraft("a"))
        assertNull(vm.takeComposerInsert("a"))
        assertEquals("/panel was not sent: it only works in the harness's own terminal screen.", vm.activeToast.value)
    }

    @Test
    fun aSelectedChatWhoseViewIsNotShownGetsItInItsStoredDraft() = runTest(dispatcher) {
        val client = Client(origin)
        val store = InMemoryDraftStore()
        val vm = TetherViewModel(client, store, monotonicClock = { testScheduler.currentTime })
        runCurrent()
        vm.selectSession("a")
        vm.chatViewShown("a")
        runCurrent()
        vm.chatViewShown(null) // Overview
        client.refused.trySend(refusal("a"))
        runCurrent()
        assertEquals("/panel", store.read(origin, "a"))
        assertEquals("/panel", vm.loadedDraft("a"))
        assertNull(vm.takeComposerInsert("a"))
    }

    @Test
    fun aChatOpenedWhileItsDraftIsReadKeepsTheText() = runTest(dispatcher) {
        val client = Client(origin)
        val inner = InMemoryDraftStore()
        inner.write(origin, "a", "next idea")
        val gate = CompletableDeferred<Unit>()
        var reads = 0
        // The first read (the refusal's) is held; the one the open makes answers at once.
        val store = object : DraftStore by inner {
            override suspend fun read(origin: String, sessionId: String): String {
                val value = inner.read(origin, sessionId)
                if (reads++ == 0) gate.await()
                return value
            }
        }
        val vm = TetherViewModel(client, store, monotonicClock = { testScheduler.currentTime })
        runCurrent()
        client.refused.trySend(refusal("a"))
        runCurrent()
        vm.selectSession("a")
        vm.chatViewShown("a")
        runCurrent()
        gate.complete(Unit)
        runCurrent()
        // Shown and loaded by now: the composer takes it, once.
        assertEquals("/panel", vm.takeComposerInsert("a"))
    }

    @Test
    fun aTextTheClientAlreadyStoredIsNotAddedTwice() = runTest(dispatcher) {
        val client = Client(origin)
        val store = InMemoryDraftStore()
        store.write(origin, "a", "next idea\n/panel")
        val vm = TetherViewModel(client, store, monotonicClock = { testScheduler.currentTime })
        runCurrent()
        client.refused.trySend(refusal("a"))
        runCurrent()
        assertEquals("next idea\n/panel", store.read(origin, "a"))
        assertEquals("next idea\n/panel", vm.loadedDraft("a"))
    }

    @Test
    fun theChatOnScreenTakesItInItsComposer() = runTest(dispatcher) {
        val client = Client(origin)
        val vm = TetherViewModel(client, InMemoryDraftStore(), monotonicClock = { testScheduler.currentTime })
        runCurrent()
        vm.selectSession("a")
        vm.chatViewShown("a")
        runCurrent()
        client.refused.trySend(refusal("a"))
        runCurrent()
        assertEquals("/panel", vm.takeComposerInsert("a"))
        assertEquals("This command only works in the harness's own terminal screen.", vm.activeToast.value)
    }
}
