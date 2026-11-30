package com.tether.app.ui.inspector

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.tether.app.client.GIT_OLD_SERVER_NOTICE
import com.tether.app.client.GitWriteFields
import com.tether.app.client.TetherClient
import com.tether.app.client.GitPanelApi
import com.tether.app.protocol.model.WorktreeInfo
import com.tether.app.ui.TetherViewModel
import com.tether.app.ui.shell.ShellConsentClient
import com.tether.app.ui.statusline.screenshots.choiceFor
import com.tether.app.ui.theme.LocalReducedMotion
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * GH #311 (v177): the git panel in the Inspector, driven through the host with a scripted client: the capability gate (176 reads, 177
 * writes), a view-only session getting the writes, the one discard confirm, the commit's disabled reasons and Stop.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h2400dp-420dpi")
class GitPanelBehaviourTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val worktree = WorktreeInfo(path = "/w", branch = "feature/rate-limit", status = "active", mode = "branch-off")

    private class Client(val api: GitPanelApi, protocol: Int?, base: TetherClient = ShellConsentClient()) : TetherClient by base {
        val protocolFlow = MutableStateFlow(protocol)
        override val serverProtocolVersion: StateFlow<Int?> get() = protocolFlow
        override fun gitPanel(sessionId: String): GitPanelApi = api
    }

    private fun host(api: ScriptedGitApi, protocol: Int?, readOnly: Boolean = false) {
        val vm = TetherViewModel(Client(api, protocol))
        val session = InspectorBoards.session(worktree = worktree).copy(readOnly = readOnly)
        rule.setContent {
            TetherTheme(choiceFor(TetherSkin.Studio)) {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) { InspectorHost(vm, session, null) }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun exists(tag: String) = rule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun tap(tag: String) {
        rule.onNodeWithTag(tag, useUnmergedTree = true).performScrollTo().performClick()
        rule.waitForIdle()
    }

    /** A dialog's keys sit in their own window, with no scroller to bring them into view. */
    private fun tapInDialog(tag: String) {
        rule.onNodeWithTag(tag, useUnmergedTree = true).performClick()
        rule.waitForIdle()
    }

    // ---- the gate -----------------------------------------------------------------------------

    @Test fun aServerAt177GetsThePanelWithItsWritesAndNoNotice() {
        host(ScriptedGitApi(), protocol = 177)
        for (tag in listOf(GitTags.Branch, GitTags.Fetch, GitTags.Pull, GitTags.Push, GitTags.Commit, GitTags.Message, "${GitTags.StageAll}:Staged", "${GitTags.StageAll}:Unstaged")) {
            assertTrue("$tag is offered", exists(tag))
        }
        assertTrue(exists(GitTags.act(com.tether.app.client.GitSection.Unstaged, "README.md")))
        assertTrue(!exists(GitTags.OldServerNotice))
    }

    @Test fun aServerAt176GetsTheReadViewAndItsNoticeAndNoWriteControl() {
        host(ScriptedGitApi(), protocol = 176)
        assertTrue(exists(GitTags.OldServerNotice))
        rule.onNodeWithText(GIT_OLD_SERVER_NOTICE, useUnmergedTree = true).assertExists()
        for (tag in listOf(GitTags.Branch, GitTags.Fetch, GitTags.Pull, GitTags.Push, GitTags.Commit, GitTags.Message, "${GitTags.StageAll}:Staged")) {
            assertTrue("$tag is not offered", !exists(tag))
        }
    }

    @Test fun aViewOnlySessionIsOfferedTheWritesAtThe177Gate() {
        val api = ScriptedGitApi()
        host(api, protocol = 177, readOnly = true)
        for (tag in listOf(GitTags.Branch, GitTags.Fetch, GitTags.Push, GitTags.Commit, "${GitTags.StageAll}:Unstaged")) {
            assertTrue("a view-only session is offered $tag", exists(tag))
        }
        tap(GitTags.act(com.tether.app.client.GitSection.Unstaged, "README.md"))
        assertEquals(GitWriteFields("stage", paths = listOf("README.md")), api.writes.single().first)
        assertTrue(!exists(GitTags.OldServerNotice))
    }

    // ---- discard, commit, stop ------------------------------------------------------------------

    @Test fun discardAsksFirstAndOnlyTheConfirmSendsIt() {
        val api = ScriptedGitApi()
        host(api, protocol = 177)
        rule.onNodeWithContentDescription("Modified, src/server.ts, not staged", useUnmergedTree = true).performScrollTo().performClick()
        rule.waitForIdle()
        tap(GitTags.DiscardOpen)
        rule.onNodeWithText("Discard changes to server.ts?", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("Git cannot undo this.", useUnmergedTree = true).assertExists()
        assertTrue("opening the confirm sends nothing", api.writes.isEmpty())
        tapInDialog(GitTags.DiscardCancel)
        assertTrue("Cancel sends nothing", api.writes.isEmpty())
        tap(GitTags.DiscardOpen)
        tapInDialog(GitTags.DiscardConfirm)
        assertEquals(GitWriteFields("discard", path = "src/server.ts"), api.writes.single().first)
    }

    @Test fun commitIsDisabledWithItsReasonDrawn() {
        val api = ScriptedGitApi()
        host(api, protocol = 177)
        rule.onNodeWithTag(GitTags.Commit, useUnmergedTree = true).performScrollTo().assertIsNotEnabled()
        rule.onNodeWithText("Write a commit message", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag(GitTags.Message, useUnmergedTree = true).performScrollTo().performTextInput("Add it")
        rule.waitForIdle()
        rule.onNodeWithTag(GitTags.Commit, useUnmergedTree = true).performScrollTo().assertIsEnabled()
        rule.onNodeWithText("Write a commit message", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun commitNeedsAStagedFileAndSaysSo() {
        host(ScriptedGitApi(files = listOf(ScriptedGitApi.DEFAULT_FILES[3])), protocol = 177)
        rule.onNodeWithText("Stage changes to commit", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag(GitTags.Commit, useUnmergedTree = true).performScrollTo().assertIsNotEnabled()
    }

    @Test fun stopSendsGitStopWithTheRunningCommitsRequestId() {
        val api = ScriptedGitApi().also { it.holdWrites = CompletableDeferred() }
        host(api, protocol = 177)
        rule.onNodeWithTag(GitTags.Message, useUnmergedTree = true).performScrollTo().performTextInput("Add it")
        tap(GitTags.Commit)
        val (fields, requestId) = api.writes.single()
        assertEquals("commit", fields.action)
        tap(GitTags.Stop)
        assertEquals(listOf(requestId), api.stops)
        api.holdWrites!!.complete(Unit)
        rule.waitForIdle()
    }
}
