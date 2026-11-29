package com.tether.app.protocol.model

import com.tether.app.protocol.boolOrNull
import com.tether.app.protocol.intOrNull
import com.tether.app.protocol.long
import com.tether.app.protocol.obj
import com.tether.app.protocol.objList
import com.tether.app.protocol.str
import com.tether.app.protocol.strList
import kotlinx.serialization.json.JsonObject

// v177 (GH #311): the git panel's reply models (lib/protocol-schema-w5.ts gitPanelStatusSchema, gitPanelBranchesSchema,
// gitPanelHunkSchema). Decoding is tolerant like the rest of the wire: a field of the wrong type reads as absent, an unknown
// field is ignored, and a `code` this app does not know stays a plain string (the panel shows the server's own `message`).

/** One changed file: raw porcelain columns [x] (index) and [y] (work tree); [orig] is a rename's old path. */
data class GitPanelFile(val path: String, val orig: String?, val x: String, val y: String, val conflicted: Boolean)

/** `git-status`' `status`: the branch, its upstream and counts, the operation in progress and the (capped) file list. */
data class GitPanelStatus(
    val branch: String?,
    val detached: Boolean,
    val head: String?,
    val upstream: String?,
    val ahead: Int?,
    val behind: Int?,
    /** "merge" | "rebase" | "cherry-pick" | "revert" or null. */
    val operation: String?,
    val conflicted: Int,
    val files: List<GitPanelFile>,
    val totalFiles: Int,
)

data class GitLocalBranch(
    val name: String,
    val current: Boolean,
    val sha: String,
    val date: Long,
    val upstream: String?,
    val ahead: Int?,
    val behind: Int?,
    val upstreamGone: Boolean,
    /** The other worktree's path when the branch is checked out there. */
    val checkedOutAt: String?,
)

data class GitRemoteBranch(val name: String, val remote: String, val branch: String, val sha: String, val date: Long)

data class GitBranchList(
    val current: String?,
    val detached: Boolean,
    val head: String?,
    val local: List<GitLocalBranch>,
    val remoteOnly: List<GitRemoteBranch>,
)

data class GitPanelHunk(val index: Int, val header: String, val lines: List<String>, val hash: String, val added: Int, val removed: Int)

data class GitFileModes(val old: String?, val next: String?)

data class GitCommitInfo(val sha: String, val subject: String)
data class GitSwitched(val branch: String, val created: Boolean, val switchedTo: Boolean?)
data class GitFetched(val upstream: String?, val newCommits: Int?)
data class GitPulled(val upstream: String, val commits: Int, val upToDate: Boolean)
data class GitPushed(val upstream: String?, val commits: Int?, val setUpstream: Boolean, val upToDate: Boolean)

object GitPanelWire {
    fun file(o: JsonObject): GitPanelFile? {
        val path = o.str("path") ?: return null
        return GitPanelFile(path, o.str("orig"), o.str("x") ?: " ", o.str("y") ?: " ", o.boolOrNull("conflicted") == true)
    }

    fun status(o: JsonObject): GitPanelStatus {
        val files = o.objList("files").orEmpty().mapNotNull(::file)
        return GitPanelStatus(
            branch = o.str("branch"),
            detached = o.boolOrNull("detached") == true,
            head = o.str("head"),
            upstream = o.str("upstream"),
            ahead = o.intOrNull("ahead"),
            behind = o.intOrNull("behind"),
            operation = o.str("operation"),
            conflicted = o.intOrNull("conflicted") ?: 0,
            files = files,
            totalFiles = o.intOrNull("totalFiles") ?: files.size,
        )
    }

    fun branches(o: JsonObject): GitBranchList = GitBranchList(
        current = o.str("current"),
        detached = o.boolOrNull("detached") == true,
        head = o.str("head"),
        local = o.objList("local").orEmpty().mapNotNull { b ->
            val name = b.str("name") ?: return@mapNotNull null
            GitLocalBranch(
                name, b.boolOrNull("current") == true, b.str("sha").orEmpty(), b.long("date") ?: 0L, b.str("upstream"),
                b.intOrNull("ahead"), b.intOrNull("behind"), b.boolOrNull("upstreamGone") == true, b.str("checkedOutAt"),
            )
        },
        remoteOnly = o.objList("remoteOnly").orEmpty().mapNotNull { b ->
            val name = b.str("name") ?: return@mapNotNull null
            GitRemoteBranch(name, b.str("remote").orEmpty(), b.str("branch") ?: name, b.str("sha").orEmpty(), b.long("date") ?: 0L)
        },
    )

    fun hunk(o: JsonObject): GitPanelHunk? {
        val index = o.intOrNull("index") ?: return null
        return GitPanelHunk(
            index, o.str("header").orEmpty(), o.strList("lines").orEmpty(), o.str("hash").orEmpty(),
            o.intOrNull("added") ?: 0, o.intOrNull("removed") ?: 0,
        )
    }

    fun modes(o: JsonObject?): GitFileModes? = o?.let { GitFileModes(it.str("old"), it.str("next")) }

    fun commit(o: JsonObject?): GitCommitInfo? = o?.let { c -> c.str("sha")?.let { GitCommitInfo(it, c.str("subject").orEmpty()) } }

    fun switched(o: JsonObject?): GitSwitched? = o?.let { s -> s.str("branch")?.let { GitSwitched(it, s.boolOrNull("created") == true, s.boolOrNull("switchedTo")) } }

    fun fetched(o: JsonObject?): GitFetched? = o?.let { GitFetched(it.str("upstream"), it.intOrNull("newCommits")) }

    fun pulled(o: JsonObject?): GitPulled? = o?.let { p ->
        p.str("upstream")?.let { GitPulled(it, p.intOrNull("commits") ?: 0, p.boolOrNull("upToDate") == true) }
    }

    fun pushed(o: JsonObject?): GitPushed? = o?.let {
        GitPushed(it.str("upstream"), it.intOrNull("commits"), it.boolOrNull("setUpstream") == true, it.boolOrNull("upToDate") == true)
    }

    fun obj(o: JsonObject, key: String): JsonObject? = o.obj(key)
}
