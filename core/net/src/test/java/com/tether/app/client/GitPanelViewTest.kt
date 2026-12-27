package com.tether.app.client

import com.tether.app.protocol.ServerMessage
import com.tether.app.protocol.model.GitCommitInfo
import com.tether.app.protocol.model.GitFileModes
import com.tether.app.protocol.model.GitFetched
import com.tether.app.protocol.model.GitPanelFile
import com.tether.app.protocol.model.GitPanelStatus
import com.tether.app.protocol.model.GitPulled
import com.tether.app.protocol.model.GitPushed
import com.tether.app.protocol.model.GitSwitched
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v177: the panel's pure rules (a twin of the web's lib/git-panel-view.ts): the gate, the sections, the words and every sentence. */
class GitPanelViewTest {
    private fun file(x: String, y: String, path: String = "a.ts", conflicted: Boolean = false, orig: String? = null) = GitPanelFile(path, orig, x, y, conflicted)
    private fun result(action: String = "x", block: (ServerMessage.GitResult) -> ServerMessage.GitResult = { it }) = block(ServerMessage.GitResult("s", "r", ok = true))

    @Test fun theCapabilityGateOpensAt177AndNeverLooksAtTheSession() {
        assertFalse(gitPanelSupported(null))
        assertFalse(gitPanelSupported(176))
        assertTrue(gitPanelSupported(177))
        assertTrue(gitPanelSupported(190))
        // The gate takes the protocol alone: there is no read-only input to it (a view-only session gets the same answer).
        assertEquals(177, GIT_PANEL_MIN_PROTOCOL)
    }

    @Test fun sectionsSplitAndAFileWithBothSidesIsInBoth() {
        val s = gitSections(listOf(file("M", "M", "mm"), file("?", "?", "new"), file("U", "U", "c", conflicted = true), file(" ", "M", "wt"), file("A", " ", "idx")))
        assertEquals(listOf("mm", "idx"), s.getValue(GitSection.Staged).map { it.path })
        assertEquals(listOf("mm", "wt"), s.getValue(GitSection.Unstaged).map { it.path })
        assertEquals(listOf("new"), s.getValue(GitSection.Untracked).map { it.path })
        assertEquals(listOf("c"), s.getValue(GitSection.Conflicted).map { it.path })
    }

    @Test fun rowWordsAreWordsPerSide() {
        assertEquals("Renamed", gitRowWord(GitSection.Staged, file("R", " ")))
        assertEquals("Modified", gitRowWord(GitSection.Unstaged, file(" ", "M")))
        assertEquals("New", gitRowWord(GitSection.Untracked, file("?", "?")))
        assertEquals("Conflicted", gitRowWord(GitSection.Conflicted, file("U", "U", conflicted = true)))
        assertEquals("Changed", gitRowWord(GitSection.Staged, file("X", " ")))
    }

    @Test fun wholeFileReasonsAndModes() {
        assertEquals("Binary file, staged as a whole. No text diff.", gitWholeFileText("binary", null))
        assertEquals("File mode changed (100644 → 100755), staged as a whole.", gitWholeFileText("mode", GitFileModes("100644", "100755")))
        assertNull(gitWholeFileText("a_reason_from_later", null))
    }

    @Test fun theCommitReasonsAreDrawn() {
        assertEquals("Stage changes to commit", gitCommitReason(0, "msg"))
        assertEquals("Write a commit message", gitCommitReason(2, "   "))
        assertNull(gitCommitReason(2, "msg"))
    }

    @Test fun theDiscardConfirmNamesWhatIsLost() {
        val tracked = gitDiscardCopy("src/server.ts", false, 3, 1)
        assertEquals("Discard changes to server.ts?", tracked.title)
        assertEquals("This removes the unstaged edits in src/server.ts (3 lines added, 1 removed). Staged changes in this file are kept.", tracked.body)
        assertEquals("Git cannot undo this.", tracked.warning)
        assertEquals("Discard changes", tracked.confirm)
        val untracked = gitDiscardCopy("NOTES.md", true, null, null)
        assertEquals("Delete NOTES.md?", untracked.title)
        assertEquals("NOTES.md is not tracked by git, so deleting it cannot be undone.", untracked.body)
        assertEquals("Delete file", untracked.confirm)
    }

    @Test fun successSentences() {
        assertEquals("Committed 9c41d07 · Add it", gitSuccessText("commit", result { it.copy(commit = GitCommitInfo("9c41d07aa", "Add it")) }))
        assertEquals("Fetched · nothing new", gitSuccessText("fetch", result()))
        assertEquals("Fetched · 3 new commits on origin/main", gitSuccessText("fetch", result { it.copy(fetched = GitFetched("origin/main", 3)) }))
        assertEquals("Already up to date", gitSuccessText("pull", result { it.copy(pulled = GitPulled("origin/main", 0, true)) }))
        assertEquals("Pulled 2 commits from origin/main", gitSuccessText("pull", result { it.copy(pulled = GitPulled("origin/main", 2, false)) }))
        assertEquals("Pushed and set upstream to origin/x", gitSuccessText("push", result { it.copy(pushed = GitPushed("origin/x", 1, true, false)) }))
        assertEquals("Pushed 1 commit to origin/x", gitSuccessText("push", result { it.copy(pushed = GitPushed("origin/x", 1, false, false)) }))
        assertEquals("Created and switched to feat", gitSuccessText("create", result { it.copy(switched = GitSwitched("feat", true, true)) }))
        assertEquals("Switched to main", gitSuccessText("switch", result { it.copy(switched = GitSwitched("main", false, true)) }))
        assertNull(gitSuccessText("stage", result()))
    }

    @Test fun aRefusalShowsTheServersSentenceEvenForACodeThisAppDoesNotKnow() {
        assertEquals("Git is busy.", gitFailureText("Git is busy."))
        assertEquals("Git stopped with an error.", gitFailureText(null))
        assertEquals("Git stopped with an error.", gitFailureText(""))
    }

    @Test fun syncAndAgoAndClock() {
        val st = GitPanelStatus("b", false, "h", "origin/b", 1, 2, null, 0, emptyList(), 0)
        assertEquals("1 to push · 2 to pull", gitSyncText(st))
        assertEquals("", gitSyncText(st.copy(ahead = 0, behind = null)))
        assertEquals("Not fetched yet", gitAgo(null, 1000))
        assertEquals("fetched just now", gitAgo(0, 10_000))
        assertEquals("fetched 4 min ago", gitAgo(0, 240_000))
        assertEquals("1:05", gitClock(65_000))
    }

    @Test fun countedSentencesArePinned() {
        fun words(n: Int, one: String, other: String) = if (n == 1) one else other
        for (n in listOf(0, 1, 2, 1500)) {
            assertEquals(
                "This removes the unstaged edits in a.ts ($n ${words(n, "line", "lines")} added, 4 removed). Staged changes in this file are kept.",
                gitDiscardCopy("a.ts", false, n, 4).body,
            )
            val st = GitPanelStatus("b", false, "h", null, null, null, "merge", n, emptyList(), 0)
            assertEquals(
                "A merge is in progress ($n conflicted ${words(n, "file", "files")}). Resolve the conflicts with the agent or in a terminal, then stage and commit here.",
                gitOperationText(st),
            )
            assertEquals("Pulled $n ${words(n, "commit", "commits")} from origin/main", gitSuccessText("pull", result { it.copy(pulled = GitPulled("origin/main", n, false)) }))
            assertEquals("Pushed $n ${words(n, "commit", "commits")} to origin/x", gitSuccessText("push", result { it.copy(pushed = GitPushed("origin/x", n, false, false)) }))
            val fetched = if (n == 0) "Fetched · nothing new" else "Fetched · $n new ${words(n, "commit", "commits")}"
            assertEquals(fetched, gitSuccessText("fetch", result { it.copy(fetched = GitFetched(null, n)) }))
            assertEquals(if (n == 0) fetched else "$fetched on origin/main", gitSuccessText("fetch", result { it.copy(fetched = GitFetched("origin/main", n)) }))
        }
        // Under an hour it counts minutes, so no hour count of 0 exists.
        assertEquals("fetched 1 hour ago", gitAgo(0, 3_600_000L))
        assertEquals("fetched 2 hours ago", gitAgo(0, 7_200_000L))
        assertEquals("fetched 1500 hours ago", gitAgo(0, 1500 * 3_600_000L))
        assertEquals("Pushed commits to origin/x", gitSuccessText("push", result { it.copy(pushed = GitPushed("origin/x", null, false, false)) }))
        assertEquals("This removes the unstaged edits in a.ts. Staged changes in this file are kept.", gitDiscardCopy("a.ts", false, null, null).body)
    }

    @Test fun theOperationAndManyFilesLines() {
        val st = GitPanelStatus("b", false, "h", null, null, null, "merge", 2, listOf(file("U", "U", conflicted = true)), 2314)
        assertTrue(gitOperationText(st)!!.startsWith("A merge is in progress (2 conflicted files)."))
        assertEquals("A rebase is in progress. Continue or abort it with the agent or in a terminal.", gitOperationText(st.copy(operation = "rebase")))
        assertEquals("Showing the first 1 of 2,314 changed files. Stage all still covers every file.", gitManyFilesText(st))
    }
}
