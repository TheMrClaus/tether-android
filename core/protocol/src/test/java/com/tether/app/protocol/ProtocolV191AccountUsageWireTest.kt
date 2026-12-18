package com.tether.app.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AND-USG (v191, GH #346): the server's `account-usage` frame (tether lib/protocol-schema-w5.ts, its last
 * server arm). The golden is the schema test's own smoke sample (tests/protocol-schema-w5.test.mjs).
 */
class ProtocolV191AccountUsageWireTest {
    @Test
    fun theFrameDecodes() {
        val m = ServerMessage.parse(ServerFixtures.ACCOUNT_USAGE) as ServerMessage.AccountUsage
        assertEquals("claude", m.provider)
        assertEquals("default", m.id)
        assertEquals("1-ab", m.readingId)
        assertEquals(1.0, m.at, 0.0)
        assertEquals("http", m.source)
        assertTrue(m.rateLimited)
        assertEquals(9.0, m.cooldownUntil!!, 0.0)
        assertEquals("""{"fiveHour":{"usedPercent":1,"windowMinutes":300}}""", m.windows.toString())
    }

    @Test
    fun nullWindowsAndUnknownFieldsAreTolerated() {
        val m = ServerMessage.parse(
            """{"type":"account-usage","provider":"codex","id":"default","readingId":"r","at":5,"source":"probe","rateLimited":false,"windows":null,"later":{"a":1}}""",
        ) as ServerMessage.AccountUsage
        assertNull(m.windows)
        assertNull(m.cooldownUntil)
    }

    @Test
    fun aFrameWithoutItsIdentityIsUnknown() {
        val m = ServerMessage.parse("""{"type":"account-usage","provider":"claude","id":"default","at":5,"windows":null}""")
        assertTrue(m is ServerMessage.Unknown)
    }
}
