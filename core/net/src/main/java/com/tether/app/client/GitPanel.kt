package com.tether.app.client

import com.tether.app.protocol.ClientMessage
import com.tether.app.protocol.ServerMessage
import com.tether.app.protocol.i18n.I18n
import com.tether.app.protocol.i18n.perLanguage
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn
import com.tether.app.protocol.model.GitPanelFile
import com.tether.app.protocol.model.GitPanelStatus
import java.util.Locale

// GH #311 (v177): the git panel's client-side rules, a twin of the web's lib/git-panel-view.ts. No UI and no I/O, so the rules are
// unit-testable: the section split, the row words, the whole-file reasons and the sentence shown for each result.

/** The first server protocol that answers the git frames; a server below it gets the read view and is never sent one. */
const val GIT_PANEL_MIN_PROTOCOL = 177

/** The panel's writes are offered from this protocol on, for every session: a view-only session included (plain CLI parity). */
fun gitPanelSupported(serverProtocol: Int?): Boolean = serverProtocol != null && serverProtocol >= GIT_PANEL_MIN_PROTOCOL

/** The write fields the panel sends (the wire's `git-write` minus the envelope). */
data class GitWriteFields(
    val action: String,
    val paths: List<String>? = null,
    val all: String? = null,
    val hunk: ClientMessage.GitHunkRef? = null,
    val path: String? = null,
    val message: String? = null,
    val name: String? = null,
    val switchTo: Boolean? = null,
    val remote: String? = null,
) {
    fun frame(sessionId: String, requestId: String) =
        ClientMessage.GitWrite(sessionId, requestId, action, paths, all, hunk, path, message, name, switchTo, remote)
}

/** What a commit-message draft answered: the text, or the reason it could not. */
sealed interface GitDraftReply {
    data class Text(val text: String) : GitDraftReply
    data class Failed(val error: String) : GitDraftReply
}

/** The panel's calls for one session (hooks/use-tether.ts `gitApiFor`). Each resolves with the server's reply or a refusal-shaped stand-in. */
interface GitPanelApi {
    suspend fun status(): ServerMessage.GitStatus
    suspend fun branches(): ServerMessage.GitBranches
    suspend fun hunks(path: String, side: String, limit: Int? = null): ServerMessage.GitHunks
    suspend fun write(fields: GitWriteFields, requestId: String): ServerMessage.GitResult
    fun stop(requestId: String)
    suspend fun draftCommitMessage(): GitDraftReply

    companion object {
        val NOT_SENT_TEXT: String get() = tr("The secure link is reconnecting. Your input was not sent.")
        val TIMED_OUT_TEXT: String get() = tr("Git did not answer in time. Try again.")
        val DROPPED_TEXT: String get() = tr("The secure link dropped before git answered. Check the panel and try again.")

        /** Answers every call with a refusal, never touching the network (a client with no git panel). */
        val Unavailable: GitPanelApi = object : GitPanelApi {
            override suspend fun status() = ServerMessage.GitStatus("", null, ok = false, message = NOT_SENT_TEXT)
            override suspend fun branches() = ServerMessage.GitBranches("", null, ok = false, message = NOT_SENT_TEXT)
            override suspend fun hunks(path: String, side: String, limit: Int?) = ServerMessage.GitHunks("", null, ok = false, message = NOT_SENT_TEXT)
            override suspend fun write(fields: GitWriteFields, requestId: String) = ServerMessage.GitResult("", requestId, ok = false, message = NOT_SENT_TEXT)
            override fun stop(requestId: String) = Unit
            override suspend fun draftCommitMessage() = GitDraftReply.Failed(NOT_SENT_TEXT)
        }
    }
}

enum class GitSection(val side: String?) {
    Conflicted(null),
    Staged("staged"),
    Unstaged("unstaged"),
    Untracked(null);

    val title: String
        get() = when (this) {
            Conflicted -> tr("Conflicted")
            Staged -> tr("Staged")
            Unstaged -> tr("Not staged")
            Untracked -> tr("Untracked", ctx = "section")
        }
}

typealias GitSections = Map<GitSection, List<GitPanelFile>>

/** Conflicted first, then Staged / Not staged / Untracked. `MM` appears in both Staged and Not staged. */
fun gitSections(files: List<GitPanelFile>): GitSections {
    val out = GitSection.entries.associateWith { mutableListOf<GitPanelFile>() }
    for (file in files) {
        when {
            file.conflicted -> out.getValue(GitSection.Conflicted).add(file)
            file.x == "?" && file.y == "?" -> out.getValue(GitSection.Untracked).add(file)
            else -> {
                if (file.x != " " && file.x != "?") out.getValue(GitSection.Staged).add(file)
                if (file.y != " " && file.y != "?") out.getValue(GitSection.Unstaged).add(file)
            }
        }
    }
    return out
}

private val STAGED_WORD by perLanguage { mapOf("A" to tr("Added"), "M" to tr("Modified"), "D" to tr("Deleted"), "R" to tr("Renamed"), "C" to tr("Copied"), "T" to tr("Type changed")) }
private val UNSTAGED_WORD by perLanguage { mapOf("M" to tr("Modified"), "D" to tr("Deleted"), "T" to tr("Type changed")) }

/** The state as a word, never colour alone. */
fun gitRowWord(section: GitSection, file: GitPanelFile): String = when (section) {
    GitSection.Conflicted -> tr("Conflicted")
    GitSection.Untracked -> tr("New", ctx = "file")
    GitSection.Staged -> STAGED_WORD[file.x] ?: tr("Changed", ctx = "file")
    GitSection.Unstaged -> UNSTAGED_WORD[file.y] ?: tr("Changed", ctx = "file")
}

/** The one-line reason a file is taken whole (spec 5.2). */
fun gitWholeFileText(reason: String, modes: com.tether.app.protocol.model.GitFileModes?): String? = when (reason) {
    "untracked" -> tr("New file, staged as a whole. Hunks appear once git tracks it.")
    "renamed" -> tr("Renamed file, staged as a whole.")
    "deleted" -> tr("Deleted file, staged as a whole.")
    "binary" -> tr("Binary file, staged as a whole. No text diff.")
    "mode" -> tr("File mode changed ({old} → {next}), staged as a whole.", "old" to (modes?.old ?: "?"), "next" to (modes?.next ?: "?"))
    "submodule" -> tr("Submodule, staged as a whole.")
    "conflicted" -> tr("Resolve the conflict markers with the agent or in a terminal, then stage the file.")
    else -> null
}

/** A path split at its last slash: the directory (with its slash) and the file name. */
fun gitSplitPath(value: String): Pair<String, String> {
    val cut = value.lastIndexOf('/')
    return if (cut < 0) "" to value else value.substring(0, cut + 1) to value.substring(cut + 1)
}

/** Pull / push counts as the remote box line ("1 to push", "2 to pull", both). */
fun gitSyncText(status: GitPanelStatus): String = buildList {
    status.ahead?.takeIf { it > 0 }?.let { add(tr("{count} to push", "count" to it)) }
    status.behind?.takeIf { it > 0 }?.let { add(tr("{count} to pull", "count" to it)) }
}.joinToString(" · ")

/** "fetched 4 min ago" style text from a timestamp the panel itself recorded. */
fun gitAgo(then: Long?, now: Long): String {
    if (then == null) return tr("Not fetched yet")
    val seconds = maxOf(0L, Math.round((now - then) / 1000.0))
    if (seconds < 45) return tr("fetched just now")
    val minutes = Math.round(seconds / 60.0)
    if (minutes < 60) return tr("fetched {minutes} min ago", "minutes" to minutes)
    return trn(Math.round(minutes / 60.0).toInt(), "fetched {n} hour ago", "fetched {n} hours ago")
}

fun gitClock(ms: Long): String {
    val total = maxOf(0L, ms / 1000)
    return "${total / 60}:${(total % 60).toString().padStart(2, '0')}"
}

/** The success line for a remote or branch write; null when the write has no line (stage, unstage, discard). */
fun gitSuccessText(action: String, reply: ServerMessage.GitResult): String? {
    if (action == "commit" && reply.commit != null) return tr("Committed {sha} · {subject}", "sha" to reply.commit!!.sha.take(7), "subject" to reply.commit!!.subject)
    if (action == "fetch") {
        val f = reply.fetched
        val n = f?.newCommits
        if (f == null || n == null || n == 0) return tr("Fetched · nothing new")
        val upstream = f.upstream ?: return trn(n, "Fetched · {n} new commit", "Fetched · {n} new commits")
        return trn(n, "Fetched · {n} new commit on {upstream}", "Fetched · {n} new commits on {upstream}", "upstream" to upstream)
    }
    if (action == "pull") {
        val p = reply.pulled
        if (p == null || p.upToDate) return tr("Already up to date")
        return trn(p.commits, "Pulled {n} commit from {upstream}", "Pulled {n} commits from {upstream}", "upstream" to p.upstream)
    }
    if (action == "push") {
        val p = reply.pushed
        if (p == null || p.upToDate) return tr("Everything is already pushed")
        val to = p.upstream ?: tr("the remote")
        if (p.setUpstream) return tr("Pushed and set upstream to {to}", "to" to to)
        val commits = p.commits ?: return tr("Pushed commits to {to}", "to" to to)
        return trn(commits, "Pushed {n} commit to {to}", "Pushed {n} commits to {to}", "to" to to)
    }
    if (action == "switch" || action == "create") {
        val s = reply.switched ?: return null
        if (action == "create" && s.switchedTo == false) return tr("Created {branch}", "branch" to s.branch)
        return if (s.created) tr("Created and switched to {branch}", "branch" to s.branch) else tr("Switched to {branch}", "branch" to s.branch)
    }
    return null
}

/** The sentence shown for a refusal: the server's own sentence (an unknown code too), or a plain one when it sent none. */
fun gitFailureText(message: String?): String = message?.takeIf { it.isNotEmpty() } ?: tr("Git stopped with an error.")

/** The discard confirm's title, body and confirm word (spec 5.6). */
data class GitDiscardCopy(val title: String, val body: String, val warning: String?, val confirm: String)

fun gitDiscardCopy(path: String, untracked: Boolean, added: Int?, removed: Int?): GitDiscardCopy {
    val name = path.substringAfterLast('/')
    if (untracked) return GitDiscardCopy(tr("Delete {name}?", "name" to name), tr("{path} is not tracked by git, so deleting it cannot be undone.", "path" to path), null, tr("Delete file"))
    val body = if (added != null && removed != null) {
        trn(
            added,
            "This removes the unstaged edits in {path} ({n} line added, {removed} removed). Staged changes in this file are kept.",
            "This removes the unstaged edits in {path} ({n} lines added, {removed} removed). Staged changes in this file are kept.",
            "path" to path,
            "removed" to removed,
        )
    } else {
        tr("This removes the unstaged edits in {path}. Staged changes in this file are kept.", "path" to path)
    }
    return GitDiscardCopy(
        tr("Discard changes to {name}?", "name" to name),
        body,
        tr("Git cannot undo this."),
        tr("Discard changes"),
    )
}

/** Why Commit is disabled, drawn under the bar; null when it may run. */
fun gitCommitReason(stagedCount: Int, message: String): String? =
    if (stagedCount == 0) tr("Stage changes to commit") else if (message.isBlank()) tr("Write a commit message") else null

/** The operation warning under the remote box, or null. */
fun gitOperationText(status: GitPanelStatus): String? {
    val op = status.operation ?: return null
    return if (op == "merge") {
        trn(
            status.conflicted,
            "A merge is in progress ({n} conflicted file). Resolve the conflicts with the agent or in a terminal, then stage and commit here.",
            "A merge is in progress ({n} conflicted files). Resolve the conflicts with the agent or in a terminal, then stage and commit here.",
        )
    } else {
        tr("A {op} is in progress. Continue or abort it with the agent or in a terminal.", "op" to op)
    }
}

/** The "Showing the first N of M" line, or null when every file is listed. */
fun gitManyFilesText(status: GitPanelStatus): String? =
    if (status.totalFiles > status.files.size) {
        tr("Showing the first {shown} of {total} changed files. Stage all still covers every file.", "shown" to "%,d".format(I18n.locale(Locale.US), status.files.size), "total" to "%,d".format(I18n.locale(Locale.US), status.totalFiles))
    } else {
        null
    }

val GIT_OLD_SERVER_NOTICE: String get() = tr("Git actions need a newer Tether on the host. Changes are shown read-only until it is updated.")
val GIT_WORKING_NOTICE: String get() = tr("The agent is working in this folder. Your git actions still run now. If both use git at the same moment, git reports a lock and nothing is retried.")
val GIT_DETACHED_NOTICE: String get() = tr("Not on a branch. You can commit here, but to keep these commits, create a branch.")
