package com.tether.app.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v177: the git panel's frames. The five requests write exactly their keys and decode back; the four answers decode tolerantly. */
class ProtocolV177GitWireTest {
    private fun roundTrip(m: ClientMessage) = assertEquals(m, ClientMessage.decode(m.toJsonObject()).getOrThrow())

    @Test
    fun theReadsWriteOnlyTheirKeys() {
        assertEquals(setOf("type", "sessionId"), ClientMessage.GitStatusRequest("s1").toJsonObject().keys)
        assertEquals(setOf("type", "sessionId", "requestId"), ClientMessage.GitBranchesRequest("s1", "r1").toJsonObject().keys)
        assertEquals(setOf("type", "sessionId", "path", "side"), ClientMessage.GitHunksRequest("s1", "a.ts", "staged").toJsonObject().keys)
        assertEquals(setOf("type", "sessionId", "path", "side", "limit", "requestId"), ClientMessage.GitHunksRequest("s1", "a.ts", "unstaged", 5000, "r").toJsonObject().keys)
        roundTrip(ClientMessage.GitStatusRequest("s1", "r1"))
        roundTrip(ClientMessage.GitBranchesRequest("s1"))
        roundTrip(ClientMessage.GitHunksRequest("s1", "a.ts", "unstaged", 40, "r"))
    }

    @Test
    fun eachWriteActionWritesOnlyItsKeys() {
        val base = setOf("type", "sessionId", "requestId", "action")
        assertEquals(base + "paths", ClientMessage.GitWrite("s1", "r", "stage", paths = listOf("a", "b")).toJsonObject().keys)
        assertEquals(base + "all", ClientMessage.GitWrite("s1", "r", "unstage", all = "staged").toJsonObject().keys)
        assertEquals(base + "hunk", ClientMessage.GitWrite("s1", "r", "stage", hunk = ClientMessage.GitHunkRef("a", "unstaged", 2, "h")).toJsonObject().keys)
        assertEquals(base + "path", ClientMessage.GitWrite("s1", "r", "discard", path = "a").toJsonObject().keys)
        assertEquals(base + "message", ClientMessage.GitWrite("s1", "r", "commit", message = "m").toJsonObject().keys)
        assertEquals(base + "name", ClientMessage.GitWrite("s1", "r", "switch", name = "main").toJsonObject().keys)
        assertEquals(base + "remote", ClientMessage.GitWrite("s1", "r", "push", remote = "origin").toJsonObject().keys)
        assertEquals(base, ClientMessage.GitWrite("s1", "r", "fetch").toJsonObject().keys)
        for (m in listOf(
            ClientMessage.GitWrite("s1", "r", "stage", paths = listOf("a", "b")),
            ClientMessage.GitWrite("s1", "r", "unstage", hunk = ClientMessage.GitHunkRef("a", "staged", 0, "h")),
            ClientMessage.GitWrite("s1", "r", "create", name = "feat", switchTo = false),
            ClientMessage.GitWrite("s1", "r", "push", remote = "origin"),
            ClientMessage.GitStop("s1", "r"),
        )) roundTrip(m)
        assertEquals("git-stop", ClientMessage.GitStop("s1", "r").toJsonObject()["type"].toString().trim('"'))
    }

    @Test
    fun theStatusReplyDecodesFilesRenamesAndCounts() {
        val m = ServerMessage.parse(ServerFixtures.GIT_STATUS) as ServerMessage.GitStatus
        assertTrue(m.ok)
        assertEquals("r1", m.requestId)
        val s = m.status!!
        assertEquals("feature/rate-limit", s.branch)
        assertEquals(1, s.ahead)
        assertNull(s.operation)
        assertEquals(listOf("src/router.ts", "docs/getting-started.md", "NOTES.md"), s.files.map { it.path })
        assertEquals("setup.md", s.files[1].orig)
        assertEquals(3, s.totalFiles)
    }

    @Test
    fun theOtherAnswersDecode() {
        val b = (ServerMessage.parse(ServerFixtures.GIT_BRANCHES) as ServerMessage.GitBranches).branches!!
        assertEquals("~/acme-docs", b.local[1].checkedOutAt)
        assertNull(b.local[1].upstream)
        assertEquals("release/1.2", b.remoteOnly.single().branch)
        val h = ServerMessage.parse(ServerFixtures.GIT_HUNKS) as ServerMessage.GitHunks
        assertEquals(1, h.hunks!!.single().added)
        assertNull(h.wholeFile)
        val r = ServerMessage.parse(ServerFixtures.GIT_RESULT) as ServerMessage.GitResult
        assertEquals("9c41d07aa", r.commit!!.sha)
        assertEquals("hook ran", r.output)
        assertEquals(0, r.status!!.totalFiles)
    }

    @Test
    fun anUnknownCodeAndFieldAreKeptAndAFailureIsNotOk() {
        val m = ServerMessage.parse(
            """{"type":"git-result","sessionId":"s1","requestId":"r9","ok":false,"code":"a_code_from_later","message":"Git said no.","output":"fatal: x","extra":{"a":1}}""",
        ) as ServerMessage.GitResult
        assertFalse(m.ok)
        assertEquals("a_code_from_later", m.code)
        assertEquals("Git said no.", m.message)
        assertEquals("fatal: x", m.output)
        // ok is a literal true only
        val loose = ServerMessage.parse("""{"type":"git-status","sessionId":"s1","ok":"true"}""") as ServerMessage.GitStatus
        assertFalse(loose.ok)
    }
}
