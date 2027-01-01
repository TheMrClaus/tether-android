package com.tether.app.ui.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.tether.app.client.ArchivedPage
import com.tether.app.client.ArchivedSource
import com.tether.app.client.ReopenOutcome
import com.tether.app.protocol.model.SessionProjection

/** Text typed for a waiting message. [sent]: what was last sent for it and the server's rows do not show yet. */
internal data class QueueDraft(val text: String, val sent: String? = null)

private data class QueueDraftKey(val server: String, val sessionId: String, val queueId: String)

/**
 * GH #350: what the operator typed in a waiting message's sheet, until the server's rows show it or the operator throws it
 * away. A row that left does not take it. It lives outside the sheet, because an archive takes the sheet away with the
 * composer. By server, chat and queue id; held in memory (the web loses it on a page reload too).
 */
@Stable
class QueueDrafts {
    private val typed = mutableStateMapOf<QueueDraftKey, QueueDraft>()
    private val archived = HashSet<Pair<String, String>>()

    /** The configured server; empty until one is known. */
    private var server by mutableStateOf("")

    /** The queue id whose sheet is on screen: its text is there, so it is not listed a second time. */
    internal var showing by mutableStateOf<String?>(null)

    /** No configured server: the last one stays. */
    internal fun onServer(origin: String?) {
        if (origin != null && origin != server) server = origin
    }

    internal fun isFor(origin: String): Boolean = origin == server

    private fun find(sessionId: String, queueId: String): QueueDraftKey? =
        QueueDraftKey(server, sessionId, queueId).takeIf { it in typed }

    private fun keyFor(sessionId: String, queueId: String) = find(sessionId, queueId) ?: QueueDraftKey(server, sessionId, queueId)

    internal fun keep(sessionId: String, queueId: String, text: String) {
        val key = keyFor(sessionId, queueId)
        typed[key] = typed[key]?.copy(text = text) ?: QueueDraft(text)
    }

    internal fun sent(sessionId: String, queueId: String, text: String) {
        typed[keyFor(sessionId, queueId)] = QueueDraft(text, sent = text)
    }

    internal fun drop(sessionId: String, queueId: String) {
        find(sessionId, queueId)?.let { typed.remove(it) }
    }

    /** This chat was on screen archived: a row it still holds was held by the reopen, whatever reason it names. */
    internal fun sawArchived(sessionId: String) {
        archived.add(server to sessionId)
    }

    internal fun wasArchived(sessionId: String): Boolean = (server to sessionId) in archived

    /** [source] with every Reopen that worked (the sidebar's too) entered in the same history as [sawArchived]. */
    fun recording(source: ArchivedSource): ArchivedSource = object : ArchivedSource {
        override suspend fun page(query: String, before: String?): ArchivedPage = source.page(query, before)

        override suspend fun reopen(sessionId: String): ReopenOutcome {
            val at = server
            val outcome = source.reopen(sessionId)
            if (outcome is ReopenOutcome.Opened) archived.add(at to sessionId)
            return outcome
        }
    }

    internal fun get(sessionId: String, queueId: String): QueueDraft? = find(sessionId, queueId)?.let { typed[it] }

    internal fun text(sessionId: String, queueId: String): String? = get(sessionId, queueId)?.text

    /** (queue id, draft) of one chat. */
    internal fun of(sessionId: String): List<Pair<String, QueueDraft>> =
        typed.entries.filter { it.key.sessionId == sessionId && it.key.server == server }.map { it.key.queueId to it.value }
}

/** The shell provides one for the process; without it each composer holds its own. */
val LocalQueueDrafts = compositionLocalOf<QueueDrafts?> { null }

@Composable
internal fun queueDrafts(): QueueDrafts = LocalQueueDrafts.current ?: remember { QueueDrafts() }

/** Keys what is typed, and the archive history, by the configured server [origin]. */
@Composable
fun FollowDraftServer(drafts: QueueDrafts, origin: String?) {
    if (origin != null && !drafts.isFor(origin)) SideEffect { drafts.onServer(origin) }
}

/** The stored text as a sheet sends it (end trimmed) is not a change (the web's draftChanged). */
internal fun draftChanged(value: String, stored: String): Boolean = value != stored && value.trimEnd() != stored

/**
 * Does the journal show that the server took [text] for the row [key] (the web's savedByServer)? A held row saves as a new row
 * (`<key>~…`), and either may already have left the queue as a turn or a steer.
 */
internal fun savedByServer(projection: SessionProjection?, key: String, text: String): Boolean {
    if (projection == null) return false
    fun same(id: String?) = id != null && (id == key || id.startsWith("$key~"))
    if (projection.queuedMessages.any { same(it.queueId) && it.text == text }) return true
    if (projection.pendingSteers.any { same(it.queueId) && it.text == text }) return true
    return projection.turnsById.values.any { turn ->
        turn.blocksById.values.any { it.kind == "user_message" && it.text == text && same(it.queueId ?: turn.idempotencyKey) }
    }
}

/** Forgets the sent texts the server's rows now show. */
@Composable
internal fun PruneQueueDrafts(drafts: QueueDrafts, sessionId: String, projection: SessionProjection?) {
    val done = drafts.of(sessionId).filter { (queueId, draft) ->
        val sent = draft.sent
        sent != null && !draftChanged(draft.text, sent) && savedByServer(projection, queueId, sent)
    }
    if (done.isNotEmpty()) SideEffect { done.forEach { drafts.drop(sessionId, it.first) } }
}
