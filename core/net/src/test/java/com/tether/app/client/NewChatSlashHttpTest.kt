package com.tether.app.client

import com.tether.app.protocol.SessionCommandOption
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** W129: `POST /api/slash-commands` as tether server.mjs answers it (lane w129-slash-newchat). */
class NewChatSlashHttpTest {
    private val server = MockWebServer()
    private val noRedirects = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build()
    private lateinit var slash: HttpNewChatSlash
    private val origin get() = "http://${server.hostName}:${server.port}"

    @Before fun setUp() {
        server.start()
        val authority = FilesAuthority.Paired(server.url("/")) { it.header("Authorization", "Bearer tthr_test") }
        slash = HttpNewChatSlash(noRedirects) { authority }
    }

    @After fun tearDown() = server.shutdown()

    private fun reply(code: Int, body: String) = MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body)

    private fun take() = server.takeRequest(20, TimeUnit.SECONDS) ?: error("no request reached the server")

    @Test fun asksByProviderAccountAndFolderAndReadsRowsAndRefusal() = runBlocking<Unit> {
        server.enqueue(
            reply(
                200,
                """{"commands":[{"name":"init","description":"Set up","argumentHint":"","supported":true},
                  {"name":"panel","supported":true,"unavailableReason":"slash_terminal_only","extra":1},{"nameless":true}],
                  "refusal":{"code":"slash_terminal_only","params":{"name":"panel"},"message":"words"}}""",
            ),
        )
        val answer = slash.ask(origin, NewChatChoice("claude", "work", "/srv/ws"), "/panel")!!
        assertEquals(listOf("init", "panel"), answer.commands.map(SessionCommandOption::name))
        assertEquals("slash_terminal_only", answer.commands[1].unavailableReason)
        assertEquals(NewChatRefusal("slash_terminal_only", "panel", null, "words"), answer.refusal)
        val request = take()
        assertEquals("POST", request.method)
        assertEquals("/api/slash-commands", request.requestUrl!!.encodedPath)
        assertEquals("Bearer tthr_test", request.getHeader("Authorization"))
        assertEquals("""{"provider":"claude","cwd":"/srv/ws","profileId":"work","message":"/panel"}""", request.body.readUtf8())
    }

    @Test fun aListAskCarriesNoMessageAndNoAccount() = runBlocking<Unit> {
        server.enqueue(reply(200, """{"commands":[],"refusal":null}"""))
        assertNull(slash.ask(origin, NewChatChoice("pi", null, "/w"), null)!!.refusal)
        assertEquals("""{"provider":"pi","cwd":"/w"}""", take().body.readUtf8())
    }

    @Test fun aLongFirstMessageSendsOnlyItsHeadSoTheServerCanStillReadIt() = runBlocking<Unit> {
        server.enqueue(reply(200, """{"commands":[],"refusal":null}"""))
        slash.ask(origin, NewChatChoice("opencode", null, "/w"), "/compact " + "\n".repeat(20_000))
        val body = take().body.readUtf8()
        assertTrue("body ${body.length}", body.length < 4096)
    }

    @Test fun anOlderServerARefusedChoiceAndAnotherServerAreNoAnswer() = runBlocking<Unit> {
        val choice = NewChatChoice("claude", null, "/w")
        for (response in listOf(reply(404, """{"error":"Not found."}"""), reply(400, """{"error":"no"}"""), reply(200, """{"ok":true}"""), MockResponse().setBody("<html>"))) {
            server.enqueue(response)
            assertNull(slash.ask(origin, choice, null))
            take()
        }
        assertNull(slash.ask("https://other.example:443", choice, null))
        assertNull(server.takeRequest(200, TimeUnit.MILLISECONDS))
    }
}
