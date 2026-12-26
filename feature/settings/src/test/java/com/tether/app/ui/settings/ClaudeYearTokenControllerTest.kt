package com.tether.app.ui.settings

import com.tether.app.client.FilesAuthority
import com.tether.app.client.HttpClaudeYearTokenActions
import com.tether.app.client.HttpUsage
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The one-year token's flow against a mock server: make, paste, confirm, cancel, leaving, remove, an older server. */
class ClaudeYearTokenControllerTest {
    private val server = MockWebServer()
    private val thread = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val calls = CopyOnWriteArrayList<String>()

    @Volatile private var old = false
    @Volatile private var poll = """{"status":"idle"}"""
    @Volatile private var pasteAnswer = """{"status":"checking"}"""
    @Volatile private var pasteCode = 200
    @Volatile private var codeAnswer = """{"ok":true}"""
    @Volatile private var codeCode = 200
    private val bodies = java.util.concurrent.ConcurrentHashMap<String, String>()

    private fun json(body: String, code: Int = 200) = MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body)

    @Before fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                // The body first: a test waits on [calls], then reads it.
                bodies[path.substringAfterLast('/')] = request.body.readUtf8()
                calls += "${request.method} ${path.substringAfter("/api/")}"
                return when {
                    path == "/api/usage/accounts" -> json("""{"ok":true,"generatedAt":1,"codex":[],"claude":[{"id":"claude-work","label":"Work","managed":true}]}""")
                    old -> json("""{"error":"not found"}""", 404)
                    path.endsWith("/poll") -> json(poll)
                    path.endsWith("/paste") -> json(pasteAnswer, pasteCode)
                    path.endsWith("/code") -> json(codeAnswer, codeCode)
                    path.endsWith("/start") && request.method == "POST" -> json("""{"status":"pending-url"}""")
                    else -> json("""{"ok":true}""")
                }
            }
        }
        server.start()
    }

    @After fun tearDown() {
        server.shutdown()
        thread.close()
    }

    private val id = "claude-work"

    private fun controller(): ClaudeYearTokenController {
        val http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build()
        val authority = { FilesAuthority.Paired(server.url("/")) { it } }
        return ClaudeYearTokenController(
            HttpClaudeYearTokenActions(http, authority), HttpUsage(http, authority),
            "http://${server.hostName}:${server.port}", CoroutineScope(thread),
            pace = LoginPollPace(10, 10, 10), today = { "2026-12-26" },
        )
    }

    private fun <T> on(block: () -> T): T = runBlocking(thread) { block() }

    private fun until(what: () -> Boolean) = runBlocking { withTimeout(10_000) { while (!on(what)) delay(5) } }

    private fun step(c: ClaudeYearTokenController) = c.flows[id]?.step

    private fun sent(line: String) = calls.count { it == line }

    private val route = "claude-accounts/claude-work/year-token"

    @Test fun makeThenCodeThenSuccess() {
        val c = controller()
        poll = """{"status":"awaiting-code","url":"https://claude.ai/oauth/authorize"}"""
        on { c.start(id) }
        until { step(c) == YearTokenStep.AwaitingCode }
        assertEquals("claude.ai", on { c.flows[id]?.link?.host })
        poll = """{"status":"checking"}"""
        on { c.editCode(id, "abc"); c.submitCode(id) }
        assertTrue(on { c.codes.isEmpty() })
        poll = """{"status":"success"}"""
        until { step(c) == YearTokenStep.Success }
        assertEquals(1, sent("POST $route/code"))
    }

    @Test fun aPastedTokenIsDroppedOnceSentAndAnotherAccountIsAsked() {
        val c = controller()
        pasteAnswer = """{"status":"confirm-account"}"""
        poll = """{"status":"confirm-account"}"""
        on { c.openPaste(id); c.editPaste("tok"); c.paste(id) }
        assertEquals("", on { c.pasted })
        until { step(c) == YearTokenStep.ConfirmAccount }
        poll = """{"status":"success"}"""
        on { c.confirm(id) }
        until { step(c) == YearTokenStep.Success }
        assertEquals(1, sent("POST $route/confirm"))
    }

    @Test fun aBadDaySendsNothing() {
        val c = controller()
        on { c.openPaste(id); c.editPaste("tok"); c.madeOn = "2027-01-01"; assertFalse(c.paste(id)) }
        assertEquals(YearTokenCopy.BAD_DATE, on { c.lines[id] })
        assertEquals(0, sent("POST $route/paste"))
    }

    @Test fun theOfferedDayIsNotStatedAndAChosenOneIs() {
        val c = controller()
        on { c.openPaste(id); c.editPaste("tok"); c.paste(id) }
        until { sent("POST $route/paste") == 1 && !c.busy(id) }
        assertEquals("""{"token":"tok"}""", bodies["paste"])
        on { c.openPaste(id); c.editPaste("tok"); c.madeOn = "2025-12-26"; c.paste(id) }
        until { sent("POST $route/paste") == 2 }
        assertEquals("""{"token":"tok","madeOn":"2025-12-26"}""", bodies["paste"])
    }

    @Test fun aDayOver365BackKeepsTheDraft() {
        val c = controller()
        on { c.openPaste(id); c.editPaste("tok"); c.madeOn = "2025-12-25"; assertFalse(c.paste(id)) }
        assertEquals(YearTokenCopy.OLD_DATE, on { c.lines[id] })
        assertEquals("tok", on { c.pasted })
        assertEquals(0, sent("POST $route/paste"))
    }

    @Test fun aLostPasteAnswerKeepsPolling() {
        val c = controller()
        pasteCode = 500
        pasteAnswer = "{}"
        poll = """{"status":"checking"}"""
        on { c.openPaste(id); c.editPaste("tok"); c.paste(id) }
        until { sent("GET $route/poll") >= 2 }
        assertEquals(YearTokenStep.Checking, on { step(c) })
        poll = """{"status":"success"}"""
        until { step(c) == YearTokenStep.Success }
    }

    @Test fun aRefusedCodeKeepsTheStepAndSaysWhy() {
        val c = controller()
        poll = """{"status":"awaiting-code","flowId":"f1"}"""
        codeCode = 400
        codeAnswer = """{"error":"That code was not accepted."}"""
        on { c.start(id) }
        until { step(c) == YearTokenStep.AwaitingCode }
        on { c.editCode(id, "abc"); c.submitCode(id) }
        until { c.lines[id] != null && !c.busy(id) }
        assertEquals("That code was not accepted.", on { c.lines[id] })
        assertEquals(YearTokenStep.AwaitingCode, on { step(c) })
        assertEquals("""{"code":"abc","flowId":"f1"}""", bodies["code"])
    }

    @Test fun aWrongFlowIdRereadsThePollAndTheNewOneIsSent() {
        val c = controller()
        poll = """{"status":"awaiting-code","flowId":"f1"}"""
        codeCode = 409
        codeAnswer = """{"error":"Another setup is open."}"""
        on { c.start(id) }
        until { step(c) == YearTokenStep.AwaitingCode }
        poll = """{"status":"awaiting-code","flowId":"f2"}"""
        on { c.editCode(id, "abc"); c.submitCode(id) }
        until { c.flows[id]?.flowId == "f2" && !c.busy(id) }
        assertEquals("Another setup is open.", on { c.lines[id] })
        on { c.editCode(id, "abc"); c.submitCode(id) }
        until { sent("POST $route/code") == 2 && !c.busy(id) }
        assertEquals("""{"code":"abc","flowId":"f2"}""", bodies["code"])
    }

    @Test fun confirmSendsTheFlowId() {
        val c = controller()
        pasteAnswer = """{"status":"confirm-account","flowId":"f1"}"""
        poll = """{"status":"confirm-account","flowId":"f1"}"""
        on { c.openPaste(id); c.editPaste("tok"); c.paste(id) }
        until { step(c) == YearTokenStep.ConfirmAccount && !c.busy(id) }
        on { c.confirm(id) }
        until { sent("POST $route/confirm") == 1 }
        assertEquals("""{"flowId":"f1"}""", bodies["confirm"])
    }

    @Test fun idleDuringCheckingSaysTheSetupIsGone() {
        val c = controller()
        on { c.openPaste(id); c.editPaste("tok"); c.paste(id) }
        until { step(c) == YearTokenStep.Error }
        assertEquals(YearTokenCopy.GONE, on { c.flows[id]?.message })
    }

    @Test fun anErrorShowsItsMessage() {
        val c = controller()
        poll = """{"status":"error","message":"The code was refused."}"""
        on { c.start(id) }
        until { step(c) == YearTokenStep.Error }
        assertEquals("The code was refused.", on { c.flows[id]?.message })
    }

    @Test fun cancelTellsTheServerAndEndsThePoll() {
        val c = controller()
        poll = """{"status":"pending-url","flowId":"f1"}"""
        on { c.start(id) }
        until { c.flows[id]?.flowId == "f1" }
        on { c.cancel(id) }
        until { sent("DELETE $route/start") == 1 }
        assertEquals("""{"flowId":"f1"}""", bodies["start"])
        assertNull(on { c.flows[id] })
    }

    @Test fun leavingDropsTheTokenAndCancelsNothingAndAReturnPicksTheFlowUp() {
        val c = controller()
        poll = """{"status":"awaiting-code"}"""
        on { c.start(id) }
        until { step(c) == YearTokenStep.AwaitingCode }
        on { c.openPaste("other"); c.editPaste("tok"); c.dispose() }
        assertEquals("", on { c.pasted })
        assertEquals(0, sent("DELETE $route/start"))
        val again = controller()
        on { again.look(id) }
        until { step(again) == YearTokenStep.AwaitingCode }
        on { again.dispose() }
    }

    @Test fun removeSendsTheDelete() {
        val c = controller()
        on { c.askRemove(id); c.remove(id) }
        until { sent("DELETE $route") == 1 && !c.busy(id) }
        assertTrue(on { c.lines.isEmpty() })
    }

    @Test fun anOlderServerShowsNothing() {
        old = true
        val c = controller()
        on { c.loadUsage(); c.look(id) }
        until { c.loaded && sent("GET $route/poll") == 1 }
        runBlocking { delay(200) }
        assertFalse(on { c.supported(id) })
    }
}
