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

    /** One history row linked to a live session: what the open and the handed-over rows drop. */
    private fun linked(activeId: String? = null, handedOffTo: String? = null) = SidebarModel.rowFlags(
        F.history("h", "n", ago = 0).copy(unseenTurns = 4, lastSeenAt = F.NOW - 60_000L),
        F.live("l", "n", ago = 0, historyId = "h", handedOffTo = handedOffTo),
        emptyMap(), activeId, null, null,
    ).unseenTurns

    @Test fun theOpenRowCarriesNoCount() {
        assertEquals(4, linked())
        assertNull(linked(activeId = "l"))
    }

    @Test fun aHandedOverRowCarriesNoCount() {
        assertNull(linked(handedOffTo = "next"))
    }

    /**
     * The count alone (no digest, not unread: the Codex / Pi shape) on a lone row and on a delegate of a folded chain
     * member (a handed-over member itself never counts).
     */
    private fun countOnly(unreadOnly: Boolean = false): SidebarState {
        fun seen(id: String, name: String, unseen: Int) =
            F.history(id, name, cwd = F.APP, ago = 30, seenAgo = 1).copy(unseenTurns = unseen)
        val sessions = listOf(
            F.live("c0", "Earlier", ago = 40, handedOffTo = "c1"),
            F.live("c1", "Head", ago = 5, handedOffFrom = "c0"),
            F.live("d", "Delegate", ago = 30, parent = "c0", historyId = "h-d"),
            F.live("p", "Plain", ago = 30, historyId = "h-p"),
            F.live("q", "Quiet", ago = 30),
        )
        val histories = mapOf(F.APP to listOf(seen("h-d", "Delegate", 1), seen("h-p", "Plain", 2)))
        return F.state(sessions, current = F.APP, histories = histories, unreadOnly = unreadOnly)
    }

    /** The Older band (7 days) never takes a row that still has a count, with no digest and no unread flag. */
    @Test fun aCountAloneKeepsAWeekOldRowOutOfOlder() {
        val tenDays = 10L * 24 * 60
        val rows = listOf(
            F.history("h-new", "New", ago = 30, seenAgo = 1),
            F.history("h-old", "Old", ago = tenDays, seenAgo = 1),
            F.history("h-count", "Counted", ago = tenDays, seenAgo = 1).copy(unseenTurns = 2),
        )
        val block = SidebarViewModel.view(F.state(emptyList(), current = F.APP, histories = mapOf(F.APP to rows))).blocks.single { it.workspace == F.APP }
        assertEquals(listOf("history:h-count", "history:h-new"), block.rows.map { it.key }.sorted())
        assertEquals(1, block.olderCount)
    }

    @Test fun aCountAloneFeedsTheUnreadChipTheFilterAndTheOlderChainFact() {
        assertEquals(listOf(false, false), countOnly().sidebarSessions.filter { it.unseenTurns != null }.map { it.unread })
        val view = SidebarViewModel.view(countOnly())
        assertEquals("2", view.unreadCountText)
        assertEquals("1 new", view.blocks.single().chainSummaries.getValue("live:c1").suffixText)
        val filtered = SidebarViewModel.view(countOnly(unreadOnly = true)).blocks.flatMap { it.rows }.map { it.key }
        assertEquals(setOf("history:h-d", "history:h-p"), filtered.toSet())
    }
}
