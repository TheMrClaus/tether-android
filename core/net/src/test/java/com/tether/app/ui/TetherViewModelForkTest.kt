package com.tether.app.ui

import com.tether.app.client.ConnectionState
import com.tether.app.client.CreatedReply
import com.tether.app.protocol.model.AgentSession
import com.tether.app.ui.prefs.InMemoryDraftStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * W110 (v183 Fork from here; use-tether.ts f9ac19b4 forkSession, dashboard.tsx's createdSession effect): Fork sends through the
 * client, and the `created` that answers THIS device's fork opens the new session; another requestId's `created` does not.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TetherViewModelForkTest {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)

    @After fun tearDown() = Dispatchers.resetMain()

    private class Client : StubClient() {
        override val sessions = MutableStateFlow<List<AgentSession>>(emptyList())
        override val connection = MutableStateFlow<ConnectionState>(ConnectionState.Connected)
        val forks = mutableListOf<Pair<String, String>>()
        var answer: String? = "fork-1"
        override fun forkSession(sessionId: String, turnId: String): String? {
            forks += sessionId to turnId
            return answer
        }
        val forkAgains = mutableListOf<String>()
        override fun forkAgain(sessionId: String): Boolean { forkAgains += sessionId; return true }
        val replies = MutableSharedFlow<CreatedReply>(extraBufferCapacity = 4)
        override val createdReplies: Flow<CreatedReply> get() = replies
    }

    private fun TestScope.vm(client: Client) =
        TetherViewModel(client, InMemoryDraftStore(), monotonicClock = { testScheduler.currentTime }).also { runCurrent() }

    private fun row(id: String) = AgentSession(id = id, provider = "claude", name = id, cwd = "/w", status = "ready", startedAt = 1, updatedAt = 1)

    @Test fun theForksCreatedAnswerOpensTheNewSession() = runTest(dispatcher) {
        val client = Client()
        val vm = vm(client)
        assertTrue(vm.forkSession("s1", "t2"))
        assertEquals(listOf("s1" to "t2"), client.forks)
        client.replies.emit(CreatedReply(row("s2"), 1, "fork-1"))
        runCurrent()
        assertEquals("s2", vm.pendingSessionId.value)
    }

    @Test fun aCreatedForAnotherRequestDoesNotOpen() = runTest(dispatcher) {
        val client = Client()
        val vm = vm(client)
        vm.forkSession("s1", "t2")
        client.replies.emit(CreatedReply(row("s9"), 1, "someone-else"))
        runCurrent()
        assertNull(vm.pendingSessionId.value)
    }

    @Test fun aForkNotSentIsFalse() = runTest(dispatcher) {
        val client = Client().apply { answer = null }
        val vm = vm(client)
        assertFalse(vm.forkSession("s1", "t2"))
    }

    // L4a R2: Fork again re-arms the failed fork's OWN id (use-tether.ts :2599), never its source's.
    @Test fun forkAgainSendsTheFailedForksOwnId() = runTest(dispatcher) {
        val client = Client()
        val vm = vm(client)
        assertTrue(vm.forkAgain("the-fork"))
        assertEquals(listOf("the-fork"), client.forkAgains)
    }
}
