package com.tether.app.ui

import com.tether.app.client.ConnectionState
import com.tether.app.client.HandoverSubmitResult
import com.tether.app.client.InterruptResult
import com.tether.app.client.ProviderCatalogEntry
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.model.QueuedMessage
import com.tether.app.protocol.model.QueuedOrigin
import com.tether.app.protocol.model.SessionProjection
import com.tether.app.ui.prefs.InMemoryDraftStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * ta-dznd (owner C18, tether use-tether.ts handoverInterruptRef): "Interrupt and hand over" is the same request as Hand
 * over, then ONE `interrupt` naming the instruction row once it waits behind the turn that was running at the press.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TetherViewModelHandoverInterruptTest {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)

    @After fun tearDown() = Dispatchers.resetMain()

    private data class Sent(val sessionId: String, val turnId: String, val stopBackground: Boolean, val queueId: String?)

    private class Client : StubClient() {
        override val sessions = MutableStateFlow<List<AgentSession>>(emptyList())
        override val serverProtocolVersion = MutableStateFlow<Int?>(193)
        override val connection = MutableStateFlow<ConnectionState>(ConnectionState.Connected)
        override val snapshotSeq = MutableStateFlow(1L)
        override val providerCatalog = MutableStateFlow(listOf(ProviderCatalogEntry("claude", "claude", "ready", emptyList())))
        override val providerCatalogLive = MutableStateFlow(true)
        override val projections = MutableStateFlow<Map<String, SessionProjection>>(emptyMap())
        val refusals = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
        override val handoverRefusals: SharedFlow<Unit> = refusals
        val requests = mutableListOf<String>()
        val interrupts = mutableListOf<Sent>()
        var result = InterruptResult.Sent
        var requestGoesOut = true
        override val configured = MutableStateFlow(true)

        override fun handoverRequestWithSettings(sessionId: String, requestId: String, successor: JsonObject): Boolean {
            requests += sessionId
            return requestGoesOut
        }

        override fun handoverRequest(sessionId: String): Boolean {
            requests += sessionId
            return true
        }

        override fun interrupt(sessionId: String, expectedOrigin: String?, expectedTurnId: String, stopBackground: Boolean, queueId: String?): InterruptResult {
            interrupts += Sent(sessionId, expectedTurnId, stopBackground, queueId)
            return result
        }
    }

    private fun row(queueId: String, held: Boolean = false, notice: String = QueuedOrigin.HANDOVER_REQUEST) =
        QueuedMessage(queueId, "hand over", origin = JsonPrimitive(QueuedOrigin.SYSTEM), noticeKind = JsonPrimitive(notice), held = held)

    private fun Client.project(turn: String?, vararg rows: QueuedMessage) {
        projections.value = mapOf("a" to SessionProjection("a", "claude", "/w", activeTurnId = turn, queuedMessages = rows.toList()))
    }

    /** A view model with the sheet open on source "a", whose turn "t1" runs. */
    private fun TestScope.open(client: Client): TetherViewModel {
        val vm = TetherViewModel(client, InMemoryDraftStore(), monotonicClock = { testScheduler.currentTime })
        runCurrent()
        client.sessions.value = listOf(AgentSession(id = "a", provider = "claude", name = "a", cwd = "/w", status = "active", startedAt = 1, updatedAt = 1))
        client.project("t1")
        runCurrent()
        vm.draftComposer.refresh()
        assertTrue(vm.openHandoverDraft("a"))
        return vm
    }

    private fun TestScope.press(vm: TetherViewModel, interrupt: Boolean = true) {
        assertEquals(HandoverSubmitResult.Sent, vm.submitHandover(interrupt))
        runCurrent()
    }

    @Test fun theInterruptWaitsForTheInstructionRowAndNamesItOnce() = runTest(dispatcher) {
        val client = Client()
        val vm = open(client)
        press(vm)
        assertEquals(listOf("a"), client.requests)
        assertTrue("nothing before the row shows", client.interrupts.isEmpty())
        // Another system row and a held instruction row are not the waiting instruction.
        client.project("t1", row("q0", notice = "spawn")); runCurrent()
        client.project("t1", row("q1", held = true)); runCurrent()
        assertTrue(client.interrupts.isEmpty())
        client.project("t1", row("q0", notice = "spawn"), row("q2")); runCurrent()
        assertEquals(listOf(Sent("a", "t1", false, "q2")), client.interrupts)
        client.project("t1", row("q2")); runCurrent()
        client.project("t1", row("q2"), row("q3")); runCurrent()
        assertEquals("once", 1, client.interrupts.size)
    }

    @Test fun aPlainHandOverNeverInterrupts() = runTest(dispatcher) {
        val client = Client()
        val vm = open(client)
        press(vm, interrupt = false)
        client.project("t1", row("q1")); runCurrent()
        assertTrue(client.interrupts.isEmpty())
    }

    @Test fun noInterruptWhenTheRowShowsAfter30Seconds() = runTest(dispatcher) {
        val client = Client()
        val vm = open(client)
        press(vm)
        advanceTimeBy(30_001)
        client.project("t1", row("q1")); runCurrent()
        assertTrue(client.interrupts.isEmpty())
    }

    @Test fun theRowAt30SecondsIsStillInterrupted() = runTest(dispatcher) {
        val client = Client()
        val vm = open(client)
        press(vm)
        advanceTimeBy(30_000)
        client.project("t1", row("q1")); runCurrent()
        assertEquals(1, client.interrupts.size)
    }

    @Test fun theTurnEndingForgetsTheWishEvenIfAnotherTurnStarts() = runTest(dispatcher) {
        val client = Client()
        val vm = open(client)
        press(vm)
        client.project(null); runCurrent()
        client.project("t2", row("q1")); runCurrent()
        assertTrue(client.interrupts.isEmpty())
    }

    @Test fun aReplacedTurnIsNeverStopped() = runTest(dispatcher) {
        val client = Client()
        val vm = open(client)
        press(vm)
        client.project("t2", row("q1")); runCurrent()
        assertTrue(client.interrupts.isEmpty())
    }

    @Test fun aRefusedRequestForgetsTheWish() = runTest(dispatcher) {
        val client = Client()
        val vm = open(client)
        press(vm)
        client.refusals.tryEmit(Unit); runCurrent()
        client.project("t1", row("q1")); runCurrent()
        assertTrue(client.interrupts.isEmpty())
    }

    @Test fun aLaterPlainHandOverDropsAnEarlierWish() = runTest(dispatcher) {
        val client = Client()
        val vm = open(client)
        press(vm)
        // The claim of the first request is over, so the dialog's "as it is" sends again.
        vm.openHandoverPeer("a", "a")
        runCurrent()
        assertTrue(vm.requestHandover("a"))
        client.project("t1", row("q1")); runCurrent()
        assertTrue(client.interrupts.isEmpty())
    }

    @Test fun anInterruptThatCannotGoSendsNothingMore() = runTest(dispatcher) {
        val client = Client().also { it.result = InterruptResult.NotConnected }
        val vm = open(client)
        press(vm)
        client.project("t1", row("q1")); runCurrent()
        client.project("t1", row("q1"), row("q2")); runCurrent()
        assertEquals("one attempt, never retried", 1, client.interrupts.size)
        assertEquals("the request is not sent again", listOf("a"), client.requests)
    }

    @Test fun aRequestThatDidNotGoOutArmsNothing() = runTest(dispatcher) {
        val client = Client().also { it.requestGoesOut = false }
        val vm = open(client)
        assertEquals(HandoverSubmitResult.NotConnected, vm.submitHandover(true))
        runCurrent()
        // Another device's hand over queues its row behind the same turn: it is not this press's to send.
        client.project("t1", row("q1")); runCurrent()
        assertTrue(client.interrupts.isEmpty())
    }

    @Test fun signingOutForgetsTheWish() = runTest(dispatcher) {
        val client = Client()
        val vm = open(client)
        press(vm)
        client.configured.value = false; runCurrent()
        client.configured.value = true; runCurrent()
        client.project("t1", row("q1")); runCurrent()
        assertTrue(client.interrupts.isEmpty())
    }
}
