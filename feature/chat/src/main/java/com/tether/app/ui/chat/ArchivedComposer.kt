package com.tether.app.ui.chat

import android.content.ClipData
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tether.app.client.Archived
import com.tether.app.client.ArchivedPage
import com.tether.app.client.ArchivedSource
import com.tether.app.client.ArchivedVerdict
import com.tether.app.client.ReopenOutcome
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.model.QueuedMessage
import com.tether.app.ui.components.tetherWell
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import kotlinx.coroutines.launch

/** GH #350: the chat on screen is archived, so a failed bubble offers no Send again. Provided by the shell. */
val LocalChatArchived = androidx.compose.runtime.compositionLocalOf { false }

/** GH #350: provided by the shell; the default reaches no server. */
val LocalArchivedSource = staticCompositionLocalOf<ArchivedSource> { ArchivedSource.Unavailable }

internal const val ARCHIVED_BAR_TAG = "composer-archived"
internal const val ARCHIVED_REOPEN_TAG = "composer-archived-reopen"
internal const val ARCHIVED_DRAFT_TAG = "composer-archived-draft"

/**
 * The server's answer about one chat: null [verdict] = it does not list it or did not answer (the button stays).
 * [olderServer]: it has no such route, so there is no Reopen.
 */
private data class Looked(val verdict: ArchivedVerdict?, val olderServer: Boolean)

/**
 * The web's archived composer (chat-view.tsx `archived` + archived-bar.tsx): the waiting messages, only readable, then
 * "Archived. Read only." with Reopen or the reason. The composer returns when the session list says the chat is open.
 */
@Composable
internal fun ArchivedComposer(
    session: AgentSession,
    queued: List<QueuedMessage>,
    onOpenSession: (String) -> Unit,
    modifier: Modifier = Modifier,
    drafts: QueueDrafts = queueDrafts(),
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val source = LocalArchivedSource.current
    val scope = rememberCoroutineScope()
    SideEffect { drafts.sawArchived(session.id) }
    var looked by remember(session.id, source) { mutableStateOf<Looked?>(null) }
    var busy by remember(session.id) { mutableStateOf(false) }
    var outcome by remember(session.id) { mutableStateOf<ReopenOutcome?>(null) }
    LaunchedEffect(session.id, source) {
        val page = source.page(session.id, null)
        looked = Looked(
            verdict = (page as? ArchivedPage.Ok)?.rows?.firstOrNull { it.session.id == session.id }?.reopen,
            olderServer = (page as? ArchivedPage.Failed)?.olderServer == true,
        )
    }
    val answered = looked
    val refusal = answered?.let { Archived.barRefusal(session.provider, session.readOnly, it.verdict) }
    val pressed = outcome as? ReopenOutcome.Refused
    val final = refusal != null || (pressed != null && Archived.isFinalRefusal(pressed.code))
    val successor = pressed?.successor ?: refusal?.successor
    val reason = when (val o = outcome) {
        is ReopenOutcome.Refused -> Archived.reason(o.code, session.provider)
        ReopenOutcome.Restart -> tr("Restart Tether to finish updating, then try again.")
        ReopenOutcome.Lost -> tr("No answer from Tether. Check your connection and try again.")
        ReopenOutcome.Failed -> tr("Could not reopen this chat. Try again.")
        is ReopenOutcome.Opened -> null
        null -> refusal?.let { Archived.reason(it.code, session.provider) }
    }
    Column(modifier.fillMaxWidth().testTag(ARCHIVED_BAR_TAG), verticalArrangement = Arrangement.spacedBy(t.css.spaceSm)) {
        ArchivedQueue(queued, cannotReopen = session.readOnly || Archived.isRetired(session.provider) || !session.handedOffTo.isNullOrEmpty())
        KeptDrafts(session.id, queued, drafts)
        Text(tr("Archived. Read only."), style = type.body, color = t.ink)
        reason?.let {
            // A press's answer interrupts; what the lookup found waits its turn.
            val mode = if (outcome != null) LiveRegionMode.Assertive else LiveRegionMode.Polite
            Text(it, style = type.body, color = t.muted, modifier = Modifier.semantics { liveRegion = mode })
        }
        if (successor != null) {
            TextButton(onClick = { onOpenSession(successor) }) { Text(tr("Open the session that took over")) }
        }
        if (answered != null && !answered.olderServer && !final) {
            TextButton(
                enabled = !busy,
                onClick = {
                    busy = true
                    outcome = null
                    scope.launch {
                        val result = source.reopen(session.id)
                        busy = false
                        outcome = result
                        if (result is ReopenOutcome.Opened) onOpenSession(result.id)
                    }
                },
                modifier = Modifier.heightIn(min = 44.dp).testTag(ARCHIVED_REOPEN_TAG),
            ) { Text(if (busy) tr("Reopening…") else tr("Reopen")) }
        }
    }
}

/** An archived chat's waiting messages: only readable, with why. */
@Composable
internal fun ArchivedQueue(queued: List<QueuedMessage>, cannotReopen: Boolean) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    if (queued.isEmpty()) return
    val shape = RoundedCornerShape(t.radiusMd)
    Column(
        Modifier.fillMaxWidth().heightIn(max = 176.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(t.css.spaceSm),
    ) {
        Text(
            if (cannotReopen) tr("This chat is read only.") else tr("Reopen the chat to send or change this."),
            style = type.body,
            color = t.muted,
        )
        SelectionContainer {
            Column(verticalArrangement = Arrangement.spacedBy(t.css.spaceXs)) {
                // The queue strip's row look (QueuedMessageRow), with the whole message and no X.
                queued.forEach { message ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .tetherWell(t, shape)
                            .queueEdge(t.lineStrong)
                            .heightIn(min = 44.dp)
                            .padding(horizontal = t.css.spaceSm, vertical = t.css.spaceSm),
                        horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm),
                    ) {
                        Icon(TetherIcons.Clock, contentDescription = null, tint = t.muted, modifier = Modifier.padding(top = 4.dp).size(13.dp))
                        Column(Modifier.weight(1f)) {
                            if (message.text.isNotEmpty()) Text(message.text, style = type.body, color = t.ink)
                            // A message of only files is its file names.
                            message.attachments?.forEach { Text(it.name, style = type.body, color = t.muted) }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Typed text the server's rows do not show and no open sheet holds (an archive closed it, the send is unanswered, or the row
 * left). It stays, readable and copyable, until the operator throws it away; the row's sheet, while there is one, opens with it.
 */
@Composable
internal fun KeptDrafts(sessionId: String, queued: List<QueuedMessage>, drafts: QueueDrafts) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    val kept = drafts.of(sessionId).filter { (queueId, draft) ->
        val stored = queued.firstOrNull { it.queueId == queueId }?.text
        queueId != drafts.showing && draft.text.isNotBlank() && (stored == null || draftChanged(draft.text, stored))
    }
    if (kept.isEmpty()) return
    Column(Modifier.fillMaxWidth().heightIn(max = 176.dp).verticalScroll(rememberScrollState())) {
        kept.forEach { (queueId, draft) ->
            val text = draft.text
            SelectionContainer {
                Text(text, style = type.body, color = t.ink, modifier = Modifier.testTag(ARCHIVED_DRAFT_TAG))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm)) {
                TextButton(onClick = { drafts.drop(sessionId, queueId) }, modifier = Modifier.heightIn(min = 44.dp)) { Text(tr("Discard typed text")) }
                TextButton(
                    onClick = { scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("", text))) } },
                    modifier = Modifier.heightIn(min = 44.dp),
                ) { Text(tr("Copy")) }
            }
        }
    }
}
