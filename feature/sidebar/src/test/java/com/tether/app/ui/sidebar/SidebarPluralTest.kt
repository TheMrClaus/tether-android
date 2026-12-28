package com.tether.app.ui.sidebar

import com.tether.app.protocol.ArchiveStaleRetention
import com.tether.app.protocol.ArchiveStaleSkipped
import com.tether.app.protocol.ServerMessage
import com.tether.app.ui.search.GlobalSearchCopy
import org.junit.Assert.assertEquals
import org.junit.Test

/** The English of the sidebar's counted and merged sentences at n = 0, 1, 2, 1500. */
class SidebarPluralTest {
    private fun pin(vararg expected: String, words: (Int) -> String) =
        assertEquals(expected.toList(), listOf(0, 1, 2, 1500).map(words))

    private fun result(mode: String = "preview", remaining: Int = 0, skipped: ArchiveStaleSkipped = ArchiveStaleSkipped(), pruned: Int = 0) =
        ServerMessage.ArchiveStaleResult(mode, 14, 0, 0, 0, remaining, skipped, ArchiveStaleRetention(cap = 100, willBePruned = pruned))

    @Test
    fun counts() {
        pin("0 models", "1 model", "2 models", "1500 models") { SidebarWords.models(it) }
        pin("0 matches", "1 match", "2 matches", "1500 matches") { SidebarWords.matches(it) }
        pin("0 sessions", "1 session", "2 sessions", "1500 sessions") { SidebarWords.sessions(it) }
        pin("0 delegates", "1 delegate", "2 delegates", "1500 delegates") { SidebarWords.delegates(it) }
        pin("0 background CLI runs", "1 background CLI run", "2 background CLI runs", "1500 background CLI runs") { SidebarWords.hiddenRuns(it) }
        pin("Workspaces, 0 open", "Workspaces, 1 open", "Workspaces, 2 open", "Workspaces, 1500 open") { SidebarWords.workspacesOpen(it) }
        pin("0 conversations", "1 conversation", "2 conversations", "1500 conversations") { GlobalSearchCopy.conversations(it) }
    }

    @Test
    fun turnsSinceYouLeft() {
        pin("0 new turns since you left", "1 new turn since you left", "2 new turns since you left", "1500 new turns since you left") {
            SidebarWords.turnsSinceLeft(it)
        }
        pin(", 0 new turns since you left", ", 1 new turn since you left", ", 2 new turns since you left", ", 1500 new turns since you left") {
            SidebarWords.alsoTurnsSinceLeft(it)
        }
        assertEquals("99+ new turns since you left", SidebarWords.turnsSinceLeft(1500, "99+"))
    }

    @Test
    fun activityAndSwitchState() {
        assertEquals(null, SidebarWords.activity(0, 0, false))
        assertEquals(null, SidebarWords.activity(0, 0, true))
        for (n in listOf(1, 2, 1500)) {
            val was = if (n == 1) "was" else "were"
            assertEquals(", $n waiting", SidebarWords.activity(n, 0, false))
            assertEquals(", $n active", SidebarWords.activity(0, n, false))
            assertEquals(", $n $was waiting", SidebarWords.activity(n, 0, true))
            assertEquals(", $n $was active", SidebarWords.activity(0, n, true))
        }
        assertEquals("On. x", SidebarWords.switchState(true, "x"))
        assertEquals("Off. ", SidebarWords.switchState(false, ""))
    }

    @Test
    fun archiveStale() {
        pin("0 days", "1 days", "2 days", "1500 days") { ArchiveStaleCopy.dayLabel(it) }
        pin("Archived 0 sessions.", "Archived 1 session.", "Archived 2 sessions.", "Archived 1500 sessions.") { ArchiveStaleCopy.done(it, 0) }
        pin(
            "Archived 0 sessions · 3 failed — see the server log.",
            "Archived 1 session · 3 failed — see the server log.",
            "Archived 2 sessions · 3 failed — see the server log.",
            "Archived 1500 sessions · 3 failed — see the server log.",
        ) { ArchiveStaleCopy.done(it, 3) }
        pin("Archiving… 0 done", "Archiving… 1 done", "Archiving… 2 done", "Archiving… 1500 done") { ArchiveStaleCopy.running(it, null) }
        pin("Archiving… 0 done · 7 left", "Archiving… 1 done · 7 left", "Archiving… 2 done · 7 left", "Archiving… 1500 done · 7 left") {
            ArchiveStaleCopy.running(it, result(mode = "run", remaining = 7))
        }
        pin(
            "0 sessions idle for more than 14 days will be archived.",
            "1 session idle for more than 14 days will be archived.",
            "2 sessions idle for more than 14 days will be archived.",
            "1500 sessions idle for more than 14 days will be archived.",
        ) { ArchiveStaleCopy.preview(it, 14) }
    }

    @Test
    fun skippedAndRetention() {
        assertEquals(null, ArchiveStaleCopy.skipped(result(), 14))
        for (n in listOf(1, 2, 1500)) {
            assertEquals(
                "Skipped: $n pinned · $n turn in progress · $n waiting on you · $n background work running · $n open now.",
                ArchiveStaleCopy.skipped(result(skipped = ArchiveStaleSkipped(n, n, n, n, n)), 14),
            )
        }
        assertEquals(null, ArchiveStaleCopy.retention(result()))
        for (n in listOf(1, 2, 1500)) {
            assertEquals(
                "Tether keeps only the newest 100 archived sessions. About $n of the oldest will be removed from Tether " +
                    "(history and journal). Their conversations stay resumable from the CLI's own history.",
                ArchiveStaleCopy.retention(result(pruned = n)),
            )
        }
    }
}
