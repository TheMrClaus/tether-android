package com.tether.app.protocol.model

import com.tether.app.protocol.ClientMessage
import com.tether.app.protocol.ServerMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** L8a R1: the v174 Office wire fields (lib/protocol-schema-w2.ts:360-427, lib/protocol.ts:1154-1157). */
class OverviewOfficeWireTest {
    private fun snapshot(card: String) = """{"type":"overview-snapshot","feedId":"f","cursor":1,"generatedAt":1,"page":0,"pageSize":200,"pageCount":1,"totalCards":1,
        "counts":{"running":1,"waiting":0,"attention":0,"ready":0,"workspaces":1,"total":1},"cards":[$card]}"""

    private fun cardOf(card: String): OverviewCard =
        (ServerMessage.parse(snapshot(card)) as ServerMessage.OverviewSnapshot).cards.single()

    private val lead = """"sessionId":"s1","title":"t","provider":"claude","status":"running""""

    @Test fun decodesSubagentsAndBackgroundWork() {
        val c = cardOf(
            """{$lead,"subagents":[{"id":"a","kind":"launcher","label":"L","status":"running","parentId":"p","activity":"Read","provider":"codex","startedAt":5,"endedAt":9}],
            "subagentsRunning":3,"backgroundWork":[{"kind":"terminals","label":"2 terminals","count":2},{"kind":"task","label":"T","startedAt":7}],"backgroundWorkTotal":4}""",
        )
        assertEquals(OverviewSubagent("a", "launcher", "L", "running", "p", "Read", "codex", 5, 9), c.subagents.single())
        assertEquals(3, c.subagentsRunning)
        assertEquals(listOf(OverviewBackgroundWork("terminals", "2 terminals", null, 2), OverviewBackgroundWork("task", "T", 7, null)), c.backgroundWork)
        assertEquals(4, c.backgroundWorkTotal)
    }

    @Test fun absentFieldsDefault() {
        val c = cardOf("{$lead}")
        assertTrue(c.subagents.isEmpty() && c.backgroundWork.isEmpty())
        assertNull(c.subagentsRunning)
        assertNull(c.backgroundWorkTotal)
    }

    @Test fun malformedElementIsDroppedNotTheCard() {
        val c = cardOf(
            """{$lead,"subagents":[{"id":"a"},{"id":"b","kind":"thread","label":"B","status":"done"}],"backgroundWork":[{"label":"x"},{"kind":"run","label":"R"}]}""",
        )
        assertEquals(listOf("b"), c.subagents.map { it.id })
        assertEquals(listOf("R"), c.backgroundWork.map { it.label })
    }

    @Test fun encodesActiveWithinMs() {
        val text = ClientMessage.OverviewSubscribe(OverviewFilters(activeWithinMs = 43_200_000L)).encode()
        assertTrue(text, text.contains(""""filters":{"activeWithinMs":43200000}"""))
    }

    @Test fun roundTripsActiveWithinMsFromAFrame() {
        val obj = kotlinx.serialization.json.Json.parseToJsonElement("""{"type":"overview-subscribe","filters":{"activeWithinMs":43200000}}""") as kotlinx.serialization.json.JsonObject
        val m = ClientMessage.decode(obj).getOrThrow() as ClientMessage.OverviewSubscribe
        assertEquals(43_200_000L, m.filters?.activeWithinMs)
    }

    @Test fun refusesActiveWithinMsWithStatuses() {
        val failed = runCatching { OverviewFilters(statuses = listOf("running"), activeWithinMs = 1L).toJsonObject() }
        assertTrue(failed.exceptionOrNull() is IllegalArgumentException)
    }
}
