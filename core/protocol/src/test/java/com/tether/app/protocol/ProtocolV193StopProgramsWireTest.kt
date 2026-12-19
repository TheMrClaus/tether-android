package com.tether.app.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v193 `stop-session-programs` / `stop_session_programs_result` (W122 DMN-4; lib/protocol-schema-lv.ts, protocol-schema-w5.ts). */
class ProtocolV193StopProgramsWireTest {
    @Test fun theFrameWritesAFlagOnlyWhenTrueAndExpectOnlyWhenGiven() {
        assertEquals(
            """{"type":"stop-session-programs","sessionId":"s1","requestId":"r1","dryRun":true}""",
            ClientMessage.StopSessionPrograms("s1", "r1", dryRun = true).toJsonObject().toString(),
        )
        val commit = ClientMessage.StopSessionPrograms("s1", "r2", force = true, expect = listOf(StopProgramId(42, "123")))
        assertEquals(
            """{"type":"stop-session-programs","sessionId":"s1","requestId":"r2","force":true,"expect":[{"pid":42,"startTime":"123"}]}""",
            commit.toJsonObject().toString(),
        )
        assertEquals(commit, ClientMessage.decode(commit.toJsonObject()).getOrThrow())
    }

    @Test fun theResultDecodesTheListMoreIdsAndTheCommitFields() {
        val dry = ServerMessage.parse(ServerFixtures.STOP_SESSION_PROGRAMS_RESULT) as ServerMessage.StopSessionProgramsResult
        assertEquals("r1", dry.requestId)
        assertEquals(listOf(48213L, 48214L), dry.programs.map { it.pid })
        assertEquals(1700000000000L, dry.programs[0].startedAt)
        assertEquals(listOf(StopProgramId(48215, "123458")), dry.moreIds)
        assertTrue(dry.dryRun && dry.truncated && dry.engineWarm)
        val commit = ServerMessage.parse(ServerFixtures.STOP_SESSION_PROGRAMS_COMMIT) as ServerMessage.StopSessionProgramsResult
        assertEquals(1, commit.stopped)
        assertEquals("timeout", commit.stillRunning!!.single().failReason)
        assertEquals(1, commit.newSince)
        val custom = ServerMessage.parse(ServerFixtures.STOP_SESSION_PROGRAMS_RESULT.replace("\"truncated\":true", "\"truncated\":true,\"customLaunch\":true")) as ServerMessage.StopSessionProgramsResult
        assertTrue(custom.customLaunch)
        assertTrue(ServerMessage.parse("""{"type":"stop_session_programs_result","sessionId":"s1","dryRun":true}""") is ServerMessage.Unknown)
    }
}
