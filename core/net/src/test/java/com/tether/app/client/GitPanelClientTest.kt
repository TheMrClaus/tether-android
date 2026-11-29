package com.tether.app.client

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.WebSocket
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v177: the git panel's calls on the real client (a MockWebServer): the frames, requestId correlation, an `error` echo, the link dropping, Stop. */
class GitPanelClientTest {
    private val opened = mutableListOf<ConnectionHarness>()
    private lateinit var h: ConnectionHarness

    @After fun tearDown() = opened.forEach { it.close() }

    private fun connected(): Triple<RealTetherClient, WebSocket, GitPanelApi> {
        h = ConnectionHarness().also(opened::add)
        val client = h.newClient()
        h.enqueueConnect()
        client.start()
        val ws = h.nextSocket()
        h.handshake(ws, readyFrame())
        var n = 0
        client.gitRequestIds = { "gp-${++n}" }
        return Triple(client, ws, client.gitPanel("s1"))
    }

    private fun status(id: String, branch: String) =
        """{"type":"git-status","sessionId":"s1","requestId":"$id","ok":true,"status":{"branch":"$branch","detached":false,"head":"abc","upstream":null,"ahead":null,"behind":null,"operation":null,"conflicted":0,"files":[],"totalFiles":0}}"""

    @Test fun aStatusReadSendsItsKeysAndResolvesWithTheMatchingReplyOnly() = runBlocking {
        val (_, ws, api) = connected()
        val call = async(Dispatchers.Default) { api.status() }
        val frame = h.expectFrame("git-status")
        assertEquals(setOf("type", "sessionId", "requestId"), frame.keys)
        assertEquals("gp-1", frame["requestId"]!!.jsonPrimitive.content)
        // A reply for another requestId is ignored: the call stays open.
        ws.send(status("someone-else", "wrong"))
        h.serverBarrier(ws)
        assertFalse(call.isCompleted)
        ws.send(status("gp-1", "right"))
        assertEquals("right", call.await().status!!.branch)
    }

    @Test fun aWriteGoesOutWithItsRequestIdAndWaitsForGitResult() = runBlocking {
        val (_, ws, api) = connected()
        val call = async(Dispatchers.Default) { api.write(GitWriteFields("stage", paths = listOf("a.ts")), "w-9") }
        val frame = h.expectFrame("git-write")
        assertEquals(setOf("type", "sessionId", "requestId", "action", "paths"), frame.keys)
        assertEquals("w-9", frame["requestId"]!!.jsonPrimitive.content)
        ws.send("""{"type":"git-result","sessionId":"s1","requestId":"w-9","ok":false,"code":"index_locked","message":"Git is busy.","output":"fatal: lock"}""")
        val reply = call.await()
        assertFalse(reply.ok)
        assertEquals("index_locked", reply.code)
        assertEquals("fatal: lock", reply.output)
    }

    @Test fun anErrorFrameThatEchoesTheRequestIdEndsTheCallWithItsSentence() = runBlocking {
        val (_, ws, api) = connected()
        val call = async(Dispatchers.Default) { api.write(GitWriteFields("commit", message = "m"), "w-1") }
        h.expectFrame("git-write")
        ws.send("""{"type":"error","message":"git-write needs an owner sign-in.","requestId":"w-1"}""")
        val reply = call.await()
        assertFalse(reply.ok)
        assertEquals("git-write needs an owner sign-in.", reply.message)
    }

    @Test fun stopSendsGitStopWithTheRunningRequestId() = runBlocking {
        val (_, _, api) = connected()
        api.stop("w-7")
        val frame = h.expectFrame("git-stop")
        assertEquals(setOf("type", "sessionId", "requestId"), frame.keys)
        assertEquals("w-7", frame["requestId"]!!.jsonPrimitive.content)
    }

    @Test fun aReadThatGetsNoAnswerEndsAsATimeoutSentenceAndANoLinkCallSaysSo() = runBlocking {
        val (client, _, api) = connected()
        client.gitReadTimeoutMs = 120
        val silent = async(Dispatchers.Default) { api.branches() }
        h.expectFrame("git-branches")
        assertEquals(GitPanelApi.TIMED_OUT_TEXT, silent.await().message)

        h = ConnectionHarness().also(opened::add)
        val cold = h.newClient().gitPanel("s1")
        assertEquals(GitPanelApi.NOT_SENT_TEXT, cold.status().message)
        assertTrue(cold.write(GitWriteFields("fetch"), "x").ok.not())
    }

    @Test fun theDraftIsTakenInlineAndNeverReachesTheDraftList() = runBlocking {
        val (client, ws, api) = connected()
        client.draftRequestIds = { "d-1" }
        val call = async(Dispatchers.Default) { api.draftCommitMessage() }
        val frame = h.expectFrame("metadata-draft-request")
        assertEquals("commitMessage", frame["draftKind"]!!.jsonPrimitive.content)
        ws.send("""{"type":"metadata-draft-result","requestId":"d-1","result":{"ok":true,"text":"Fix the thing"}}""")
        assertEquals(GitDraftReply.Text("Fix the thing"), call.await())
        assertTrue(client.metadataDrafts.value.isEmpty())
        assertTrue(frame.jsonObject.isNotEmpty())
    }
}
