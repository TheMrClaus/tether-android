package com.tether.app.client

import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The one-year token routes, the usage answer's token fields and their words. */
class ClaudeYearTokenTest {
    private val server = MockWebServer()
    private val http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build()
    private lateinit var actions: HttpClaudeYearTokenActions

    @Before fun setUp() {
        server.start()
        actions = HttpClaudeYearTokenActions(http, authority = { FilesAuthority.Paired(server.url("/")) { it } })
    }

    @After fun tearDown() = server.shutdown()

    private val origin get() = "http://${server.hostName}:${server.port}"
    private val base = "/api/claude-accounts/default/year-token"

    private fun reply(code: Int, body: String) = server.enqueue(MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body))

    private fun sent(method: String, path: String): String {
        val req = server.takeRequest(20, TimeUnit.SECONDS) ?: error("no request")
        assertEquals(method, req.method)
        assertEquals(path, req.path)
        return req.body.readUtf8()
    }

    @Test fun eachCallUsesItsRouteAndBody() = runBlocking<Unit> {
        repeat(8) { reply(200, """{"status":"checking"}""") }
        actions.start(origin, "default")
        sent("POST", "$base/start")
        actions.poll(origin, "default")
        sent("GET", "$base/poll")
        actions.submitCode(origin, "default", ClaudeLoginCode(" abc "))
        assertEquals("""{"code":"abc"}""", sent("POST", "$base/code"))
        actions.paste(origin, "default", ClaudeYearTokenSecret(" tok "), "2026-12-26")
        assertEquals("""{"token":"tok","madeOn":"2026-12-26"}""", sent("POST", "$base/paste"))
        actions.confirm(origin, "default")
        sent("POST", "$base/confirm")
        actions.cancel(origin, "default")
        assertEquals("", sent("DELETE", "$base/start"))
        actions.cancel(origin, "default", "f1")
        assertEquals("""{"flowId":"f1"}""", sent("DELETE", "$base/start"))
        actions.remove(origin, "default")
        sent("DELETE", base)
    }

    @Test fun pollStatesAreRead() = runBlocking<Unit> {
        reply(200, """{"status":"awaiting-code","url":"https://claude.ai/oauth/authorize"}""")
        val waiting = (actions.poll(origin, "default") as SecurityResult.Ok).value
        assertEquals(ClaudeYearTokenStatus.AwaitingCode, waiting.status)
        assertEquals("claude.ai", waiting.link?.host)
        reply(200, """{"status":"error","message":"No."}""")
        assertEquals(ClaudeYearTokenState(ClaudeYearTokenStatus.Error, message = "No."), (actions.poll(origin, "default") as SecurityResult.Ok).value)
    }

    @Test fun anOlderServersNotFoundIsNoAnswer() = runBlocking<Unit> {
        server.enqueue(MockResponse().setResponseCode(404).setHeader("Content-Type", "text/html").setBody("<html>"))
        assertFalse(actions.poll(origin, "default") is SecurityResult.Ok)
        reply(404, """{"error":"not found"}""")
        assertFalse(actions.poll(origin, "default") is SecurityResult.Ok)
    }

    @Test fun anOddIdAndAnEmptyTokenSendNothingAndTheTokenNeverPrints() = runBlocking<Unit> {
        actions.poll(origin, "../x")
        actions.paste(origin, "default", ClaudeYearTokenSecret("  "), null)
        assertNull(server.takeRequest(200, TimeUnit.MILLISECONDS))
        assertFalse("secret-value" in ClaudeYearTokenSecret("secret-value").toString())
    }

    private fun entry(extra: String) =
        UsageJson.accounts(FixedRouteHttp.parseObject("""{"ok":true,"generatedAt":1,"codex":[],"claude":[{"id":"default","label":"D","managed":false$extra}]}""")!!)!!.claude.single()

    @Test fun theUsageFieldsAreReadAndAbsentFromAnOlderServer() {
        val old = entry("")
        assertNull(old.yearToken)
        assertNull(old.credentialInUse)
        val now = entry(""","yearToken":{"createdAt":1,"endsAt":2000,"endsAtKnown":false,"ended":false},"credentialInUse":"year_token"""")
        assertEquals(ClaudeYearToken(2000.0, endsAtKnown = false, ended = false), now.yearToken)
        assertEquals(ClaudeCredential.YearToken, now.credentialInUse)
    }

    @Test fun theEndLine() {
        val utc = ZoneId.of("UTC")
        val day = 86_400_000.0
        val end = 1_800_000_000_000.0 // Jan 15, 2027
        fun line(now: Double, known: Boolean = true) = ClaudeYearTokenText.ends(ClaudeYearToken(end, known, false), now, utc)
        assertEquals("One-year token ends Jan 15, 2027, in 8 days.", line(end - 8 * day).text)
        assertEquals(ClaudeYearTokenText.Tone.Calm, line(end - 8 * day).tone)
        assertEquals(ClaudeYearTokenText.Tone.Soon, line(end - 7 * day).tone)
        assertEquals("One-year token ends about Jan 15, 2027, in 1 day.", line(end - 1, known = false).text)
        assertEquals(ClaudeYearTokenText.Tone.Ended, line(end).tone)
        assertTrue(line(end + day).text.startsWith("One-year token ended Jan 15"))
    }
}
