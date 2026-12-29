package com.tether.app.client

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** tth-7k0g: /api/claude-setup against the server's own example answers (tether tests/fixtures/claude-setup). */
class ClaudeSetupTest {
    private val server = MockWebServer()
    private val http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build()
    private lateinit var api: ClaudeSetupApi

    @Before fun setUp() {
        server.start()
        api = HttpClaudeSetup(http, authority = { FilesAuthority.Paired(server.url("/")) { it.header("Authorization", "Bearer tthr_test") } })
    }

    @After fun tearDown() = server.shutdown()

    private val origin get() = "http://${server.hostName}:${server.port}"

    private fun fixture(name: String): String = javaClass.getResourceAsStream("/claude-setup/$name.json")!!.readBytes().decodeToString()

    /** A fixture is either the answer itself or `{status?, body}` / a map of examples: the first object with [key]. */
    private fun answer(code: Int, body: String) =
        server.enqueue(MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body))

    private fun take(): RecordedRequest = server.takeRequest(20, TimeUnit.SECONDS) ?: error("no request reached the server")

    private fun sent(method: String, path: String, body: String? = null) {
        val request = take()
        assertEquals(method, request.method)
        assertEquals(path, request.path)
        if (body != null) assertEquals(FixedRouteHttp.parseObject(body), FixedRouteHttp.parseObject(request.body.readUtf8()))
    }

    private fun <T> ok(result: SetupAnswer<T>): T {
        assertTrue("$result", result is SetupAnswer.Ok)
        return (result as SetupAnswer.Ok).body
    }

    @Test fun theViewIsRead() = runBlocking {
        answer(200, fixture("view.get"))
        val view = ok(api.view(origin))
        sent("GET", "/api/claude-setup")
        assertEquals(65536, view.maxTextBytes)
        assertTrue(view.accounts.isNotEmpty() && view.rules.isNotEmpty())
        assertNotNull(view.instructions.path)
    }

    @Test fun eachWriteSendsTheWebsFields() = runBlocking {
        answer(201, fixture("rule.create"))
        ok(api.create(origin, "short", "ação\n", null, SetupWho.everyone()))
        sent("POST", "/api/claude-setup/rules", """{"name":"short","text":"ação\n","paths":null,"who":{"all":true,"except":[]}}""")

        answer(200, fixture("rule.save"))
        ok(api.save(origin, "r1", 3, text = "x", who = SetupWho.only(emptyList())))
        sent("PUT", "/api/claude-setup/rules/r1", """{"rev":3,"text":"x","who":{"accounts":[]}}""")

        answer(200, fixture("rule.save"))
        ok(api.save(origin, "r1", 4, setPaths = true, paths = null))
        sent("PUT", "/api/claude-setup/rules/r1", """{"rev":4,"paths":null}""")

        answer(200, fixture("rule.delete"))
        ok(api.delete(origin, "r1", 5))
        sent("DELETE", "/api/claude-setup/rules/r1", """{"rev":5}""")

        answer(200, fixture("rule.choice"))
        ok(api.choose(origin, "r1", 5, "work", "keep", "ab"))
        sent("POST", "/api/claude-setup/rules/r1/choice", """{"rev":5,"accountId":"work","choice":"keep","sha256":"ab"}""")

        answer(201, fixture("adopt"))
        ok(api.adopt(origin, listOf(SetupAdoptFile("work", "a.md", "ab")), SetupWho.only(listOf("work"))))
        sent("POST", "/api/claude-setup/adopt", """{"files":[{"accountId":"work","file":"a.md","sha256":"ab"}],"who":{"accounts":["work"]}}""")

        answer(200, fixture("offers.dismiss"))
        ok(api.dismiss(origin, "a.md", "ab"))
        sent("POST", "/api/claude-setup/offers/dismiss", """{"file":"a.md","sha256":"ab"}""")

        answer(200, fixture("instructions.put"))
        ok(api.saveInstructions(origin, null, null, SetupWho.everyone(listOf("work"))))
        sent("PUT", "/api/claude-setup/instructions", """{"base":null,"who":{"all":true,"except":["work"]}}""")

        answer(200, fixture("own.put"))
        ok(api.saveOwn(origin, "work", "ab", "mine"))
        sent("PUT", "/api/claude-setup/own/work", """{"base":"ab","text":"mine"}""")
    }

    @Test fun theReadsDecode() = runBlocking {
        answer(200, fixture("rule.get"))
        assertTrue(ok(api.rule(origin, "r1")).text.isNotEmpty())
        sent("GET", "/api/claude-setup/rules/r1")

        answer(200, fixture("instructions.get"))
        ok(api.instructions(origin))
        sent("GET", "/api/claude-setup/instructions")

        answer(200, fixture("own.get"))
        ok(api.own(origin, "work"))
        sent("GET", "/api/claude-setup/own/work")

        answer(200, fixture("file.get"))
        ok(api.file(origin, "work", "My rule.md"))
        sent("GET", "/api/claude-setup/file?account=work&file=My%20rule.md")
    }

    @Test fun aRefusalKeepsWhatTheScreenNeeds() = runBlocking {
        answer(409, """{"code":"stale","error":"changed","rev":7,"text":"newer"}""")
        val stale = api.save(origin, "r1", 6, text = "x") as SetupAnswer.Failed
        assertEquals(listOf(409, "stale", 7, "newer"), listOf(stale.status, stale.code, stale.rev, stale.text))
        answer(409, """{"code":"name_taken","error":"taken","ruleId":"r2"}""")
        assertEquals("r2", (api.create(origin, "a", "b", null, SetupWho.everyone()) as SetupAnswer.Failed).ruleId)
        answer(404, """{"error":"Not found"}""")
        assertEquals(404, (api.view(origin) as SetupAnswer.Failed).status)
        server.enqueue(MockResponse().setResponseCode(404).setBody("nope"))
        assertEquals(404, (api.view(origin) as SetupAnswer.Failed).status)
    }

    @Test fun anotherServerOrAStrangeIdSendsNothing() = runBlocking {
        assertEquals(0, (api.view("http://other.example") as SetupAnswer.Failed).status)
        assertEquals(0, (api.rule(origin, "../x") as SetupAnswer.Failed).status)
        assertEquals(0, (api.own(origin, "a/b") as SetupAnswer.Failed).status)
        assertEquals(0, server.requestCount)
    }
}
