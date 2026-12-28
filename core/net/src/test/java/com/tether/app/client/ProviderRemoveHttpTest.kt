package com.tether.app.client

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** `/api/providers/:provider/remove` and the job's two new fields (wire contract of the web's Remove). */
class ProviderRemoveHttpTest {
    private val server = MockWebServer()
    private val noRedirects = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build()
    private lateinit var cli: HttpProviderCli

    @Before fun setUp() {
        server.start()
        val authority = FilesAuthority.Paired(server.url("/")) { it.header("Authorization", "Bearer tthr_test") }
        cli = HttpProviderCli(noRedirects, authority = { authority })
    }

    @After fun tearDown() = server.shutdown()

    private val origin get() = "http://${server.hostName}:${server.port}"
    private fun take() = server.takeRequest(20, TimeUnit.SECONDS) ?: error("no request reached the server")
    private fun reply(code: Int, body: String) = MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body)

    private fun entry(extra: String) = ProviderCliJson.overview(
        Json.parseToJsonElement("""{"providers":[{"id":"codex"$extra}]}""").jsonObject,
    )!!.providers.single()

    private val long = "/opt/" + "x".repeat(2_000)
    private val info = ProviderCliRemove("npm", long, listOf("/a"), null, "npm rm -g x", null, "id-1", 0)

    @Test fun anOlderServerAnAbsentKindAndAnUnknownKindCarryNoRemove() {
        assertNull(entry("").remove)
        assertNull(entry(""","remove":{"kind":"absent","location":null,"files":[],"command":null,"version":null,"identity":null,"runningChats":0}""").remove)
        assertNull(entry(""","remove":{"kind":"later-kind"}""").remove)
    }

    @Test fun whatGoesBackToTheServerIsNeverCut() {
        val got = entry(""","remove":{"kind":"manual","location":"$long","files":["/a","/b"],"blocker":"/c","command":null,"version":"1.2","identity":"i","runningChats":2}""").remove!!
        assertEquals(long, got.location)
        assertEquals(listOf("/a", "/b"), got.files)
        assertEquals("/c", got.blocker)
        assertNull(got.command)
        assertEquals(2, got.runningChats)
    }

    @Test fun theJobCarriesWhatIsLeftAndWhetherTheResultIsUnknown() = runBlocking<Unit> {
        server.enqueue(reply(200, """{"provider":"gemini","action":"remove","phase":"done","remaining":{"path":"/usr/bin/gemini","source":"path"}}"""))
        server.enqueue(reply(200, """{"provider":"gemini","action":"remove","phase":"failed","unverified":true,"remaining":null}"""))
        val done = (cli.installJob(origin, "gemini") as SecurityResult.Ok).value
        assertEquals(ProviderCliRemaining("/usr/bin/gemini", "path"), done.remaining)
        assertEquals("/api/providers/gemini/install", take().path)
        val failed = (cli.installJob(origin, "gemini") as SecurityResult.Ok).value
        assertTrue(failed.unverified)
        assertNull(failed.remaining)
    }

    @Test fun removeSendsTheFourFieldsAsGivenAndReadsA409() = runBlocking<Unit> {
        server.enqueue(reply(409, """{"ok":false,"code":"remove_changed","message":"Changed.","status":{"phase":"idle"}}"""))
        val ack = (cli.remove(origin, "codex", info) as SecurityResult.Ok).value
        assertEquals(false, ack.ok)
        assertEquals(ProviderCliRemoveAck.CHANGED, ack.code)
        assertEquals("Changed.", ack.message)
        val sent = take()
        assertEquals("POST", sent.method)
        assertEquals("/api/providers/codex/remove", sent.path)
        assertEquals(
            Json.parseToJsonElement("""{"kind":"npm","location":"$long","version":null,"identity":"id-1"}"""),
            Json.parseToJsonElement(sent.body.readUtf8()),
        )
    }

    /** A pooled connection that dies under the POST: OkHttp would send a replayable body a second time. */
    @Test fun aLostAnswerNeverSendsTheRemovalAgain() = runBlocking<Unit> {
        server.enqueue(reply(200, """{"providers":[]}"""))
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
        server.enqueue(reply(200, """{"ok":true}"""))
        cli.overview(origin)
        val res = cli.remove(origin, "codex", info)
        assertEquals(SecurityResult.Unavailable(null, origin), res)
        assertEquals(2, server.requestCount)
    }
}
