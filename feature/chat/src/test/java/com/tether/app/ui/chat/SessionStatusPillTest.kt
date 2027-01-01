package com.tether.app.ui.chat

import com.tether.app.protocol.model.AgentSession
import com.tether.app.ui.components.StatusTone
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

/** W126: the header badge, phone bar and inspector line say what the session list says. */
class SessionStatusPillTest {
    private val now = 1_000_000L

    private fun session(state: String, status: String = "ready", reason: String? = null, until: Long? = null) = AgentSession(
        id = "s", provider = "claude", name = "s", cwd = "/w", status = status, startedAt = 1, updatedAt = 1,
        activity = JsonObject(
            buildMap {
                put("state", JsonPrimitive(state))
                put("since", JsonPrimitive(1))
                reason?.let { put("reason", JsonPrimitive(it)) }
                until?.let { put("until", JsonPrimitive(it)) }
            },
        ),
    )

    @Test fun backgroundWorkReadsAsRunningAndSaysWasOffline() {
        assertEquals("Working in background" to StatusTone.Active, sessionStatusPill(session("running"), true, now))
        assertEquals("Was working in background" to StatusTone.History, sessionStatusPill(session("running"), false, now))
    }

    @Test fun aFailureShowsItsReasonAndEndsAtUntil() {
        assertEquals("Failed" to StatusTone.Danger, sessionStatusPill(session("failed", reason = "error"), true, now))
        assertEquals("Failed · Rate limited" to StatusTone.Failed, sessionStatusPill(session("failed", reason = "rate_limit", until = now + 1), true, now))
        assertEquals("Ready" to StatusTone.Ready, sessionStatusPill(session("failed", reason = "rate_limit", until = now), true, now))
    }

    @Test fun anArchivedChatReadsArchivedNeverReadyOrEnded() {
        for (status in listOf("ready", "exited")) {
            val archived = session("ready", status = status).copy(runtimeArchived = true)
            assertEquals("Archived" to StatusTone.Exited, sessionStatusPill(archived, true, now))
            assertEquals("Archived" to StatusTone.Exited, sessionStatusPill(archived, false, now))
        }
    }

    @Test fun needsYouWaitsWhateverTheStatusAndAnEndedSessionStaysEnded() {
        assertEquals(StatusTone.Waiting, sessionStatusPill(session("needs_you"), true, now).second)
        assertEquals("Ended" to StatusTone.Exited, sessionStatusPill(session("failed", status = "exited"), true, now))
    }
}
