package com.tether.app.ui.overview

import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Users
import com.tether.app.client.ClientIpCopy
import com.tether.app.client.ClientIpModel
import com.tether.app.client.NodeRegistryRules
import com.tether.app.protocol.serverSentence
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.model.OverviewConsoleItem
import com.tether.app.ui.components.CssBorder
import com.tether.app.ui.components.KeyClasses
import com.tether.app.ui.components.TetherKey
import com.tether.app.ui.components.cssSurface
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.text.codeText
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import com.tether.app.ui.theme.TetherDimens
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

/** Tags of the console-level (Client IP) attention items and their dialog. */
object ClientIpTags {
    const val Ask = "overview-client-ip-ask"
    const val Warning = "overview-client-ip-warning"
    const val Answer = "overview-client-ip-answer"
    const val Skip = "overview-client-ip-skip"
    const val Note = "overview-client-ip-note"
    const val Fix = "overview-client-ip-fix"
    const val Source = "overview-client-ip-source"
    const val Dialog = "client-ip-dialog"
    const val NotNow = "client-ip-dialog-not-now"
    const val Primary = "client-ip-dialog-primary"
    const val NoChange = "client-ip-dialog-no-change"
    const val Header = "client-ip-dialog-header"
    const val Details = "client-ip-dialog-details"
    const val DetailsBody = "client-ip-dialog-details-body"
    fun choice(value: String) = "client-ip-dialog-choice:$value"
    fun suggestion(name: String) = "client-ip-dialog-suggestion:$name"
}

/** How long a save may stay unanswered before the item says so (client-ip-items.tsx:27): the item leaving on the next overview update is the only acknowledgement. */
internal const val CLIENT_IP_SAVE_TIMEOUT_MS = 6000L

internal val CLIENT_IP_SAVE_FAILED: String get() = tr("Couldn't save. Try again.")

/**
 * Where focus goes when an answered console item leaves (client-ip-items.tsx:32-37): the banner's heading while
 * it still exists, else the page's "Overview" title (the nearest stable landmark above the banner), never nothing.
 */
internal class OverviewFocus(val scope: CoroutineScope) {
    val heading = FocusRequester()
    val title = FocusRequester()

    /** Whether the banner's heading is composed right now. */
    var headingShown = false

    fun focusPanel() {
        runCatching { if (headingShown) heading.requestFocus() else title.requestFocus() }
    }
}

private enum class Busy { Skip, Save }

/** The disabled Skip is dimmed like the web's `button:disabled { opacity: 0.48 }` (globals.css:88-92) while a write is in flight. */
internal fun skipAlpha(busy: Boolean): Float = if (busy) 0.48f else 1f

private class Awaiting {
    var awaiting = false
    var dialogOpen = false
}

/**
 * client-ip-items.tsx:42-182 `ClientIpAskItem` — the one-time "how do visitors reach Tether?" question, with Answer
 * (opens the dialog) and Skip. Every write is ONE `set-server-settings` frame sent only by an operator press, never at
 * arrival or render; [onUpdate] says whether it was sent.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ClientIpAskItem(item: OverviewConsoleItem, onUpdate: (JsonObject) -> Boolean, focus: OverviewFocus) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val track = remember { Awaiting() }
    var busy by remember { mutableStateOf<Busy?>(null) }
    var failed by remember { mutableStateOf(false) }
    var notSent by remember { mutableStateOf(false) }
    var dialogOpen by remember { mutableStateOf(false) }
    var sendSeq by remember { mutableIntStateOf(0) }
    val detection = ClientIpModel.detection(item.askKind, item.suggestedSource)
    var answer by remember { mutableStateOf(ClientIpModel.initialAnswer(detection)) }
    // The server can change the question under an open dialog: the preselection follows it.
    val askShape = "${item.askKind.orEmpty()}|${item.suggestedSource.orEmpty()}"
    var shownShape by remember { mutableStateOf(askShape) }
    if (shownShape != askShape) {
        shownShape = askShape
        answer = ClientIpModel.initialAnswer(detection)
    }
    val note = remember { FocusRequester() }

    // The item leaving is the only acknowledgement of a write: focus moves only when a write was awaited or the dialog was open.
    DisposableEffect(Unit) {
        onDispose {
            if (track.awaiting || track.dialogOpen) focus.scope.launch { withFrameNanos { }; focus.focusPanel() }
        }
    }
    LaunchedEffect(sendSeq) {
        if (sendSeq == 0) return@LaunchedEffect
        delay(CLIENT_IP_SAVE_TIMEOUT_MS)
        track.awaiting = false
        busy = null
        failed = true
    }
    LaunchedEffect(failed) { if (failed) runCatching { note.requestFocus() } }

    fun send(kind: Busy, patch: JsonObject) {
        failed = false
        notSent = !onUpdate(patch)
        // ta-i2fe: nothing went out, so nothing is in flight: no busy key, no wait, no "Couldn't save" later.
        if (notSent) {
            busy = null
            track.awaiting = false
            return
        }
        busy = kind
        track.awaiting = true
        sendSeq++
    }

    Column(Modifier.fillMaxWidth().testTag(ClientIpTags.Ask)) {
        ConsoleMeta(warning = false, since = null, now = 0L)
        ConsoleSummary(item.summary)
        Row(
            Modifier.fillMaxWidth().padding(top = 9.6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.4.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val arrow: (@Composable androidx.compose.foundation.layout.RowScope.() -> Unit)? =
                if (busy == Busy.Save) null else { { Arrow(t.ink) } }
            TetherKey(
                onClick = { track.dialogOpen = true; dialogOpen = true },
                classes = KeyClasses.ButtonSecondary,
                label = if (busy == Busy.Save) tr("Saving…") else tr("Answer"),
                enabled = busy == null,
                modifier = Modifier.testTag(ClientIpTags.Answer),
                trailing = arrow,
            )
            Box(
                Modifier
                    .testTag(ClientIpTags.Skip)
                    .alpha(skipAlpha(busy != null))
                    .heightIn(min = TetherDimens.touchTargetDp)
                    .widthIn(min = TetherDimens.touchTargetDp)
                    .clickable(enabled = busy == null, role = Role.Button) { send(Busy.Skip, ClientIpModel.skipPatch()) }
                    .padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(if (busy == Busy.Skip) tr("Skipping…") else tr("Skip"), style = css(type.ui, 0.86f, 650), color = t.violet)
            }
        }
        val line = when {
            failed -> CLIENT_IP_SAVE_FAILED
            notSent -> NodeRegistryRules.NOT_SENT_MESSAGE
            else -> null
        }
        if (line != null) {
            Text(
                line,
                style = css(type.ui, 0.75f, 400),
                color = t.faint,
                modifier = Modifier
                    .padding(top = 8.dp)
                    .testTag(ClientIpTags.Note)
                    .focusRequester(note)
                    .focusable()
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
    if (dialogOpen) {
        ClientIpConfirmDialog(
            detection = detection,
            answer = answer,
            onAnswer = { answer = it },
            onDismiss = { track.dialogOpen = false; dialogOpen = false },
            onSave = {
                ClientIpModel.savePatch(answer)?.let { patch ->
                    track.dialogOpen = false
                    dialogOpen = false
                    send(Busy.Save, patch)
                }
            },
        )
    }
}

/** client-ip-items.tsx:158-182 `ClientIpWarningItem` — "your proxy isn't sending the visitor's address", which clears itself. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ClientIpWarningItem(item: OverviewConsoleItem, now: Long, onOpenSettings: () -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val since = item.since?.takeIf { it > 0 }
    val source = if (item.source == "override") "TETHER_TRUSTED_PROXY" else ClientIpCopy.sourceLabel(item.source)
    Column(Modifier.fillMaxWidth().testTag(ClientIpTags.Warning)) {
        ConsoleMeta(warning = true, since = since, now = now)
        ConsoleSummary(item.summary)
        FlowRow(
            Modifier.fillMaxWidth().padding(top = 9.6.dp),
            horizontalArrangement = Arrangement.spacedBy(9.6.dp),
            verticalArrangement = Arrangement.spacedBy(9.6.dp),
        ) {
            Text(
                codeText(source, breakAnywhere = true),
                style = css(type.mono, 0.78f, 500),
                color = t.ink,
                modifier = Modifier
                    .testTag(ClientIpTags.Source)
                    .weight(1f)
                    .widthIn(min = 192.dp)
                    .cssSurface(RoundedCornerShape(t.radiusSm), t.graphite, CssBorder(1.dp, t.line))
                    .padding(horizontal = 11.2.dp, vertical = 8.8.dp),
            )
            TetherKey(
                onClick = onOpenSettings,
                classes = KeyClasses.ButtonSecondary,
                label = tr("See how to fix it"),
                modifier = Modifier.testTag(ClientIpTags.Fix),
                trailing = { Arrow(t.ink) },
            )
        }
    }
}

/** The meta row of a console item: the icon + "Sign-in limits", the dot, "This console", and a warning's age at the end. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConsoleMeta(warning: Boolean, since: Long?, now: Long) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val age = since?.let { (now - it).coerceAtLeast(0L) }
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(7.2.dp),
        verticalArrangement = Arrangement.spacedBy(3.2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(if (warning) TetherIcons.TriangleAlert else Lucide.Users, contentDescription = null, tint = t.attentionInk, modifier = Modifier.size(13.dp))
            Text(tr("Sign-in limits"), style = css(type.ui, 0.8f, 650), color = t.attentionInk)
        }
        Text("·", style = css(type.ui, 0.8f, 400), color = t.faint, modifier = Modifier.clearAndSetSemantics { })
        Text(tr("This console"), style = css(type.ui, 1.05f, 700, trackingEm = -0.015f, lineHeight = 1.3f), color = t.white)
        if (age != null) {
            Text(
                OverviewFormat.duration(age),
                style = css(type.mono, 0.75f, 500),
                color = t.muted,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f).semantics { contentDescription = tr(", shared for {describeDuration}", "describeDuration" to OverviewFormat.describeDuration(age)) },
            )
        }
    }
}

@Composable
private fun ConsoleSummary(summary: String) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Text(OverviewPresentation.prose(serverSentence(summary)), style = css(type.ui, 0.98f, 680), color = t.white, modifier = Modifier.padding(top = 5.6.dp))
}
