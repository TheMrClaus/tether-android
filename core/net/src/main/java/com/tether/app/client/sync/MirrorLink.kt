package com.tether.app.client.sync

import com.tether.app.mirror.HydratedSession
import com.tether.app.mirror.JournalMirror
import com.tether.app.mirror.SessionRowInput
import com.tether.app.protocol.AgentEvent
import com.tether.app.protocol.ServerMessage
import com.tether.app.protocol.TetherJson
import com.tether.app.protocol.fold.reduce
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.tree.JsArr
import com.tether.app.protocol.tree.JsCodec
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.str
import kotlinx.coroutines.CompletableDeferred

/**
 * The reducer the mirror's LOCAL bases depend on (SYNC_DESIGN §2.4): the vendored reducer
 * corpus (its manifest `tetherSha`) plus the protocol the port models (TARGET_PROTOCOL_VERSION).
 * A new APK with another reducer port changes it, which clears the cursors of local checkpoints.
 * MirrorVersionTest pins the SHA to `parity-corpus/corpus-manifest.json`, so a corpus re-sync
 * must bump it.
 *
 * ta-ylh (superseded by ta-m7ef: see [REDUCER_PROTOCOL_VERSION]): keyed on TARGET, the protocol the port models (since ta-3uk the advertised
 * PROTOCOL_VERSION is defined as TARGET, so the two cannot split again): the v133 fold keeps queued-message `origin` / `noticeKind`, so a checkpoint folded by the v132
 * port must not be reused, although the corpus did not move. T15.8: the corpus moved to 887c222.
 */
// L6b-1: re-vendored at web 83ac0ea5 (v191); L6b-2/L6b-3 port the remaining fold classes under this same version.
// AND-122 OCB-A: re-vendored at web 134f24ae (v192, REDUCER_VERSION 12: queued_message_deferred / pendingSteers, removed "not_run").
// AND-124: re-vendored at web 5c8cd6b8 (v194, REDUCER_VERSION 14: session-level requests; 13: proposal cardType / closedBy).
const val REDUCER_CORPUS_SHA = "5c8cd6b861d7636377b3a6e0bebd82f4ebcaf6d4"

/**
 * delivery A4a: the fold now folds v155's `queued_message_delivered` (steered `user:<turnId>:<queueId>` block), `heldReason` and the queued attachments
 * (dc1bc720, delivery L1), so a checkpoint folded by the v152 port is not reused.
 *
 * ta-m7ef: the protocol the vendored REDUCER corpus (and so the fold) models: 19c56e25, v152 (ta-d3tj.10, R1: the fold now
 * writes sessionErrors / errorAt / endedAt, clears lastError at turn start, folds withdrawnQueueIds, queued held and peer
 * sender, task reopen/terminal dedupe and summary/outputFile, the spawned-run summary and the pi-dialog replace). The app's
 * TARGET_PROTOCOL_VERSION stays 143 until ta-d3tj.7. The bump clears the cursors of local checkpoints, which re-base from
 * the server. A change to the fold bumps this, with the corpus.
 */
const val REDUCER_PROTOCOL_VERSION = 194

/**
 * L6b-3: the fold revision under the same corpus/protocol. L6b-1 re-vendored 83ac0ea5 with the fold still partly behind (revision 1,
 * the bare "sha/v191"); L6b-2 ported the tool block ts / endedAt, the compaction afterBlockId and the turn contentVersion
 * (revision 2); L6b-3 ported the task startedAt, the approval choice kind, the uncapped resume horizon and the replay-steer
 * queue id (revision 3), so a checkpoint folded earlier re-bases once more. A fold change bumps it (the rule above).
 * AND-122 OCB-A: the v192 corpus is ported whole, so the revision restarts at 0 under the new sha/protocol.
 */
const val REDUCER_FOLD_REVISION = 0
val REDUCER_VERSION: String = "$REDUCER_CORPUS_SHA/v$REDUCER_PROTOCOL_VERSION/r$REDUCER_FOLD_REVISION"

/**
 * T13.1: what the client's frame handlers hand the mirror (SYNC_DESIGN §2.3), as mirror
 * writes. Stateless: every call names the origin of the socket the frame came on.
 */
class MirrorLink(val mirror: JournalMirror) {

    /** `ready` (full list: missing rows become gone), `created` / `session-update` (upsert). */
    fun sessions(origin: String, sessions: List<AgentSession>, full: Boolean) {
        mirror.recordSessions(origin, sessions.map(::row), full)
    }

    /** A snapshot: with state it re-bases; without, the server confirmed the cursor (§3.1). */
    fun snapshot(origin: String, message: ServerMessage.Snapshot) {
        val state = message.state
        if (state == null) {
            mirror.recordVerified(origin, message.sessionId, message.throughSeq)
        } else {
            mirror.recordState(
                origin, message.sessionId, message.throughSeq, message.trimmedBefore, state,
                keptDetailIds(state, message.trimmedBefore),
            )
        }
    }

    /**
     * An event the cursor folded. A seqless one is never persisted and clears the cursor (§2.3);
     * the returned deferred completes once that clear is committed (the caller waits for it
     * before folding). Null for an ordinary event.
     */
    fun event(origin: String, sessionId: String, event: AgentEvent): CompletableDeferred<Unit>? {
        val seq = event.seq ?: return mirror.recordSeqless(origin, sessionId)
        mirror.recordEvent(origin, sessionId, seq, event.type, event.ts, event.raw.toString())
        return null
    }

    /** `turns-detail`: [tree] (the session's current projection, if any) gives each turn's index. */
    fun turnsDetail(origin: String, sessionId: String, turns: JsObj, tree: JsObj?) {
        val order = (tree?.get("turnOrder") as? JsArr)?.mapNotNull { it.str }.orEmpty()
        val entries = LinkedHashMap<String, Pair<Int?, JsObj>>()
        for ((turnId, turn) in turns) {
            val obj = turn as? JsObj ?: continue
            entries[turnId] = order.indexOf(turnId).takeIf { it >= 0 } to obj
        }
        if (entries.isNotEmpty()) mirror.recordTurnDetails(origin, sessionId, entries)
    }

    fun opened(origin: String, sessionId: String) = mirror.recordOpened(origin, sessionId)

    fun drop(origin: String, sessionId: String) = mirror.dropSession(origin, sessionId)

    companion object {
        fun row(session: AgentSession) = SessionRowInput(
            sessionId = session.id,
            json = TetherJson.encodeToString(AgentSession.serializer(), session),
            updatedAt = session.updatedAt,
            lastMessageAt = session.lastMessageAt,
            pinned = session.pinned,
            runtimeArchived = session.runtimeArchived,
        )

        fun decodeSession(json: String): AgentSession? = try {
            TetherJson.decodeFromString(AgentSession.serializer(), json)
        } catch (_: IllegalArgumentException) {
            null // kotlinx SerializationException is an IllegalArgumentException
        }

        /**
         * The fetched turn details a new server [state] leaves useful: those of turns it still
         * holds trimmed (index < [trimmedBefore]). Every other detail is superseded (§2.3): the
         * state holds that turn in full, or no longer holds it. No trimmedBefore = none.
         */
        fun keptDetailIds(state: JsObj, trimmedBefore: Int?): Set<String> {
            if (trimmedBefore == null || trimmedBefore <= 0) return emptySet()
            val order = (state["turnOrder"] as? JsArr) ?: return emptySet()
            return order.take(trimmedBefore).mapNotNull { it.str }.toSet()
        }

        /** `{...base, turnsById: {...base.turnsById, ...details}}`: RealTetherClient's turns-detail merge. */
        fun splice(base: JsObj, details: Map<String, JsObj>): JsObj {
            if (details.isEmpty()) return base
            val turnsById = base["turnsById"] as? JsObj ?: JsObj.EMPTY
            return base.put("turnsById", turnsById.spread(JsObj.from(details)))
        }

        /**
         * The projection a mirrored session rebuilds to (§10 C2): `fold(splice(base, details), tail)`
         * by the same reducer that folds live events. Throws what the reducer throws.
         */
        fun rebuild(session: HydratedSession): JsObj {
            var tree = splice(session.base, session.details)
            for (event in session.tail) tree = reduce(tree, event)
            return tree
        }

        /** Canonical JSON, for equality checks and logs-free comparisons. */
        fun canonical(tree: JsObj): String = JsCodec.canonical(tree)
    }
}
