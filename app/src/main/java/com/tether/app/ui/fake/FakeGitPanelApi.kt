package com.tether.app.ui.fake

import com.tether.app.client.GitDraftReply
import com.tether.app.client.GitPanelApi
import com.tether.app.client.GitWriteFields
import com.tether.app.protocol.ServerMessage
import com.tether.app.protocol.model.GitBranchList
import com.tether.app.protocol.model.GitCommitInfo
import com.tether.app.protocol.model.GitLocalBranch
import com.tether.app.protocol.model.GitPanelFile
import com.tether.app.protocol.model.GitPanelHunk
import com.tether.app.protocol.model.GitPanelStatus
import com.tether.app.protocol.model.GitRemoteBranch
import com.tether.app.protocol.model.GitSwitched

/**
 * A scripted [GitPanelApi] for previews and the demo client: a small repository whose stage / unstage / discard / commit / switch writes
 * change an in-memory file list, so the panel can be driven with no server. Fetch, pull and push answer at once.
 */
class FakeGitPanelApi(private val sessionId: String = "demo") : GitPanelApi {
    private var files = mutableListOf(
        GitPanelFile("src/lib/config.ts", null, "M", " ", false),
        GitPanelFile("docs/getting-started.md", "setup.md", "R", " ", false),
        GitPanelFile("README.md", null, " ", "M", false),
        GitPanelFile("src/server.ts", null, " ", "M", false),
        GitPanelFile("NOTES.md", null, "?", "?", false),
    )
    private var branch = "feature/rate-limit"
    private var ahead = 1

    private fun snapshot() = GitPanelStatus(branch, false, "3f2a9c1d", "origin/$branch", ahead, 0, null, 0, files.toList(), files.size)

    override suspend fun status() = ServerMessage.GitStatus(sessionId, null, ok = true, status = snapshot())

    override suspend fun branches() = ServerMessage.GitBranches(
        sessionId, null, ok = true,
        branches = GitBranchList(
            branch, false, "3f2a9c1d",
            local = listOf(
                GitLocalBranch(branch, true, "3f2a9c1", 5, "origin/$branch", ahead, 0, false, null),
                GitLocalBranch("main", false, "aa11bb2", 4, "origin/main", 0, 0, false, null),
                GitLocalBranch("fix/timeout", false, "cc33dd4", 3, null, null, null, false, null),
                GitLocalBranch("docs/readme", false, "ee55ff6", 2, null, null, null, false, "~/acme-docs"),
            ),
            remoteOnly = listOf(GitRemoteBranch("origin/release/1.2", "origin", "release/1.2", "9988776", 1)),
        ),
    )

    override suspend fun hunks(path: String, side: String, limit: Int?): ServerMessage.GitHunks {
        val file = files.firstOrNull { it.path == path }
        if (file != null && file.x == "?") {
            return ServerMessage.GitHunks(sessionId, null, ok = true, path = path, side = side, hunks = emptyList(), total = 0, wholeFile = "untracked", preview = listOf("# Notes", "Rate limit ideas."))
        }
        val hunk = GitPanelHunk(0, "@@ -1,7 +1,7 @@", listOf(" import { createServer } from \"node:http\";", "-const port = 3000;", "+const port = 8080;"), "h0", 1, 1)
        return ServerMessage.GitHunks(sessionId, null, ok = true, path = path, side = side, hunks = listOf(hunk), total = 1)
    }

    override suspend fun write(fields: GitWriteFields, requestId: String): ServerMessage.GitResult {
        when (fields.action) {
            "stage" -> files = files.map { f ->
                val hit = fields.all != null || fields.paths?.contains(f.path) == true || fields.hunk?.path == f.path
                if (!hit) f else if (f.x == "?") f.copy(x = "A", y = " ") else f.copy(x = "M", y = " ")
            }.toMutableList()
            "unstage" -> files = files.map { f ->
                val hit = fields.all != null || fields.paths?.contains(f.path) == true || fields.hunk?.path == f.path
                if (hit && f.x != " ") f.copy(x = " ", y = "M") else f
            }.toMutableList()
            "discard" -> files = files.filter { it.path != fields.path }.toMutableList()
            "commit" -> {
                files = files.map { if (it.x != " " && it.x != "?") it.copy(x = " ") else it }.filter { !(it.x == " " && it.y == " ") }.toMutableList()
                return ServerMessage.GitResult(sessionId, requestId, ok = true, commit = GitCommitInfo("9c41d07aa", fields.message?.lineSequence()?.firstOrNull().orEmpty()), status = snapshot())
            }
            "switch", "create" -> {
                branch = fields.name ?: branch
                return ServerMessage.GitResult(sessionId, requestId, ok = true, switched = GitSwitched(branch, fields.action == "create", true), status = snapshot())
            }
            "push" -> ahead = 0
        }
        return ServerMessage.GitResult(sessionId, requestId, ok = true, status = snapshot())
    }

    override fun stop(requestId: String) = Unit

    override suspend fun draftCommitMessage() = GitDraftReply.Text("Add rate limit config and JSON 404s")
}
