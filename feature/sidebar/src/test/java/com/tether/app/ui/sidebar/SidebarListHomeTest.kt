package com.tether.app.ui.sidebar

import com.tether.app.client.SearchResults
import com.tether.app.protocol.SearchHit
import com.tether.app.protocol.model.AgentSession
import com.tether.app.ui.prefs.SidebarSort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** W126: a session with `listCwd` shows in that folder's block, once; its real folder stays `cwd`. */
@RunWith(RobolectricTestRunner::class)
class SidebarListHomeTest {
    private val F = SidebarFixtures
    private val outside = "/elsewhere/ideas"
    private val kept = listOf(F.APP, F.DOCS)

    private val listed = F.live("s", "From a card", cwd = outside, ago = 1, historyId = "h").copy(listCwd = F.APP)

    private fun rows(sessions: List<AgentSession>, workspaces: List<String> = kept) = SidebarModel.sidebarSessions(
        visible = sessions,
        historiesByCwd = emptyMap(),
        workspaces = workspaces,
        lastSeen = emptyMap(),
        sessionOrders = emptyMap(),
        sort = SidebarSort.Created,
        activeId = null,
        openingHistoryId = null,
        collator = F.collator,
    )

    @Test fun theRowSitsInItsListHomeAndNamesItsRealFolder() {
        val entry = rows(listOf(listed)).single()
        assertEquals(F.APP, entry.workspace)
        assertEquals("~/ideas", SidebarModel.rowLocation(entry, F.APP, "/elsewhere"))
        assertEquals(1, SidebarModel.projectActivity(listOf(listed.copy(status = "waiting")), kept, F.NOW)[F.APP]?.waiting)
        assertNull(SidebarModel.projectActivity(listOf(listed), kept, F.NOW)[F.DOCS])
    }

    @Test fun aContentHitOfAListedSessionLandsOnItsRowOnce() {
        val hit = SearchHit(historyId = "h", provider = "claude", name = "From a card", cwd = outside, updatedAt = F.NOW, createdAt = F.NOW, snippet = "needle", matchCount = 1)
        val out = SidebarModel.filteredSessions(
            rows(listOf(listed)), "needle", null, SearchResults("needle", listOf(hit)), kept, F.DOCS, SidebarSort.Created, F.collator, listOf(listed),
        )
        assertEquals(listOf("live:s"), out.map { it.key })
        assertEquals("needle", out.single().snippet)
    }

    @Test fun aSessionOutsideEveryFolderIsShownAndCountedUnderOtherFolders() {
        val away = F.live("o", "Elsewhere", cwd = outside, status = "waiting", ago = 1)
        val state = F.state(listOf(away), pinned = listOf(F.DOCS))
        val block = SidebarViewModel.view(state).blocks.last()
        assertEquals("Other folders", block.name)
        assertNull(block.path)
        assertEquals(1, block.openCount)
        assertEquals(1, block.activity?.waiting)
        assertEquals(listOf("live:o"), block.rows.map { it.key })
        assertEquals(outside, SidebarModel.rowLocation(block.rows.single(), block.workspace, state.workspaceRoot))
    }
}
