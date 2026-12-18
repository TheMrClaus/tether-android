package com.tether.app.client

import com.tether.app.protocol.ServerMessage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * AND-USG (GH #346): the server's `account-usage` frames (v191) and the Accounts page's merge, as the web's
 * use-tether.ts (held per `provider:id`, a later stamp wins) and lib/account-usage-view.ts `mergeAccountUsageFrame`.
 */
class AccountUsageFramesTest {
    private val h = ConnectionHarness()

    @After
    fun tearDown() = h.close()

    private fun frameJson(provider: String, id: String, readingId: String, at: Long, fiveHour: Int) =
        """{"type":"account-usage","provider":"$provider","id":"$id","readingId":"$readingId","at":$at,"source":"session","rateLimited":true,""" +
            """"windows":{"fiveHour":{"usedPercent":$fiveHour,"windowMinutes":300,"resetsAt":9000000}}}"""

    private fun frame(provider: String, id: String, readingId: String, at: Long, fiveHour: Int) =
        ServerMessage.parse(frameJson(provider, id, readingId, at, fiveHour)) as ServerMessage.AccountUsage

    private val accounts = UsageJson.accounts(
        FixedRouteHttp.parseObject(
            """{"generatedAt":5000,
               "claude":[{"id":"default","label":"Host default","isDefault":true,"managed":false,"readingId":"r1","at":1000,"source":"http","rateLimited":false,
                          "windows":{"fiveHour":{"usedPercent":42,"windowMinutes":300}},"throttledByGuard":true},
                         {"id":"work","label":"Work","isDefault":false,"managed":true,"readingId":"w1","at":1000,"windows":{"fiveHour":{"usedPercent":10,"windowMinutes":300}}}],
               "codex":[{"id":"default","label":"Codex","isDefault":true,"managed":false,"at":1000,"windows":{"weekly":{"usedPercent":12,"windowMinutes":10080}}},
                        {"id":"prof-1","label":"Profile","isDefault":false,"managed":false,"at":1000,"windows":{"weekly":{"usedPercent":20,"windowMinutes":10080}}}]}""",
        )!!,
    )!!

    @Test
    fun theFetchedEntryCarriesItsReadingId() {
        assertEquals("r1", accounts.claude[0].readingId)
        assertNull(accounts.codex[0].readingId)
    }

    /** Bar (2): a newer reading moves the row; an older one does not; the entry's own metadata stays. */
    @Test
    fun aNewerFrameMovesTheRowAndAnOlderOneDoesNot() {
        val entry = accounts.claude[0]
        val moved = AccountUsageFrames.merge(entry, frame("claude", "default", "r2", 2000, 61), NOW)
        assertEquals(61.0, moved.windows!!.fiveHour!!.usedPercent!!, 0.0)
        assertEquals(2000.0, moved.at!!, 0.0)
        assertEquals("r2", moved.readingId)
        assertEquals("session", moved.source)
        assertEquals(true, moved.rateLimited)
        assertEquals("Host default", moved.label)
        assertEquals("the throttle state is the entry's", true, moved.throttledByGuard)
        assertSame("an older reading changes nothing", entry, AccountUsageFrames.merge(entry, frame("claude", "default", "r0", 500, 5), NOW))
        assertSame("the same reading changes nothing", entry, AccountUsageFrames.merge(entry, frame("claude", "default", "r1", 1000, 5), NOW))
        val sameStamp = AccountUsageFrames.merge(entry, frame("claude", "default", "r1b", 1000, 70), NOW)
        assertEquals("the same stamp with another reading id moves it", 70.0, sameStamp.windows!!.fiveHour!!.usedPercent!!, 0.0)
        val reset = AccountUsageFrames.merge(entry, NOW_FRAME_NULL, NOW)
        assertNull("null windows: every window has reset", reset.windows)
    }

    private val NOW = 5000.0
    private val NOW_FRAME_NULL get() = ServerMessage.parse(
        """{"type":"account-usage","provider":"claude","id":"default","readingId":"r3","at":3000,"source":"http","rateLimited":false,"windows":null}""",
    ) as ServerMessage.AccountUsage

    /** ta-mys3 (lib/account-usage-view.ts:33-45, :69-76): a window whose resetsAt has passed is not kept, even without a frame. */
    @Test
    fun anExpiredWindowIsDroppedAtMergeAndAllExpiredIsNull() {
        val payload = UsageJson.accounts(
            FixedRouteHttp.parseObject(
                """{"generatedAt":5000,"claude":[{"id":"default","label":"H","isDefault":true,"managed":false,"at":1000,
                   "windows":{"fiveHour":{"usedPercent":42,"windowMinutes":300,"resetsAt":4000},"weekly":{"usedPercent":7,"windowMinutes":10080,"resetsAt":9000}}},
                   {"id":"b","label":"B","isDefault":false,"managed":true,"at":1000,"windows":{"fiveHour":{"usedPercent":1,"windowMinutes":300,"resetsAt":5000}}}],"codex":[]}""",
            )!!,
        )!!
        val merged = AccountUsageFrames.merge(payload, emptyMap(), 5000.0)
        assertNull("resetsAt <= now is expired", merged.claude[0].windows!!.fiveHour)
        assertEquals(7.0, merged.claude[0].windows!!.weekly!!.usedPercent!!, 0.0)
        assertNull("none left: null windows", merged.claude[1].windows)
    }

    /** ta-mys3: the frame's fractional `at` is kept (an older-looking same reading is not mistaken for newer) and cooldownUntil rides into the row. */
    @Test
    fun aFractionalStampIsKeptAndTheCooldownIsCarried() {
        val f = ServerMessage.parse(
            """{"type":"account-usage","provider":"claude","id":"default","readingId":"r1","at":1000.6,"rateLimited":true,"cooldownUntil":8000.5,
               "windows":{"fiveHour":{"usedPercent":50,"windowMinutes":300,"resetsAt":9000000}}}""",
        ) as ServerMessage.AccountUsage
        assertEquals(1000.6, f.at, 0.0)
        val moved = AccountUsageFrames.merge(accounts.claude[0], f, NOW)
        assertEquals(1000.6, moved.at!!, 0.0)
        assertEquals(8000.5, moved.cooldownUntil!!, 0.0)
        assertEquals(50.0, moved.windows!!.fiveHour!!.usedPercent!!, 0.0)
    }

    /** usage-accounts-dialog.tsx `mergeAccountUsageFrames`: each row by its own key; a Codex profile has no frame. */
    @Test
    fun thePayloadMergesEachRowByItsKey() {
        val frames = listOf(
            frame("claude", "work", "w2", 2000, 55),
            frame("codex", "default", "c2", 2000, 30),
            frame("codex", "prof-1", "p2", 2000, 99),
        ).fold(emptyMap<String, ServerMessage.AccountUsage>(), AccountUsageFrames::hold)
        val merged = AccountUsageFrames.merge(accounts, frames, NOW)
        assertEquals(42.0, merged.claude[0].windows!!.fiveHour!!.usedPercent!!, 0.0)
        assertEquals(55.0, merged.claude[1].windows!!.fiveHour!!.usedPercent!!, 0.0)
        assertEquals(30.0, merged.codex[0].windows!!.fiveHour!!.usedPercent!!, 0.0)
        assertSame(accounts.codex[1], merged.codex[1])
        assertEquals(accounts.generatedAt, merged.generatedAt, 0.0)
    }

    /** use-tether.ts: the client holds the newest frame per account; an older stamp never replaces it. */
    @Test
    fun theClientHoldsTheNewestFramePerAccount() {
        val client = h.newClient()
        h.enqueueConnect()
        client.start()
        val ws = h.nextSocket()
        h.handshake(ws)
        ws.send(frameJson("claude", "default", "r2", 2000, 61))
        h.await(client.accountUsageFrames) { it.isNotEmpty() }
        ws.send(frameJson("claude", "default", "r0", 500, 5))
        // Frames are handled in order: once this one is held, the older one above was seen.
        ws.send(frameJson("codex", "default", "c1", 100, 7))
        val held = h.await(client.accountUsageFrames) { it.size == 2 }
        assertEquals("r2", held[AccountUsageFrames.key("claude", "default")]!!.readingId)
        assertEquals("c1", held[AccountUsageFrames.key("codex", "default")]!!.readingId)
    }
}
