package com.tether.app.ui.inspector

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.tether.app.client.ChangeRequestReading
import com.tether.app.protocol.ServerMessage
import com.tether.app.protocol.model.WorktreeInfo
import com.tether.app.ui.inspector.InspectorBoards.obj
import com.tether.app.ui.statusline.screenshots.ScreenSize
import com.tether.app.ui.statusline.screenshots.snapBoard
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.TetherSkin
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * GH #311 (v177): the git panel in the Repository band. `git-panel` (the default frame, the agent working), `git-panel-hunks` (a file open
 * on its two hunks), `git-panel-branch` (the Switch branch sheet's body) and `git-panel-old-server` (a server below 177: the notice, the
 * changes read-only). Both Studio skins, phone and tablet.
 */
enum class GitPanelShot(val id: String) {
    Default("git-panel"),
    Hunks("git-panel-hunks"),
    Branch("git-panel-branch"),
    OldServer("git-panel-old-server"),
}

private val worktree = WorktreeInfo(path = "/w", branch = "feature/rate-limit", status = "active", mode = "branch-off")

private fun repositoryOf(): RepositorySection = InspectorBoards.model(
    InspectorBoards.session(worktree = worktree),
    replies = InspectorReplies(
        worktreeDiff = obj("""{"baseRef":"origin/main","commitsAhead":1,"committed":[{"path":"src/lib/config.ts","status":"M"}],"uncommitted":[]}"""),
        changeRequest = ChangeRequestReading(
            obj("""{"number":48,"url":"https://example.test/pr/48","state":"OPEN","isDraft":false,"reviewDecision":"REVIEW_REQUIRED","mergeable":"MERGEABLE"}"""),
            unknown = false,
        ),
    ),
    metadataGenerationEnabled = true,
).repository!!

private fun source(api: ScriptedGitApi, protocol: Int) = GitPanelSource(
    api = api, protocol = protocol, repoName = "acme-api", isolatedBranch = null, working = true, refreshKey = null, draftEnabled = true,
    knownBranch = "feature/rate-limit",
)

internal fun ComposeContentTestRule.snapGitPanel(shot: GitPanelShot, skin: TetherSkin, size: ScreenSize) {
    val tablet = size == ScreenSize.Tablet
    val api = ScriptedGitApi()
    snapBoard(
        shot.id, skin, size, reducedMotion = true,
        beforeCapture = {
            if (shot == GitPanelShot.Hunks) {
                mainClock.advanceTimeBy(100)
                onNodeWithContentDescription("Modified, src/server.ts, not staged", useUnmergedTree = true).performClick()
                mainClock.advanceTimeBy(100)
            }
        },
    ) {
        Column(Modifier.width(if (tablet) 352.dp else 384.dp)) {
            when (shot) {
                GitPanelShot.Branch -> {
                    val t = LocalTetherTokens.current
                    Column(Modifier.background(t.css.bgRaised)) {
                        BranchSheetContent(
                            ui = com.tether.app.client.GitPanelUi(),
                            reply = ServerMessage.GitBranches("s1", null, ok = true, branches = ScriptedGitApi.BRANCHES),
                            repoName = "acme-api", isolatedBranch = null, headSha = "3f2a9c1d", currentName = "feature/rate-limit",
                            onClose = {}, onPick = { _, _ -> },
                        )
                    }
                }
                GitPanelShot.OldServer -> RepositoryPanel(repositoryOf(), null, {}, {}, {}, source(api, 176))
                else -> RepositoryPanel(repositoryOf(), null, {}, {}, {}, source(api, 177))
            }
        }
    }
}

private fun shotParams(): List<Array<Any>> = GitPanelShot.entries.flatMap { s ->
    listOf(TetherSkin.Studio, TetherSkin.StudioDark).map { arrayOf<Any>(s, it) }
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h2400dp-420dpi")
class GitPanelPhoneScreenshotTest(private val shot: GitPanelShot, private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun panel() = rule.snapGitPanel(shot, skin, ScreenSize.Phone)

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = shotParams()
    }
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h2400dp-mdpi")
class GitPanelTabletScreenshotTest(private val shot: GitPanelShot, private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun panel() = rule.snapGitPanel(shot, skin, ScreenSize.Tablet)

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = shotParams()
    }
}
