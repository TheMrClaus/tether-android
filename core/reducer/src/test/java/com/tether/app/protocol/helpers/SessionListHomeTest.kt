package com.tether.app.protocol.helpers

import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.model.HistorySession
import org.junit.Assert.assertEquals
import org.junit.Test

/** W126: ported from tether tests/session-list-home-client.test.mjs. */
class SessionListHomeTest {
    private val main = "/proj/main"
    private val other = "/proj/other"
    private val outside = "/elsewhere/ideas"
    private val kept = listOf(main, other)

    private fun row(id: String, cwd: String, listCwd: String? = null, historyId: String? = null, nativeId: String? = null, updatedAt: Long = 1, archived: Boolean = false) =
        AgentSession(
            id = id, provider = "claude", name = id, cwd = cwd, status = "ready", startedAt = 1, updatedAt = updatedAt,
            listCwd = listCwd, historyId = historyId, nativeSessionId = nativeId, runtimeArchived = archived,
        )

    private fun history(id: String, cwd: String) = HistorySession(historyId = id, provider = "claude", name = id, cwd = cwd, updatedAt = 1)

    private fun shape(blocks: List<SessionListHome.Block>) =
        blocks.map { block -> Triple(block.workspace, block.live.map { it.id }, block.histories.map { it.historyId }) }

    private fun block(workspace: String, live: List<String> = emptyList(), histories: List<String> = emptyList()) = Triple(workspace, live, histories)

    @Test fun aListedSessionIsPlacedInItsListHomeOnly() {
        for (cwd in listOf(outside, other)) {
            val session = row("s", cwd, listCwd = main, historyId = "h")
            val histories = if (cwd == other) mapOf(other to listOf(history("h", cwd))) else emptyMap()
            val blocks = SessionListHome.placeSidebarRows(kept, listOf(session), listOf(session), histories)
            assertEquals(listOf(block(main, listOf("s"), if (cwd == other) listOf("h") else emptyList()), block(other)), shape(blocks))
            assertEquals(main, SessionListHome.homes(listOf(session)).byHistoryId["h"])
        }
    }

    @Test fun itsHistoryFollowsItWhenItsRowIsHiddenAndStaysWhenTheHomeHasNoBlock() {
        val session = row("s", other, listCwd = main, historyId = "h")
        val histories = mapOf(other to listOf(history("h", other)))
        assertEquals(listOf(block(main, histories = listOf("h")), block(other)), shape(SessionListHome.placeSidebarRows(kept, emptyList(), listOf(session), histories)))
        assertEquals(listOf(block(other, histories = listOf("h"))), shape(SessionListHome.placeSidebarRows(listOf(other), emptyList(), listOf(session), histories)))
    }

    @Test fun twoRecordsOfOneChatListTogetherInTheHomeOfTheLatest() {
        val old = row("old", other, listCwd = main, nativeId = "n")
        val resumed = row("new", other, nativeId = "n", updatedAt = 2)
        val both = listOf(old, resumed)
        assertEquals(listOf(block(main), block(other, listOf("old", "new"))), shape(SessionListHome.placeSidebarRows(kept, both, both, emptyMap())))
    }

    @Test fun withoutListCwdEveryRowStaysByItsOwnFolder() {
        val a = row("a", "$main/sub", historyId = "h", nativeId = "n")
        val b = row("b", other, historyId = "h", nativeId = "n", updatedAt = 2)
        val histories = mapOf(main to listOf(history("h", "$main/sub")), other to listOf(history("h", other)))
        assertEquals(
            listOf(block(main, listOf("a"), listOf("h")), block(other, listOf("b"), listOf("h"))),
            shape(SessionListHome.placeSidebarRows(kept, listOf(a, b), listOf(a, b), histories)),
        )
    }

    @Test fun sessionsOutsideEveryWorkspaceMakeOneOtherBlockAndLeaveItWhenTheirFolderIsListed() {
        val other = SessionListHome.OTHER_WORKSPACE
        val inside = row("in", main)
        val away = row("out", outside, historyId = "h")
        val all = listOf(inside, away)
        val histories = mapOf(outside to listOf(history("h", outside)))
        assertEquals(listOf(block(main, listOf("in")), block(this.other)), shape(SessionListHome.placeSidebarRows(kept, listOf(inside), listOf(inside), emptyMap())))
        assertEquals(
            listOf(block(main, listOf("in")), block(this.other), block(other, listOf("out"), listOf("h"))),
            shape(SessionListHome.placeSidebarRows(kept, all, all, histories)),
        )
        assertEquals(
            listOf(block(main, listOf("in")), block(this.other), block(outside, listOf("out"), listOf("h"))),
            shape(SessionListHome.placeSidebarRows(kept + outside, all, all, histories)),
        )
    }

    @Test fun hiddenOrArchivedSessionsOutsideMakeNoOtherBlock() {
        val ended = row("ended", outside)
        val archived = row("archived", outside, archived = true)
        assertEquals(listOf(block(main), block(other)), shape(SessionListHome.placeSidebarRows(kept, listOf(archived), listOf(ended, archived), emptyMap())))
    }
}
