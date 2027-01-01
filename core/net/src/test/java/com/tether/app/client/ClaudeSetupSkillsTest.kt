package com.tether.app.client

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** tth-7k0g: /api/claude-setup/skills against the server's own example answers. */
class ClaudeSetupSkillsTest {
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

    private fun answer(name: String) =
        server.enqueue(MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json").setBody(example(name)["body"].toString()))

    private fun sent(method: String, path: String, body: String? = null) {
        val request = server.takeRequest(20, TimeUnit.SECONDS) ?: error("no request reached the server")
        assertEquals(method, request.method)
        assertEquals(path, request.path)
        if (body != null) assertEquals(FixedRouteHttp.parseObject(body), FixedRouteHttp.parseObject(request.body.readUtf8()))
    }

    private fun <T> ok(result: SetupAnswer<T>): T {
        assertTrue("$result", result is SetupAnswer.Ok)
        return (result as SetupAnswer.Ok).body
    }

    @Test fun theListIsRead() = runBlocking {
        answer("skills.get")
        val list = ok(api.skills(origin))
        sent("GET", "/api/claude-setup/skills")
        assertTrue(list.readable)
        assertEquals(listOf("alpha", "beta"), list.skills.map { it.name })
        assertEquals(listOf("claude-work"), list.skills.last().who.except)
        val work = list.accounts.first { it.id == "claude-work" }
        assertEquals("converted", work.state)
        assertEquals(listOf("alpha" to "folder", "mine" to "folder"), work.hand.map { it.name to it.kind })
        assertEquals("taken", work.problems.single().kind)
        assertEquals(emptyList<String>(), work.has)
        assertEquals(listOf("alpha", "beta"), list.accounts.first().has)
        assertEquals("claude-default", list.primary)
        assertEquals(false, list.primaryKeeps)
    }

    // An older server sends none of the later fields.
    @Test fun theLaterFieldsAreReadWhenSentAndEmptyWhenNot() = runBlocking {
        fun serve(body: String) = server.enqueue(MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json").setBody(body))
        serve("""{"readable":true,"skills":[],"accounts":[{"id":"a","state":"converted"}]}""")
        val old = ok(api.skills(origin))
        assertEquals(null, old.primary)
        assertEquals(false, old.primaryKeeps)
        assertEquals(emptyList<String>(), old.accounts.single().dangling)
        serve("""{"readable":true,"skills":[],"accounts":[{"id":"a","state":"converted","dangling":["alpha"]}],"primary":"a","primaryKeeps":true}""")
        val new = ok(api.skills(origin))
        assertEquals("a", new.primary)
        assertEquals(true, new.primaryKeeps)
        assertEquals(listOf("alpha"), new.accounts.single().dangling)
    }

    @Test fun aSaveAShareAndAChoiceAreSentAsTheExamplesSay() = runBlocking {
        answer("skill.save")
        ok(api.saveSkill(origin, "beta", 0, SetupWho.everyone(listOf("claude-work"))))
        sent("PUT", "/api/claude-setup/skills/beta", example("skill.save")["send"].toString())
        answer("skill.share")
        ok(api.shareSkill(origin, "mine", "claude-work", 0))
        sent("POST", "/api/claude-setup/skills/mine/share", example("skill.share")["send"].toString())
        answer("skill.choice")
        ok(api.chooseSkill(origin, "alpha", "claude-work", "keep-mine", 0))
        sent("POST", "/api/claude-setup/skills/alpha/choice", example("skill.choice")["send"].toString())
    }

    @Test fun aNameLeavesAsOneSegmentOfItsOwnRoute() = runBlocking {
        val table = listOf(
            "my skill v1.2" to "my%20skill%20v1.2",
            "%2f" to "%252f",
            "a%2F..%2Fb" to "a%252F..%252Fb",
            "%2e%2e" to "%252e%252e",
            "..." to "...",
            "a?b#c" to "a%3Fb%23c",
            "a\nb\r\tc" to "a%0Ab%0D%09c",
            "a\u007fb" to "a%7Fb",
            "é" to "%C3%A9",
        )
        for ((name, segment) in table) {
            answer("skill.save")
            ok(api.saveSkill(origin, name, 1, SetupWho.everyone()))
            sent("PUT", "/api/claude-setup/skills/$segment")
        }
    }

    @Test fun aNameThatCouldBeAnotherPathIsNeverSent() = runBlocking {
        for (name in listOf("", ".", "..", "/", "a/b", "../devices", "..\\devices", "a\\b", "a\u0000b")) {
            assertEquals(name, SetupAnswer.Failed(0), api.saveSkill(origin, name, 1, SetupWho.everyone()))
            assertEquals(name, SetupAnswer.Failed(0), api.shareSkill(origin, name, "claude-work", 1))
            assertEquals(name, SetupAnswer.Failed(0), api.chooseSkill(origin, name, "claude-work", "keep-mine", 1))
        }
        assertEquals(0, server.requestCount)
    }
}
