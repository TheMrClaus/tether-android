package com.tether.app.client

import com.tether.app.protocol.Attachment
import com.tether.app.protocol.tree.JsArr
import com.tether.app.protocol.tree.JsCodec
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsValue
import com.tether.app.protocol.tree.bool
import com.tether.app.protocol.tree.js
import com.tether.app.protocol.tree.num
import com.tether.app.protocol.tree.str
import java.util.UUID
import com.tether.app.protocol.helpers.PendingInput as Web

/**
 * T1.3: durable at-most-once operator input for the socket — typed glue over
 * [com.tether.app.protocol.helpers.PendingInput], the corpus-verified port of
 * lib/pending-input.mjs. Every rule (the gate, FIFO, caps, expiry, ack by key,
 * snapshot reconcile, the persisted `{v:2, records, cleared}` shape of
 * `tether:pendingInput`) lives in that port; this file only converts between the
 * web store (a JS tree) and typed values, and owns no constant or rule of its own
 * except [restoredFromPreviousProcess] (see there).
 */
object PendingInput {
    const val KIND_SEND = "send"
    const val KIND_QUEUE = "queue"

    /** The half-open watchdog window, lib/pending-input.mjs UNACKED_CLOSE_MS. */
    const val UNACKED_CLOSE_MS: Long = Web.UNACKED_CLOSE_MS.toLong()

    /** Tombstones kept for removed keys, lib/pending-input.mjs MAX_TOMBSTONES. */
    const val MAX_TOMBSTONES: Int = Web.MAX_TOMBSTONES

    /** use-tether.ts newIdempotencyKey: a v4 UUID (the send's idempotencyKey / queue-add's queueId). */
    fun newKey(): String = UUID.randomUUID().toString()

    fun emptyStore(): PendingStore = PendingStore(Web.emptyStore())

    /** Client-minted keys a (raw, journal-folded) projection proves were accepted. */
    fun acceptedKeys(projection: JsValue?): Set<String> = Web.acceptedKeys(projection)

    /** Delivered OR withdrawn (web `settledKeys`): never re-sent; only [acceptedKeys] may retract a "Not delivered" bubble. */
    fun settledKeys(projection: JsValue?): Set<String> = Web.settledKeys(projection)

    /** Record an outbound input before transmission; overflow (MAX_RECORDS) evicts oldest-first. */
    fun addRecord(
        store: PendingStore,
        key: String,
        kind: String,
        sessionId: String,
        text: String,
        now: Long,
        attachments: List<Attachment>? = null,
        /** T7.3: a v103 delegate mention riding this send (the web port shape-checks it again). */
        mention: com.tether.app.protocol.DelegateMention? = null,
        /** W110 (v183): the Reply / selection context riding this send or queue-add (persisted like a mention). */
        context: com.tether.app.protocol.MessageContext? = null,
    ): AddResult {
        val input = JsObj.of(
            "key" to js(key),
            "kind" to js(kind),
            "sessionId" to js(sessionId),
            "text" to js(text),
            "attachments" to attachments?.let { list -> JsArr.of(list.map(::attachmentTree)) },
            "mention" to mention?.let(::mentionTree),
            "context" to context?.let(::contextTree),
        )
        val result = Web.addRecord(store.tree, input, now.toDouble())
        return AddResult(PendingStore(result["store"] as JsObj), records(result["evicted"]))
    }

    /** Live ack (`turn_started.idempotencyKey` / `queued_message_added.queueId`): key alone, never kind. */
    fun ackKey(store: PendingStore, key: String?): RemoveResult {
        val result = Web.ackKey(store.tree, key?.let(::js))
        return RemoveResult(storeOf(result["store"], store), result["acked"].bool == true)
    }

    /** Operator withdrawal ("never deliver this") — mechanically identical to ack. */
    fun discardKey(store: PendingStore, key: String?): RemoveResult {
        val result = Web.discardKey(store.tree, key?.let(::js))
        return RemoveResult(storeOf(result["store"], store), result["discarded"].bool == true)
    }

    fun editText(store: PendingStore, key: String, text: String): PendingStore =
        storeOf(Web.editText(store.tree, js(key), js(text)), store)

    /** The durable acknowledgement path, against the RAW snapshot `state` (as the web reads it). */
    fun reconcileWithSnapshot(store: PendingStore, sessionId: String, projection: JsValue?): ReconcileResult {
        val result = Web.reconcileWithSnapshot(store.tree, js(sessionId), projection)
        return ReconcileResult(storeOf(result["store"], store), strings(result["cleared"]))
    }

    fun dueRecords(store: PendingStore, sessionId: String? = null): List<PendingRecord> =
        records(Web.dueRecords(store.tree, sessionId?.let(::js)))

    /** The exactly-once gate: tries == 0, or the session was reconciled on THIS connection. */
    fun sendableRecords(store: PendingStore, reconciledSessions: Set<String>): List<PendingRecord> =
        records(Web.sendableRecords(store.tree, reconciledSessions.map(::js)))

    fun markSent(store: PendingStore, keys: Collection<String>, now: Long): PendingStore =
        storeOf(Web.markSent(store.tree, keys.map(::js), now.toDouble()), store)

    fun resetInFlight(store: PendingStore): PendingStore = storeOf(Web.resetInFlight(store.tree), store)

    fun oldestInFlightAge(store: PendingStore, now: Long): Long =
        Web.oldestInFlightAge(store.tree, now.toDouble()).toLong()

    /**
     * ta-coik.19 (pending-input.mjs 90fbb9f :400-426 describePending): every record as the chat's
     * `sending` / `waiting` row. Waiting when the link is down, the record is not on the wire, or
     * it has gone unacknowledged past UNACKED_CLOSE_MS with no inbound frame in that window either.
     */
    fun describePending(
        store: PendingStore,
        now: Long,
        socketOpen: Boolean,
        lastServerFrameAt: Long,
        /** tth-xyp9: per record key, the percent of its photos still uploading (web `uploadsComplete` false -> "uploading", ahead of "waiting"). */
        uploading: Map<String, Int> = emptyMap(),
    ): List<PendingSendRow> {
        val options = JsObj.of(
            "now" to js(now.toDouble()),
            "socketOpen" to js(socketOpen),
            "lastServerFrameAt" to js(lastServerFrameAt.toDouble()),
        )
        return (Web.describePending(store.tree, options) as JsArr).map { value ->
            val row = value as JsObj
            PendingSendRow(
                key = row["key"].str.orEmpty(),
                sessionId = row["sessionId"].str.orEmpty(),
                kind = row["kind"].str.orEmpty(),
                text = row["text"].str.orEmpty(),
                status = when {
                    row["key"].str.orEmpty() in uploading -> SendStatus.Uploading
                    row["status"].str == "sending" -> SendStatus.Sending
                    else -> SendStatus.Waiting
                },
                uploadPercent = uploading[row["key"].str.orEmpty()],
                attachmentCount = (row["attachmentCount"].num ?: 0.0).toInt(),
                imageCount = (row["imageCount"].num ?: 0.0).toInt(),
                bytes = row["bytes"].num ?: 0.0,
            )
        }
    }

    /**
     * use-tether.ts 90fbb9f :450-471 recordFailed: [records] given up on, as failed bubbles, appended
     * to [current] unless a key is already there, capped at [MAX_FAILED_SENDS] (oldest off first).
     */
    fun recordFailed(
        current: List<FailedSend>,
        records: List<PendingRecord>,
        reason: FailedSendReason,
        /** A2: per record key, the failure's words and whether a later Send again may work. */
        details: Map<String, Pair<String, Boolean>> = emptyMap(),
        /** tth-w641: rows an archive parked. They never fall off and do not count against the cap. */
        keep: Set<String> = emptySet(),
    ): List<FailedSend> {
        if (records.isEmpty()) return current
        val store = PendingStore(JsObj.of("records" to JsArr.of(records.map { it.tree })))
        val seen = current.mapTo(HashSet()) { it.key }
        val held = records.associateBy { it.key }
        val additions = describePending(store, 0L, socketOpen = false, lastServerFrameAt = 0L)
            .filter { it.key !in seen }
            .map {
                val retryable = details[it.key]?.second ?: false
                // A9 / tth-87eo: Send again where the whole content is still here: text, or attachments the client
                // retains (Expired, Link, a retryable Upload); a delegate mention only when an archive parked it
                // ([keep]: Send again reads the mention from the parked record), never PhotoLost.
                val again = (held[it.key]?.mention == null || it.key in keep) && when (reason) {
                    FailedSendReason.PhotoLost -> false
                    FailedSendReason.Upload -> retryable && it.attachmentCount > 0
                    else -> true
                }
                FailedSend(it.key, it.sessionId, it.kind, it.text, it.attachmentCount, it.imageCount, it.bytes, reason, details[it.key]?.first, retryable, again)
            }
        if (additions.isEmpty()) return current
        val next = current + additions
        var excess = next.count { it.key !in keep } - MAX_FAILED_SENDS
        if (excess <= 0) return next
        return next.filter { it.key in keep || excess-- <= 0 }
    }

    /**
     * tth-w641: the slot's payload with the records an archive parked, in their own `parked` array (the web's
     * port reads only `records`, so a parked one can never be restored as something to send). Attachments go to
     * the [spool] as in [toPersistable]; when it cannot take them the refs are written empty, so the record
     * reads back as one whose photos are lost and never as a text-only message.
     */
    fun withParked(payload: String, parked: Collection<ParkedRecord>, spool: AttachmentSpool?): String {
        if (parked.isEmpty()) return payload
        val obj = JsCodec.parse(payload) as? JsObj ?: return payload
        val trees = parked.map { item ->
            item.raw ?: item.record.attachments.let { attachments ->
                if (attachments.isNullOrEmpty()) return@let item.record.tree
                val refs = spool?.put(item.record.key, attachments).orEmpty()
                item.record.tree.remove("attachments").put("attachmentFiles", JsArr.of(refs.map(::refTree)))
            }
        }
        return JsCodec.stringify(obj.put("parked", JsArr.of(trees)))
    }

    /** The parked records of a slot. One whose spooled files cannot be read is [ParkedRecord.lost] and keeps its raw entry. */
    fun parkedFromPersisted(raw: String?, spool: AttachmentSpool?): List<ParkedRecord> =
        parkedTrees(raw).flatMap { tree ->
            val one = JsCodec.stringify(JsObj.of("v" to js(2), "records" to JsArr.of(listOf(tree))))
            if (spool == null) {
                val lost = tree["attachmentFiles"] != null
                fromPersisted(one).records.map { ParkedRecord(it, raw = tree.takeIf { lost }, lost = lost) }
            } else {
                val restored = fromPersistedWithLost(one, spool)
                restored.store.records.map { ParkedRecord(it) } + restored.lost.map { ParkedRecord(it, raw = tree, lost = true) }
            }
        }

    /** True while a slot holds parked records: it is never pruned. */
    fun hasParked(raw: String?): Boolean = parkedTrees(raw).isNotEmpty()

    private fun parkedTrees(raw: String?): List<JsObj> =
        ((parseOrNull(raw) as? JsObj)?.get("parked") as? JsArr).orEmpty().mapNotNull { it as? JsObj }

    fun expireRecords(store: PendingStore, now: Long): ExpireResult {
        val result = Web.expireRecords(store.tree, now.toDouble())
        return ExpireResult(storeOf(result["store"], store), records(result["unsent"]))
    }

    fun forgetSession(store: PendingStore, sessionId: String): PendingStore =
        storeOf(Web.forgetSession(store.tree, js(sessionId)), store)

    /**
     * `tether:pendingInput`'s payload: `{v:2, records, cleared}`, ≤ MAX_PERSISTED_BYTES. Without a
     * [spool] a record that carries attachments is left out (the web's rule). With one, its bytes
     * are written to the spool and the record is kept, carrying `attachmentFiles` (refs, no bytes);
     * a record the spool cannot take is left out as before.
     */
    fun toPersistable(
        store: PendingStore,
        cleared: Collection<String> = emptyList(),
        spool: AttachmentSpool? = null,
        carry: List<JsObj> = emptyList(),
    ): String {
        if (spool == null) return Web.toPersistable(store.tree, cleared.map(::js))
        val records = spooledTrees(store, spool::put)
        val out = Web.toPersistable(JsObj.of("records" to JsArr.of(records)), cleared.map(::js))
        if (carry.isEmpty()) return out
        // Records this process could not read back (their spooled files are gone) stay in the slot
        // exactly as they were read, so the owning server's next restore turns them into a failed bubble.
        val payload = JsCodec.parse(out) as? JsObj ?: return out
        val have = (payload["records"] as? JsArr).orEmpty().mapNotNull { (it as? JsObj)?.get("key").str }.toSet()
        val skip = have + cleared
        val extra = carry.filter { (it["key"].str ?: return@filter false) !in skip }
        if (extra.isEmpty()) return out
        return JsCodec.stringify(payload.put("records", JsArr.of((payload["records"] as? JsArr).orEmpty().toList() + extra)))
    }

    /**
     * Each record as the slot would hold it: its attachments swapped for the refs [hold] returns, or left in
     * the tree when [hold] returns null (the web's rule then leaves the record out). ONE rule for the
     * payload [toPersistable] writes and the keys [keptKeys] projects.
     */
    private fun spooledTrees(store: PendingStore, hold: (String, List<Attachment>) -> List<SpoolRef>?): List<JsObj> =
        store.records.map { record ->
            val attachments = record.attachments
            if (attachments.isNullOrEmpty()) return@map record.tree
            val refs = hold(record.key, attachments) ?: return@map record.tree
            record.tree.remove("attachments").put("attachmentFiles", JsArr.of(refs.map(::refTree)))
        }

    /**
     * ta-delivery §4.1d A.1: the keys of the records the slot would hold for [store] right now, with NO side
     * effect (the spool is asked [AttachmentSpool.wouldHold], never written): a record whose attachments the
     * spool would not take is out, and past MAX_PERSISTED_BYTES the OLDEST records are out, text-only ones
     * included. Without a [spool] a record that carries attachments is out.
     */
    fun keptKeys(store: PendingStore, cleared: Collection<String> = emptyList(), spool: AttachmentSpool? = null): Set<String> {
        val raw = if (spool == null) Web.toPersistable(store.tree, cleared.map(::js))
        else Web.toPersistable(JsObj.of("records" to JsArr.of(spooledTrees(store) { key, atts -> if (spool.wouldHold(key, atts)) listOf(SpoolRef("", "", "0.bin", 0)) else null })), cleared.map(::js))
        return persistedKeys(raw)
    }

    /**
     * Rehydrate (malformed records dropped, nothing in flight); any unreadable payload is empty.
     * A record that was spooled comes back TEXT-ONLY here: use this for counts and expiry only,
     * and the [spool] overload wherever a record may be delivered.
     */
    fun fromPersisted(raw: String?): PendingStore = PendingStore(Web.fromPersisted(raw?.let(::js)))

    /** A rehydrated slot: [store] is what may be delivered; [lost] are records whose spooled files could not be read back. */
    class Restored(val store: PendingStore, val lost: List<PendingRecord>, val lostRaw: List<JsObj> = emptyList())

    /**
     * Rehydrate with the attachments of spooled records read back from [spool]. A record whose
     * files are missing or changed is never delivered without its attachments; it comes back in
     * [Restored.lost] (text only) so the caller can show it as a failed send instead of dropping it.
     */
    fun fromPersistedWithLost(raw: String?, spool: AttachmentSpool): Restored {
        val base = fromPersisted(raw)
        val refsByKey = persistedRefs(raw)
        if (refsByKey.isEmpty()) return Restored(base, emptyList())
        val lost = ArrayList<PendingRecord>()
        val rawByKey = (parseOrNull(raw) as? JsObj)?.let { o -> (o["records"] as? JsArr).orEmpty().mapNotNull { it as? JsObj } }.orEmpty()
            .associateBy { it["key"].str }
        val records = base.records.mapNotNull { record ->
            val refs = refsByKey[record.key] ?: return@mapNotNull record.tree
            val attachments = spool.load(record.key, refs)
            if (attachments == null) {
                lost += record
                return@mapNotNull null
            }
            record.tree.put("attachments", JsArr.of(attachments.map(::attachmentTree)))
        }
        return Restored(PendingStore(JsObj.of("records" to JsArr.of(records))), lost, lost.mapNotNull { rawByKey[it.key] })
    }

    /** [fromPersistedWithLost] without the lost records (a record whose files are gone is dropped). */
    fun fromPersisted(raw: String?, spool: AttachmentSpool): PendingStore = fromPersistedWithLost(raw, spool).store

    /** Every record key a persisted payload names (any readable version), for the spool sweep. */
    fun persistedKeys(raw: String?): Set<String> {
        val parsed = parseOrNull(raw) as? JsObj ?: return emptySet()
        return ((parsed["records"] as? JsArr).orEmpty().toList() + (parsed["parked"] as? JsArr).orEmpty())
            .mapNotNull { (it as? JsObj)?.get("key").str }.toSet()
    }

    private fun parseOrNull(raw: String?): JsValue? {
        if (raw.isNullOrEmpty()) return null
        return try {
            JsCodec.parse(raw)
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun persistedRefs(raw: String?): Map<String, List<SpoolRef>> {
        val parsed = parseOrNull(raw) as? JsObj ?: return emptyMap()
        val out = HashMap<String, List<SpoolRef>>()
        for (value in (parsed["records"] as? JsArr).orEmpty()) {
            val record = value as? JsObj ?: continue
            val key = record["key"].str ?: continue
            val files = record["attachmentFiles"] as? JsArr ?: continue
            val refs = files.mapNotNull { f ->
                val o = f as? JsObj ?: return@mapNotNull null
                SpoolRef(o["name"].str ?: return@mapNotNull null, o["mediaType"].str ?: return@mapNotNull null, o["file"].str ?: return@mapNotNull null, (o["bytes"].num ?: return@mapNotNull null).toLong())
            }
            // A ref that did not parse makes the record unloadable (empty refs fail load): never a partial set.
            out[key] = if (refs.size == files.size) refs else emptyList()
        }
        return out
    }

    private fun refTree(r: SpoolRef): JsObj =
        JsObj.of("name" to js(r.name), "mediaType" to js(r.mediaType), "file" to js(r.file), "bytes" to js(r.bytes.toDouble()))

    fun clearedFromPersisted(raw: String?): Set<String> = Web.clearedFromPersisted(raw?.let(::js))

    /**
     * How many records [raw] holds, or null when it is not a payload
     * [fromPersisted] understands (not JSON, an unknown `v`, no `records`
     * array). [fromPersisted] reads any such payload as EMPTY; this tells
     * "genuinely empty" apart from "could not read it". Compare with
     * `fromPersisted(raw).records.size` to see whether records were dropped
     * as malformed.
     */
    fun persistedRecordCount(raw: String?): Int? {
        if (raw.isNullOrEmpty()) return null
        val parsed = try {
            JsCodec.parse(raw)
        } catch (_: IllegalArgumentException) {
            return null // kotlinx SerializationException is an IllegalArgumentException
        }
        val obj = parsed as? JsObj ?: return null
        val version = obj["v"].num
        if (version != 1.0 && version != 2.0) return null
        return (obj["records"] as? JsArr)?.size
    }

    /** Union, [mine] wins, never adopting a [cleared] key, oldest-first overall. */
    fun mergeStores(mine: PendingStore, theirs: PendingStore, cleared: Collection<String>): PendingStore =
        storeOf(Web.mergeStores(mine.tree, theirs.tree, cleared.map(::js)), mine)

    /**
     * The one rule beyond the web: a record restored from disk may already have
     * been transmitted by the process that wrote it — the `tries` bump of
     * `markSent` is persisted asynchronously, so a process killed between the
     * wire write and the store write leaves `tries: 0` on disk. Such a record
     * counts that possible attempt (tries 0 -> 1, not in flight), so
     * [sendableRecords] holds it until its session's snapshot has been reconciled
     * on the new connection. Without this a turn the server already journaled
     * could go out again before any snapshot proved otherwise, and after a server
     * restart (empty dedup slot) start a second turn.
     */
    fun restoredFromPreviousProcess(store: PendingStore, now: Long): PendingStore {
        val untried = store.records.filter { it.tries == 0 }.map { it.key }
        if (untried.isEmpty()) return store
        return resetInFlight(markSent(store, untried, now))
    }

    /** tth-w641: a record parked by an archive; [raw] is set when its slot entry must be written back as read. */
    class ParkedRecord(val record: PendingRecord, val raw: JsObj? = null, val lost: Boolean = false)

    data class AddResult(val store: PendingStore, val evicted: List<PendingRecord>)
    data class RemoveResult(val store: PendingStore, val removed: Boolean)
    data class ReconcileResult(val store: PendingStore, val cleared: List<String>)
    data class ExpireResult(val store: PendingStore, val unsent: List<PendingRecord>)

    /** The helper returns the SAME store when nothing changed; keep that identity for callers. */
    private fun storeOf(tree: JsValue?, previous: PendingStore): PendingStore =
        if (tree === previous.tree) previous else PendingStore(tree as JsObj)

    private fun records(value: JsValue?): List<PendingRecord> = (value as? JsArr).orEmpty().map { PendingRecord(it as JsObj) }

    private fun strings(value: JsValue?): List<String> = (value as? JsArr).orEmpty().mapNotNull { it.str }

    private fun mentionTree(m: com.tether.app.protocol.DelegateMention): JsObj = JsObj.of(
        "kind" to js(m.kind),
        "provider" to js(m.provider),
        "model" to m.model?.let(::js),
        "reasoningEffort" to m.reasoningEffort?.let(::js),
        "mode" to js(m.mode),
    )

    private fun contextTree(c: com.tether.app.protocol.MessageContext): JsObj = JsObj.of(
        "kind" to js(c.kind),
        "text" to js(c.text),
        "sourceSessionId" to c.sourceSessionId?.let(::js),
        "sourceTurnId" to c.sourceTurnId?.let(::js),
        "sourceBlockId" to c.sourceBlockId?.let(::js),
    )

    private fun attachmentTree(a: Attachment): JsObj =
        JsObj.of("name" to js(a.name), "mediaType" to js(a.mediaType), "data" to js(a.data))
}

/** The web store `{ records: [...] }`, immutable. */
class PendingStore internal constructor(val tree: JsObj) {
    val records: List<PendingRecord> by lazy { (tree["records"] as? JsArr).orEmpty().map { PendingRecord(it as JsObj) } }

    override fun equals(other: Any?): Boolean = other is PendingStore && other.tree == tree
    override fun hashCode(): Int = tree.hashCode()
    override fun toString(): String = "PendingStore(${records.size} records)"
}

/** A typed read view of one web pending record. */
class PendingRecord internal constructor(val tree: JsObj) {
    val key: String get() = tree["key"].str.orEmpty()
    val kind: String get() = tree["kind"].str.orEmpty()
    val sessionId: String get() = tree["sessionId"].str.orEmpty()
    val text: String get() = tree["text"].str.orEmpty()
    val sentAt: Long get() = (tree["sentAt"].num ?: 0.0).toLong()
    val tries: Int get() = (tree["tries"].num ?: 0.0).toInt()
    val firstQueuedAt: Long get() = (tree["firstQueuedAt"].num ?: 0.0).toLong()

    /** In memory; persisted only through an [AttachmentSpool] (toPersistable with a spool), else never. */
    val attachments: List<Attachment>? get() = (tree["attachments"] as? JsArr)?.mapNotNull { value ->
        val obj = value as? JsObj ?: return@mapNotNull null
        Attachment(obj["name"].str.orEmpty(), obj["mediaType"].str.orEmpty(), obj["data"].str.orEmpty())
    }

    /** T7.3: the v103 delegate mention the send carries (the port kept it only when well-formed). */
    val mention: com.tether.app.protocol.DelegateMention? get() {
        val obj = tree["mention"] as? JsObj ?: return null
        val provider = obj["provider"].str ?: return null
        val mode = obj["mode"].str ?: return null
        return com.tether.app.protocol.DelegateMention(provider, mode, obj["model"].str, obj["reasoningEffort"].str)
    }

    /** W110 (v183): the Reply / selection context the record carries (the port kept it only when well-formed). */
    val context: com.tether.app.protocol.MessageContext? get() {
        val obj = tree["context"] as? JsObj ?: return null
        return com.tether.app.protocol.MessageContext(
            obj["kind"].str ?: return null,
            obj["text"].str ?: return null,
            obj["sourceSessionId"].str,
            obj["sourceTurnId"].str,
            obj["sourceBlockId"].str,
        )
    }

    override fun equals(other: Any?): Boolean = other is PendingRecord && other.tree == tree
    override fun hashCode(): Int = tree.hashCode()
    override fun toString(): String = "PendingRecord($key, $kind, $sessionId, tries=$tries, sentAt=$sentAt)"
}


/**
 * tth-87eo (AW.5, owner D-L152-7 "until the app closes"): the attachment bytes of failed messages that show Send again,
 * kept in MEMORY only (never the spool, never the uploads store, never a file), keyed by the failed row's key.
 * Release follows the row: [reconcile] prunes to the keys the failed list still holds on every write to it. The bound
 * (lead ruling D-L152-6) is ONE full message: all retained raw bytes together stay <= [cap]; the newest retained message
 * always stays, older ones are released oldest first. Not thread-safe: the client calls it under its lock.
 */
internal class RetainedAttachments(private val cap: Long = com.tether.app.protocol.helpers.AttachmentDraft.MAX_ATTACHMENTS_TOTAL_BYTES.toLong()) {
    private class Entry(val attachments: List<Attachment>, val bytes: Long)

    private val entries = LinkedHashMap<String, Entry>()

    val totalBytes: Long get() = entries.values.sumOf { it.bytes }
    val keys: Set<String> get() = entries.keys.toSet()
    fun has(key: String): Boolean = key in entries

    /** Retain [attachments] for [key] (a key already held keeps what it had). */
    fun retain(key: String, attachments: List<Attachment>) {
        if (attachments.isEmpty() || key in entries) return
        entries[key] = Entry(attachments, attachments.sumOf { rawSize(it.data) })
    }

    /**
     * The give-up that just made [rows]: retain the bytes of every row that is NEW (not in [before]) AND shows Send
     * again AND carries attachments, from its record in [records]. A row that is not there, one already failed, and one
     * that cannot show Send again (a non-retryable refusal, a delegate mention, PhotoLost) retains nothing. True when
     * anything was retained.
     */
    fun retainNew(before: Set<String>, rows: List<FailedSend>, records: List<PendingRecord>): Boolean {
        val held = records.associateBy { it.key }
        var any = false
        for (row in rows) {
            if (row.key in before || !row.canSendAgain || row.attachmentCount == 0) continue
            val atts = held[row.key]?.attachments ?: continue
            retain(row.key, atts)
            any = true
        }
        return any
    }

    /** Hand the bytes of [key] over (Send again); they are no longer retained here. */
    fun take(key: String): List<Attachment>? = entries.remove(key)?.attachments

    /**
     * Release what no row holds ([liveKeys]), then the oldest while the total passes the cap (the newest is never
     * released). Returns the keys the BOUND released (not the pruned ones).
     */
    fun reconcile(liveKeys: Set<String>): Set<String> {
        entries.keys.retainAll(liveKeys)
        val released = LinkedHashSet<String>()
        while (entries.size > 1 && totalBytes > cap) {
            val oldest = entries.keys.first()
            entries.remove(oldest)
            released += oldest
        }
        return released
    }

    companion object {
        /** Decoded size of canonical base64 [data], counted without decoding. */
        fun rawSize(data: String): Long {
            val pad = if (data.endsWith("==")) 2 else if (data.endsWith("=")) 1 else 0
            return data.length.toLong() / 4 * 3 - pad
        }
    }
}
