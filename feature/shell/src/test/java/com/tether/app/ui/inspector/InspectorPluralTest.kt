package com.tether.app.ui.inspector

import com.tether.app.client.GitSection
import org.junit.Assert.assertEquals
import org.junit.Test

/** The English counted texts of the inspector at n = 0, 1, 2 and 1500. */
class InspectorPluralTest {
    private fun servers(n: Int, status: String) = List(n) { McpServerView("s$it", status, null) }

    private fun each(expected: List<String>, text: (Int) -> String) = assertEquals(expected, listOf(0, 1, 2, 1500).map(text))

    @Test
    fun mcpCounts() {
        each(listOf("0/0 ready", "1 issue", "2 issues", "1500 issues")) { mcpCountText(servers(it, "failed")) }
        each(listOf("0/0 ready", "1/1 ready", "2/2 ready", "1500/1500 ready")) { mcpCountText(servers(it, "ready")) }
        each(listOf("0 servers", "1 server", "2 servers", "1500 servers")) { mcpServerCountText(it) }
        each(listOf("0 loaded", "1 loaded", "2 loaded", "1500 loaded")) { mcpLoadedCountText(it) }
    }

    @Test
    fun gitCounts() {
        each(listOf("0 hunks", "1 hunk", "2 hunks", "1500 hunks")) { gitHunkCount(it) }
        each(listOf("Commit 0 files", "Commit 1 file", "Commit 2 files", "Commit 1500 files")) { gitCommitLabel(it) }
        each(listOf(0, 1, 2, 1500).map { "This file's diff is large. Showing the first $it hunks." }) { gitLargeDiffNote(it) }
        each(listOf("0 to push", "1 to push", "2 to push", "1500 to push")) { gitToPush(it) }
        each(listOf("0 to pull", "1 to pull", "2 to pull", "1500 to pull")) { gitToPull(it) }
    }

    @Test
    fun gitMergedSentences() {
        assertEquals("Session worktree · api", gitHeadPlace(true, "api"))
        assertEquals("Session folder · api", gitHeadPlace(false, "api"))
        assertEquals("api · session worktree", gitSheetPlace(true, "api"))
        assertEquals("api · session folder", gitSheetPlace(false, "api"))
        assertEquals("Fetching… 0:05", gitRemoteRunning("fetch", "0:05"))
        assertEquals("Pulling… 0:05", gitRemoteRunning("pull", "0:05"))
        assertEquals("Pushing… 0:05", gitRemoteRunning("push", "0:05"))
        assertEquals("Modified, a.kt, staged", gitRowDescription("Modified", "a.kt", true))
        assertEquals("Modified, a.kt, not staged", gitRowDescription("Modified", "a.kt", false))
        assertEquals("Mark resolved: stage a.kt", gitRowActionDescription(GitSection.Conflicted, "a.kt"))
        assertEquals("Unstage a.kt", gitRowActionDescription(GitSection.Staged, "a.kt"))
        assertEquals("Stage a.kt", gitRowActionDescription(GitSection.Unstaged, "a.kt"))
        assertEquals("Stage a.kt", gitRowActionDescription(GitSection.Untracked, "a.kt"))
        assertEquals("Unstage hunk 2 of a.kt", gitHunkActionLabel(true, 2, "a.kt"))
        assertEquals("Stage hunk 2 of a.kt", gitHunkActionLabel(false, 2, "a.kt"))
        assertEquals("From main, then switch to it", gitCreateFrom("main", null))
        assertEquals("From main (3f2a9c1), then switch to it", gitCreateFrom("main", "3f2a9c1"))
    }

    @Test
    fun panelCounts() {
        each(listOf("0 files", "1 file", "2 files", "1500 files")) { committedFileCount(it) }
        each(listOf("Show 0 more", "Show 1 more", "Show 2 more", "Show 1500 more")) { showMoreRuns(it) }
    }

    private fun counted(one: String, other: String = one, text: (Int) -> String) =
        each(listOf(other, one, other, other).zip(listOf(0, 1, 2, 1500)) { form, n -> form.replace("#", "$n") }, text)

    @Test
    fun modelCounts() {
        counted("# model", "# models") { inspectorModelCount(it) }
        counted("# file", "# files") { inspectorFileCount(it) }
        counted("# failed") { inspectorFailed(it) }
        counted("# needs sign-in", "# need sign-in") { inspectorNeedSignIn(it) }
        counted("# total") { inspectorTotal(it) }
        counted("# running") { inspectorRunning(it) }
        counted("# stopped") { inspectorStopped(it) }
        counted("# declared") { inspectorDeclared(it) }
        counted("# available") { inspectorAvailable(it.toDouble()) }
        counted(", +# more") { inspectorMoreNames(it) }
        counted("# protocol capability: ", "# protocol capabilities: ") { protocolCapabilities(it) }
        counted("# commands · 3 tools") { inventoryCounts(it, 3) }
        counted("3 commands · # tools") { inventoryCounts(3, it) }
        assertEquals("At the limit now · use a reset from Usage", resetGrantsNote(true))
        assertEquals("Not at a limit · use a reset from Usage", resetGrantsNote(false))
    }
}
