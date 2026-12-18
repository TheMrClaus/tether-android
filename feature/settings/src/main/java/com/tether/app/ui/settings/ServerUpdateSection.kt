package com.tether.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.coroutines.flow.takeWhile
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tether.app.client.ServerUpdateController
import com.tether.app.client.ServerUpdateCopy
import com.tether.app.client.ServerUpdateState
import com.tether.app.client.UpdatePhases
import com.tether.app.client.UpdateView
import com.tether.app.ui.components.KeyClasses
import com.tether.app.ui.components.Spinner
import com.tether.app.ui.components.TetherKey
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.theme.LocalTetherTokens

/** Tags of the Tether server update section. */
object ServerUpdateTags {
    const val Section = "server-update-section"
    const val Status = "server-update-status"
    const val Notes = "server-update-notes"
    const val Note = "server-update-note"
    const val Check = "server-update-check"
    const val Update = "server-update-start"
    const val Confirm = "server-update-confirm"
    const val ConfirmKey = "server-update-confirm-key"
    const val Cancel = "server-update-cancel"
    const val Progress = "server-update-progress"
    const val Dismiss = "server-update-dismiss"
    const val Retry = "server-update-retry"
    const val CurrentStep = "server-update-current-step"
    const val ResultIcon = "server-update-result-icon"
}

/** The client's server update, provided by [SettingsScreen] (null in previews): the section reads it from here, not through every binding. */
val LocalServerUpdate = androidx.compose.runtime.staticCompositionLocalOf<ServerUpdateController?> { null }

/** The section's controller, or null for none (a preview). Draws nothing for a 404, `enabled:false` or a state with nothing to say. */
@Composable
internal fun ServerUpdateSection(narrow: Boolean) {
    val c = LocalServerUpdate.current ?: return
    val state by c.state.collectAsStateWithLifecycle()
    LaunchedEffect(c) { c.check() }
    // The banner's Review/View asks for this section: bring it into view (once per press), whenever it is on screen.
    val reveal = remember { BringIntoViewRequester() }
    val opens by c.openRequests.collectAsStateWithLifecycle()
    val visible = state.sectionVisible
    val touches = LocalUserTouches.current
    val layout = remember { androidx.compose.runtime.mutableIntStateOf(0) }
    LaunchedEffect(opens, visible) {
        if (!visible || !c.takeRevealRequest()) return@LaunchedEffect
        // Pending until the tab settles: content above that arrives late (the Browser rows) moves the section, so the reveal is asked again
        // at each move for a bounded time. The user's own touch or wheel ends it.
        val touched = touches?.intValue
        kotlinx.coroutines.withTimeoutOrNull(REVEAL_MS) {
            androidx.compose.runtime.snapshotFlow { layout.intValue to touches?.intValue }
                .takeWhile { it.second == touched }
                .collect { reveal.bringIntoView() }
        }
    }
    val lastAt = remember { arrayOf(androidx.compose.ui.geometry.Offset.Unspecified) }
    ServerUpdateRows(
        state = state,
        narrow = narrow,
        onCheck = c::check,
        onStart = c::start,
        onDismiss = c::dismiss,
        onFinish = c::finish,
        onNoteClear = c::clearStartNote,
        modifier = Modifier.bringIntoViewRequester(reveal).onGloballyPositioned {
            val at = it.positionInRoot()
            if (at != lastAt[0]) { lastAt[0] = at; layout.intValue++ }
        },
    )
}

/** How long a reveal stays pending for the tab's content to settle. */
private const val REVEAL_MS = 2_500L

/** The rows for [state]: the goldens and behaviour tests draw this directly. */
@Composable
internal fun ServerUpdateRows(
    state: ServerUpdateState,
    narrow: Boolean,
    onCheck: () -> Unit = {},
    onStart: () -> Unit = {},
    onDismiss: (String) -> Unit = {},
    onFinish: () -> Unit = {},
    onNoteClear: () -> Unit = {},
    confirming: Boolean = false,
    /** Goldens: the version window drawn open. */
    windowOpen: Boolean = false,
    /** Goldens pin the window's clock. */
    now: () -> Long = System::currentTimeMillis,
    modifier: Modifier = Modifier,
) {
    if (!state.sectionVisible) return
    var confirm by remember { mutableStateOf(confirming) }
    var window by remember { mutableStateOf(windowOpen) }
    val doc = state.doc
    val view = state.view
    if (window) ServerVersionWindow(state, onStart = { onNoteClear(); onStart() }, onDismiss = { window = false }, onFinish = onFinish, onDismissRun = onDismiss, now = now, onCheck = onCheck)
    SettingsSection(ServerUpdateCopy.TITLE, AnnotatedString(ServerUpdateCopy.CAPTION), narrow, modifier = modifier.testTag(ServerUpdateTags.Section)) {
        val statusRow: @Composable (String, String?, Pair<ImageVector, Color>?, (@Composable (Modifier) -> Unit)?) -> Unit = { title, caption, result, control ->
            SettingsRow(
                kind = RowKind.Server,
                narrow = narrow,
                text = { m ->
                    val words = Modifier.testTag(ServerUpdateTags.Status).semantics { liveRegion = LiveRegionMode.Polite }
                    if (result == null) {
                        SettingsRowText(title, caption?.let(::AnnotatedString), m.then(words))
                    } else {
                        // A result pairs its icon with the words (never colour alone).
                        Row(m, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(result.first, contentDescription = null, tint = result.second, modifier = Modifier.padding(top = 2.dp).size(16.dp).testTag(ServerUpdateTags.ResultIcon))
                            SettingsRowText(title, caption?.let(::AnnotatedString), Modifier.weight(1f).then(words))
                        }
                    }
                },
                control = control,
            )
        }
        // Idle and Pending: the server's version under the words opens the version window (the web's version button and badge).
        val versionRow: @Composable (String, String?, (@Composable (Modifier) -> Unit)?) -> Unit = { title, caption, control ->
            SettingsRow(
                kind = RowKind.Server,
                narrow = narrow,
                text = { m ->
                    Column(m) {
                        SettingsRowText(title, caption?.let(::AnnotatedString), Modifier.testTag(ServerUpdateTags.Status).semantics { liveRegion = LiveRegionMode.Polite })
                        ServerVersionLink(doc?.currentVersion, pending = view is UpdateView.Pending, onOpen = { window = true })
                    }
                },
                control = control,
            )
        }
        val checkKey: @Composable (Modifier) -> Unit = { m ->
            TetherKey(
                onClick = onCheck,
                enabled = !state.checking,
                classes = KeyClasses.ButtonSecondary,
                label = if (state.checking) ServerUpdateCopy.CHECKING_KEY else ServerUpdateCopy.CHECK,
                icon = TetherIcons.RefreshCw,
                iconSize = 14.dp,
                modifier = m.testTag(ServerUpdateTags.Check),
            )
        }
        state.refusal?.let {
            // The server said no to this sign-in: its own sentence, in plain words (never a quiet nothing).
            statusRow(ServerUpdateCopy.REFUSED_TITLE, it, null, null)
            return@SettingsSection
        }
        if (state.signedOut) {
            statusRow("Signed out", ServerUpdateCopy.SIGNED_OUT, null, null)
            return@SettingsSection
        }
        if (doc == null) {
            statusRow(if (state.readFailed) "Server update" else "Checking", if (state.readFailed) ServerUpdateCopy.UNREACHABLE else ServerUpdateCopy.CHECKING, null, if (state.readFailed) checkKey else null)
            return@SettingsSection
        }
        when (view) {
            is UpdateView.Running -> {
                val restarting = view.index == UpdatePhases.RESTARTING
                val head = if (state.outage) (if (restarting) ServerUpdateCopy.RESTARTING else ServerUpdateCopy.RECONNECTING) else UpdatePhases.label(view.index)
                val detail = ServerUpdateCopy.detail(view)
                SettingsRow(
                    kind = RowKind.Server,
                    narrow = narrow,
                    text = { m ->
                        Column(m, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            SettingsRowText(
                                "Updating${view.version?.let { " to $it" }.orEmpty()}",
                                AnnotatedString("$head · Step ${view.index + 1} of ${view.count}"),
                                Modifier.testTag(ServerUpdateTags.Status).semantics { liveRegion = LiveRegionMode.Polite },
                            )
                            UpdateSteps(view.index, view.count, Modifier.testTag(ServerUpdateTags.Progress))
                            Text(detail, color = LocalTetherTokens.current.muted, style = settingsText(com.tether.app.ui.theme.LocalTetherTypography.current.ui, 12.5f, 450, lineHeight = 1.5f))
                            Text(ServerUpdateCopy.STAYS_OPEN, color = LocalTetherTokens.current.muted, style = settingsText(com.tether.app.ui.theme.LocalTetherTypography.current.ui, 12.5f, 450, lineHeight = 1.5f))
                        }
                    },
                    control = { m ->
                        TetherKey(onClick = {}, enabled = false, classes = KeyClasses.ButtonSecondary, label = "Updating…", leading = { Spinner(14.dp, LocalTetherTokens.current.muted) }, modifier = m)
                    },
                )
            }
            is UpdateView.Done -> statusRow(
                ServerUpdateCopy.updated(view.version),
                ServerUpdateCopy.nowOn(doc.currentVersion ?: view.version) + (view.tookSec?.let { " Took ${it / 60}:${"%02d".format(it % 60)}." } ?: ""),
                TetherIcons.Check to LocalTetherTokens.current.running,
            ) { m ->
                TetherKey(onClick = onFinish, classes = KeyClasses.ButtonPrimary, label = ServerUpdateCopy.DONE_KEY, modifier = m.testTag(ServerUpdateTags.Dismiss))
            }
            is UpdateView.Failed -> statusRow(view.title, view.line, TetherIcons.X to LocalTetherTokens.current.danger) { m ->
                TetherKey(onClick = { onDismiss(view.runId) }, classes = KeyClasses.ButtonSecondary, label = ServerUpdateCopy.DONE_KEY, modifier = m.testTag(ServerUpdateTags.Dismiss))
            }
            is UpdateView.Pending, UpdateView.Idle -> {
                val latest = doc.latestVersion
                when {
                    view is UpdateView.Pending && view.refused -> versionRow(ServerUpdateCopy.available(latest), ServerUpdateCopy.REFUSED_CHANGES, checkKey)
                    view is UpdateView.Pending && doc.installedAhead -> versionRow(ServerUpdateCopy.available(latest), ServerUpdateCopy.AHEAD, checkKey)
                    view is UpdateView.Pending && !doc.deployAvailable -> versionRow(ServerUpdateCopy.available(latest), ServerUpdateCopy.UNAVAILABLE, checkKey)
                    view is UpdateView.Pending -> {
                        versionRow(ServerUpdateCopy.available(latest), ServerUpdateCopy.youHave(doc.currentVersion).ifEmpty { null }) { m ->
                            TetherKey(
                                onClick = { onNoteClear(); confirm = true },
                                enabled = !state.starting && !confirm,
                                classes = KeyClasses.ButtonPrimary,
                                label = ServerUpdateCopy.updateKey(latest),
                                icon = TetherIcons.Download,
                                iconSize = 14.dp,
                                modifier = m.testTag(ServerUpdateTags.Update),
                            )
                        }
                        if (doc.notes.isNotEmpty()) {
                            SettingsRow(
                                kind = RowKind.Server,
                                narrow = narrow,
                                text = { m -> SettingsRowText("What's changed", AnnotatedString(doc.notes.joinToString("\n") { "• $it" }), m.testTag(ServerUpdateTags.Notes)) },
                            )
                        }
                        if (confirm) {
                            SettingsRow(
                                kind = RowKind.Server,
                                narrow = narrow,
                                text = { m -> SettingsRowText(ServerUpdateCopy.CONFIRM_TITLE, AnnotatedString(ServerUpdateCopy.RESTART_LINE), m.testTag(ServerUpdateTags.Confirm)) },
                                control = { m ->
                                    // Stacked under its text (phone) the pair fills the row like every other key here, half each.
                                    val fills = LocalSettingsRowsStack.current
                                    Row(m, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TetherKey(
                                            onClick = { confirm = false; onStart() },
                                            enabled = !state.starting,
                                            classes = KeyClasses.ButtonPrimary,
                                            label = ServerUpdateCopy.CONFIRM,
                                            modifier = (if (fills) Modifier.weight(1f) else Modifier).testTag(ServerUpdateTags.ConfirmKey),
                                        )
                                        TetherKey(onClick = { confirm = false }, classes = KeyClasses.ButtonSecondary, label = ServerUpdateCopy.CANCEL, modifier = (if (fills) Modifier.weight(1f) else Modifier).testTag(ServerUpdateTags.Cancel))
                                    }
                                },
                            )
                        }
                    }
                    else -> versionRow(ServerUpdateCopy.upToDate(doc.currentVersion), null, checkKey)
                }
            }
        }
        // The start's own words: why it did not start (a refusal shows the server's sentence), or the stale note.
        state.startNote?.let { note ->
            SettingsRow(
                kind = RowKind.Server,
                narrow = narrow,
                text = { m -> SettingsRowText("Not started", AnnotatedString(note), m.testTag(ServerUpdateTags.Note).semantics { liveRegion = LiveRegionMode.Polite }) },
            )
        }
    }
}

/** The six steps as a progress bar (web `ub.steps`): done, current, to do. */
@Composable
private fun UpdateSteps(index: Int, count: Int, modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    val label = "Step ${index + 1} of $count: ${UpdatePhases.label(index)}"
    Row(
        modifier.fillMaxWidth().semantics {
            progressBarRangeInfo = ProgressBarRangeInfo(index.toFloat(), 0f..count.toFloat(), count)
            stateDescription = label
        },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        repeat(count) { i ->
            val shape = RoundedCornerShape(2.dp)
            // Done = accent fill; current = accent-soft fill with a 1.5 dp accent edge (web `.step[data-s="current"]`); to do = faint. Amber is for waiting/warning only.
            val seg = Modifier.weight(1f).height(if (i == index) 6.dp else 4.dp)
            Box(
                when {
                    i < index -> seg.background(t.accent, shape)
                    i == index -> seg.background(t.css.accentSoft, shape).border(1.5.dp, t.accent, shape).testTag(ServerUpdateTags.CurrentStep)
                    else -> seg.background(t.muted.copy(alpha = 0.3f), shape)
                },
            )
        }
    }
}
