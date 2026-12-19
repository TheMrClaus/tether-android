package com.tether.app.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v157 `stop-background` / `stop_background_result` and v158 `restart-engine` / `restart_engine_result` (the exact JSON). */
class ProtocolV157V158WireTest {
    @Test fun stopBackgroundWritesTheThreeTargets() {
        assertEquals(
            """{"type":"stop-background","sessionId":"s1","target":{"kind":"task","taskId":"t1"}}""",
            ClientMessage.StopBackground("s1", BackgroundStopTarget.Task("t1")).toJsonObject().toString(),
        )
        assertEquals(
            """{"type":"stop-background","sessionId":"s1","target":{"kind":"terminals"}}""",
            ClientMessage.StopBackground("s1", BackgroundStopTarget.Terminals).toJsonObject().toString(),
        )
        val run = ClientMessage.StopBackground("s1", BackgroundStopTarget.Run("r1"))
        assertEquals("""{"type":"stop-background","sessionId":"s1","target":{"kind":"run","runId":"r1"}}""", run.toJsonObject().toString())
        assertEquals(run, ClientMessage.decode(run.toJsonObject()).getOrThrow())
    }

    @Test fun restartEngineWritesAFlagOnlyWhenTrue() {
        assertEquals("""{"type":"restart-engine","sessionId":"s1"}""", ClientMessage.RestartEngine("s1").toJsonObject().toString())
        assertEquals("""{"type":"restart-engine","sessionId":"s1","force":true}""", ClientMessage.RestartEngine("s1", force = true).toJsonObject().toString())
        assertEquals("""{"type":"restart-engine","sessionId":"s1","dryRun":true}""", ClientMessage.RestartEngine("s1", dryRun = true).toJsonObject().toString())
        val both = ClientMessage.RestartEngine("s1", force = true, dryRun = true)
        assertEquals(both, ClientMessage.decode(both.toJsonObject()).getOrThrow())
        assertFalse(ClientMessage.RestartEngine("s1").toJsonObject().toString().contains("false"))
    }

    @Test fun stopResultDecodesEveryStatusAndAMissingTargetIsUnknown() {
        for (status in listOf("stopped", "not_running", "busy", "failed", "newer")) {
            val m = ServerMessage.parse("""{"type":"stop_background_result","sessionId":"s1","target":{"kind":"run","runId":"r"},"status":"$status"}""")
            assertEquals(ServerMessage.StopBackgroundResult("s1", BackgroundStopTarget.Run("r"), status, null), m)
        }
        val failed = ServerMessage.parse(ServerFixtures.STOP_BACKGROUND_RESULT) as ServerMessage.StopBackgroundResult
        assertEquals("boom", failed.error)
        assertTrue(ServerMessage.parse("""{"type":"stop_background_result","sessionId":"s1","status":"failed"}""") is ServerMessage.Unknown)
    }

    @Test fun restartResultDecodesEveryFieldAndRequiresResumedNativeId() {
        val m = ServerMessage.parse(ServerFixtures.RESTART_ENGINE_RESULT) as ServerMessage.RestartEngineResult
        assertEquals("turn active", m.reason)
        assertEquals(1, m.killedSubagents)
        assertEquals(2, m.killedBackgroundTasks)
        assertTrue(m.dryRun && m.turnActive)
        val withId = ServerMessage.parse(ServerFixtures.RESTART_ENGINE_RESULT.replace("null", "\"n1\"")) as ServerMessage.RestartEngineResult
        assertEquals("n1", withId.resumedNativeId)
        assertTrue(ServerMessage.parse(ServerFixtures.RESTART_ENGINE_RESULT.replace("\"resumedNativeId\":null,", "")) is ServerMessage.Unknown)
    }
}
