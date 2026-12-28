package com.tether.app.client

import com.tether.app.protocol.ClientMessage
import com.tether.app.protocol.ServerMessage
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.model.GitPanelFile
import com.tether.app.protocol.model.GitPanelStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

// GH #311 (v177): the git panel's state machine, a twin of components/git-panel.tsx. Reads come from the server's `git-status` /
// `git-hunks` / `git-branches` answers; every write is one `git-write` that answers with the fresh status. It re-reads when the
// server re-pushes the worktree summary ([refresh] on a new key) and after each write; there is no polling loop. A view-only session
// gets the same panel: the git actions are the operator's own, as in the plain CLI.

enum class GitTone { Ok, Err, Warn, Info }

/** An inline button on a notice. */
enum class GitSlotAction {
    Pull, Undo, CreateBranch;

    val label: String
        get() = when (this) {
            Pull -> tr("Pull")
            Undo -> tr("Undo")
            CreateBranch -> tr("Create branch here")
        }
}

/** A notice or result: our sentence first, git's own text in a disclosure. [zone]: "commit", "sec:<section>" or "hunk:<section>:<path>"; null = top. */
data class GitSlot(
    val tone: GitTone,
    val text: String,
    val zone: String? = null,
    val output: String? = null,
    val outputLabel: String? = null,
    /** [output] is a commit hook's, whatever [outputLabel] says. */
    val hookOutput: Boolean = false,
    val actions: List<GitSlotAction> = emptyList(),
)

sealed interface GitLoad {
    data object Loading : GitLoad
    data object Ready : GitLoad
    data class Error(val message: String) : GitLoad
    data object NotRepo : GitLoad
    data class Missing(val message: String) : GitLoad
}

/** One running commit / fetch / pull / push: its request id is what Stop sends. */
data class GitOp(val kind: String, val requestId: String, val startedAt: Long)

sealed interface GitHunkState {
    data object Loading : GitHunkState
    data class Error(val message: String) : GitHunkState
    data class Ready(val reply: ServerMessage.GitHunks) : GitHunkState
}

data class GitDiscardTarget(val path: String, val untracked: Boolean)

data class GitPanelUi(
    val load: GitLoad = GitLoad.Loading,
    val status: GitPanelStatus? = null,
    val slot: GitSlot? = null,
    val noRemote: Boolean = false,
    val knownRemotes: List<String>? = null,
    /** The polite live region's sentence ("Staged src/a.ts"). */
    val live: String = "",
    val busy: Set<String> = emptySet(),
    val op: GitOp? = null,
    val message: String = "",
    val drafting: Boolean = false,
    val expanded: Set<String> = emptySet(),
    val hunks: Map<String, GitHunkState> = emptyMap(),
    val limits: Map<String, Int> = emptyMap(),
    val lastFetched: Long? = null,
    val branchOpen: Boolean = false,
    /** "create:<name>" or the branch being switched to. */
    val picking: String? = null,
    val pickError: String? = null,
    val discard: GitDiscardTarget? = null,
    val discarding: Boolean = false,
    /** The remote picker's choices (a push that has no default remote). */
    val remotes: List<String>? = null,
) {
    val sections: GitSections get() = gitSections(status?.files.orEmpty())
}

fun gitHunkKey(section: GitSection, path: String) = "${section.name}:$path"

class GitPanelController(
    private val api: GitPanelApi,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
    private val newRequestId: () -> String = { "gp-${java.util.UUID.randomUUID()}" },
    private val onPushed: () -> Unit = {},
) {
    private val state = MutableStateFlow(GitPanelUi())
    val ui: StateFlow<GitPanelUi> = state.asStateFlow()
    private val seq = AtomicInteger(0)

    // ── reads ─────────────────────────────────────────────────────────────
    fun refresh() {
        scope.launch { refreshNow() }
    }

    suspend fun refreshNow() {
        val mine = seq.incrementAndGet()
        val reply = api.status()
        if (mine != seq.get()) return
        val fresh = reply.status
        if (reply.ok && fresh != null) {
            applyStatus(fresh)
            return
        }
        when (reply.code) {
            "not_a_repo" -> state.update { it.copy(load = GitLoad.NotRepo) }
            "git_missing" -> state.update { it.copy(load = GitLoad.Missing(gitFailureText(reply.message))) }
            else -> state.update { if (it.load == GitLoad.Ready) it else it.copy(load = GitLoad.Error(gitFailureText(reply.message))) }
        }
    }

    private fun applyStatus(fresh: GitPanelStatus) {
        var reload: List<Triple<GitSection, GitPanelFile, Int?>> = emptyList()
        state.update { cur ->
            val before = cur.status
            // A result belongs to the branch and commit it was made on: a read that finds another one drops it.
            val moved = before != null && (before.branch != fresh.branch || before.head != fresh.head)
            // Once a status shows an upstream there is a remote again: the no-remote refusal no longer applies.
            val noRemote = if (fresh.upstream != null) false else if (moved) false else cur.noRemote
            // A fresh status reloads every open row; a row whose file left its section closes.
            val present = HashMap<String, Pair<GitSection, GitPanelFile>>()
            for ((section, list) in gitSections(fresh.files)) for (f in list) present[gitHunkKey(section, f.path)] = section to f
            val kept = cur.expanded.filter { it in present }.toSet()
            reload = kept.mapNotNull { key -> present[key]?.let { (s, f) -> Triple(s, f, cur.limits[key]) } }
            cur.copy(status = fresh, load = GitLoad.Ready, slot = if (moved) null else cur.slot, noRemote = noRemote, expanded = kept)
        }
        for ((section, file, limit) in reload) scope.launch { fetchHunks(section, file, limit) }
    }

    private suspend fun fetchHunks(section: GitSection, file: GitPanelFile, limit: Int?) {
        val key = gitHunkKey(section, file.path)
        val reply = api.hunks(file.path, section.side ?: "unstaged", limit)
        val next = if (reply.ok || reply.hunks != null) GitHunkState.Ready(reply) else GitHunkState.Error(gitFailureText(reply.message))
        state.update { it.copy(hunks = it.hunks + (key to next)) }
    }

    fun toggle(section: GitSection, file: GitPanelFile) {
        val key = gitHunkKey(section, file.path)
        val opening = key !in state.value.expanded
        state.update { cur ->
            if (opening) cur.copy(expanded = cur.expanded + key, hunks = cur.hunks + (key to GitHunkState.Loading))
            else cur.copy(expanded = cur.expanded - key)
        }
        if (opening) scope.launch { fetchHunks(section, file, null) }
    }

    fun showMore(section: GitSection, file: GitPanelFile) {
        val key = gitHunkKey(section, file.path)
        state.update { it.copy(limits = it.limits + (key to HUNK_ALL)) }
        scope.launch { fetchHunks(section, file, HUNK_ALL) }
    }

    // ── writes ────────────────────────────────────────────────────────────
    private suspend fun write(fields: GitWriteFields, requestId: String = newRequestId()): ServerMessage.GitResult {
        val reply = api.write(fields, requestId)
        val fresh = reply.status
        if (reply.ok && fresh != null) {
            seq.incrementAndGet()
            applyStatus(fresh)
        } else {
            refresh()
        }
        return reply
    }

    private fun failure(reply: ServerMessage.GitResult, zone: String? = null, actions: List<GitSlotAction> = emptyList()) = GitSlot(
        tone = if (reply.code == "stopped") GitTone.Info else GitTone.Err,
        text = gitFailureText(reply.message),
        zone = zone,
        output = reply.output?.takeIf { it.isNotEmpty() },
        outputLabel = if (reply.output.isNullOrEmpty()) null else if (reply.code == "hook_refused") tr("Hook output") else tr("Git output"),
        hookOutput = !reply.output.isNullOrEmpty() && reply.code == "hook_refused",
        actions = actions,
    )

    private fun markBusy(keys: Collection<String>, on: Boolean) = state.update { cur -> cur.copy(busy = if (on) cur.busy + keys else cur.busy - keys.toSet()) }

    fun actOnFile(section: GitSection, file: GitPanelFile) {
        scope.launch {
            val key = gitHunkKey(section, file.path)
            val unstage = section == GitSection.Staged
            val paths = if (unstage && file.orig != null) listOf(file.orig!!, file.path) else listOf(file.path)
            markBusy(listOf(key), true)
            val reply = write(GitWriteFields(if (unstage) "unstage" else "stage", paths = paths))
            markBusy(listOf(key), false)
            if (reply.ok) state.update { it.copy(slot = null, live = if (unstage) tr("Unstaged {path}", "path" to file.path) else tr("Staged {path}", "path" to file.path)) }
            else state.update { it.copy(slot = failure(reply, "sec:${section.name}")) }
        }
    }

    fun actOnAll(section: GitSection) {
        scope.launch {
            val staged = section == GitSection.Staged
            val all = if (staged) "staged" else if (section == GitSection.Untracked) "untracked" else "unstaged"
            val reply = write(GitWriteFields(if (staged) "unstage" else "stage", all = all))
            if (reply.ok) state.update { it.copy(slot = null, live = if (staged) tr("Unstaged everything") else tr("Staged everything")) }
            else state.update { it.copy(slot = failure(reply, "sec:${section.name}")) }
        }
    }

    fun actOnHunk(section: GitSection, file: GitPanelFile, index: Int, hash: String) {
        val side = section.side ?: return
        scope.launch {
            val reply = write(GitWriteFields(if (side == "staged") "unstage" else "stage", hunk = ClientMessage.GitHunkRef(file.path, side, index, hash)))
            if (reply.ok) {
                val live = if (side == "staged") tr("Unstaged a hunk of {path}", "path" to file.path) else tr("Staged a hunk of {path}", "path" to file.path)
                state.update { it.copy(slot = null, live = live) }
            } else {
                val key = gitHunkKey(section, file.path)
                state.update { it.copy(slot = failure(reply, "hunk:$key")) }
                fetchHunks(section, file, state.value.limits[key])
            }
        }
    }

    fun setMessage(text: String) = state.update { cur ->
        cur.copy(message = text, slot = if (cur.slot?.actions?.contains(GitSlotAction.Undo) == true) null else cur.slot)
    }

    fun commit() {
        val cur = state.value
        if (cur.op != null || cur.message.isBlank() || cur.sections.getValue(GitSection.Staged).isEmpty()) return
        scope.launch {
            val requestId = newRequestId()
            state.update { it.copy(op = GitOp("commit", requestId, clock()), slot = null) }
            val reply = write(GitWriteFields("commit", message = state.value.message), requestId)
            state.update { it.copy(op = null) }
            if (reply.ok) {
                state.update {
                    it.copy(
                        message = "",
                        slot = GitSlot(
                            GitTone.Ok, gitSuccessText("commit", reply) ?: tr("Committed."), "commit",
                            output = reply.output?.takeIf { o -> o.isNotEmpty() }, outputLabel = tr("Hook output"), hookOutput = true,
                        ),
                    )
                }
            } else {
                state.update { it.copy(slot = failure(reply, "commit")) }
            }
        }
    }

    fun remote(kind: String, picked: String? = null) {
        if (state.value.op != null) return
        scope.launch {
            val requestId = newRequestId()
            state.update { it.copy(op = GitOp(kind, requestId, clock()), slot = null) }
            val reply = write(GitWriteFields(kind, remote = picked), requestId)
            state.update { it.copy(op = null) }
            if (reply.ok) {
                state.update {
                    it.copy(
                        lastFetched = if (kind == "fetch") clock() else it.lastFetched,
                        slot = GitSlot(GitTone.Ok, gitSuccessText(kind, reply) ?: tr("Done."), output = reply.output?.takeIf { o -> o.isNotEmpty() }),
                    )
                }
                if (kind == "push") onPushed()
                return@launch
            }
            if (reply.code == "no_remote") {
                state.update { it.copy(noRemote = true) }
                return@launch
            }
            val remotes = reply.remotes
            if (reply.code == "remote_needed" && !remotes.isNullOrEmpty()) {
                state.update { it.copy(remotes = remotes, knownRemotes = remotes) }
                return@launch
            }
            state.update { it.copy(slot = failure(reply, actions = if (reply.code == "push_rejected") listOf(GitSlotAction.Pull) else emptyList())) }
        }
    }

    fun cancelRemotePicker() = state.update { it.copy(remotes = null) }

    /** Stop sends `git-stop` with the running request's id: the commit, fetch, pull or push that carries it. */
    fun stop() {
        state.value.op?.let { api.stop(it.requestId) }
    }

    fun requestDiscard(path: String, untracked: Boolean) = state.update { it.copy(discard = GitDiscardTarget(path, untracked)) }

    fun cancelDiscard() = state.update { if (it.discarding) it else it.copy(discard = null) }

    /** Runs only after the confirm: a discard cannot be undone, and nothing else sends it. */
    fun confirmDiscard() {
        val target = state.value.discard ?: return
        scope.launch {
            state.update { it.copy(discarding = true) }
            val reply = write(GitWriteFields("discard", path = target.path))
            state.update { it.copy(discarding = false, discard = null) }
            if (reply.ok) {
                state.update { it.copy(slot = null, live = if (target.untracked) tr("Deleted {path}", "path" to target.path) else tr("Discarded changes to {path}", "path" to target.path)) }
            } else {
                state.update { it.copy(slot = failure(reply, "sec:${if (target.untracked) GitSection.Untracked.name else GitSection.Unstaged.name}")) }
            }
        }
    }

    // ── branches ──────────────────────────────────────────────────────────
    fun openBranch() = state.update { it.copy(branchOpen = true) }

    fun closeBranch() = state.update { it.copy(branchOpen = false, pickError = null) }

    suspend fun loadBranches(): ServerMessage.GitBranches = api.branches()

    fun pickBranch(kind: String, name: String) {
        scope.launch {
            state.update { it.copy(picking = if (kind == "create") "create:$name" else name, pickError = null) }
            val reply = write(GitWriteFields(kind, name = name))
            state.update { it.copy(picking = null) }
            if (reply.ok) {
                state.update { it.copy(branchOpen = false, slot = GitSlot(GitTone.Ok, gitSuccessText(kind, reply) ?: tr("Switched."))) }
            } else {
                state.update { it.copy(pickError = gitFailureText(reply.message) + (reply.output?.takeIf { o -> o.isNotEmpty() }?.let { "\n$it" } ?: "")) }
            }
        }
    }

    // ── draft, notices ────────────────────────────────────────────────────
    private var undoText: String? = null

    fun draft() {
        if (state.value.drafting) return
        scope.launch {
            state.update { it.copy(drafting = true) }
            val before = state.value.message
            val result = api.draftCommitMessage()
            state.update { it.copy(drafting = false) }
            when (result) {
                is GitDraftReply.Text -> {
                    undoText = before
                    state.update {
                        it.copy(
                            message = result.text,
                            slot = if (before.isNotBlank()) GitSlot(GitTone.Info, tr("Replaced your message with the draft."), "commit", actions = listOf(GitSlotAction.Undo)) else null,
                        )
                    }
                }
                is GitDraftReply.Failed -> state.update {
                    it.copy(slot = GitSlot(GitTone.Err, tr("The draft could not be generated."), "commit", output = result.error, outputLabel = tr("Details")))
                }
            }
        }
    }

    fun onSlotAction(action: GitSlotAction) {
        when (action) {
            GitSlotAction.Pull -> remote("pull")
            GitSlotAction.Undo -> state.update { it.copy(message = undoText.orEmpty(), slot = null) }
            GitSlotAction.CreateBranch -> openBranch()
        }
    }

    /** Refresh pressed: the sentence and the no-remote state are dropped, then the status is read again. */
    fun refreshPressed() {
        state.update { it.copy(slot = null, noRemote = false) }
        refresh()
    }

    companion object {
        const val HUNK_ALL = 5000
    }
}
