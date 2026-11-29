package com.tether.app.ui.inspector

import com.tether.app.client.GitDraftReply
import com.tether.app.client.GitPanelApi
import com.tether.app.client.GitWriteFields
import com.tether.app.protocol.ServerMessage
import com.tether.app.protocol.model.GitBranchList
import com.tether.app.protocol.model.GitLocalBranch
import com.tether.app.protocol.model.GitPanelFile
import com.tether.app.protocol.model.GitPanelHunk
import com.tether.app.protocol.model.GitPanelStatus
import com.tether.app.protocol.model.GitRemoteBranch
import kotlinx.coroutines.CompletableDeferred

/** A scripted [GitPanelApi] for the panel's tests: records every write and Stop, and can hold one write open. */
class ScriptedGitApi(
    var files: List<GitPanelFile> = DEFAULT_FILES,
    var upstream: String? = "origin/feature/rate-limit",
    var ahead: Int? = 1,
    var behind: Int? = 0,
    var detached: Boolean = false,
    var operation: String? = null,
    var loading: CompletableDeferred<Unit>? = null,
) : GitPanelApi {
    val writes = mutableListOf<Pair<GitWriteFields, String>>()
    val stops = mutableListOf<String>()
    var holdWrites: CompletableDeferred<Unit>? = null
    var hunkReplies: Map<String, ServerMessage.GitHunks> = emptyMap()
    var writeReply: (GitWriteFields) -> ServerMessage.GitResult? = { null }

    fun snapshot() = GitPanelStatus(
        if (detached) null else "feature/rate-limit", detached, "3f2a9c1d", upstream, ahead, behind, operation,
        files.count { it.conflicted }, files, files.size,
    )

    override suspend fun status(): ServerMessage.GitStatus {
        loading?.await()
        return ServerMessage.GitStatus("s1", null, ok = true, status = snapshot())
    }

    override suspend fun branches() = ServerMessage.GitBranches("s1", null, ok = true, branches = BRANCHES)

    override suspend fun hunks(path: String, side: String, limit: Int?): ServerMessage.GitHunks =
        hunkReplies[path] ?: ServerMessage.GitHunks("s1", null, ok = true, path = path, side = side, hunks = listOf(SERVER_HUNK_1, SERVER_HUNK_2), total = 2)

    override suspend fun write(fields: GitWriteFields, requestId: String): ServerMessage.GitResult {
        writes += fields to requestId
        holdWrites?.await()
        return writeReply(fields) ?: ServerMessage.GitResult("s1", requestId, ok = true, status = snapshot())
    }

    override fun stop(requestId: String) { stops += requestId }

    override suspend fun draftCommitMessage(): GitDraftReply = GitDraftReply.Text("Add rate limit config and JSON 404s")

    companion object {
        val DEFAULT_FILES = listOf(
            GitPanelFile("src/lib/config.ts", null, "M", " ", false),
            GitPanelFile("docs/getting-started.md", "setup.md", "R", " ", false),
            GitPanelFile("src/router.ts", null, "M", "M", false),
            GitPanelFile("README.md", null, " ", "M", false),
            GitPanelFile("src/server.ts", null, " ", "M", false),
            GitPanelFile("NOTES.md", null, "?", "?", false),
            GitPanelFile("src/lib/rate.ts", null, "?", "?", false),
        )
        val SERVER_HUNK_1 = GitPanelHunk(
            0, "@@ -1,7 +1,7 @@",
            listOf(" import { createServer } from \"node:http\";", " import { route } from \"./router\";", " ", "-const port = Number(process.env.PORT || 3000);", "+const port = Number(process.env.PORT || 8080);", " ", " export function start() {"),
            "h0", 1, 1,
        )
        val SERVER_HUNK_2 = GitPanelHunk(
            1, "@@ -8,3 +8,7 @@",
            listOf("   server.listen(port);", "   return server;", " }", "+", "+export function stop(server) {", "+  server.close();", "+}"),
            "h1", 4, 0,
        )
        val BRANCHES = GitBranchList(
            "feature/rate-limit", false, "3f2a9c1d",
            local = listOf(
                GitLocalBranch("feature/rate-limit", true, "3f2a9c1", 5, "origin/feature/rate-limit", 1, 0, false, null),
                GitLocalBranch("main", false, "aa11bb2", 4, "origin/main", 0, 0, false, null),
                GitLocalBranch("fix/timeout", false, "cc33dd4", 3, null, null, null, false, null),
                GitLocalBranch("docs/readme", false, "ee55ff6", 2, null, null, null, false, "~/acme-docs"),
            ),
            remoteOnly = listOf(GitRemoteBranch("origin/release/1.2", "origin", "release/1.2", "9988776", 1)),
        )
    }
}
