package com.tether.app.protocol

import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.model.SessionActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** v197 (W126): `activity` and `listCwd` on a session row, read tolerantly. */
class SessionActivityWireTest {
    private fun row(extra: String): AgentSession = TetherJson.decodeFromString(
        AgentSession.serializer(),
        """{"id":"s","provider":"claude","name":"n","cwd":"/w","status":"ready","startedAt":1,"updatedAt":2$extra}""",
    )

    @Test fun everyFieldIsRead() {
        val session = row(""","activity":{"state":"failed","since":5,"reason":"rate_limit","agents":2,"until":9},"listCwd":"/home"""")
        assertEquals(SessionActivity("failed", 5, "rate_limit", 2, 9), session.sessionActivity)
        assertEquals("/home", session.listCwd)
    }

    @Test fun anOlderServerSendsNeither() {
        val session = row("")
        assertNull(session.sessionActivity)
        assertNull(session.listCwd)
    }

    @Test fun anUnknownStateOrABrokenValueIsIgnoredAndKeepsTheRow() {
        for (raw in listOf("""{"state":"dreaming","since":5}""", """{"state":"ready"}""", """{"state":"ready","since":"5"}""", "\"ready\"", "7")) {
            val session = row(""","activity":$raw""")
            assertEquals("s", session.id)
            assertNull(raw, session.sessionActivity)
        }
    }
}
