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
import com.tether.app.protocol.model.SessionProjection

/** Text typed for a waiting message. [sent]: what was last sent for it and the server's rows do not show yet. */
internal data class QueueDraft(val sessionId: String, val text: String, val sent: String? = null)

/**
 * GH #350: what the operator typed in a waiting message's sheet, until the server's rows show it or the operator throws it
 * away. It lives outside the sheet, because an archive takes the sheet away with the composer. By queue id; held in memory.
 */
@Stable
class QueueDrafts {
    private val typed = mutableStateMapOf<String, QueueDraft>()
    private val held = HashSet<String>()

    /** The queue id whose sheet is on screen: its text is there, so it is not listed a second time. */
    internal var showing by mutableStateOf<String?>(null)

    internal fun keep(sessionId: String, queueId: String, text: String) {
        typed[queueId] = typed[queueId]?.copy(text = text) ?: QueueDraft(sessionId, text)
    }

    internal fun sent(sessionId: String, queueId: String, text: String) {
        typed[queueId] = QueueDraft(sessionId, text, sent = text)
    }

    /** Its sheet saw the archive, a held row or a lost connection: the text outlives the row. */
    internal fun hold(queueId: String) {
        held.add(queueId)
    }

    internal fun drop(queueId: String) {
        typed.remove(queueId)
        held.remove(queueId)
    }

    /** A row that left takes an edit that was never sent with it, unless its sheet was [hold]-ing it. */
    internal fun rowLeft(queueId: String) {
        if (typed[queueId]?.sent == null && queueId !in held) drop(queueId)
    }

    internal fun get(queueId: String): QueueDraft? = typed[queueId]

    internal fun text(queueId: String): String? = typed[queueId]?.text

    /** (queue id, draft) of one chat. */
    internal fun of(sessionId: String): List<Pair<String, QueueDraft>> = typed.entries.filter { it.value.sessionId == sessionId }.map { it.key to it.value }
}

/** The shell provides one for the process; without it each composer holds its own. */
val LocalQueueDrafts = compositionLocalOf<QueueDrafts?> { null }

@Composable
internal fun queueDrafts(): QueueDrafts = LocalQueueDrafts.current ?: remember { QueueDrafts() }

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
    if (done.isNotEmpty()) SideEffect { done.forEach { drafts.drop(it.first) } }
}
