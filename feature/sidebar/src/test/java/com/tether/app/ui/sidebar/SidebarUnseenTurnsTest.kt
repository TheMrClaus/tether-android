package com.tether.app.ui.sidebar

import com.tether.app.protocol.helpers.SidebarRowModel
import com.tether.app.protocol.model.HistoryDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** v194 (lib/handover-unread.ts historyRowFlags, lib/sidebar-row-model.ts): the server's count, else the digest's. */
class SidebarUnseenTurnsTest {
    private val F = SidebarFixtures

    private fun row(unseen: Int?, digest: HistoryDigest? = null, serverSeen: Long? = F.NOW - 60_000L, local: Long? = null) =
        SidebarModel.sidebarSessions(
            emptyList(),
            mapOf(F.APP to listOf(F.history("h", "n", cwd = F.APP, ago = 0, digest = digest).copy(unseenTurns = unseen, lastSeenAt = serverSeen))),
            listOf(F.APP), local?.let { mapOf("h" to it) } ?: emptyMap(), emptyMap(),
            com.tether.app.ui.prefs.SidebarSort.Created, null, null, F.collator,
        ).single()

    private fun badge(e: SidebarEntry) = SidebarRowModel.rowBadge(
        unread = e.unread,
        digest = e.js["digest"]?.let { SidebarRowModel.RowDigestFacts(e.history?.digest?.newTurns) },
        unseenTurns = e.unseenTurns,
    )

    @Test fun aCountWithNoDigestShows() {
        assertEquals(SidebarRowModel.RowBadge.Turns(4), badge(row(unseen = 4)))
    }

    @Test fun theServersCountWinsOverTheDigestAndTheDigestIsTheFallback() {
        assertEquals(SidebarRowModel.RowBadge.Turns(4), badge(row(unseen = 4, digest = HistoryDigest(2, "s"))))
        assertEquals(SidebarRowModel.RowBadge.Turns(2), badge(row(unseen = null, digest = HistoryDigest(2, "s"))))
    }

    @Test fun aLocalMarkNewerThanTheServersHidesTheCount() {
        assertEquals(4, row(unseen = 4, local = F.NOW - 90_000L).unseenTurns)
        assertNull(row(unseen = 4, local = F.NOW - 30_000L).unseenTurns)
    }
}
