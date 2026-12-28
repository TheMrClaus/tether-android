package com.tether.app.client

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val T0 = 1_796_000_000_000L // 2026-11-30; the view's clock is the test clock plus this

/** A server that answers a script: each read takes the next reply (the last one repeats). */
private class Scripted(docs: List<UpdateReply<UpdateDoc>>, var deployReply: UpdateReply<DeployAnswer> = UpdateReply.Failed(null)) : ServerUpdateSource {
    val docs = docs.toMutableList()
    var reads = 0
    var deploys = 0
    var checks = 0
    var lastExpect: String? = null
    var checkReply: UpdateReply<UpdateDoc>? = null
    override suspend fun document(origin: String): UpdateReply<UpdateDoc> { reads++; return if (docs.size > 1) docs.removeAt(0) else docs[0] }
    override suspend fun check(origin: String): UpdateReply<UpdateDoc> { checks++; return checkReply ?: docs[0] }
    override suspend fun deploy(origin: String, expectSha: String): UpdateReply<DeployAnswer> { deploys++; lastExpect = expectSha; return deployReply }
}

private fun parsed(body: String): UpdateDoc = ServerUpdateJson.document(200, FixedRouteHttp.parseObject(body)!!)!!
private fun ok(body: String): UpdateReply<UpdateDoc> = UpdateReply.Ok(parsed(body))
private fun d(id: String = "u1", state: String = "running", phase: String = "building", index: Int = 1, message: String = "", productionTouched: Boolean = false, updated: String = "2026-11-30T12:00:00.000Z") =
    ServerUpdateFixtures.deploy(id = id, state = state, phase = phase, index = index, message = message)
        .replace("2026-12-04T08:00:20.000Z", updated).replace(""""productionTouched":false""", """"productionTouched":$productionTouched""")

@OptIn(ExperimentalCoroutinesApi::class)
class ServerUpdateControllerTest {
    private fun TestScope.controller(src: ServerUpdateSource, origin: String? = "http://h") =
        ServerUpdateController(src, { origin }, this, clock = { T0 + currentTime })

    /** The deriveUpdateView cases of tether tests/update-view.test.mjs (idle and pending, running, launch, results, failed, refused). */
    private fun view(doc: UpdateDoc?, memory: UpdateMemory = UpdateMemory(), now: Long = T0) = ServerUpdateRules.derive(doc, memory, now)
    private val now = java.time.Instant.parse("2026-11-30T12:00:00Z").toEpochMilli()

    @Test fun idleAndPending() {
        assertEquals(UpdateView.Idle, view(null))
        assertEquals(UpdateView.Idle, view(parsed(ServerUpdateFixtures.doc(pending = "false")), now = now))
        assertEquals(UpdateView.Idle, view(parsed(ServerUpdateFixtures.doc(pending = "\"unknown\"")), now = now))
        assertEquals(UpdateView.Idle, view(parsed(ServerUpdateFixtures.doc(enabled = false)), now = now))
        assertEquals(UpdateView.Pending(false), view(parsed(ServerUpdateFixtures.doc()), now = now))
    }

    @Test fun runningReadsTheStepAndAStaleRunningStatusIsIgnored() {
        val drain = d(phase = "draining", index = 2).replace(""""drain":null""", """"drain":{"inFlight":3,"deadline":"2026-11-30T12:10:00.000Z"}""")
        val v = view(parsed(ServerUpdateFixtures.doc(deploy = drain)), now = now) as UpdateView.Running
        assertEquals(2, v.index)
        assertEquals(3, v.drainInFlight)
        val stale = d(updated = "2026-11-30T09:00:00.000Z")
        assertEquals(UpdateView.Pending(false), view(parsed(ServerUpdateFixtures.doc(deploy = stale)), now = now))
    }

    @Test fun aLaunchNotYetReportedShowsTheFirstStepThenNotStarted() {
        val doc = parsed(ServerUpdateFixtures.doc())
        val m = UpdateMemory("u1", null, UpdateMemory.Launch("u1", now - 5_000))
        assertTrue(view(doc, m, now) is UpdateView.Running)
        val silent = view(doc, m.copy(launched = UpdateMemory.Launch("u1", now - 200_000)), now) as UpdateView.Failed
        assertTrue(silent.line.contains("Nothing changed; still on v0.2.6."))
    }

    @Test fun anOkRunIsShownToTheInstallThatTrackedIt() {
        val ok = d(state = "ok", phase = "done", index = 5).replace(""""endedAt":null""", """"endedAt":"2026-11-30T12:01:50.000Z"""").replace("2026-12-04T08:00:00.000Z", "2026-11-30T11:58:00.000Z")
        val doc = parsed(ServerUpdateFixtures.doc(pending = "false", deploy = ok))
        val v = view(doc, UpdateMemory(trackedId = "u1"), now) as UpdateView.Done
        assertEquals(230L, v.tookSec)
        assertEquals("v0.2.7", v.version)
        assertEquals(UpdateView.Idle, view(doc, UpdateMemory(), now))
    }

    @Test fun failedCopyFollowsTheContract() {
        val m = UpdateMemory(trackedId = "u1")
        val failed = view(parsed(ServerUpdateFixtures.doc(deploy = d(state = "failed", message = "The build failed"))), m, now) as UpdateView.Failed
        assertEquals("The build failed. Nothing changed; still on v0.2.6.", failed.line)
        val touched = view(parsed(ServerUpdateFixtures.doc(deploy = d(state = "failed", message = "Production needs attention.", productionTouched = true))), m, now) as UpdateView.Failed
        assertEquals("Production needs attention.", touched.line)
        val back = view(parsed(ServerUpdateFixtures.doc(deploy = d(state = "rolled-back", message = "v0.2.7 did not answer.", productionTouched = true))), m, now) as UpdateView.Failed
        assertEquals("Update failed, rolled back to v0.2.6", back.title)
        assertEquals("v0.2.7 did not answer.", back.line)
        assertTrue(view(parsed(ServerUpdateFixtures.doc(deploy = d(state = "refused", message = "Another update is running."))), m, now) is UpdateView.Failed)
        assertEquals(UpdateView.Pending(false), view(parsed(ServerUpdateFixtures.doc(deploy = d(state = "failed", message = "x"))), m.copy(dismissedId = "u1"), now))
    }

    @Test fun refusedNotAncestorIsTheNoticeWhileItIsStillTheLatest() {
        val refused = d(state = "refused", message = "x").replace(""""reason":null""", """"reason":"not-ancestor"""")
        assertEquals(UpdateView.Pending(true), view(parsed(ServerUpdateFixtures.doc(deploy = refused)), now = now))
    }

    // ── polling ──

    @Test fun pollsAtTheWebCadence() = runTest {
        val src = Scripted(listOf(ok(ServerUpdateFixtures.doc())))
        val c = controller(src)
        backgroundScope.launch { c.run() }
        runCurrent()
        assertEquals(1, src.reads)
        advanceTimeBy(59_000); assertEquals(1, src.reads)
        advanceTimeBy(2_000); assertEquals(2, src.reads)
    }

    @Test fun aRunningDeployIsPolledFastAndUpdatesOffAreAskedRarely() = runTest {
        val running = Scripted(listOf(ok(ServerUpdateFixtures.doc(deploy = d()))))
        backgroundScope.launch { controller(running).run() }
        runCurrent(); advanceTimeBy(3_100)
        assertEquals(3, running.reads)
        val off = Scripted(listOf(ok(ServerUpdateFixtures.doc(enabled = false))))
        backgroundScope.launch { controller(off).run() }
        runCurrent(); advanceTimeBy(4 * 60_000L)
        assertEquals(1, off.reads)
    }

    @Test fun aNotFoundHidesEverythingAndASignedOutReadStopsPolling() = runTest {
        val old = Scripted(listOf(UpdateReply.Unsupported))
        val c = controller(old)
        backgroundScope.launch { c.run() }
        runCurrent()
        assertTrue(c.state.value.unsupported)
        assertFalse(c.state.value.sectionVisible)
        assertFalse(c.state.value.bannerVisible)
        val out = Scripted(listOf(UpdateReply.SignedOut))
        val o = controller(out)
        val job = backgroundScope.launch { o.run() }
        runCurrent(); advanceTimeBy(10 * 60_000L)
        assertEquals(1, out.reads)
        assertTrue(job.isCompleted)
        assertTrue(o.state.value.signedOut)
    }

    @Test fun noSignedInServerReadsNothing() = runTest {
        val src = Scripted(listOf(ok(ServerUpdateFixtures.doc())))
        val c = controller(src, origin = null)
        backgroundScope.launch { c.run() }
        runCurrent()
        assertEquals(0, src.reads)
        assertTrue(c.state.value.signedOut)
    }

    @Test fun theBannerOnlyOffersWhatTheAppCanInstall() = runTest {
        suspend fun bannerFor(body: String): Boolean {
            val c = controller(Scripted(listOf(ok(body))))
            backgroundScope.launch { c.run() }
            runCurrent()
            return c.state.value.bannerVisible
        }
        assertTrue(bannerFor(ServerUpdateFixtures.doc()))
        assertFalse(bannerFor(ServerUpdateFixtures.doc(deployAvailable = false)))
        assertFalse(bannerFor(ServerUpdateFixtures.doc(installedAhead = true)))
        assertFalse(bannerFor(ServerUpdateFixtures.doc(enabled = false)))
        assertFalse(bannerFor(ServerUpdateFixtures.doc(pending = "false")))
    }

    // ── MUST-PROVE (a): a refusal is shown in plain words, never a silent no-op ──

    @Test fun anOwnerGradeRefusalOnTheReadIsShownInPlainWords() = runTest {
        val src = Scripted(listOf(UpdateReply.Refused(403, "This needs an owner sign-in (password, passkey, the SSO gateway or the paired Tether app).")))
        val c = controller(src)
        backgroundScope.launch { c.run() }
        runCurrent()
        val s = c.state.value
        assertTrue(s.sectionVisible)
        assertTrue(s.refusal!!.contains("This needs an owner sign-in"))
        // the server's own sentence, as sent (the row's title says what it needs)
        assertEquals("This needs an owner sign-in (password, passkey, the SSO gateway or the paired Tether app).", s.refusal)
        assertFalse(s.bannerVisible)
    }

    @Test fun anOwnerGradeRefusalOnTheDeployIsShownAndNothingIsStarted() = runTest {
        val src = Scripted(listOf(ok(ServerUpdateFixtures.doc())), UpdateReply.Refused(403, "This needs an owner sign-in (password, passkey, the SSO gateway or the paired Tether app)."))
        val c = controller(src)
        backgroundScope.launch { c.run() }
        runCurrent()
        c.start(); runCurrent()
        val s = c.state.value
        assertEquals(1, src.deploys)
        assertEquals(ServerUpdateFixtures.SHA_NEW, src.lastExpect)
        assertTrue(s.startNote!!.contains("This needs an owner sign-in"))
        assertFalse(s.starting)
        assertTrue(s.view is UpdateView.Pending)
    }

    // ── a new server or credential drops the old run and result ──

    @Test fun anotherServerOrCredentialClearsTheTrackedRunAndTheLastResult() = runTest {
        val finished = ok(ServerUpdateFixtures.doc(pending = "false", current = "v0.2.7", deploy = d(id = "u9", state = "ok", phase = "done", index = 5, message = "Updated to v0.2.7.", updated = "2026-11-30T12:00:00.000Z")))
        val src = Scripted(listOf(ok(ServerUpdateFixtures.doc()), finished), ans(202, id = "u9"))
        var who: Any? = "http://h" to "cred-a"
        val c = ServerUpdateController(src, { "http://h" }, this, clock = { T0 + currentTime }, identity = { who })
        backgroundScope.launch { c.run() }
        runCurrent()
        c.start(); runCurrent()
        advanceTimeBy(1_500)
        assertEquals("v0.2.7", (c.state.value.view as UpdateView.Done).version)
        // re-paired with another credential: the old "Updated to v0.2.7" is gone, and the same run is not followed again
        who = "http://h" to "cred-b"
        c.syncIdentity()
        assertEquals(UpdateView.Idle, c.state.value.view)
        assertNull(c.state.value.doc)
        advanceTimeBy(60_000)
        assertNotNull(c.state.value.doc)
        assertEquals(UpdateView.Idle, c.state.value.view)
        // the same credential again changes nothing
        c.syncIdentity()
        assertNotNull(c.state.value.doc)
    }

    @Test fun signingOutClearsWhatTheRunTracked() = runTest {
        val finished = ok(ServerUpdateFixtures.doc(pending = "false", current = "v0.2.7", deploy = d(id = "u9", state = "ok", phase = "done", index = 5, message = "Updated to v0.2.7.", updated = "2026-11-30T12:00:00.000Z")))
        val src = Scripted(listOf(ok(ServerUpdateFixtures.doc()), finished), ans(202, id = "u9"))
        var who: Any? = "http://h" to "cred-a"
        val c = ServerUpdateController(src, { who?.let { "http://h" } }, this, clock = { T0 + currentTime }, identity = { who })
        backgroundScope.launch { c.run() }
        runCurrent()
        c.start(); runCurrent()
        advanceTimeBy(1_500)
        assertTrue(c.state.value.view is UpdateView.Done)
        who = null
        c.syncIdentity()
        assertEquals(UpdateView.Idle, c.state.value.view)
    }

    // ── an answer for the previous server or credential is dropped, never shown for the new one ──

    /** Each call waits for [gate] before it answers, so a test can change who is signed in while the answer is on its way. */
    private class Held(val doc: UpdateReply<UpdateDoc>, val reply: UpdateReply<*>) : ServerUpdateSource {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        var holdReads = false
        var holdChecks = false
        var holdDeploys = false
        override suspend fun document(origin: String): UpdateReply<UpdateDoc> { if (holdReads) gate.await(); return doc }
        @Suppress("UNCHECKED_CAST")
        override suspend fun check(origin: String): UpdateReply<UpdateDoc> { if (holdChecks) gate.await(); return reply as UpdateReply<UpdateDoc> }
        @Suppress("UNCHECKED_CAST")
        override suspend fun deploy(origin: String, expectSha: String): UpdateReply<DeployAnswer> { if (holdDeploys) gate.await(); return reply as UpdateReply<DeployAnswer> }
    }

    @Test fun aReadAnsweredAfterTheCredentialChangedIsDropped() = runTest {
        val src = Held(ok(ServerUpdateFixtures.doc()), UpdateReply.Failed(null)).also { it.holdReads = true }
        var who: Any? = "http://h" to "cred-a"
        val c = ServerUpdateController(src, { "http://h" }, this, clock = { T0 + currentTime }, identity = { who })
        backgroundScope.launch { c.run() }
        runCurrent()
        who = "http://h" to "cred-b"
        src.gate.complete(Unit); runCurrent()
        assertNull(c.state.value.doc)
        assertEquals(UpdateView.Idle, c.state.value.view)
    }

    @Test fun aCheckAnsweredAfterTheCredentialChangedIsDropped() = runTest {
        val src = Held(ok(ServerUpdateFixtures.doc()), UpdateReply.Refused(403, "old credential's answer")).also { it.holdChecks = true }
        var who: Any? = "http://h" to "cred-a"
        val c = ServerUpdateController(src, { "http://h" }, this, clock = { T0 + currentTime }, identity = { who })
        c.check(); runCurrent()
        assertTrue(c.state.value.checking)
        who = "http://h" to "cred-b"
        src.gate.complete(Unit); runCurrent()
        assertNull(c.state.value.refusal)
        assertFalse(c.state.value.checking)
    }

    @Test fun aStartAnsweredAfterTheCredentialChangedIsDropped() = runTest {
        val src = Held(ok(ServerUpdateFixtures.doc()), UpdateReply.Refused(403, "old credential's answer"))
        var who: Any? = "http://h" to "cred-a"
        val c = ServerUpdateController(src, { "http://h" }, this, clock = { T0 + currentTime }, identity = { who })
        backgroundScope.launch { c.run() }
        runCurrent()
        assertNotNull(c.state.value.doc)
        src.holdDeploys = true
        c.start(); runCurrent()
        assertTrue(c.state.value.starting)
        who = "http://h" to "cred-b"
        src.gate.complete(Unit); runCurrent()
        assertNull(c.state.value.startNote)
        assertFalse(c.state.value.starting)
    }

    // ── start: every reply the web maps ──

    private suspend fun TestScope.startWith(reply: UpdateReply<DeployAnswer>, checkReply: UpdateReply<UpdateDoc>? = null): Pair<ServerUpdateController, Scripted> {
        val src = Scripted(listOf(ok(ServerUpdateFixtures.doc())), reply).also { it.checkReply = checkReply }
        val c = controller(src)
        backgroundScope.launch { c.run() }
        runCurrent()
        c.start(); runCurrent()
        return c to src
    }

    private fun ans(status: Int, code: String? = null, id: String? = null, sha: String? = null, ver: String? = null) = UpdateReply.Ok(DeployAnswer(status, code, null, id, sha, ver))

    @Test fun anAcceptedDeployTracksItsRunAndShowsTheFirstStep() = runTest {
        val (c, _) = startWith(ans(202, id = "u9"))
        val v = c.state.value.view as UpdateView.Running
        assertEquals("u9", v.runId)
        assertEquals(0, v.index)
        assertNull(c.state.value.startNote)
    }

    @Test fun eachRefusalHasItsOwnPlainSentence() = runTest {
        val notes = listOf(
            ans(409, "disabled"), ans(409, "deploy_unavailable"), ans(409, "busy"), ans(409, "untagged-install"), ans(409, "not-ahead"),
            ans(400, "bad_request"), ans(502, "check_failed"), ans(500, "launch_failed"), UpdateReply.Failed(null), UpdateReply.Refused(403, "nope"),
        ).map { startWith(it).first.state.value.startNote }
        assertTrue(notes.all { !it.isNullOrBlank() })
        assertEquals(notes.size, notes.toSet().size)
    }

    @Test fun everyRefusalSentenceIsPinned() = runTest {
        val head = "Couldn't start the update: "
        val pins = listOf(
            ans(409, "disabled") to head + "updates are turned off on this server.",
            ans(409, "deploy_unavailable") to head + "this server is not running as a service, so it cannot update itself.",
            ans(409, "busy") to head + "an update is already running.",
            ans(409, "untagged-install") to head + "this install runs code that is not a release, so it cannot be replaced by one.",
            ans(409, "not-ahead") to head + "this install is already up to date.",
            ans(400, "bad_request") to head + "the request was not valid.",
            ans(502, "check_failed") to head + "the latest version could not be read just now. Try again in a moment.",
            ans(500, "launch_failed") to head + "the server could not start it.",
            ans(418) to head + "the server answered unexpectedly.",
            UpdateReply.Unsupported to head + "this server has no update route.",
            UpdateReply.Failed(null) to head + "the server did not answer.",
        )
        for ((reply, text) in pins) assertEquals(text, startWith(reply).first.state.value.startNote)
    }

    @Test fun aStaleAnswerShowsTheNewTargetAndNothingStarts() = runTest {
        val (c, _) = startWith(ans(409, "stale", sha = "c".repeat(40), ver = "v0.2.8"), checkReply = ok(ServerUpdateFixtures.doc(latest = "v0.2.8")))
        assertEquals("v0.2.8", c.state.value.doc!!.latestVersion)
        assertEquals(ServerUpdateCopy.STALE_NOTE, c.state.value.startNote)
        assertTrue(c.state.value.startStale)
        assertTrue(c.state.value.view is UpdateView.Pending)
    }

    // ── MUST-PROVE (b): a deploy survives the restart and reports the new version ──

    @Test fun aDeploySurvivesTheRestartDisconnectAndReportsTheNewVersion() = runTest {
        val running = { phase: String, i: Int -> ok(ServerUpdateFixtures.doc(deploy = d(id = "u9", phase = phase, index = i, updated = "2026-11-30T12:00:00.000Z"))) }
        val finished = ok(
            ServerUpdateFixtures.doc(
                pending = "false", current = "v0.2.7",
                deploy = d(id = "u9", state = "ok", phase = "done", index = 5, message = "Updated to v0.2.7.", updated = "2026-11-30T12:00:00.000Z"),
            ),
        )
        val src = Scripted(
            listOf(
                ok(ServerUpdateFixtures.doc()), // before: pending
                running("building", 1), running("draining", 2), running("restarting", 3),
                UpdateReply.Failed(null), UpdateReply.Failed(null), UpdateReply.Failed(502), UpdateReply.Failed(null), // the restart drops the connection
                finished,
            ),
            ans(202, id = "u9"),
        )
        val c = controller(src)
        backgroundScope.launch { c.run() }
        runCurrent()
        assertTrue(c.state.value.view is UpdateView.Pending)
        c.start(); runCurrent()
        assertEquals("u9", (c.state.value.view as UpdateView.Running).runId)
        // building, draining, restarting answered
        repeat(3) { advanceTimeBy(1_500) }
        assertEquals(3, (c.state.value.view as UpdateView.Running).index)
        assertFalse(c.state.value.outage)
        // the server is gone: the last document and the running view stay, flagged as an outage
        advanceTimeBy(1_500)
        assertTrue(c.state.value.outage)
        assertNotNull(c.state.value.doc)
        val mid = c.state.value.view as UpdateView.Running
        assertEquals("u9", mid.runId)
        assertEquals(3, mid.index)
        repeat(3) { advanceTimeBy(1_500); assertTrue(c.state.value.view is UpdateView.Running) }
        // it answers again: done, with the new version, and the document's own current version
        advanceTimeBy(1_500)
        val s = c.state.value
        assertFalse(s.outage)
        assertEquals("v0.2.7", (s.view as UpdateView.Done).version)
        assertEquals("v0.2.7", s.doc!!.currentVersion)
        assertTrue(s.bannerVisible)
        c.finish()
        assertEquals(UpdateView.Idle, c.state.value.view)
    }

    @Test fun aRunThatFailsAfterTheRestartIsReportedAsFailed() = runTest {
        val src = Scripted(
            listOf(
                ok(ServerUpdateFixtures.doc()),
                UpdateReply.Failed(null),
                ok(ServerUpdateFixtures.doc(deploy = d(id = "u9", state = "rolled-back", phase = "verifying", index = 4, message = "v0.2.7 did not answer.", productionTouched = true, updated = "2026-11-30T12:00:00.000Z"))),
            ),
            ans(202, id = "u9"),
        )
        val c = controller(src)
        backgroundScope.launch { c.run() }
        runCurrent(); c.start(); runCurrent()
        repeat(3) { advanceTimeBy(1_500) }
        val f = c.state.value.view as UpdateView.Failed
        assertEquals("Update failed, rolled back to v0.2.6", f.title)
    }

    @Test fun aLaunchNeverReportedFailsAfterNinetySeconds() = runTest {
        val src = Scripted(listOf(ok(ServerUpdateFixtures.doc())), ans(202, id = "u9"))
        val c = controller(src)
        backgroundScope.launch { c.run() }
        runCurrent(); c.start(); runCurrent()
        assertTrue(c.state.value.view is UpdateView.Running)
        advanceTimeBy(95_000)
        val f = c.state.value.view as UpdateView.Failed
        assertTrue(f.line.contains("Nothing changed"))
    }

    @Test fun aBannerPressAsksTheShellToOpenSettingsOnce() = runTest {
        val c = controller(Scripted(listOf(ok(ServerUpdateFixtures.doc()))))
        assertFalse(c.takeOpenRequest())
        c.requestOpen()
        assertTrue(c.takeOpenRequest())
        assertFalse(c.takeOpenRequest())
    }
}
