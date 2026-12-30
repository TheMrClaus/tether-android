package com.tether.app.client

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** tth-7k0g: /api/claude-setup/agents against the server's own example answers. */
class ClaudeSetupAgentsTest {
    private val server = MockWebServer()
    private val http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build()
    private lateinit var api: ClaudeSetupApi

    @Before fun setUp() {
        server.start()
        api = HttpClaudeSetup(http, authority = { FilesAuthority.Paired(server.url("/")) { it.header("Authorization", "Bearer tthr_test") } })
    }

    @After fun tearDown() = server.shutdown()

    private val origin get() = "http://${server.hostName}:${server.port}"

    private fun example(name: String) =
        FixedRouteHttp.parseObject(javaClass.getResourceAsStream("/claude-setup/$name.json")!!.readBytes().decodeToString())!!

    private fun answer(code: Int, body: String) =
        server.enqueue(MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body))

    private fun answerWith(name: String, code: Int = 200) = answer(code, example(name)["body"].toString())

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

    @Test fun theListIsRead() = runBlocking {
        answerWith("agents.get")
        val list = ok(api.agents(origin))
        sent("GET", "/api/claude-setup/agents")
        assertEquals("linked", list.accounts.last().skipped)
        val first = list.agents.first()
        assertEquals(listOf("reviewer", "Reviews code"), listOf(first.agentName, first.description))
        assertEquals("team/review.md", first.targets.first { it.reason == "same_name" }.file)
        assertEquals("no_description", list.agents[1].reason)
        assertEquals("Writes tests", list.hand.first().description)
        assertEquals("helper.md", list.offers.single().file)
    }

    @Test fun eachCallUsesTheAgentRoutes() = runBlocking {
        val agents = api.agentRoutes

        answerWith("agent.get")
        assertTrue(ok(agents.rule(origin, "a1")).text.startsWith("---\nname: reviewer\n"))
        sent("GET", "/api/claude-setup/agents/a1")

        answerWith("agent.create", 201)
        assertEquals("reviewer", ok(agents.create(origin, "reviewer", "t", listOf("never sent"), SetupWho.everyone())).rule.agentName)
        sent("POST", "/api/claude-setup/agents", """{"name":"reviewer","text":"t","who":{"all":true,"except":[]}}""")

        answerWith("agent.save")
        ok(agents.save(origin, "a1", 1, text = "x", setPaths = true, who = SetupWho.only(emptyList())))
        sent("PUT", "/api/claude-setup/agents/a1", """{"rev":1,"text":"x","who":{"accounts":[]}}""")

        answerWith("agent.delete")
        assertEquals(listOf("claude-work"), ok(agents.delete(origin, "a1", 2)).left)
        sent("DELETE", "/api/claude-setup/agents/a1", """{"rev":2}""")

        answerWith("agent.choice")
        assertEquals("reviewer-own", ok(agents.choose(origin, "a1", 2, "work", "shared", "ab")).saved?.name)
        sent("POST", "/api/claude-setup/agents/a1/choice", """{"rev":2,"accountId":"work","choice":"shared","sha256":"ab"}""")

        answerWith("agents.adopt", 201)
        assertTrue(ok(agents.adopt(origin, listOf(SetupAdoptFile("work", "a.md", "ab")), SetupWho.everyone())).rule.adopted)
        sent("POST", "/api/claude-setup/agents/adopt", """{"files":[{"accountId":"work","file":"a.md","sha256":"ab"}],"who":{"all":true,"except":[]}}""")

        answerWith("agents.offers.dismiss")
        ok(agents.dismiss(origin, "a.md", "ab"))
        sent("POST", "/api/claude-setup/agents/offers/dismiss", """{"file":"a.md","sha256":"ab"}""")

        answerWith("agents.file.get")
        ok(agents.file(origin, "work", "mine.md"))
        sent("GET", "/api/claude-setup/agents/file?account=work&file=mine.md")
    }

    @Test fun anAgentFilesLineEndsArePlainInTheEditor() = runBlocking {
        val agent = """{"id":"a1","name":"n","who":{"accounts":[]}}"""
        answer(200, """{"agent":$agent,"text":"a\r\nb\r\n"}""")
        assertEquals("a\nb\n", ok(api.agentRoutes.rule(origin, "a1")).text)
        answer(200, """{"text":"a\r\nb","sha256":"ab"}""")
        assertEquals("a\nb", ok(api.agentRoutes.file(origin, "work", "a.md")).text)
    }

    @Test fun theServersRefusalsAreKept() = runBlocking {
        val names = listOf("header_invalid", "agent_name_missing", "agent_name_invalid", "description_missing", "name_taken", "name_in_account")
        for (name in names) {
            val said = example("agent.error.$name")
            answer(said["status"].toString().toInt(), said["body"].toString())
            val failed = api.agentRoutes.create(origin, "a", "b", null, SetupWho.everyone()) as SetupAnswer.Failed
            assertEquals(name, failed.code)
            if (name == "name_in_account") assertEquals("team/review.md", failed.file)
            if (name == "name_taken") assertFalse(failed.ruleId.isNullOrEmpty())
        }
    }

    @Test fun anOlderServerStillHasTheRules() = runBlocking {
        answer(404, """{"error":"Not found"}""")
        assertEquals(404, (api.agents(origin) as SetupAnswer.Failed).status)
        answerWith("view.get")
        assertTrue(ok(api.view(origin)).rules.isNotEmpty())
    }
}
