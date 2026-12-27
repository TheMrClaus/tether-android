package com.tether.app.client

import com.tether.app.protocol.ClientMessage
import com.tether.app.protocol.ServerMessage
import com.tether.app.protocol.model.GitPanelFile
import com.tether.app.protocol.model.GitPanelHunk
import com.tether.app.protocol.model.GitPanelStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v177: the panel's state machine on a scripted [GitPanelApi]: every write, every refusal, the one confirm, Stop. */
@OptIn(ExperimentalCoroutinesApi::class)
class GitPanelControllerTest {
    private class Script : GitPanelApi {
        var files = listOf(
            GitPanelFile("src/a.ts", null, "M", " ", false),
            GitPanelFile("src/b.ts", null, " ", "M", false),
            GitPanelFile("NOTES.md", null, "?", "?", false),
        )
        val writes = mutableListOf<Pair<GitWriteFields, String>>()
        val stops = mutableListOf<String>()
        var reply: (GitWriteFields) -> ServerMessage.GitResult? = { null }
        var hunksReply: ServerMessage.GitHunks? = null
        var statusReply: ServerMessage.GitStatus? = null
        var upstream: String? = "origin/main"
        fun st() = GitPanelStatus("main", false, "abc1234", upstream, 1, 0, null, 0, files, files.size)
        override suspend fun status() = statusReply ?: ServerMessage.GitStatus("s", null, ok = true, status = st())
        override suspend fun branches() = ServerMessage.GitBranches("s", null, ok = true)
        override suspend fun hunks(path: String, side: String, limit: Int?) =
            hunksReply ?: ServerMessage.GitHunks("s", null, ok = true, path = path, side = side, hunks = listOf(GitPanelHunk(0, "@@ -1 +1 @@", listOf("-a", "+b"), "h", 3, 1)), total = 1)
        override suspend fun write(fields: GitWriteFields, requestId: String): ServerMessage.GitResult {
            writes += fields to requestId
            return reply(fields) ?: ServerMessage.GitResult("s", requestId, ok = true, status = st())
        }
        override fun stop(requestId: String) { stops += requestId }
        override suspend fun draftCommitMessage(): GitDraftReply = GitDraftReply.Text("Drafted")
    }

    private fun TestScope.controller(api: Script, onPushed: () -> Unit = {}): GitPanelController {
        var n = 0
        return GitPanelController(api, TestScope(UnconfinedTestDispatcher(testScheduler)), clock = { 1000L }, newRequestId = { "r${++n}" }, onPushed = onPushed)
    }

    private val fileA = GitPanelFile("src/a.ts", null, "M", " ", false)
    private val fileB = GitPanelFile("src/b.ts", null, " ", "M", false)

    @Test fun refreshReadsTheStatusAndAFailureBeforeAnyStatusIsAnErrorWithTryAgain() = runTest {
        val api = Script()
        val c = controller(api)
        c.refreshNow()
        assertEquals(GitLoad.Ready, c.ui.value.load)
        assertEquals(3, c.ui.value.status!!.files.size)
        val bad = Script().apply { statusReply = ServerMessage.GitStatus("s", null, ok = false, code = "git_error", message = "boom") }
        val c2 = controller(bad)
        c2.refreshNow()
        assertEquals(GitLoad.Error("boom"), c2.ui.value.load)
        val notRepo = Script().apply { statusReply = ServerMessage.GitStatus("s", null, ok = false, code = "not_a_repo") }
        val c3 = controller(notRepo)
        c3.refreshNow()
        assertEquals(GitLoad.NotRepo, c3.ui.value.load)
    }

    @Test fun stageAndUnstageSendTheFileAndARenameSendsBothPaths() = runTest {
        val api = Script()
        val c = controller(api)
        c.refreshNow()
        c.actOnFile(GitSection.Unstaged, fileB)
        assertEquals(GitWriteFields("stage", paths = listOf("src/b.ts")), api.writes.last().first)
        assertEquals("Staged src/b.ts", c.ui.value.live)
        c.actOnFile(GitSection.Staged, GitPanelFile("new.md", "old.md", "R", " ", false))
        assertEquals(GitWriteFields("unstage", paths = listOf("old.md", "new.md")), api.writes.last().first)
        c.actOnAll(GitSection.Staged)
        assertEquals(GitWriteFields("unstage", all = "staged"), api.writes.last().first)
        c.actOnAll(GitSection.Untracked)
        assertEquals(GitWriteFields("stage", all = "untracked"), api.writes.last().first)
        c.actOnHunk(GitSection.Unstaged, fileB, 2, "hh")
        assertEquals(ClientMessage.GitHunkRef("src/b.ts", "unstaged", 2, "hh"), api.writes.last().first.hunk)
    }

    @Test fun theLiveRegionSentencesArePinned() = runTest {
        val api = Script()
        val c = controller(api)
        c.refreshNow()
        c.actOnFile(GitSection.Staged, fileA)
        assertEquals("Unstaged src/a.ts", c.ui.value.live)
        c.actOnHunk(GitSection.Unstaged, fileB, 0, "h")
        assertEquals("Staged a hunk of src/b.ts", c.ui.value.live)
        c.actOnHunk(GitSection.Staged, fileA, 0, "h")
        assertEquals("Unstaged a hunk of src/a.ts", c.ui.value.live)
        c.requestDiscard("src/b.ts", false)
        c.confirmDiscard()
        assertEquals("Discarded changes to src/b.ts", c.ui.value.live)
        c.requestDiscard("NOTES.md", true)
        c.confirmDiscard()
        assertEquals("Deleted NOTES.md", c.ui.value.live)
    }

    @Test fun aStaleHunkShowsTheServersSentenceAndReloadsTheFile() = runTest {
        val api = Script()
        val c = controller(api)
        c.refreshNow()
        c.toggle(GitSection.Unstaged, fileB)
        assertTrue(gitHunkKey(GitSection.Unstaged, "src/b.ts") in c.ui.value.expanded)
        api.reply = { ServerMessage.GitResult("s", "x", ok = false, code = "stale_hunk", message = "This hunk changed since it was shown.") }
        c.actOnHunk(GitSection.Unstaged, fileB, 0, "h")
        val slot = c.ui.value.slot!!
        assertEquals("This hunk changed since it was shown.", slot.text)
        assertEquals(GitTone.Err, slot.tone)
        assertEquals("hunk:Unstaged:src/b.ts", slot.zone)
    }

    @Test fun discardSendsNothingUntilTheConfirm() = runTest {
        val api = Script()
        val c = controller(api)
        c.refreshNow()
        c.requestDiscard("src/b.ts", false)
        assertEquals(GitDiscardTarget("src/b.ts", false), c.ui.value.discard)
        assertTrue("asking sends no write", api.writes.isEmpty())
        c.cancelDiscard()
        assertNull(c.ui.value.discard)
        assertTrue("cancel sends no write", api.writes.isEmpty())
        c.requestDiscard("src/b.ts", false)
        c.confirmDiscard()
        assertEquals(GitWriteFields("discard", path = "src/b.ts"), api.writes.single().first)
        assertNull(c.ui.value.discard)
    }

    @Test fun commitIsRefusedLocallyWithoutAMessageOrAStagedFileAndSendsTheMessageOtherwise() = runTest {
        val api = Script()
        val c = controller(api)
        c.refreshNow()
        c.commit()
        assertTrue("no message: nothing sent", api.writes.isEmpty())
        c.setMessage("Add it")
        api.files = emptyList()
        c.refreshNow()
        c.commit()
        assertTrue("nothing staged: nothing sent", api.writes.isEmpty())
        api.files = listOf(fileA)
        c.refreshNow()
        api.reply = { ServerMessage.GitResult("s", "x", ok = true, commit = com.tether.app.protocol.model.GitCommitInfo("9c41d07aa", "Add it"), output = "hook said hi", status = api.st()) }
        c.commit()
        assertEquals(GitWriteFields("commit", message = "Add it"), api.writes.single().first)
        assertEquals("", c.ui.value.message)
        assertEquals("Committed 9c41d07 · Add it", c.ui.value.slot!!.text)
        assertEquals("Hook output", c.ui.value.slot!!.outputLabel)
        assertTrue(c.ui.value.slot!!.hookOutput)
        assertNull(c.ui.value.op)
    }

    @Test fun aHookRefusalKeepsTheMessageAndOpensHookOutput() = runTest {
        val api = Script()
        val c = controller(api)
        c.refreshNow()
        c.setMessage("Add it")
        api.reply = { ServerMessage.GitResult("s", "x", ok = false, code = "hook_refused", message = "The pre-commit hook stopped the commit.", output = "lint failed") }
        c.commit()
        assertEquals("Add it", c.ui.value.message)
        val slot = c.ui.value.slot!!
        assertEquals("The pre-commit hook stopped the commit.", slot.text)
        assertEquals("Hook output", slot.outputLabel)
        assertTrue(slot.hookOutput)
        assertEquals("lint failed", slot.output)
    }

    @Test fun stopSendsGitStopWithTheRunningRequestId() = runTest {
        val api = Script()
        val c = controller(api)
        c.refreshNow()
        api.reply = { c.stop(); null }
        c.remote("push")
        assertEquals(listOf("r1"), api.stops)
        assertEquals("r1", api.writes.single().second)
    }

    @Test fun remoteRefusalsRouteLikeTheWeb() = runTest {
        val api = Script()
        var pushed = 0
        // A repository with no remote has no upstream: a status that showed one would clear the no-remote state.
        api.upstream = null
        val c = controller(api) { pushed++ }
        c.refreshNow()
        api.reply = { ServerMessage.GitResult("s", "x", ok = false, code = "no_remote", message = "No remote.") }
        c.remote("push")
        assertTrue(c.ui.value.noRemote)
        api.reply = { ServerMessage.GitResult("s", "x", ok = false, code = "remote_needed", remotes = listOf("a", "b")) }
        c.remote("push")
        assertEquals(listOf("a", "b"), c.ui.value.remotes)
        api.reply = { ServerMessage.GitResult("s", "x", ok = false, code = "push_rejected", message = "Push rejected.") }
        c.remote("push")
        assertEquals(listOf(GitSlotAction.Pull), c.ui.value.slot!!.actions)
        api.reply = { null }
        c.remote("push")
        assertEquals(1, pushed)
        c.remote("fetch")
        assertNotNull(c.ui.value.lastFetched)
    }

    @Test fun anUnknownCodeShowsTheServersMessage() = runTest {
        val api = Script()
        val c = controller(api)
        c.refreshNow()
        api.reply = { ServerMessage.GitResult("s", "x", ok = false, code = "from_the_future", message = "Something new happened.", output = "details") }
        c.remote("pull")
        assertEquals("Something new happened.", c.ui.value.slot!!.text)
        assertEquals("Git output", c.ui.value.slot!!.outputLabel)
        assertTrue(!c.ui.value.slot!!.hookOutput)
    }

    @Test fun branchSwitchClosesOnSuccessAndKeepsGitsTextOnARefusal() = runTest {
        val api = Script()
        val c = controller(api)
        c.refreshNow()
        c.openBranch()
        api.reply = { ServerMessage.GitResult("s", "x", ok = false, code = "checked_out_elsewhere", message = "main is checked out in another worktree (~/x).", output = "fatal") }
        c.pickBranch("switch", "main")
        assertTrue(c.ui.value.branchOpen)
        assertEquals("main is checked out in another worktree (~/x).\nfatal", c.ui.value.pickError)
        api.reply = { ServerMessage.GitResult("s", "x", ok = true, switched = com.tether.app.protocol.model.GitSwitched("feat", true, true), status = api.st()) }
        c.pickBranch("create", "feat")
        assertFalse(c.ui.value.branchOpen)
        assertEquals("Created and switched to feat", c.ui.value.slot!!.text)
        assertEquals(GitWriteFields("create", name = "feat"), api.writes.last().first)
    }

    @Test fun draftFillsAnEmptyBoxAndOffersUndoOverText() = runTest {
        val api = Script()
        val c = controller(api)
        c.refreshNow()
        c.draft()
        assertEquals("Drafted", c.ui.value.message)
        assertNull(c.ui.value.slot)
        c.setMessage("mine")
        c.draft()
        assertEquals("Replaced your message with the draft.", c.ui.value.slot!!.text)
        c.onSlotAction(GitSlotAction.Undo)
        assertEquals("mine", c.ui.value.message)
    }
}
