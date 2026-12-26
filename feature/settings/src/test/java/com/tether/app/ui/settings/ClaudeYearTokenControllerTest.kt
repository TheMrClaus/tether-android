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

    private fun json(body: String, code: Int = 200) = MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body)

    @Before fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                calls += "${request.method} ${path.substringAfter("/api/")}"
                return when {
                    path == "/api/usage/accounts" -> json("""{"ok":true,"generatedAt":1,"codex":[],"claude":[{"id":"claude-work","label":"Work","managed":true}]}""")
                    old -> json("""{"error":"not found"}""", 404)
                    path.endsWith("/poll") -> json(poll)
                    path.endsWith("/paste") -> json(pasteAnswer)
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

    @Test fun anErrorShowsItsMessage() {
        val c = controller()
        poll = """{"status":"error","message":"The code was refused."}"""
        on { c.start(id) }
        until { step(c) == YearTokenStep.Error }
        assertEquals("The code was refused.", on { c.flows[id]?.message })
    }

    @Test fun cancelTellsTheServerAndEndsThePoll() {
        val c = controller()
        poll = """{"status":"pending-url"}"""
        on { c.start(id) }
        until { step(c) == YearTokenStep.PendingUrl }
        on { c.cancel(id) }
        until { sent("DELETE $route/start") == 1 }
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
