package com.tether.app.client

import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArchivedTest {
    private fun body(text: String): JsonObject = FixedRouteHttp.parseObject(text)!!

    @Test fun decodesRowsAndVerdicts() {
        val page = Archived.page(
            body("""{"sessions":[{"id":"Ab12","provider":"claude","name":"Fix login","cwd":"/work/app","status":"exited","startedAt":1,"updatedAt":2,"runtimeArchived":true,"reopen":{"ok":false,"code":"handed_off","successor":"Cd34"}}],"next":"1:Ab12"}"""),
        )!!
        assertEquals("1:Ab12", page.next)
        assertEquals("Ab12", page.rows.single().session.id)
        assertEquals(ArchivedVerdict(ok = false, code = "handed_off", successor = "Cd34"), page.rows.single().reopen)
        assertNull(Archived.page(body("""{"error":"login required"}""")))
    }

    @Test fun readsTheReopenAnswer() {
        assertEquals(ReopenOutcome.Opened("x"), Archived.outcome(200, body("""{"reopened":false,"id":"x"}""")))
        assertEquals(ReopenOutcome.Lost, Archived.outcome(503, body("""{"code":"outcome_unknown"}""")))
        assertEquals(ReopenOutcome.Restart, Archived.outcome(503, body("""{"code":"restart_needed"}""")))
        assertEquals(ReopenOutcome.Restart, Archived.outcome(404, null))
        assertEquals(ReopenOutcome.Refused("folder_missing"), Archived.outcome(409, body("""{"code":"folder_missing"}""")))
        assertEquals(ReopenOutcome.Failed, Archived.outcome(500, null))
    }

    @Test fun theServersVerdictWinsOverTheRow() {
        assertNull(Archived.barRefusal("claude", readOnly = true, verdict = ArchivedVerdict(ok = true)))
        assertNull(Archived.barRefusal("claude", readOnly = false, verdict = ArchivedVerdict(ok = false, code = "teardown_in_progress")))
        assertTrue(Archived.barRefusal("claude", readOnly = true, verdict = null)?.code == "not_resumable")
    }

    @Test fun onlyA404MeansAnOlderServer() {
        assertFalse(Archived.listed(ArchivedPage.Failed(restart = true, olderServer = true), was = true))
        assertTrue(Archived.listed(ArchivedPage.Failed(restart = true), was = false))
        assertTrue(Archived.listed(ArchivedPage.Ok(emptyList(), null), was = false))
        assertFalse(Archived.listed(ArchivedPage.Failed(restart = false), was = false))
    }
}
