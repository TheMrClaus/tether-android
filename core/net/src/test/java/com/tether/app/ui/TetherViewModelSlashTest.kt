package com.tether.app.ui

import com.tether.app.client.ConnectionState
import com.tether.app.client.RefusedCommand
import com.tether.app.client.serverOrigin
import com.tether.app.protocol.model.AgentSession
import com.tether.app.ui.prefs.InMemoryDraftStore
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

/**
 * W129: what the view model SAYS for a refused command. The text itself is the client's write to the draft store
 * ([SlashRefusalDraftTest] drives both over one file): the view model never adds it.
 */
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
    fun aChatThatIsNotOnScreenIsNamedAndNothingIsWritten() = runTest(dispatcher) {
        val client = Client(origin)
        val store = InMemoryDraftStore()
        store.write(origin, "a", "next idea")
        val vm = TetherViewModel(client, store, monotonicClock = { testScheduler.currentTime })
        runCurrent()
        client.refused.trySend(refusal("a"))
        runCurrent()
        assertEquals("next idea", store.read(origin, "a"))
        assertEquals("/panel was not sent: it only works in the harness's own terminal screen.", vm.activeToast.value)
    }

    @Test
    fun theChatOnScreenTakesTheStoredTextInItsComposer() = runTest(dispatcher) {
        val client = Client(origin)
        val store = InMemoryDraftStore()
        val vm = TetherViewModel(client, store, monotonicClock = { testScheduler.currentTime })
        runCurrent()
        vm.selectSession("a")
        vm.chatViewShown("a")
        runCurrent()
        store.appendRefused(origin, "a", "k1", "/panel")
        client.refused.trySend(refusal("a"))
        runCurrent()
        assertEquals(listOf("/panel"), vm.takeComposerInsert("a")?.refused?.map { it.text })
        assertNull(vm.takeComposerInsert("a"))
        assertEquals("/panel", vm.loadedDraft("a"))
        assertEquals("/panel", store.read(origin, "a"))
        assertEquals("This command only works in the harness's own terminal screen.", vm.activeToast.value)
    }
}
