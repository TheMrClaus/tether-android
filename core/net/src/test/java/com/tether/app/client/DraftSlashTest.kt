package com.tether.app.client

import com.tether.app.protocol.Attachment
import com.tether.app.protocol.SessionCommandOption
import com.tether.app.protocol.SessionModelOption
import com.tether.app.protocol.model.ProviderInfo
import com.tether.app.ui.StubClient
import com.tether.app.ui.prefs.InMemoryDraftStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** W129 (tth-7yrb): the "/" list and the first-message check of a chat that does not exist yet. */
@OptIn(ExperimentalCoroutinesApi::class)
class DraftSlashTest {
    private companion object {
        const val A = "https://a.example:443"
        val PROVIDERS = listOf("claude", "codex", "opencode", "pi", "antigravity", "dsh")

        fun row(name: String, reason: String? = null) = SessionCommandOption(name, "d", "", supported = true, unavailableReason = reason)

        fun refusal(code: String, name: String, control: String? = null) =
            NewChatAnswer(emptyList(), NewChatRefusal(code, name, control, "server words"))

        val OK = NewChatAnswer(emptyList(), null)
    }

    private class Slash : NewChatSlashSource {
        val asks = mutableListOf<Pair<NewChatChoice, String?>>()
        var answer: (NewChatChoice, String?) -> CompletableDeferred<NewChatAnswer?> = { _, _ -> CompletableDeferred(OK) }
        override suspend fun ask(origin: String, choice: NewChatChoice, message: String?): NewChatAnswer? {
            asks += choice to message
            return answer(choice, message).await()
        }
    }

    private class Client : StubClient() {
        override val connection = MutableStateFlow<ConnectionState>(ConnectionState.Connected)
        override val consentOrigin = MutableStateFlow<String?>(A)
        override val linkEpoch = MutableStateFlow(1L)
        override val serverProtocolVersion = MutableStateFlow<Int?>(200)
        override val providers = MutableStateFlow(PROVIDERS.map { ProviderInfo(it, it, it.take(1), true) })
        override val providerCatalog = MutableStateFlow(
            PROVIDERS.map { ProviderCatalogEntry(it, it, "ready", listOf(SessionModelOption("$it-big", "Big $it"), SessionModelOption("$it-small", "Small")), label = it) } +
                ProviderCatalogEntry("work", "claude", "ready", emptyList(), label = "Claude work", profileId = "work", extends = "claude"),
        )
        override val providerCatalogLive = MutableStateFlow(true)
        override val workspaceRoot = MutableStateFlow<String?>("/root")
        override val createdSessions = MutableStateFlow<CreatedReply?>(null)
        override val createErrors = MutableStateFlow<CreateErrorReply?>(null)
        override val liveSessions = MutableStateFlow<Set<String>>(emptySet())
        val slash = Slash()
        override val newChatSlash: NewChatSlashSource get() = slash
        val creates = mutableListOf<com.tether.app.protocol.ClientMessage.Create>()

        override fun createNewSession(request: NewSessionRequest, expectedOrigin: String?): NewSessionResult {
            creates += NewSessionGuard.resolve(request, providerCatalog.value, providers.value) ?: return NewSessionResult.NotOffered
            return NewSessionResult.Sent
        }
    }

    private fun TestScope.model(client: Client, provider: String = "claude", text: String = ""): DraftComposerModel {
        var n = 0
        val model = DraftComposerModel(client, InMemoryDraftStore(), backgroundScope, { "/w" }, newRequestId = { "req-${++n}" })
        model.onOrigin(A)
        runCurrent()
        model.refresh()
        check(model.selectProvider(provider))
        model.setText(text)
        return model
    }

    private fun DraftComposerModel.go(): DraftSubmitResult = submit(A)

    private fun DraftComposerModel.modelId(): String? = (state.value.form["model"] as? com.tether.app.protocol.tree.JsStr)?.value

    @Test
    fun eachProviderIsAskedByProviderAccountAndFolderAndShowsItsOwnRows() = runTest {
        val client = Client()
        client.slash.answer = { choice, _ -> CompletableDeferred(NewChatAnswer(listOf(row("of-${choice.provider}")), null)) }
        val model = model(client, text = "/")
        assertNull("nothing before the menu opens", model.commandRows())
        for (provider in PROVIDERS) {
            check(model.selectProvider(provider))
            assertNull("another choice has no rows until it is read", model.commandRows())
            model.loadCommands()
            runCurrent()
            assertEquals(listOf("of-$provider"), model.commandRows()?.map { it.name })
            assertEquals(NewChatChoice(provider, null, "/w") to null, client.slash.asks.last())
        }
        check(model.selectProvider("work"))
        model.loadCommands()
        runCurrent()
        assertEquals(NewChatChoice("claude", "work", "/w"), client.slash.asks.last().first)
        model.setCwd("/other")
        assertNull(model.commandRows())
    }

    @Test
    fun aLateAnswerForTheOldAccountIsDropped() = runTest {
        val client = Client()
        val old = CompletableDeferred<NewChatAnswer?>()
        client.slash.answer = { choice, _ -> if (choice.provider == "claude") old else CompletableDeferred(null) }
        val model = model(client, text = "/")
        model.loadCommands()
        runCurrent()
        check(model.selectProvider("codex"))
        old.complete(NewChatAnswer(listOf(row("stale")), null))
        runCurrent()
        assertNull(model.commandRows())
        check(model.selectProvider("claude"))
        assertNull("the dropped answer is not kept either", model.commandRows())
    }

    @Test
    fun aRefusedFirstMessageKeepsTheTextAndCreatesNothing() = runTest {
        val cases = listOf(
            Triple("claude", "/panel", refusal("slash_terminal_only", "panel")) to "This command only works in the harness's own terminal screen.",
            Triple("opencode", "/compact", refusal("slash_unavailable", "compact")) to "This command is not available here.",
            Triple("codex", "/permissions", refusal("slash_use_control", "permissions", "other")) to "Use Tether's own control for /permissions.",
            Triple("pi", "/tree", refusal("slash_not_yet", "tree")) to "Tether cannot run this command yet.",
            Triple("antigravity", "/model opus", refusal("slash_use_control", "model", "model")) to null,
            Triple("dsh", "/later", refusal("slash_unknown_code", "later")) to "server words",
        )
        for ((case, words) in cases) {
            val (provider, text, answer) = case
            val client = Client()
            client.slash.answer = { _, _ -> CompletableDeferred(answer) }
            val model = model(client, provider, text)
            val result = model.go()
            runCurrent()
            if (words == null) {
                assertEquals("an unmatched model name opens the picker", DraftSubmitResult.ModelPicker, result)
            } else {
                assertEquals(DraftSubmitResult.Checking, result)
                assertEquals(provider to text, client.slash.asks.single().let { it.first.provider to it.second })
                assertEquals(words, model.state.value.error)
            }
            assertEquals(text, model.state.value.text)
            assertFalse(model.state.value.checkingCommand)
            assertTrue("$provider: nothing is created", client.creates.isEmpty())
        }
    }

    @Test
    fun whatTheServerDoesNotRefuseIsCreatedAsUsual() = runTest {
        for (text in listOf("/review now", "/home/me/file is broken", "/goal")) {
            val client = Client()
            val model = model(client, "codex", text)
            assertEquals(DraftSubmitResult.Checking, model.go())
            runCurrent()
            assertEquals(1, client.creates.size)
            assertTrue(model.state.value.creating)
        }
    }

    @Test
    fun aMessageThatIsNoCommandIsNotAskedAbout() = runTest {
        for (text in listOf("hello", " /panel", "  /panel  ")) {
            val client = Client()
            assertEquals(DraftSubmitResult.Sent, model(client, text = text).go())
            assertTrue(client.slash.asks.isEmpty())
        }
        val client = Client()
        val model = model(client, text = "/panel")
        model.setAttachments(listOf(Attachment("a.txt", "text/plain", "aGk=")))
        assertEquals("an attachment makes it a message", DraftSubmitResult.Sent, model.go())
        assertTrue(client.slash.asks.isEmpty())
    }

    @Test
    fun aSlowCheckIsNotWaitedForPastItsLimit() = runTest {
        val client = Client()
        client.slash.answer = { _, _ -> CompletableDeferred() }
        val model = model(client, text = "/panel")
        assertEquals(DraftSubmitResult.Checking, model.go())
        assertTrue(model.state.value.checkingCommand)
        assertEquals("a second Send waits", DraftSubmitResult.Busy, model.go())
        advanceTimeBy(DraftComposerModel.COMMAND_CHECK_TIMEOUT_MS - 1)
        runCurrent()
        assertTrue(client.creates.isEmpty())
        advanceTimeBy(2)
        runCurrent()
        assertEquals(1, client.creates.size)
        assertFalse(model.state.value.checkingCommand)
    }

    @Test
    fun aFailedCheckSendsAsTyped() = runTest {
        val client = Client()
        client.slash.answer = { _, _ -> CompletableDeferred<NewChatAnswer?>().also { it.complete(null) } }
        model(client, text = "/panel").go()
        runCurrent()
        assertEquals(1, client.creates.size)
    }

    @Test
    fun anOlderServerIsNeverAskedAndSendsAsBefore() = runTest {
        for (text in listOf("/model", "/exit", "/panel")) {
            val client = Client()
            client.serverProtocolVersion.value = 199
            val model = model(client, text = text)
            model.loadCommands()
            runCurrent()
            assertNull(model.commandRows())
            assertEquals(DraftSubmitResult.Sent, model.go())
            assertTrue(client.slash.asks.isEmpty())
        }
    }

    @Test
    fun anyChangeDuringTheCheckDropsItsAnswer() = runTest {
        val changes = listOf<(DraftComposerModel) -> Unit>(
            { it.setText("/panel x") },
            { check(it.selectProvider("work")) },
            { it.setCwd("/other") },
            { it.setName("renamed") },
            { it.cancelCommandCheck() },
            { it.setTakeover("s1") },
        )
        for (change in changes) {
            val client = Client()
            val answer = CompletableDeferred<NewChatAnswer?>()
            client.slash.answer = { _, _ -> answer }
            val model = model(client, text = "/panel")
            model.go()
            runCurrent()
            change(model)
            assertFalse(model.state.value.checkingCommand)
            answer.complete(OK)
            runCurrent()
            assertTrue(client.creates.isEmpty())
        }
    }

    @Test
    fun modelAsTheFirstMessageUsesTheScreensOwnControl() = runTest {
        for (provider in PROVIDERS) {
            val client = Client()
            val bare = model(client, provider, "/model")
            assertEquals(DraftSubmitResult.ModelPicker, bare.go())
            assertEquals("", bare.state.value.text)
            val named = model(client, provider, "/model $provider-big")
            assertEquals(DraftSubmitResult.ModelSelected, named.go())
            assertEquals("$provider-big", named.modelId())
            assertEquals("", named.state.value.text)
            assertTrue(client.creates.isEmpty())
            assertTrue(client.slash.asks.isEmpty())
        }
    }

    @Test
    fun aCommandThatWouldEndTheSessionStaysInTheBox() = runTest {
        val client = Client()
        val model = model(client, text = "/exit")
        assertEquals(DraftSubmitResult.NotReady, model.go())
        assertEquals("/exit", model.state.value.text)
        assertEquals("/exit would end this session — run it from a terminal instead.", model.state.value.error)
        assertTrue(client.creates.isEmpty())
    }
}
