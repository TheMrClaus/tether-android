package com.tether.app.client

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Wire shapes of the Tether server update (tether lib/server/update-http.ts): the document with its deploy object and ISO times,
 * the three routes by their methods with the credential, every reply the deploy POST has, and the quiet answers (404, 401, 403, a
 * sign-in page, a dropped connection) mapped without a throw.
 */
class ServerUpdateHttpTest {
    private val server = MockWebServer()
    private val noRedirects = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build()
    private var authority: FilesAuthority = FilesAuthority.SignedOut
    private lateinit var update: HttpServerUpdate
    private val json = "application/json; charset=utf-8"

    @Before fun setUp() {
        server.start()
        authority = FilesAuthority.Paired(server.url("/")) { it.header("Authorization", "Bearer tthr_test") }
        update = HttpServerUpdate(noRedirects, authority = { authority })
    }

    @After fun tearDown() { server.shutdown() }

    private val origin get() = "http://${server.hostName}:${server.port}"
    private fun take(): RecordedRequest = server.takeRequest(20, TimeUnit.SECONDS) ?: error("no request reached the server")
    private fun reply(code: Int, body: String) = MockResponse().setResponseCode(code).setHeader("Content-Type", json).setBody(body)
    private fun deploy(code: Int, body: String): DeployAnswer {
        server.enqueue(reply(code, body))
        return (runBlocking { update.deploy(origin, ServerUpdateFixtures.SHA_NEW) } as UpdateReply.Ok).value
    }

    @Test fun theDocumentIsReadWithItsDeployObjectAndIsoTimes() = runBlocking<Unit> {
        server.enqueue(reply(200, ServerUpdateFixtures.doc(deploy = ServerUpdateFixtures.deploy(extra = ""","x":1"""))))
        val doc = (update.document(origin) as UpdateReply.Ok).value
        assertTrue(doc.enabled)
        assertEquals("v0.2.6", doc.currentVersion)
        assertEquals("v0.2.7", doc.latestVersion)
        assertEquals(ServerUpdateFixtures.SHA_NEW, doc.latestSha)
        assertEquals(UpdatePending.Yes, doc.pending)
        assertTrue(doc.actionable)
        assertEquals(listOf("Faster resume.", "Fewer restarts."), doc.notes)
        val d = doc.deploy!!
        assertEquals("tether-update-v0.2.7-abc", d.id)
        assertEquals(DeployState.Running, d.state)
        assertEquals(1, d.phaseIndex)
        assertEquals(6, d.phaseCount)
        assertEquals(java.time.Instant.parse("2026-12-04T08:00:00Z").toEpochMilli(), d.startedAt)
        assertEquals(java.time.Instant.parse("2026-12-04T08:00:20Z").toEpochMilli(), d.updatedAt)
        assertNull(d.endedAt)
        val req = take()
        assertEquals("GET", req.method)
        assertEquals("/api/update", req.path)
        assertEquals("Bearer tthr_test", req.getHeader("Authorization"))
    }

    @Test fun aDrainObjectIsRead() = runBlocking<Unit> {
        server.enqueue(reply(200, ServerUpdateFixtures.doc(deploy = ServerUpdateFixtures.deploy(phase = "draining", index = 2).replace(""""drain":null""", """"drain":{"inFlight":2,"deadline":"2026-12-04T08:10:00.000Z"}"""))))
        val d = (update.document(origin) as UpdateReply.Ok).value.deploy!!
        assertEquals(2, d.drainInFlight)
        assertEquals(java.time.Instant.parse("2026-12-04T08:10:00Z").toEpochMilli(), d.drainDeadline)
    }

    @Test fun enabledFalseAndDeployUnavailableAndInstalledAheadAreNotActionable() = runBlocking<Unit> {
        server.enqueue(reply(200, ServerUpdateFixtures.doc(enabled = false)))
        server.enqueue(reply(200, ServerUpdateFixtures.doc(deployAvailable = false)))
        server.enqueue(reply(200, ServerUpdateFixtures.doc(installedAhead = true)))
        val docs = List(3) { (update.document(origin) as UpdateReply.Ok).value }
        assertEquals(false, docs[0].enabled)
        assertTrue(docs.none { it.actionable })
    }

    @Test fun anOlderServerWithoutTheRouteIsUnsupported() = runBlocking<Unit> {
        server.enqueue(reply(404, """{"error":"Not found"}"""))
        assertEquals(UpdateReply.Unsupported, update.document(origin))
    }

    @Test fun aBodyWithoutTheShapeNeverBecomesADocument() = runBlocking<Unit> {
        server.enqueue(reply(200, """{"error":"gateway"}"""))
        assertEquals(UpdateReply.Failed(200), update.document(origin))
    }

    @Test fun aCheckIsAPostOfAnEmptyJsonObjectAndAnswersTheSameDocument() = runBlocking<Unit> {
        server.enqueue(reply(200, ServerUpdateFixtures.doc()))
        assertTrue(update.check(origin) is UpdateReply.Ok)
        val req = take()
        assertEquals("POST", req.method)
        assertEquals("/api/update/check", req.path)
        assertEquals("{}", req.body.readUtf8())
        assertTrue(req.getHeader("Content-Type")!!.startsWith("application/json"))
    }

    @Test fun aDeployIsAJsonPostWithTheExpectedShaAndNoOriginHeaders() = runBlocking<Unit> {
        val a = deploy(202, """{"id":"tether-update-v0.2.7-abc"}""")
        assertEquals(202, a.status)
        assertEquals("tether-update-v0.2.7-abc", a.id)
        val req = take()
        assertEquals("POST", req.method)
        assertEquals("/api/update/deploy", req.path)
        assertEquals("""{"expectSha":"${ServerUpdateFixtures.SHA_NEW}"}""", req.body.readUtf8())
        // tether lib/origin-guard.ts rule 3: a JSON POST with neither header passes for a cookie sign-in; a bearer is not ambient at all.
        assertTrue(req.getHeader("Content-Type")!!.startsWith("application/json"))
        assertNull(req.getHeader("Origin"))
        assertNull(req.getHeader("Sec-Fetch-Site"))
        assertEquals("Bearer tthr_test", req.getHeader("Authorization"))
    }

    @Test fun aStaleAnswerCarriesTheFreshTarget() {
        val a = deploy(409, """{"code":"stale","latest":{"sha":"${ServerUpdateFixtures.SHA_OLD}","version":"v0.2.8"}}""")
        assertEquals("stale", a.code)
        assertEquals(ServerUpdateFixtures.SHA_OLD, a.latestSha)
        assertEquals("v0.2.8", a.latestVersion)
    }

    @Test fun everyOtherDeployReplyIsKeptWithItsCode() {
        for ((status, code) in listOf(409 to "disabled", 409 to "deploy_unavailable", 409 to "busy", 409 to "untagged-install", 409 to "not-ahead", 400 to "bad_request", 502 to "check_failed", 500 to "launch_failed")) {
            val a = deploy(status, """{"code":"$code","error":"x"}""")
            assertEquals(status, a.status)
            assertEquals(code, a.code)
        }
    }

    @Test fun anOwnerGradeRefusalKeepsTheServersSentenceOnGetAndOnPost() = runBlocking<Unit> {
        server.enqueue(reply(403, ServerUpdateFixtures.OWNER_403))
        server.enqueue(reply(403, ServerUpdateFixtures.OWNER_403))
        val g = update.document(origin) as UpdateReply.Refused
        val p = update.deploy(origin, ServerUpdateFixtures.SHA_NEW) as UpdateReply.Refused
        assertEquals(403, g.code)
        assertTrue(g.text.startsWith("This needs an owner sign-in"))
        assertEquals(g.text, p.text)
    }

    @Test fun aSignInPageAndAnUnauthorisedAnswerAreQuiet() = runBlocking<Unit> {
        server.enqueue(MockResponse().setResponseCode(401).setHeader("Content-Type", json).setBody("""{"error":"Unauthorized"}"""))
        assertEquals(UpdateReply.SignedOut, update.document(origin))
        server.enqueue(MockResponse().setResponseCode(403).setHeader("Content-Type", "text/html").setBody("<html>sign in</html>"))
        val gateway = update.document(origin) as UpdateReply.Refused
        // au-dx: names the path to exempt, like the GitHub, Overview and ToolMedia screens; never "Sign in again".
        assertEquals("A sign-in gateway answered instead of Tether; exempt /api/update for the app", gateway.text)
        assertEquals("A sign-in gateway answered instead of Tether; exempt /api/update for the app", ServerUpdateCopy.refusedSentence(gateway.text))
        server.enqueue(MockResponse().setResponseCode(502).setHeader("Content-Type", "text/html").setBody("bad gateway"))
        assertEquals(UpdateReply.Failed(502), update.document(origin))
    }

    @Test fun noCredentialSendsNothingAndADroppedConnectionIsFailed() = runBlocking<Unit> {
        authority = FilesAuthority.SignedOut
        assertEquals(UpdateReply.SignedOut, update.document(origin))
        assertNull(server.takeRequest(200, TimeUnit.MILLISECONDS))
        authority = FilesAuthority.Paired(server.url("/")) { it.header("Authorization", "Bearer tthr_test") }
        server.shutdown()
        assertEquals(UpdateReply.Failed(null), update.document(origin))
    }
}
