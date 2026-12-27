package com.tether.app.ui.inspector

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Globe
import com.composables.icons.lucide.Lucide
import com.tether.app.client.GIT_DETACHED_NOTICE
import com.tether.app.client.GIT_OLD_SERVER_NOTICE
import com.tether.app.client.GIT_WORKING_NOTICE
import com.tether.app.client.GitDiscardTarget
import com.tether.app.client.GitHunkState
import com.tether.app.client.GitLoad
import com.tether.app.client.GitOp
import com.tether.app.client.GitPanelApi
import com.tether.app.client.GitPanelController
import com.tether.app.client.GitPanelUi
import com.tether.app.client.GitSection
import com.tether.app.client.GitSlot
import com.tether.app.client.GitSlotAction
import com.tether.app.client.GitTone
import com.tether.app.client.gitAgo
import com.tether.app.client.gitClock
import com.tether.app.client.gitCommitReason
import com.tether.app.client.gitDiscardCopy
import com.tether.app.client.gitHunkKey
import com.tether.app.client.gitManyFilesText
import com.tether.app.client.gitOperationText
import com.tether.app.client.gitRowWord
import com.tether.app.client.gitSplitPath
import com.tether.app.client.gitSyncText
import com.tether.app.client.gitWholeFileText
import com.tether.app.protocol.ServerMessage
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn
import com.tether.app.protocol.model.GitBranchList
import com.tether.app.protocol.model.GitPanelFile
import com.tether.app.protocol.model.GitPanelStatus
import com.tether.app.ui.components.SpinningIcon
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.shell.cssText
import com.tether.app.ui.text.codeText
import com.tether.app.ui.text.proseText
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import kotlinx.coroutines.delay

/*
 * GH #311 (v177): the git panel in the Inspector's Repository band, a twin of the web's components/git-panel.tsx (and its parts and
 * dialogs). One column: no child widens it (every row weights its text and ellipsizes, a diff scrolls inside its hunk). Targets are
 * 48 dp (a 40 dp key inside a 48 dp touch area). The rules and sentences live in :core:net (GitPanel.kt); the state in
 * GitPanelController. Server text (paths, branch names, git output) goes through SafeText.
 */

object GitTags {
    const val Panel = "git-panel"
    const val Notice = "git-notice"
    const val OldServerNotice = "git-old-server-notice"
    const val Refresh = "git-refresh"
    const val Branch = "git-branch-button"
    const val Fetch = "git-fetch"
    const val Pull = "git-pull"
    const val Push = "git-push"
    const val Stop = "git-stop"
    const val StageAll = "git-stage-all"
    const val Commit = "git-commit"
    const val CommitReason = "git-commit-reason"
    const val Message = "git-message"
    const val Draft = "git-draft"
    const val DiscardOpen = "git-discard-open"
    const val DiscardConfirm = "git-discard-confirm"
    const val DiscardCancel = "git-discard-cancel"
    const val Slot = "git-slot"
    const val BranchSheet = "git-branch-sheet"
    fun row(section: GitSection, path: String) = "git-row:${section.name}:$path"
    fun act(section: GitSection, path: String) = "git-act:${section.name}:$path"
    fun hunkAct(index: Int) = "git-hunk-act:$index"
    fun branchRow(name: String) = "git-branch-row:$name"
}

/** What the Repository band needs to run the git panel for one session. */
class GitPanelSource(
    val api: GitPanelApi,
    /** The server's protocol version: the panel's writes are offered from 177 on, for every session (view-only included). */
    val protocol: Int?,
    val repoName: String,
    /** The session worktree's own branch, or null for the session folder. */
    val isolatedBranch: String?,
    /** The agent's turn is running. */
    val working: Boolean,
    /** A new value re-reads the status (the worktree summary the server re-pushes). */
    val refreshKey: Any?,
    /** "Draft message" is shown (the server's metadata generation is on and the session is not read-only). */
    val draftEnabled: Boolean,
    val onPushed: () -> Unit = {},
    /** The branch the session row already knows, drawn while the status loads. */
    val knownBranch: String? = null,
)

private val Col = 48.dp

@Composable
private fun small() = cssText(LocalTetherTypography.current.ui, 0.74f, 400, lineHeight = 1.4f)

@Composable
private fun monoText(rem: Float = 0.72f, weight: Int = 400) = cssText(LocalTetherTypography.current.mono, rem, weight)

// --- The entry points -----------------------------------------------------------------------------

/** The panel of a server that answers the git frames. Falls back to [fallback] when the folder is not a repository. */
@Composable
internal fun GitPanelBand(source: GitPanelSource, fallback: @Composable () -> Unit, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val controller = remember(source.api) { GitPanelController(source.api, scope, onPushed = source.onPushed) }
    LaunchedEffect(controller, source.refreshKey) { controller.refresh() }
    val ui by controller.ui.collectAsState()
    if (ui.load == GitLoad.NotRepo) {
        fallback()
        return
    }
    GitPanelView(ui, controller, source, modifier)
}

/** The notice of a server below 177: our sentence, then the changes read-only (the caller draws the list). */
@Composable
internal fun GitOldServerNotice(modifier: Modifier = Modifier) {
    GitNote(GitSlot(GitTone.Info, GIT_OLD_SERVER_NOTICE), modifier = modifier.testTag(GitTags.OldServerNotice))
}

// --- The panel -----------------------------------------------------------------------------------

@Composable
internal fun GitPanelView(ui: GitPanelUi, c: GitPanelController, source: GitPanelSource, modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    val now by produceState(initialValue = System.currentTimeMillis(), ui.op) {
        value = System.currentTimeMillis()
        while (ui.op != null) {
            delay(1000)
            value = System.currentTimeMillis()
        }
    }
    val status = ui.status
    val sections = ui.sections
    val loading = ui.load == GitLoad.Loading
    val detached = status?.detached == true
    val branchName = if (status != null) status.branch else source.knownBranch
    val staged = sections.getValue(GitSection.Staged)
    val hasChanges = (status?.files?.size ?: 0) > 0
    val op = ui.op
    val remoteOp = op?.takeIf { it.kind != "commit" }
    val elapsed = op?.let { gitClock(now - it.startedAt) } ?: ""
    val stopVisible = op != null && (op.kind == "commit" || now - op.startedAt >= 5000)

    // Where the slot's sentence is drawn: under the control that set it when that spot is on screen, otherwise at the top.
    val zone = ui.slot?.zone
    val placedAtZone = run {
        val slot = ui.slot
        if (slot == null || status == null || zone == null) return@run false
        when {
            zone == "commit" -> status.files.isNotEmpty()
            zone.startsWith("sec:") -> status.files.isNotEmpty() && (zone == "sec:Staged" || sections.getValue(GitSection.valueOf(zone.removePrefix("sec:"))).isNotEmpty())
            else -> {
                val target = zone.removePrefix("hunk:")
                val at = target.indexOf(':')
                target in ui.expanded && sections.getValue(GitSection.valueOf(target.substring(0, at))).any { it.path == target.substring(at + 1) }
            }
        }
    }
    val topSlot = ui.slot?.takeIf { !placedAtZone }
    fun slotAt(z: String) = ui.slot?.takeIf { placedAtZone && zone == z }

    Column(modifier.fillMaxWidth().testTag(GitTags.Panel), verticalArrangement = Arrangement.spacedBy(t.css.spaceMd)) {
        // Head: the label and Refresh.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                tr("REPOSITORY"),
                style = cssText(LocalTetherTypography.current.ui, 0.66f, 720, trackingEm = 0.07f),
                color = t.muted,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            GitIconKey(TetherIcons.RefreshCw, tr("Refresh repository status"), Modifier.testTag(GitTags.Refresh)) { c.refreshPressed() }
        }
        Box(Modifier.semantics { liveRegion = LiveRegionMode.Polite; contentDescription = ui.live }.size(0.dp))
        if (loading) Box(Modifier.semantics { contentDescription = tr("Reading git status…") }.size(0.dp))

        if (branchName != null || detached) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm)) {
                Icon(TetherIcons.GitBranch, null, tint = t.muted, modifier = Modifier.size(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        codeText(if (detached) tr("Detached at {take}", "take" to (status?.head ?: "").take(7)) else branchName.orEmpty()),
                        style = monoText(0.8f, 500), color = t.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        codeText(gitHeadPlace(source.isolatedBranch != null, source.repoName)),
                        style = small(), color = t.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!loading && ui.load == GitLoad.Ready) {
                    GitButton(tr("Branch"), { c.openBranch() }, Modifier.testTag(GitTags.Branch), trailing = TetherIcons.ChevronDown)
                }
            }
        }

        (ui.load as? GitLoad.Missing)?.let { GitNote(GitSlot(GitTone.Warn, it.message)) }
        (ui.load as? GitLoad.Error)?.let { GitNote(GitSlot(GitTone.Err, tr("Couldn't read git status.")), onRetry = { c.refresh() }) }

        if (ui.load !is GitLoad.Missing && (loading || status != null)) {
            RemoteBox(ui, c, status, branchName, loading, detached, now, elapsed, remoteOp, stopVisible)
        }

        if (source.working) GitNote(GitSlot(GitTone.Info, GIT_WORKING_NOTICE), dot = true)
        if (detached) GitNote(GitSlot(GitTone.Warn, GIT_DETACHED_NOTICE, actions = listOf(GitSlotAction.CreateBranch)), onAction = c::onSlotAction)
        status?.let { gitOperationText(it) }?.let { GitNote(GitSlot(GitTone.Warn, it)) }
        topSlot?.let { GitNote(it, onAction = c::onSlotAction) }

        if (loading) Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(t.css.spaceSm)) { repeat(3) { Skeleton() } }

        if (status != null && !hasChanges) {
            Text(tr("No changes. The working tree matches the last commit."), style = small(), color = t.muted)
        }
        if (status != null && hasChanges) {
            gitManyFilesText(status)?.let { Text(it, style = small(), color = t.muted) }
            SectionView(GitSection.Conflicted, ui, c, ::slotAt, always = false)
            SectionView(GitSection.Staged, ui, c, ::slotAt, always = true)
            CommitBox(ui, c, source, staged.size, op, elapsed, stopVisible, slotAt("commit"))
            SectionView(GitSection.Unstaged, ui, c, ::slotAt, always = false)
            SectionView(GitSection.Untracked, ui, c, ::slotAt, always = false)
        }
    }

    if (ui.branchOpen) BranchSheet(ui, c, source, status)
    ui.discard?.let { DiscardDialog(it, ui, c) }
    ui.remotes?.let { RemotePicker(it, c) }
}

// --- Counted and merged texts -------------------------------------------------------------------

internal fun gitHeadPlace(worktree: Boolean, repo: String): String =
    if (worktree) tr("Session worktree · {repo}", "repo" to repo) else tr("Session folder · {repo}", "repo" to repo)

internal fun gitSheetPlace(worktree: Boolean, repo: String): String =
    if (worktree) tr("{repo} · session worktree", "repo" to repo) else tr("{repo} · session folder", "repo" to repo)

/** [kind] is the running remote operation: "fetch", "pull" or "push". */
internal fun gitRemoteRunning(kind: String, elapsed: String): String = when (kind) {
    "fetch" -> tr("Fetching… {elapsed}", "elapsed" to elapsed)
    "pull" -> tr("Pulling… {elapsed}", "elapsed" to elapsed)
    else -> tr("Pushing… {elapsed}", "elapsed" to elapsed)
}

internal fun gitRowDescription(word: String, path: String, staged: Boolean): String =
    if (staged) tr("{word}, {path}, staged", "word" to word, "path" to path)
    else tr("{word}, {path}, not staged", "word" to word, "path" to path)

internal fun gitRowActionDescription(section: GitSection, path: String): String = when (section) {
    GitSection.Conflicted -> tr("Mark resolved: stage {path}", "path" to path)
    GitSection.Staged -> tr("Unstage {path}", "path" to path)
    else -> tr("Stage {path}", "path" to path)
}

internal fun gitHunkActionLabel(staged: Boolean, number: Int, path: String): String =
    if (staged) tr("Unstage hunk {number} of {path}", "number" to number, "path" to path)
    else tr("Stage hunk {number} of {path}", "number" to number, "path" to path)

internal fun gitHunkCount(n: Int): String = trn(n, "{n} hunk", "{n} hunks")

internal fun gitCommitLabel(n: Int): String = trn(n, "Commit {n} file", "Commit {n} files")

internal fun gitLargeDiffNote(n: Int): String =
    trn(n, "This file's diff is large. Showing the first {n} hunks.", "This file's diff is large. Showing the first {n} hunks.")

internal fun gitToPush(n: Int): String = trn(n, "{n} to push", "{n} to push")

internal fun gitToPull(n: Int): String = trn(n, "{n} to pull", "{n} to pull")

/** [sha] is the short commit id, when the head is known. */
internal fun gitCreateFrom(branch: String, sha: String?): String =
    if (sha == null) tr("From {branch}, then switch to it", "branch" to branch)
    else tr("From {branch} ({sha}), then switch to it", "branch" to branch, "sha" to sha)

// --- Remote box ----------------------------------------------------------------------------------

@Composable
private fun RemoteBox(
    ui: GitPanelUi, c: GitPanelController, status: GitPanelStatus?, branchName: String?, loading: Boolean, detached: Boolean,
    now: Long, elapsed: String, remoteOp: GitOp?, stopVisible: Boolean,
) {
    val t = LocalTetherTokens.current
    val shape = RoundedCornerShape(t.radiusMd)
    val upstream = status?.upstream
    val busy = ui.op != null
    fun disabled(which: String): Boolean {
        if (status == null) return false
        if (busy) return true
        if (ui.noRemote) return true
        if (detached) return which != "fetch"
        return which == "pull" && upstream == null
    }
    val noRemoteHint = status != null && upstream == null && !detached && status.branch != null && !ui.noRemote
    val hintRemote = if (ui.knownRemotes != null && "origin" !in ui.knownRemotes!!) null else "origin"
    Column(
        Modifier.fillMaxWidth().background(t.css.bgRaised, shape).border(1.dp, t.line, shape).padding(t.css.spaceMd),
        verticalArrangement = Arrangement.spacedBy(t.css.spaceSm),
    ) {
        // The upstream is code (mono); the state words are prose (the UI face).
        val mono = monoText(0.72f).toSpanStyle()
        val lineText = when {
            loading -> buildAnnotatedString { withStyle(mono) { append(codeText(branchName ?: "…")) }; append(tr(" · Reading status…")) }
            detached -> AnnotatedString(tr("No branch to push"))
            ui.noRemote -> AnnotatedString(tr("No remote configured. Add one with git remote add."))
            upstream == null -> AnnotatedString(tr("Not on a remote yet"))
            else -> buildAnnotatedString {
                withStyle(mono) { append(codeText(upstream)) }
                append("  ${(status?.let(::gitSyncTextOrNull) ?: tr("Up to date"))} · ${gitAgo(ui.lastFetched, now)}")
            }
        }
        Text(lineText, style = small().copy(fontSize = monoText(0.72f).fontSize), color = t.ink)
        if (noRemoteHint && !loading) {
            Text(
                if (hintRemote != null) tr("Push sets {hintRemote}/{branch} as this branch's upstream.", "hintRemote" to hintRemote, "branch" to status?.branch) else tr("Push sets this branch's upstream on the remote you pick."),
                style = small(), color = t.muted,
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm)) {
            GitButton(
                if (remoteOp?.kind == "fetch") tr("Fetching…") else tr("Fetch"), { c.remote("fetch") }, Modifier.weight(1f).testTag(GitTags.Fetch), fill = true,
                enabled = !disabled("fetch"), busy = remoteOp?.kind == "fetch",
            )
            GitButton(
                if (remoteOp?.kind == "pull") tr("Pulling…") else tr("Pull"), { c.remote("pull") }, Modifier.weight(1f).testTag(GitTags.Pull), fill = true,
                enabled = !disabled("pull"), busy = remoteOp?.kind == "pull",
            )
            GitButton(
                if (remoteOp?.kind == "push") tr("Pushing…") else tr("Push"), { c.remote("push") }, Modifier.weight(1f).testTag(GitTags.Push), fill = true,
                enabled = !disabled("push"), busy = remoteOp?.kind == "push",
                count = if (!loading && remoteOp?.kind != "push") status?.ahead?.takeIf { it > 0 }?.toString() else null,
            )
        }
        if (upstream == null && !detached && !loading) {
            Box(Modifier.semantics { contentDescription = tr("This branch has no upstream to pull from. Push it first to set one.") }.size(0.dp))
        }
        if (remoteOp != null) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(gitRemoteRunning(remoteOp.kind, elapsed), style = monoText(0.72f), color = t.muted, modifier = Modifier.weight(1f))
                if (stopVisible) GitButton(tr("Stop"), { c.stop() }, Modifier.testTag(GitTags.Stop), icon = TetherIcons.X, text = true)
            }
        }
    }
}

private fun gitSyncTextOrNull(status: GitPanelStatus): String? = gitSyncText(status).ifEmpty { null }

// --- Sections and rows --------------------------------------------------------------------------

@Composable
private fun SectionView(section: GitSection, ui: GitPanelUi, c: GitPanelController, slotAt: (String) -> GitSlot?, always: Boolean) {
    val t = LocalTetherTokens.current
    val list = ui.sections.getValue(section)
    if (list.isEmpty() && !always) return
    val allAction = when (section) { GitSection.Conflicted -> null; GitSection.Staged -> tr("Unstage all"); else -> tr("Stage all") }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(t.css.spaceXs)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }, horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm), verticalAlignment = Alignment.CenterVertically) {
                Text(section.title, style = cssText(LocalTetherTypography.current.ui, 0.8f, 700), color = t.ink)
                Text("${list.size}", style = monoText(0.72f), color = t.muted)
            }
            if (allAction != null && list.isNotEmpty()) GitButton(allAction, { c.actOnAll(section) }, Modifier.testTag("${GitTags.StageAll}:${section.name}"), text = true)
        }
        slotAt("sec:${section.name}")?.let { GitNote(it, onAction = c::onSlotAction) }
        if (list.isEmpty()) {
            Text(tr("Nothing staged. Stage files or hunks below to commit them."), style = small(), color = t.muted)
        } else {
            val shape = RoundedCornerShape(t.radiusMd)
            Column(Modifier.fillMaxWidth().clip(shape).border(1.dp, t.line, shape).background(t.css.bgRaised)) {
                list.forEachIndexed { i, file ->
                    if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(t.line))
                    FileRow(section, file, ui, c, slotAt)
                }
            }
        }
    }
}

@Composable
private fun FileRow(section: GitSection, file: GitPanelFile, ui: GitPanelUi, c: GitPanelController, slotAt: (String) -> GitSlot?) {
    val t = LocalTetherTokens.current
    val key = gitHunkKey(section, file.path)
    val open = key in ui.expanded
    val busy = key in ui.busy
    val word = gitRowWord(section, file)
    val verb = if (section == GitSection.Staged) tr("Unstage") else tr("Stage")
    val display = file.orig?.let { "$it → ${file.path}" } ?: file.path
    Column(Modifier.fillMaxWidth().then(if (open) Modifier.background(t.css.bgCode) else Modifier)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 4.dp, end = t.css.spaceSm).testTag(GitTags.row(section, file.path)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier
                    .weight(1f)
                    .clickable(role = Role.Button, onClickLabel = if (open) tr("Hide changes") else tr("Show changes")) { c.toggle(section, file) }
                    .semantics(mergeDescendants = true) {
                        contentDescription = gitRowDescription(word, file.path, section == GitSection.Staged)
                        stateDescription = if (open) tr("Expanded") else tr("Collapsed")
                    }
                    .heightIn(min = 56.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(if (open) TetherIcons.ChevronDown else TetherIcons.ChevronRight, null, tint = t.muted, modifier = Modifier.size(18.dp))
                Column(Modifier.weight(1f)) {
                    Text(word.uppercase(), style = cssText(LocalTetherTypography.current.ui, 0.66f, 700, trackingEm = 0.03f), color = t.muted)
                    PathText(display)
                }
            }
            GitButton(
                if (section == GitSection.Conflicted) tr("Stage") else verb, { c.actOnFile(section, file) }, Modifier.testTag(GitTags.act(section, file.path)),
                enabled = !busy, busy = busy, description = gitRowActionDescription(section, file.path),
            )
        }
        if (open) FileWell(section, file, ui, c, slotAt("hunk:$key"))
    }
}

@Composable
private fun PathText(value: String) {
    val t = LocalTetherTokens.current
    val (dir, name) = gitSplitPath(value)
    val text = buildAnnotatedString {
        withStyle(SpanStyle(color = t.muted)) { append(codeText(dir)) }
        withStyle(SpanStyle(color = t.ink)) { append(codeText(name)) }
    }
    Text(text, style = monoText(0.78f), maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun FileWell(section: GitSection, file: GitPanelFile, ui: GitPanelUi, c: GitPanelController, note: GitSlot?) {
    val t = LocalTetherTokens.current
    val key = gitHunkKey(section, file.path)
    val state = ui.hunks[key]
    Column(Modifier.fillMaxWidth().padding(t.css.spaceSm), verticalArrangement = Arrangement.spacedBy(t.css.spaceSm)) {
        note?.let { GitNote(it, onAction = c::onSlotAction) }
        HunkWell(section, file, state, c)
        if (section == GitSection.Unstaged || section == GitSection.Untracked) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                GitButton(
                    if (section == GitSection.Untracked) tr("Delete file…") else tr("Discard changes…"),
                    { c.requestDiscard(file.path, section == GitSection.Untracked) },
                    Modifier.testTag(GitTags.DiscardOpen), danger = true, text = true,
                )
                Spacer(Modifier.weight(1f))
                val total = (state as? GitHunkState.Ready)?.reply?.total
                if (total != null && total > 0) Text(gitHunkCount(total), style = small(), color = t.muted)
            }
        }
    }
}

@Composable
private fun HunkWell(section: GitSection, file: GitPanelFile, state: GitHunkState?, c: GitPanelController) {
    val t = LocalTetherTokens.current
    when (state) {
        null, GitHunkState.Loading -> Text(tr("Loading diff…"), style = small(), color = t.muted)
        is GitHunkState.Error -> Text(proseText(state.message), style = small(), color = t.danger, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive })
        is GitHunkState.Ready -> {
            val reply = state.reply
            if (!reply.ok) {
                Text(proseText(reply.message ?: tr("The diff could not be read.")), style = small(), color = t.danger)
                return
            }
            val whole = reply.wholeFile
            val hunks = reply.hunks.orEmpty()
            val wholeOnly = whole != null && whole != "deleted"
            whole?.let { w -> gitWholeFileText(w, reply.modes)?.let { Text(it, style = small(), color = t.muted) } }
            if (whole == "untracked" && !reply.preview.isNullOrEmpty()) HunkCard(null, reply.preview!!.map { "+$it" }, null, null)
            if (!wholeOnly) {
                for (h in hunks) {
                    HunkCard(
                        h.header, h.lines,
                        if (whole == null && section.side != null) (if (section.side == "staged") tr("Unstage hunk") else tr("Stage hunk")) else null,
                        if (whole == null && section.side != null) ({ c.actOnHunk(section, file, h.index, h.hash) }) else null,
                        tag = GitTags.hunkAct(h.index), actionLabel = gitHunkActionLabel(section.side == "staged", h.index + 1, file.path),
                    )
                }
            }
            if (whole == null && hunks.isEmpty() && section != GitSection.Conflicted) Text(tr("No textual changes."), style = small(), color = t.muted)
            if (!wholeOnly && (reply.total ?: 0) > hunks.size) {
                Text(gitLargeDiffNote(hunks.size), style = small(), color = t.muted)
                GitButton(tr("Show more"), { c.showMore(section, file) })
            }
        }
    }
}

@Composable
private fun HunkCard(header: String?, lines: List<String>, action: String?, onAction: (() -> Unit)?, tag: String? = null, actionLabel: String? = null) {
    val t = LocalTetherTokens.current
    val shape = RoundedCornerShape(t.radiusMd)
    Column(Modifier.fillMaxWidth().clip(shape).border(1.dp, t.line, shape).background(t.css.bgRaised)) {
        if (header != null) {
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = t.css.spaceMd, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(codeText(header), style = monoText(0.72f), color = t.css.accent, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (action != null && onAction != null) GitButton(action, onAction, Modifier.then(if (tag != null) Modifier.testTag(tag) else Modifier), description = actionLabel)
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(t.line))
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val viewport = maxWidth
            Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                Column(Modifier.width(IntrinsicSize.Max).widthIn(min = viewport).padding(vertical = 4.dp)) {
                    for (line in lines) {
                        val bg = if (line.startsWith("+")) t.diffAddBg else if (line.startsWith("-")) t.diffDelBg else Color.Transparent
                        val ink = if (line.startsWith("+")) t.diffAddInk else if (line.startsWith("-")) t.diffDelInk else t.muted
                        Text(
                            codeText(line.ifEmpty { " " }), style = monoText(0.72f).copy(lineHeight = androidx.compose.ui.unit.TextUnit.Unspecified), color = ink,
                            softWrap = false, modifier = Modifier.fillMaxWidth().background(bg).padding(horizontal = t.css.spaceSm),
                        )
                    }
                }
            }
        }
    }
}

// --- Commit box ---------------------------------------------------------------------------------

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CommitBox(ui: GitPanelUi, c: GitPanelController, source: GitPanelSource, stagedCount: Int, op: GitOp?, elapsed: String, stopVisible: Boolean, note: GitSlot?) {
    val t = LocalTetherTokens.current
    val committing = op?.kind == "commit"
    val reason = gitCommitReason(stagedCount, ui.message)
    val shape = RoundedCornerShape(t.radiusLg)
    Column(Modifier.fillMaxWidth().imePadding(), verticalArrangement = Arrangement.spacedBy(t.css.spaceSm)) {
        Column(Modifier.fillMaxWidth().border(1.dp, t.css.lineStrong, shape).clip(shape).background(t.css.bgRaised)) {
            Text(tr("Commit message"), style = cssText(LocalTetherTypography.current.ui, 0.74f, 650), color = t.muted, modifier = Modifier.padding(start = t.css.spaceMd, top = t.css.spaceSm))
            OutlinedTextField(
                value = ui.message,
                onValueChange = c::setMessage,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp).testTag(GitTags.Message),
                textStyle = cssText(LocalTetherTypography.current.ui, 1.0f, 400),
                minLines = 3,
                maxLines = 10,
                placeholder = { Text(tr("Describe the change"), style = cssText(LocalTetherTypography.current.ui, 1.0f, 400), color = t.faint) },
                // Enter is a newline.
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
                colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.Transparent, unfocusedBorderColor = Color.Transparent,
                    focusedTextColor = t.ink, unfocusedTextColor = t.ink, cursorColor = t.css.accent,
                ),
            )
            Box(Modifier.fillMaxWidth().height(1.dp).background(t.line))
            Row(Modifier.fillMaxWidth().padding(horizontal = t.css.spaceMd), verticalAlignment = Alignment.CenterVertically) {
                Box {
                    when {
                        committing -> GitButton(tr("Stop"), { c.stop() }, Modifier.testTag(GitTags.Stop), icon = TetherIcons.X)
                        source.draftEnabled -> GitButton(
                            if (ui.drafting) tr("Drafting…") else tr("Draft message"), { c.draft() }, Modifier.testTag(GitTags.Draft),
                            enabled = !ui.drafting, icon = TetherIcons.Pencil,
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                GitButton(
                    if (committing) tr("Committing… {elapsed}", "elapsed" to elapsed) else if (stagedCount == 0) tr("Commit") else gitCommitLabel(stagedCount),
                    { c.commit() }, Modifier.testTag(GitTags.Commit),
                    enabled = reason == null && !committing, primary = true, busy = committing, icon = if (committing) null else TetherIcons.Check,
                )
            }
        }
        if (reason != null) Text(reason, style = small(), color = t.muted, modifier = Modifier.testTag(GitTags.CommitReason))
        note?.let { GitNote(it, onAction = c::onSlotAction) }
    }
}

// --- Notices ------------------------------------------------------------------------------------

@Composable
internal fun GitNote(slot: GitSlot, modifier: Modifier = Modifier, dot: Boolean = false, onAction: (GitSlotAction) -> Unit = {}, onRetry: (() -> Unit)? = null) {
    val t = LocalTetherTokens.current
    val shape = RoundedCornerShape(t.radiusMd)
    val (bg, border) = when (slot.tone) {
        GitTone.Err -> t.css.dangerBg to t.css.dangerBorder
        GitTone.Warn -> t.css.waitBg to t.css.waitBorder
        else -> t.css.bgRaised to t.line
    }
    val iconTint = when (slot.tone) { GitTone.Err -> t.danger; GitTone.Ok -> t.css.run; GitTone.Warn -> t.warning; GitTone.Info -> t.muted }
    val icon = when (slot.tone) { GitTone.Ok -> TetherIcons.Check; GitTone.Info -> TetherIcons.Info; else -> TetherIcons.TriangleAlert }
    Row(
        modifier.fillMaxWidth().background(bg, shape).border(1.dp, border, shape).padding(t.css.spaceMd)
            .semantics { liveRegion = if (slot.tone == GitTone.Err) LiveRegionMode.Assertive else LiveRegionMode.Polite }
            .testTag(GitTags.Notice),
        horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm),
    ) {
        if (dot) Box(Modifier.padding(top = 6.dp).size(9.dp).background(t.css.run, androidx.compose.foundation.shape.CircleShape))
        else Icon(icon, null, tint = iconTint, modifier = Modifier.size(16.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(t.css.spaceSm)) {
            Text(proseText(slot.text), style = cssText(LocalTetherTypography.current.ui, 0.8f, 400, lineHeight = 1.4f), color = t.ink)
            if (slot.actions.isNotEmpty() || onRetry != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm)) {
                    slot.actions.forEach { a -> GitButton(a.label, { onAction(a) }) }
                    onRetry?.let { GitButton(tr("Try again"), it) }
                }
            }
            slot.output?.let { GitOutput(slot.outputLabel ?: tr("Git output"), it, startOpen = gitOutputStartsOpen(slot)) }
        }
    }
}

/** A failed hook's output opens on its own; Git's own stays folded. */
internal fun gitOutputStartsOpen(slot: GitSlot): Boolean = slot.tone == GitTone.Err && slot.hookOutput

/** The "Git output" / "Hook output" disclosure: mono, scrolls, ten lines visible. */
@Composable
private fun GitOutput(label: String, text: String, startOpen: Boolean) {
    val t = LocalTetherTokens.current
    var open by remember { mutableStateOf(startOpen) }
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = Col).clickable(role = Role.Button) { open = !open }
                .semantics(mergeDescendants = true) { stateDescription = if (open) tr("Expanded") else tr("Collapsed") },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(if (open) TetherIcons.ChevronDown else TetherIcons.ChevronRight, null, tint = t.muted, modifier = Modifier.size(16.dp))
            Text(label, style = cssText(LocalTetherTypography.current.ui, 0.74f, 650), color = t.ink)
        }
        if (open) {
            Box(Modifier.fillMaxWidth().heightIn(max = 180.dp).background(t.css.bgCode, RoundedCornerShape(t.radiusSm)).verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()).padding(t.css.spaceSm)) {
                Text(codeText(text), style = monoText(0.72f), color = t.ink, softWrap = false)
            }
        }
    }
}

@Composable
private fun Skeleton() {
    val t = LocalTetherTokens.current
    Box(Modifier.fillMaxWidth().height(44.dp).background(t.line.copy(alpha = 0.5f), RoundedCornerShape(t.radiusMd)))
}

// --- Branch sheet --------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BranchSheet(ui: GitPanelUi, c: GitPanelController, source: GitPanelSource, status: GitPanelStatus?) {
    ModalBottomSheet(
        onDismissRequest = { c.closeBranch() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = LocalTetherTokens.current.css.bgRaised,
        modifier = Modifier.testTag(GitTags.BranchSheet),
    ) {
        val branches by produceState<ServerMessage.GitBranches?>(null, c) { value = c.loadBranches() }
        BranchSheetContent(
            ui, branches, source.repoName, source.isolatedBranch, status?.head, status?.branch,
            onClose = { c.closeBranch() }, onPick = { kind, name -> c.pickBranch(kind, name) },
        )
    }
}

/** The sheet's body, apart from its window: groups Local and On origin only, the Create row, git's refusals inline. */
@Composable
internal fun BranchSheetContent(
    ui: GitPanelUi,
    reply: ServerMessage.GitBranches?,
    repoName: String,
    isolatedBranch: String?,
    headSha: String?,
    currentName: String?,
    onClose: () -> Unit,
    onPick: (kind: String, name: String) -> Unit,
    initialQuery: String = "",
) {
    val t = LocalTetherTokens.current
    var query by remember { mutableStateOf(initialQuery) }
    var elsewhere by remember { mutableStateOf<String?>(null) }
    val data: GitBranchList? = reply?.branches
    val failure = reply?.takeIf { !it.ok || it.branches == null }?.let { it.message ?: tr("The branch list could not be read.") }
    val typed = query.trim()
    val needle = typed.lowercase()
    val local = data?.local.orEmpty().sortedWith(compareByDescending<com.tether.app.protocol.model.GitLocalBranch> { it.current }.thenByDescending { it.date })
        .filter { it.name.lowercase().contains(needle) }
    val remote = data?.remoteOnly.orEmpty().filter { it.name.lowercase().contains(needle) }
    val exists = data != null && (data.local.any { it.name == typed } || data.remoteOnly.any { it.branch == typed || it.name == typed })
    val create = typed.isNotEmpty() && data != null && !exists
    val picking = ui.picking
    Column(Modifier.fillMaxWidth().testTag("git-branch-content").padding(horizontal = t.css.spaceMd).padding(bottom = t.css.spaceLg), verticalArrangement = Arrangement.spacedBy(t.css.spaceMd)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(tr("Switch branch"), style = cssText(LocalTetherTypography.current.ui, 1.1f, 700), color = t.ink, modifier = Modifier.semantics { heading() })
                Text(codeText(gitSheetPlace(isolatedBranch != null, repoName)), style = small(), color = t.muted)
            }
            GitIconKey(TetherIcons.X, tr("Close"), Modifier, onClose)
        }
        isolatedBranch?.let {
            Text(
                tr("This is the session's own worktree, created on {value}. Switching changes what this worktree has checked out; {value} is kept.", "value" to it),
                style = small(), color = t.muted,
            )
        }
        val focus = remember { FocusRequester() }
        OutlinedTextField(
            value = query, onValueChange = { query = it }, singleLine = true,
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
            leadingIcon = { Icon(TetherIcons.Search, null, tint = t.muted, modifier = Modifier.size(18.dp)) },
            placeholder = { Text(tr("Find or create a branch"), style = cssText(LocalTetherTypography.current.ui, 1.0f, 400), color = t.faint) },
            textStyle = cssText(LocalTetherTypography.current.ui, 1.0f, 400),
        )
        elsewhere?.let { GitNote(GitSlot(GitTone.Err, it)) }
        ui.pickError?.let { GitNote(GitSlot(GitTone.Err, it)) }
        failure?.let { GitNote(GitSlot(GitTone.Err, it)) }
        if (reply == null) Column(verticalArrangement = Arrangement.spacedBy(t.css.spaceSm)) { repeat(3) { Skeleton() } }
        if (local.isNotEmpty()) {
            BranchGroup(tr("Local"))
            local.forEach { b ->
                val info = when {
                    b.checkedOutAt != null -> tr("Checked out in another worktree: {checkedOutAt}", "checkedOutAt" to b.checkedOutAt)
                    b.upstream == null -> tr("No upstream")
                    b.upstreamGone -> tr("{upstream} no longer exists on the remote", "upstream" to b.upstream)
                    (b.ahead ?: 0) > 0 -> gitToPush(b.ahead ?: 0)
                    (b.behind ?: 0) > 0 -> gitToPull(b.behind ?: 0)
                    else -> tr("Up to date with {upstream}", "upstream" to b.upstream)
                }
                BranchRow(
                    name = b.name, sub = if (picking == b.name) tr("Switching…") else info,
                    icon = if (b.current) TetherIcons.Check else if (b.checkedOutAt != null) TetherIcons.Lock else TetherIcons.GitBranch,
                    current = b.current, locked = b.checkedOutAt != null,
                ) {
                    if (b.checkedOutAt != null) {
                        elsewhere = tr("{name} is checked out in another worktree ({checkedOutAt}). Git allows a branch in one worktree at a time.", "name" to b.name, "checkedOutAt" to b.checkedOutAt)
                    } else if (picking == null) {
                        elsewhere = null
                        if (b.name == currentName) onClose() else onPick("switch", b.name)
                    }
                }
            }
        }
        if (remote.isNotEmpty()) {
            BranchGroup(tr("On origin only"))
            remote.forEach { b ->
                BranchRow(b.name, if (picking == b.branch) tr("Switching…") else tr("Switch creates a local branch that tracks it"), Lucide.Globe, current = false, locked = false) {
                    if (picking == null) { elsewhere = null; onPick("switch", b.branch) }
                }
            }
        }
        if (create) {
            BranchRow(
                tr("Create “{typed}”", "typed" to typed), if (picking == "create:$typed") tr("Creating…") else gitCreateFrom(currentName ?: "HEAD", headSha?.take(7)),
                TetherIcons.Plus, current = false, locked = false,
            ) { if (picking == null) { elsewhere = null; onPick("create", typed) } }
        }
        if (data != null && local.isEmpty() && remote.isEmpty() && !create) Text(tr("No branches match."), style = small(), color = t.muted)
    }
}

@Composable
private fun BranchGroup(title: String) {
    val t = LocalTetherTokens.current
    Text(title.uppercase(), style = cssText(LocalTetherTypography.current.ui, 0.66f, 720, trackingEm = 0.07f), color = t.muted, modifier = Modifier.semantics { heading() })
}

@Composable
private fun BranchRow(name: String, sub: String, icon: ImageVector, current: Boolean, locked: Boolean, onClick: () -> Unit) {
    val t = LocalTetherTokens.current
    val shape = RoundedCornerShape(t.radiusMd)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .then(if (current) Modifier.background(t.css.accentSoft, shape).border(1.dp, t.css.accentBorder, shape) else Modifier)
            .clip(shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { if (locked) disabled() }
            .padding(horizontal = t.css.spaceSm).testTag(GitTags.branchRow(name)),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(t.css.spaceMd),
    ) {
        Icon(icon, null, tint = if (current) t.css.accent else t.muted, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f)) {
            Text(codeText(name), style = monoText(0.8f), color = if (locked) t.muted else t.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(codeText(sub), style = small(), color = t.muted)
        }
    }
}

// --- Dialogs ------------------------------------------------------------------------------------

/** The one confirm: git cannot undo a discard. Focus starts on Cancel; the confirm is danger-coloured. */
@Composable
private fun DiscardDialog(target: GitDiscardTarget, ui: GitPanelUi, c: GitPanelController) {
    val t = LocalTetherTokens.current
    val hunks = (ui.hunks[gitHunkKey(GitSection.Unstaged, target.path)] as? GitHunkState.Ready)?.reply?.hunks
    val copy = gitDiscardCopy(target.path, target.untracked, hunks?.sumOf { it.added }, hunks?.sumOf { it.removed })
    val cancelFocus = remember { FocusRequester() }
    AlertDialog(
        onDismissRequest = { c.cancelDiscard() },
        title = { Text(codeText(copy.title), style = cssText(LocalTetherTypography.current.ui, 1.1f, 700)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(t.css.spaceSm)) {
                Text(codeText(copy.body), style = cssText(LocalTetherTypography.current.ui, 0.9f, 400))
                copy.warning?.let { Text(it, style = cssText(LocalTetherTypography.current.ui, 0.9f, 650)) }
            }
        },
        dismissButton = { GitButton(tr("Cancel"), { c.cancelDiscard() }, Modifier.focusRequester(cancelFocus).testTag(GitTags.DiscardCancel)) },
        confirmButton = { GitButton(copy.confirm, { c.confirmDiscard() }, Modifier.testTag(GitTags.DiscardConfirm), enabled = !ui.discarding, danger = true, busy = ui.discarding, filled = true) },
        containerColor = t.css.bgRaised,
    )
    LaunchedEffect(Unit) { runCatching { cancelFocus.requestFocus() } }
}

@Composable
private fun RemotePicker(remotes: List<String>, c: GitPanelController) {
    val t = LocalTetherTokens.current
    AlertDialog(
        onDismissRequest = { c.cancelRemotePicker() },
        title = { Text(tr("Push to which remote?"), style = cssText(LocalTetherTypography.current.ui, 1.1f, 700)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(t.css.spaceSm)) {
                Text(tr("Git has no default remote for this branch. The first push sets the chosen one as its upstream."), style = cssText(LocalTetherTypography.current.ui, 0.9f, 400))
                remotes.forEach { r -> BranchRow(r, "", TetherIcons.GitBranch, current = false, locked = false) { c.cancelRemotePicker(); c.remote("push", r) } }
            }
        },
        confirmButton = {},
        dismissButton = { GitButton(tr("Cancel"), { c.cancelRemotePicker() }) },
        containerColor = t.css.bgRaised,
    )
}

// --- Keys ----------------------------------------------------------------------------------------

/** A 40 dp key inside a 48 dp touch area (`minimumInteractiveComponentSize`); [primary] is the one filled accent key. */
@Composable
private fun GitButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = false,
    danger: Boolean = false,
    filled: Boolean = false,
    text: Boolean = false,
    busy: Boolean = false,
    icon: ImageVector? = null,
    trailing: ImageVector? = null,
    count: String? = null,
    description: String? = null,
    fill: Boolean = false,
) {
    val t = LocalTetherTokens.current
    val shape = RoundedCornerShape(t.radiusKey)
    val ink = when {
        !enabled && !busy -> t.faint
        primary -> t.css.accentInk
        danger && filled -> Color.White
        danger -> t.danger
        text -> t.css.accent
        else -> t.ink
    }
    val face = when {
        primary && enabled -> t.css.accent
        primary -> t.css.accent.copy(alpha = 0.45f)
        danger && filled -> t.danger
        text -> Color.Transparent
        else -> t.keyFace
    }
    val border = when {
        primary || (danger && filled) || text && !danger -> Color.Transparent
        danger -> t.css.dangerBorder
        else -> t.keySide
    }
    Box(
        modifier
            .minimumInteractiveComponentSize()
            .clip(shape)
            .clickable(enabled = enabled && !busy, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = description ?: label
                if (!enabled) disabled()
            },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.then(if (fill) Modifier.fillMaxWidth() else Modifier).heightIn(min = 40.dp).background(face, shape).border(BorderStroke(1.dp, border), shape).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        ) {
            if (busy) SpinningIcon(TetherIcons.RefreshCw, ink, 14.dp) else icon?.let { Icon(it, null, tint = ink, modifier = Modifier.size(15.dp)) }
            Text(label, style = cssText(LocalTetherTypography.current.ui, 0.8f, 650), color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false, modifier = Modifier.weight(1f, fill = false))
            count?.let { Text(it, style = monoText(0.72f, 650), color = ink) }
            trailing?.let { Icon(it, null, tint = ink, modifier = Modifier.size(14.dp)) }
        }
    }
}

@Composable
private fun GitIconKey(icon: ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val t = LocalTetherTokens.current
    Box(
        modifier.size(Col).clip(RoundedCornerShape(t.radiusSm)).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = t.muted, modifier = Modifier.size(18.dp)) }
}
