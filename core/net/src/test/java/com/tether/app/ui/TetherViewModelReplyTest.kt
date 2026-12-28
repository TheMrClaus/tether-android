package com.tether.app.ui

import com.tether.app.client.ConnectionState
import com.tether.app.client.ReplyChip
import com.tether.app.protocol.Attachment
import com.tether.app.protocol.MessageContext
import com.tether.app.protocol.model.AgentSession
import com.tether.app.ui.prefs.InMemoryDraftStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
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
 * W110 (chat-view.tsx f9ac19b4 :3893-3898): the session's Reply chip rides the next send as its `context` (kind "reply", the source
 * ids, the message's text) and is then cleared; a slash text keeps it; a server below v183 gets the plain text.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TetherViewModelReplyTest {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)

    @After fun tearDown() = Dispatchers.resetMain()

    private class Client(protocol: Int) : StubClient() {
        override val sessions = MutableStateFlow<List<AgentSession>>(emptyList())
        override val connection = MutableStateFlow<ConnectionState>(ConnectionState.Connected)
        override val serverProtocolVersion: StateFlow<Int?> = MutableStateFlow(protocol)
        val sent = mutableListOf<Pair<String, MessageContext?>>()
        override fun send(sessionId: String, text: String, attachments: List<Attachment>) { sent += text to null }
        override fun sendWithContext(sessionId: String, text: String, context: MessageContext?) { sent += text to context }
    }

    private fun TestScope.vm(client: Client) =
        TetherViewModel(client, InMemoryDraftStore(), monotonicClock = { testScheduler.currentTime }).also { runCurrent() }

    private val chip = ReplyChip("t0", "msg-1", "Here are three drafts:\n\n- Reply\n- Fork")

    @Test fun theChipRidesTheNextSendAndIsCleared() = runTest(dispatcher) {
        val client = Client(183)
        val vm = vm(client)
        vm.replyTo("a", chip)
        vm.sendOrQueue("a", "Shorter, please.")
        assertEquals(
            MessageContext("reply", "Here are three drafts:\n\n- Reply\n- Fork", sourceSessionId = "a", sourceTurnId = "t0", sourceBlockId = "msg-1"),
            client.sent.single().second,
        )
        assertNull(vm.replyChips.value["a"])
        vm.sendOrQueue("a", "Next one.")
        assertNull("the chip is spent on one send", client.sent.last().second)
    }

    @Test fun aSlashTextGoesOutUnframedAndKeepsTheChip() = runTest(dispatcher) {
        val client = Client(183)
        val vm = vm(client)
        vm.replyTo("a", chip)
        vm.sendOrQueue("a", "/compact")
        // A leading space makes it a message, still never framed (the server does not frame one either).
        vm.sendOrQueue("a", " /compact")
        assertEquals(listOf("/compact" to null, " /compact" to null), client.sent)
        assertEquals(chip, vm.replyChips.value["a"])
    }

    @Test fun aServerBelow183GetsThePlainText() = runTest(dispatcher) {
        val client = Client(182)
        val vm = vm(client)
        vm.replyTo("a", chip)
        vm.sendOrQueue("a", "Shorter, please.")
        assertEquals(listOf<Pair<String, MessageContext?>>("Shorter, please." to null), client.sent)
    }
}
