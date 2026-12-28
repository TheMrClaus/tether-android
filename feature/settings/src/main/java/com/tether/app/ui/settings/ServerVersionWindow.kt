package com.tether.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.style.TextOverflow
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.components.TetherTopCardDialog
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tether.app.client.ServerUpdateCopy
import com.tether.app.client.ServerUpdateState
import com.tether.app.client.UpdateDoc
import com.tether.app.client.UpdateNoteGroup
import com.tether.app.client.UpdatePending
import com.tether.app.client.UpdatePhases
import com.tether.app.client.UpdateView
import com.tether.app.ui.components.KeyClasses
import com.tether.app.ui.components.TetherKey
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import com.tether.app.ui.theme.TetherDimens

// ─────────────────────────────────────────────────────────────────────────────
// The server's version window: the app's twin of the web's "What's changed" window (tether components/update-badge.tsx
// UpdateWindow, lib/update-view.ts deriveAboutView). The Settings row's version, and the update banner's Review key, open it.
// An update on offer: the notes, the GitHub links and the Update key. None: the running version's own notes
// (`currentNotes`) and its GitHub page. An older server without `currentNotes`: the version and the link only.
// ─────────────────────────────────────────────────────────────────────────────

object ServerVersionTags {
    const val Window = "server-version-window"
    const val Versions = "server-version-versions"
    const val Notes = "server-version-notes"
    const val Group = "server-version-group"
    const val Empty = "server-version-empty"
    const val Notice = "server-version-notice"
    const val Link = "server-version-github"
    const val Update = "server-version-update"
    const val Close = "server-version-close"
    const val Open = "server-version-open"
    const val Meta = "server-version-meta"
    const val CloseX = "server-version-close-x"
    const val Restart = "server-version-restart"
    const val Steps = "server-version-steps"
    const val Phase = "server-version-phase"
    const val Elapsed = "server-version-elapsed"
    const val Detail = "server-version-detail"
    const val Title = "server-version-title"
}

/** A link to GitHub in the window (web `GithubLink`): always built from the fixed repository address. */
data class GithubLink(val href: String, val label: String)

/** What the window draws (pure: the behaviour tests and goldens read it). */
sealed interface ServerVersionModel {
    val title: String
    val links: List<GithubLink>

    /** An update is on offer: web `view.kind === "pending"`. */
    data class Update(
        override val title: String,
        val from: String?,
        val to: String?,
        /** One version on offer (web `single`): its grouped notes, titled when there are two groups. Else empty. */
        val groups: List<UpdateNoteGroup>,
        /** An older server without `versions` (web `flat`), or several versions (their sections are not drawn yet): the flat notes. */
        val notes: List<String>,
        override val links: List<GithubLink>,
        /** Why the Update key is not offered (unreleased code, refused, not a service); null = the restart line and the key. */
        val notice: String?,
        val updateLabel: String,
        val checkedAt: Long? = null,
    ) : ServerVersionModel

    /** A run is going (web `view.kind === "running"`): the stepper, the phase, the elapsed time and the one-line detail. */
    data class Running(
        val version: String?,
        val index: Int,
        val count: Int,
        val startedAt: Long?,
        val detail: String,
        override val links: List<GithubLink>,
    ) : ServerVersionModel {
        override val title: String get() = tr("Updating")
    }

    /** The run finished (web `done`): the check result, the time it took and the release link. */
    data class Done(override val title: String, val line: String, override val links: List<GithubLink>) : ServerVersionModel

    /** The run failed (web `failed`): the reason, then Close dismisses it. */
    data class Failed(override val title: String, val line: String, val runId: String, override val links: List<GithubLink>) : ServerVersionModel

    /** No update on offer: the running version, its notes and its GitHub page. */
    data class About(
        override val title: String,
        val groups: List<UpdateNoteGroup>,
        /** Said instead of the notes; null with notes, and null for an older server that sends none (version and link only). */
        val empty: String?,
        override val links: List<GithubLink>,
    ) : ServerVersionModel

    companion object {
        const val REPO = "https://github.com/TheMrClaus/tether"
        private val TAG = Regex("^v(0|[1-9]\\d*)\\.(0|[1-9]\\d*)\\.(0|[1-9]\\d*)$")
        private val BUILD = Regex("^v\\d+\\.\\d+\\.\\d+(?:-[0-9A-Za-z.-]+)?\\+([0-9a-f]{7,40})$")
        val DEV_BUILD: String get() = tr("This is a development build, so it has no release notes. The link below shows the commit it was built from.")
        val NO_NOTES: String get() = tr("No release notes were found for this version.")
        val CHECK_FAILED: String get() = tr("The update check failed, so this version's release notes could not be loaded.")

        /** A release's own page, only for an exact release tag (web `releaseLink`). */
        fun releaseLink(version: String?): GithubLink? =
            version?.takeIf { TAG.matches(it) }?.let { GithubLink("$REPO/releases/tag/$it", tr("{value} on GitHub", "value" to it)) }

        /** The running server's page (web `buildLink`): its release, the commit it was built from, or the release list. */
        fun ownLink(version: String?): GithubLink =
            releaseLink(version)
                ?: version?.let { BUILD.find(it) }?.let { GithubLink("$REPO/commit/${it.groupValues[1].take(7)}", tr("This build's commit on GitHub")) }
                ?: GithubLink("$REPO/releases", tr("Releases on GitHub"))

        fun of(state: ServerUpdateState): ServerVersionModel {
            val doc = state.doc
            val view = state.view
            // The web draws every non-idle state (update-badge.tsx:70 `view.kind !== "idle"`), refused, ahead and not-a-service included.
            if (doc != null && view !is UpdateView.Idle) when (view) {
                is UpdateView.Running -> return Running(
                    version = view.version, index = view.index, count = view.count, startedAt = view.startedAt,
                    detail = if (state.signedOut) tr("Sign in again to see how the update went.") else ServerUpdateCopy.detail(view),
                    links = listOf(ownLink(doc.currentVersion)),
                )
                is UpdateView.Done -> return Done(
                    ServerUpdateCopy.updated(view.version),
                    listOfNotNull(view.tookSec?.let { tr("Took {time}.", "time" to ServerUpdateCopy.elapsed(it)) }, ServerUpdateCopy.nowOn(doc.currentVersion ?: view.version)).joinToString(" "),
                    listOfNotNull(releaseLink(view.version)?.copy(label = tr("View the release on GitHub"))),
                )
                is UpdateView.Failed -> return Failed(view.title, view.line, view.runId, listOf(ownLink(doc.currentVersion)))
                else -> Unit
            }
            if (doc != null && view is UpdateView.Pending) {
                val own = ownLink(doc.currentVersion)
                val target = releaseLink(doc.latestVersion)
                val notice = when {
                    doc.installedAhead -> ServerUpdateCopy.AHEAD
                    view.refused -> ServerUpdateCopy.REFUSED_CHANGES
                    !doc.deployAvailable -> ServerUpdateCopy.UNAVAILABLE
                    else -> null
                }
                return Update(
                    title = tr("What's changed"),
                    from = doc.currentVersion,
                    to = doc.latestVersion,
                    groups = doc.versions.singleOrNull()?.groups.orEmpty(),
                    notes = if (doc.versions.size == 1) emptyList() else doc.notes,
                    links = if (target != null && target.href != own.href) listOf(target, own) else listOf(own),
                    notice = notice,
                    updateLabel = ServerUpdateCopy.windowKey(doc.latestVersion),
                    checkedAt = doc.checkedAt,
                )
            }
            return about(doc)
        }

        private fun about(doc: UpdateDoc?): About {
            val version = doc?.currentVersion
            val link = ownLink(version)
            val title = version?.let { tr("You're on {value}", "value" to it) } ?: tr("Tether server")
            if (version != null && BUILD.matches(version)) return About(title, emptyList(), DEV_BUILD, listOf(link))
            // An older server sends no `currentNotes`: the version and the link only, never a claim that there are none.
            val known = doc?.currentNotes ?: return About(title, emptyList(), null, listOf(link))
            if (known.isNotEmpty()) return About(title, known, null, listOf(link))
            val checkFailed = doc.enabled && doc.pending == UpdatePending.Unknown && doc.checkedAt != null
            return About(title, emptyList(), if (checkFailed) CHECK_FAILED else NO_NOTES, listOf(link))
        }
    }
}

/**
 * The window over the current screen (update-badge.tsx `UpdateWindow`: one window carries every state). [onStart] starts the server
 * update (the web window's Update key); [onFinish] / [onDismissRun] acknowledge a finished or failed run (web `finish` / `dismiss`).
 */
@Composable
fun ServerVersionWindow(
    state: ServerUpdateState,
    onStart: () -> Unit,
    onDismiss: () -> Unit,
    onFinish: () -> Unit = {},
    onDismissRun: (String) -> Unit = {},
    /** Tests and goldens pin the clock; the app reads the wall clock. */
    now: () -> Long = System::currentTimeMillis,
    /** Asks the server again on every opening (web `status.check()`). */
    onCheck: () -> Unit = {},
) {
    val model = ServerVersionModel.of(state)
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    // A failed run is dismissed when the window closes (web `close`).
    val close = { if (model is ServerVersionModel.Failed) onDismissRun(model.runId); onDismiss() }
    // The dialog's own window re-provides the platform's handler: the caller's is carried in (a test's, the app's).
    val uri = LocalUriHandler.current
    var tick by androidx.compose.runtime.remember { androidx.compose.runtime.mutableLongStateOf(now()) }
    LaunchedEffect(model is ServerVersionModel.Running) {
        while (model is ServerVersionModel.Running) { tick = now(); kotlinx.coroutines.delay(1_000) }
    }
    val meta = when (model) {
        is ServerVersionModel.Update -> if (state.startStale) tr("A newer version came out; this is the latest.") else ServerUpdateCopy.checked(model.checkedAt, tick)
        is ServerVersionModel.Running -> ServerUpdateCopy.RUNNING_META
        is ServerVersionModel.About -> ServerUpdateCopy.checked(state.doc?.checkedAt, tick)
        else -> null
    }
    // Every opening re-checks the server (update-badge.tsx:213-219 `void status.check()` once per opening).
    LaunchedEffect(Unit) { onCheck() }
    TetherTopCardDialog(onDismiss = close, modifier = Modifier.testTag(ServerVersionTags.Window).semantics { paneTitle = model.title }) {
        // `.head` / `.body` / `.foot` (update-badge.module.css:200-206, 254-259, 359-365): the card's own three bands, no footer rule.
        androidx.compose.runtime.CompositionLocalProvider(LocalUriHandler provides uri) {
            WindowHead(model, close)
            if (model !is ServerVersionModel.Done && model !is ServerVersionModel.Failed) {
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) { ServerVersionBody(model, state.startNote.takeUnless { state.startStale }, tick) }
            }
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, top = 16.dp, end = 20.dp, bottom = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (meta != null) Text(meta, color = t.muted, style = settingsText(type.ui, 12f, 400, lineHeight = 1.4f), modifier = Modifier.weight(1f).testTag(ServerVersionTags.Meta))
                else Spacer(Modifier.weight(1f))
                // `.foot .button-primary/.button-secondary { min-width: 7.5rem }`, the phone primary 9rem (:377-381, :557).
                when {
                    model is ServerVersionModel.Update && model.notice == null -> TetherKey(
                        onClick = onStart,
                        enabled = !state.starting,
                        classes = KeyClasses.ButtonPrimary,
                        label = if (state.starting) ServerUpdateCopy.STARTING else model.updateLabel,
                        modifier = Modifier.widthIn(min = FOOT_PRIMARY_MIN).testTag(ServerVersionTags.Update),
                    )
                    model is ServerVersionModel.Done -> TetherKey(onClick = { onFinish(); onDismiss() }, classes = KeyClasses.ButtonPrimary, label = ServerUpdateCopy.DONE_KEY, modifier = Modifier.widthIn(min = FOOT_PRIMARY_MIN).testTag(ServerVersionTags.Update))
                    model is ServerVersionModel.Running -> Unit
                    else -> TetherKey(onClick = close, classes = KeyClasses.ButtonSecondary, label = tr("Close"), modifier = Modifier.widthIn(min = FOOT_MIN).testTag(ServerVersionTags.Close))
                }
            }
        }
    }
}

/** The web's `-webkit-line-clamp: 3` on `.resultLine` (update-badge.module.css:509). */
internal const val RESULT_LINE_MAX = 3
internal val FOOT_MIN = 120.dp
internal val FOOT_PRIMARY_MIN = 144.dp

/** `.head` (update-badge.module.css:197-215): the title (0.9375rem / 680, ink-strong) over the versions line, the close X at the end; results lead with their icon. */
@Composable
private fun WindowHead(model: ServerVersionModel, close: () -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val title = settingsText(type.ui, 15f, if (model is ServerVersionModel.Done || model is ServerVersionModel.Failed) 650 else 680, lineHeight = 1.3f)
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, top = 14.dp, end = 10.dp, bottom = 12.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        when (model) {
            is ServerVersionModel.Done, is ServerVersionModel.Failed -> {
                val ok = model is ServerVersionModel.Done
                Box(
                    Modifier.size(28.dp).background(if (ok) t.css.runBg else t.css.dangerBg, CircleShape).border(1.dp, if (ok) t.css.runBorder else t.css.dangerBorder, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Icon(if (ok) TetherIcons.Check else TetherIcons.X, contentDescription = null, tint = if (ok) t.css.run else t.danger, modifier = Modifier.size(16.dp)) }
                // `.result` (:472-477): the icon and ONE column holding the title, the line and the link (update-badge.tsx:450-457,469-479).
                Column(Modifier.weight(1f)) {
                    Text(model.title, color = t.css.inkStrong, style = title, modifier = Modifier.padding(top = 3.dp).testTag(ServerVersionTags.Title).semantics { heading() })
                    val line = if (model is ServerVersionModel.Done) model.line else (model as ServerVersionModel.Failed).line
                    // `.resultLine` clamps at 3 lines (update-badge.module.css:508-509).
                    if (line.isNotEmpty()) Text(line, color = t.muted, style = settingsText(type.ui, 13f, 400, lineHeight = 1.45f), maxLines = RESULT_LINE_MAX, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp).testTag(ServerVersionTags.Detail))
                    Links(model.links)
                }
            }
            else -> Column(Modifier.weight(1f)) {
                Text(model.title, color = t.css.inkStrong, style = title, modifier = Modifier.padding(top = 2.dp).testTag(ServerVersionTags.Title).semantics { heading() })
                if (model is ServerVersionModel.Running && model.version != null) {
                    Text(model.version, color = t.css.inkStrong, style = settingsText(type.mono, 12f, 650, lineHeight = 1.4f), modifier = Modifier.padding(top = 4.dp).testTag(ServerVersionTags.Versions))
                }
                // The versions line is part of the head, right under the title (update-badge.tsx:315-319; `.versions` margin .25rem 0 0).
                if (model is ServerVersionModel.Update && (model.from != null || model.to != null)) {
                    Text(
                        buildAnnotatedString {
                            model.from?.let { append(it); append("  →  ") }
                            withStyle(SpanStyle(color = t.css.inkStrong, fontWeight = FontWeight(650))) { append(model.to ?: tr("the new version")) }
                        },
                        color = t.muted,
                        style = settingsText(type.mono, 12f, 500, lineHeight = 1.4f),
                        modifier = Modifier.padding(top = 4.dp).testTag(ServerVersionTags.Versions),
                    )
                }
            }
        }
        Box(
            Modifier.size(TetherDimens.touchTargetDp).clickable(role = Role.Button, onClickLabel = tr("Close"), onClick = close).testTag(ServerVersionTags.CloseX),
            contentAlignment = Alignment.Center,
        ) { Icon(TetherIcons.X, contentDescription = tr("Close"), tint = t.muted, modifier = Modifier.size(18.dp)) }
    }
}

@Composable
private fun ServerVersionBody(model: ServerVersionModel, startNote: String?, now: Long) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val small = settingsText(type.ui, 12.5f, 450, lineHeight = 1.45f)
    when (model) {
        is ServerVersionModel.Update -> {
            if (model.groups.isNotEmpty()) NoteGroups(model.groups, titled = model.groups.size > 1)
            else if (model.notes.isNotEmpty()) NoteList(model.notes, Modifier.testTag(ServerVersionTags.Notes))
            else Text(tr("Notes for this version aren't written yet. Updating still works."), color = t.muted, style = settingsText(type.ui, 14f, 400, lineHeight = 1.45f), modifier = Modifier.testTag(ServerVersionTags.Empty))
            Links(model.links)
            if (model.notice != null) {
                Text(model.notice, color = t.muted, style = small, modifier = Modifier.testTag(ServerVersionTags.Notice))
            } else {
                Column {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(t.line))
                    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(TetherIcons.RotateCw, contentDescription = null, tint = t.muted, modifier = Modifier.padding(top = 2.dp).size(14.dp))
                        Text(ServerUpdateCopy.RESTART_LINE, color = t.muted, style = small.copy(fontSize = 12.48.sp), modifier = Modifier.testTag(ServerVersionTags.Restart))
                    }
                }
            }
            if (startNote != null) Text(startNote, color = t.danger, style = small)
        }
        is ServerVersionModel.Running -> {
            val completed = model.index
            Row(Modifier.fillMaxWidth().height(8.dp).testTag(ServerVersionTags.Steps), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                for (i in 0 until model.count) {
                    val seg = when { i < completed -> t.accent; i == model.index -> t.css.accentSoft; else -> t.slate }
                    val edge = when { i < completed -> null; i == model.index -> t.accent; else -> t.line }
                    Box(Modifier.weight(1f).fillMaxHeight().background(seg, CircleShape).then(if (edge != null) Modifier.border(if (i == model.index) 1.5.dp else 1.dp, edge, CircleShape) else Modifier))
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    buildAnnotatedString {
                        append(UpdatePhases.label(model.index))
                        withStyle(SpanStyle(color = t.muted, fontSize = 12.sp, fontWeight = FontWeight(550))) { append(tr("  Step {step} of {count}", "step" to model.index + 1, "count" to model.count)) }
                    },
                    color = t.css.inkStrong,
                    style = settingsText(type.ui, 15f, 650, lineHeight = 1.3f),
                    modifier = Modifier.testTag(ServerVersionTags.Phase),
                )
                Text(
                    ServerUpdateCopy.elapsed(model.startedAt?.let { (now - it) / 1000 } ?: 0),
                    color = t.muted, style = settingsText(type.mono, 13f, 500), modifier = Modifier.testTag(ServerVersionTags.Elapsed),
                )
            }
            Text(model.detail, color = t.muted, style = settingsText(type.ui, 13f, 400, lineHeight = 1.45f), modifier = Modifier.testTag(ServerVersionTags.Detail))
            Links(model.links)
        }
        // Done and Failed draw their line and link in the head, and have no body.
        is ServerVersionModel.Done, is ServerVersionModel.Failed -> Unit
        is ServerVersionModel.About -> {
            if (model.empty != null) {
                Text(model.empty, color = t.muted, style = settingsText(type.ui, 14f, 400, lineHeight = 1.45f), modifier = Modifier.testTag(ServerVersionTags.Empty))
            }
            NoteGroups(model.groups, titled = true)
            Links(model.links)
        }
    }
}

/** A version's notes by group (web `NoteList`): "What's new", "Bug fixes", each over its own list; [titled] false = the list alone. */
@Composable
private fun NoteGroups(groups: List<UpdateNoteGroup>, titled: Boolean) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    groups.forEach { g ->
        Column(Modifier.testTag(ServerVersionTags.Group), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (titled) Text(g.title, color = t.muted, style = settingsText(type.ui, 12f, 650, lineHeight = 1.4f), modifier = Modifier.semantics { heading() })
            NoteList(g.notes)
        }
    }
}

@Composable
private fun NoteList(notes: List<String>, modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        notes.forEach { n ->
            Row {
                Box(Modifier.width(16.dp).padding(top = 8.dp, start = 2.dp)) { Box(Modifier.size(5.dp).background(t.muted, CircleShape)) }
                Text(n, color = t.ink, style = settingsText(type.ui, 14f, 400, lineHeight = 1.45f))
            }
        }
    }
}

/** The words of the version link: the server's version first (it is what the person taps), then what the window shows. */
fun serverVersionLinkText(version: String?, pending: Boolean): String {
    val what = if (pending) tr("What's changed") else tr("Release notes")
    return if (version != null) "$version · $what" else what
}

/** The server's version as a link (accent, a 44 dp target): it opens [ServerVersionWindow]. */
@Composable
fun ServerVersionLink(version: String?, pending: Boolean, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Row(
        modifier
            .heightIn(min = TetherDimens.touchTargetDp)
            .clickable(role = Role.Button, onClickLabel = tr("Open the server version"), onClick = onOpen)
            .testTag(ServerVersionTags.Open),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(serverVersionLinkText(version, pending), color = t.accent, style = settingsText(type.ui, 12.5f, 600, lineHeight = 1.45f).copy(textDecoration = TextDecoration.Underline))
    }
}

/** The GitHub links (web `.more`): accent, underlined, a 44 dp target each; opened outside the app. */
@Composable
private fun Links(links: List<GithubLink>) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val uri = LocalUriHandler.current
    Column {
        links.forEach { l ->
            Row(
                Modifier
                    .heightIn(min = TetherDimens.touchTargetDp)
                    .clickable(role = Role.Button, onClickLabel = tr("Open on GitHub")) { runCatching { uri.openUri(l.href) } }
                    .testTag(ServerVersionTags.Link),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(l.label, color = t.accent, style = settingsText(type.ui, 13f, 500, lineHeight = 1.45f).copy(textDecoration = TextDecoration.Underline))
            }
        }
    }
}
