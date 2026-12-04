package com.tether.app.client

import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * The app's real client against a real Tether server (opt-in: it runs only with `W14_REAL_URL`, `W14_REAL_TOKEN` of a paired device,
 * `W14_REAL_NEW` the version the update installs, and `W14_REAL_DIR` where the orchestrating script waits for the `started` file). The
 * script drives the stub deploy runner, kills the server mid-run and starts it again on the same state folder; this test only watches
 * through [ServerUpdateController] and logs every change it sees to `$W14_REAL_DIR/app.log`.
 */
class ServerUpdateRealServerTest {
    @Test fun aDeployStartedFromTheAppSurvivesTheServerRestartAndReportsTheNewVersion() = runBlocking<Unit> {
        val url = System.getenv("W14_REAL_URL")
        assumeTrue("opt-in: needs a running server (W14_REAL_URL)", url != null)
        val token = System.getenv("W14_REAL_TOKEN")!!
        val expected = System.getenv("W14_REAL_NEW")!!
        val dir = File(System.getenv("W14_REAL_DIR")!!)
        val log = File(dir, "app.log").also { it.writeText("") }
        val t0 = System.currentTimeMillis()
        fun say(s: String) = log.appendText("t=%5.1fs %s\n".format((System.currentTimeMillis() - t0) / 1000.0, s))

        val base = url.toHttpUrl()
        val http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build()
        val source = HttpServerUpdate(http, authority = { FilesAuthority.Paired(base) { it.header("Authorization", "Bearer $token") } })
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val origin = "${base.scheme}://${base.host}:${base.port}"
        val c = ServerUpdateController(source, { origin }, scope, idleMs = 1_000L)
        scope.launch { c.run() }

        suspend fun until(what: String, ms: Long = 90_000, ok: (ServerUpdateState) -> Boolean): ServerUpdateState {
            val end = System.currentTimeMillis() + ms
            while (System.currentTimeMillis() < end) {
                c.state.value.let { if (ok(it)) return it }
                delay(100)
            }
            error("timed out waiting for $what; last = ${c.state.value}")
        }

        val pending = until("a pending release") { it.doc != null && it.view is UpdateView.Pending }
        say("PENDING current=${pending.doc!!.currentVersion} latest=${pending.doc!!.latestVersion} actionable=${pending.doc!!.actionable} banner=${pending.bannerVisible} sha=${pending.doc!!.latestSha}")
        assertTrue(pending.doc!!.actionable)
        assertEquals(expected, pending.doc!!.latestVersion)

        c.start()
        val running = until("the run to show") { it.view is UpdateView.Running }
        say("STARTED run=${(running.view as UpdateView.Running).runId} note=${running.startNote}")
        File(dir, "started").writeText("1")

        var last = ""
        var sawOutageWhileRunning = false
        var done: ServerUpdateState? = null
        val end = System.currentTimeMillis() + 120_000
        while (System.currentTimeMillis() < end && done == null) {
            val s = c.state.value
            val v = s.view
            val line = when (v) {
                is UpdateView.Running -> "RUNNING step=${v.index + 1}/${v.count} phase=${UpdatePhases.label(v.index)} drain=${v.drainInFlight} outage=${s.outage} doc.current=${s.doc?.currentVersion}"
                is UpdateView.Done -> "DONE version=${v.version} outage=${s.outage} doc.current=${s.doc?.currentVersion} banner=${s.bannerVisible}"
                else -> "VIEW $v outage=${s.outage}"
            }
            if (line != last) { say(line); last = line }
            if (v is UpdateView.Running && s.outage) sawOutageWhileRunning = true
            if (v is UpdateView.Done) done = s
            delay(100)
        }
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        assertTrue("the app saw the outage while the run was going", sawOutageWhileRunning)
        val d = done ?: error("no Done within 120 s")
        assertEquals(expected, (d.view as UpdateView.Done).version)
        assertEquals(expected, d.doc!!.currentVersion)
        say("PASS: Done reported $expected after the restart; the document's current.version is $expected")
    }
}
