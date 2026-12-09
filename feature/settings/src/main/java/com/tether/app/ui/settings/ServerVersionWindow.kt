package com.tether.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.tether.app.client.ServerUpdateCopy
import com.tether.app.client.ServerUpdateState
import com.tether.app.client.UpdateDoc
import com.tether.app.client.UpdateNoteGroup
import com.tether.app.client.UpdatePending
import com.tether.app.client.UpdateView
import com.tether.app.ui.components.KeyClasses
import com.tether.app.ui.components.TetherDialog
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
    ) : ServerVersionModel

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
        const val DEV_BUILD = "This is a development build, so it has no release notes. The link below shows the commit it was built from."
        const val NO_NOTES = "No release notes were found for this version."
        const val CHECK_FAILED = "The update check failed, so this version's release notes could not be loaded."

        /** A release's own page, only for an exact release tag (web `releaseLink`). */
        fun releaseLink(version: String?): GithubLink? =
            version?.takeIf { TAG.matches(it) }?.let { GithubLink("$REPO/releases/tag/$it", "$it on GitHub") }

        /** The running server's page (web `buildLink`): its release, the commit it was built from, or the release list. */
        fun ownLink(version: String?): GithubLink =
            releaseLink(version)
                ?: version?.let { BUILD.find(it) }?.let { GithubLink("$REPO/commit/${it.groupValues[1].take(7)}", "This build's commit on GitHub") }
                ?: GithubLink("$REPO/releases", "Releases on GitHub")

        fun of(state: ServerUpdateState): ServerVersionModel {
            val doc = state.doc
            val view = state.view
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
                    title = "What's changed",
                    from = doc.currentVersion,
                    to = doc.latestVersion,
                    groups = doc.versions.singleOrNull()?.groups.orEmpty(),
                    notes = if (doc.versions.size == 1) emptyList() else doc.notes,
                    links = if (target != null && target.href != own.href) listOf(target, own) else listOf(own),
                    notice = notice,
                    updateLabel = ServerUpdateCopy.updateKey(doc.latestVersion),
                )
            }
            return about(doc)
        }

        private fun about(doc: UpdateDoc?): About {
            val version = doc?.currentVersion
            val link = ownLink(version)
            val title = version?.let { "You're on $it" } ?: "Tether server"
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
 * The window over the current screen. [onStart] starts the server update (the web window's Update key); the window closes itself
 * once the run is going (the banner and the Settings section follow it from there).
 */
@Composable
fun ServerVersionWindow(state: ServerUpdateState, onStart: () -> Unit, onDismiss: () -> Unit) {
    val model = ServerVersionModel.of(state)
    val running = state.view is UpdateView.Running
    LaunchedEffect(running) { if (running) onDismiss() }
    // The dialog's own window re-provides the platform's handler: the caller's is carried in (a test's, the app's).
    val uri = LocalUriHandler.current
    TetherDialog(
        onDismiss = onDismiss,
        title = model.title,
        footer = {
            TetherKey(onClick = onDismiss, classes = KeyClasses.ButtonSecondary, label = "Close", modifier = Modifier.testTag(ServerVersionTags.Close))
            if (model is ServerVersionModel.Update && model.notice == null) {
                TetherKey(
                    onClick = onStart,
                    enabled = !state.starting,
                    classes = KeyClasses.ButtonPrimary,
                    label = if (state.starting) "Starting…" else model.updateLabel,
                    modifier = Modifier.testTag(ServerVersionTags.Update),
                )
            }
        },
    ) {
        androidx.compose.runtime.CompositionLocalProvider(LocalUriHandler provides uri) {
            Column(Modifier.testTag(ServerVersionTags.Window), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ServerVersionBody(model, state.startNote)
            }
        }
    }
}

@Composable
private fun ServerVersionBody(model: ServerVersionModel, startNote: String?) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val small = settingsText(type.ui, 12.5f, 450, lineHeight = 1.45f)
    when (model) {
        is ServerVersionModel.Update -> {
            if (model.from != null || model.to != null) {
                Text(
                    buildAnnotatedString {
                        model.from?.let { append(it); append("  →  ") }
                        withStyle(SpanStyle(color = t.white, fontWeight = FontWeight(650))) { append(model.to ?: "the new version") }
                    },
                    color = t.muted,
                    style = settingsText(type.mono, 12f, 500, lineHeight = 1.4f),
                    modifier = Modifier.testTag(ServerVersionTags.Versions),
                )
            }
            if (model.groups.isNotEmpty()) NoteGroups(model.groups, titled = model.groups.size > 1)
            else if (model.notes.isNotEmpty()) NoteList(model.notes, Modifier.testTag(ServerVersionTags.Notes))
            else Text("Notes for this version aren't written yet. Updating still works.", color = t.muted, style = settingsText(type.ui, 14f, 400, lineHeight = 1.45f), modifier = Modifier.testTag(ServerVersionTags.Empty))
            Links(model.links)
            if (model.notice != null) {
                Text(model.notice, color = t.muted, style = small, modifier = Modifier.testTag(ServerVersionTags.Notice))
            } else {
                Column {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(t.line))
                    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(TetherIcons.RotateCw, contentDescription = null, tint = t.muted, modifier = Modifier.padding(top = 2.dp).size(14.dp))
                        Text(ServerUpdateCopy.RESTART_LINE, color = t.muted, style = small)
                    }
                }
            }
            if (startNote != null) Text(startNote, color = t.danger, style = small)
        }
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
    val what = if (pending) "What's changed" else "Release notes"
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
            .clickable(role = Role.Button, onClickLabel = "Open the server version", onClick = onOpen)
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
                    .clickable(role = Role.Button, onClickLabel = "Open on GitHub") { runCatching { uri.openUri(l.href) } }
                    .testTag(ServerVersionTags.Link),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(l.label, color = t.accent, style = settingsText(type.ui, 13f, 500, lineHeight = 1.45f).copy(textDecoration = TextDecoration.Underline))
                Icon(TetherIcons.ExternalLink, contentDescription = null, tint = t.accent, modifier = Modifier.size(13.dp))
            }
        }
    }
}
