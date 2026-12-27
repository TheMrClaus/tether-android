package com.tether.app.client

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The `antigravity` array of GET /api/usage/accounts (tether stats-accounts.ts `readAntigravityAccount`). */
class UsageAntigravityParseTest {
    private fun read(extra: String): AccountsUsage =
        UsageJson.accounts(FixedRouteHttp.parseObject("""{"ok":true,"generatedAt":1000,"claude":[],"codex":[]$extra}""")!!)!!

    @Test fun aLiveRowKeepsItsGroupsPlanAndCredits() {
        val row = read(
            ""","antigravity":[{"id":"default","label":"Antigravity","isDefault":true,"windows":null,"source":"live","at":900,
                "planName":"Pro","credits":12,"retryAfter":2000,
                "groups":[{"id":"g1","name":"Gemini","windows":{"fiveHour":{"usedPercent":40,"windowMinutes":300,"resetsAt":5000},
                                                              "weekly":{"usedPercent":7,"windowMinutes":10080}}}]}]""",
        ).antigravity.single()
        assertEquals("default", row.id)
        assertEquals("live", row.source)
        assertEquals("Pro", row.planName)
        assertEquals(12.0, row.credits!!, 0.0)
        assertEquals(2000.0, row.retryAfter!!, 0.0)
        assertEquals(900.0, row.at, 0.0)
        val group = row.groups.single()
        assertEquals("Gemini", group.name)
        assertEquals(40.0, group.windows.fiveHour!!.usedPercent!!, 0.0)
        assertEquals(7.0, group.windows.weekly!!.usedPercent!!, 0.0)
    }

    @Test fun noKeyMeansNoRows() {
        assertTrue(read("").antigravity.isEmpty())
        assertTrue(read(""","antigravity":{"source":"live"}""").antigravity.isEmpty())
    }

    @Test fun aMalformedEntryOrGroupIsDroppedAndTheRestStays() {
        val rows = read(
            ""","antigravity":[7,{"label":"no id","source":"live"},{"id":"no-source"},
                {"id":"default","source":"unavailable","reason":"agy_version","at":"x","credits":"3",
                 "groups":[5,{"id":"nameless"},{"id":"g","name":"Kept","windows":"bad"}]}]""",
        ).antigravity
        val row = rows.single()
        assertEquals("Antigravity", row.label)
        assertEquals("agy_version", row.reason)
        assertEquals(0.0, row.at, 0.0)
        assertNull(row.credits)
        assertNull(row.planName)
        assertEquals("Kept", row.groups.single().name)
        assertNull(row.groups.single().windows.fiveHour)
    }
}
