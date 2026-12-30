package com.tether.app.ui.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.tether.app.client.serverOrigin
import com.tether.app.protocol.helpers.DraftPreferences
import com.tether.app.protocol.tree.JsCodec
import com.tether.app.protocol.tree.JsObj
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** W129: a refused command's text added to a draft; [seq] is its place in that server's order of refusals. */
data class RefusedAppend(val seq: Long, val text: String)

/** W129: [draft] with a refused command's [text] after what is there. Never compared by text: the record's key is the identity. */
fun appendRefusedText(draft: String, text: String): String = when {
    draft.isBlank() -> text
    draft.endsWith("\n") -> draft + text
    else -> draft + "\n" + text
}

/**
 * T2.3: unsent composer text, per session, surviving a session switch and process death —
 * the web's `tether:draft:<sessionId>` localStorage entries (tether components/chat-view.tsx:
 * 1561-1584, written on every change at :1731-1737; the orphaned-create recovery in
 * hooks/use-draft-composer.ts:429-437 writes the same key).
 *
 * T7.1: per server ORIGIN too, as the web's localStorage is (and as T1.3/ta-s8q keys unsent
 * input). [origin] is the canonical `scheme://host:port` of [com.tether.app.client.serverOrigin];
 * a draft typed for a session on server A is never offered to server B. The stored key is
 * [key] = `<origin>|tether:draft:<sessionId>`.
 *
 * Contents are the TEXT only: attachments are never persisted (chat-view.tsx:1564-1566 — file
 * payloads would risk the storage quota), and model/effort/mode selections are not part of a
 * session draft (those are the per-provider [DraftPreferences.DRAFT_PREFS_KEY] record, kept
 * here too for the draft composer).
 *
 * Cleanup rule, exactly the web's: writing an empty draft REMOVES the key (on send, or when the
 * operator clears it by hand). There is no TTL and no sweep — the web never expires drafts, and a
 * logout keeps them (dashboard.tsx:1068 logout leaves localStorage alone; T1.3's pending slots
 * are kept across logout the same way). Drafts are user content: the file is excluded from cloud
 * backup and device transfer ([FILE_NAME], app/src/main/res/xml/data_extraction_rules.xml).
 *
 * Unscoped keys written by pre-T7.1 development builds (`tether:draft:<id>`, never in a
 * release) are not attributed to any origin: they are never read, and the next write drops them.
 *
 * ta-8cv: the draft composer's per-provider preferences ([DraftPreferences.DRAFT_PREFS_KEY], the
 * last-used model / effort / mode per catalog row, and hand-added model ids) are per server ORIGIN
 * too, stored under [prefsKey] = `<origin>|tether:draftPreferences.v1`: catalog keys are a
 * server's own (a profile id on server A can name another account on server B), so one server's
 * picks never seed another's draft. The UNSCOPED record an earlier build kept ([isLegacyPrefsKey])
 * cannot be attributed to a server either: it is DROPPED, never read and never migrated into any
 * origin, and the next write of a draft or of preferences removes it. (No release ever wrote it:
 * nothing called the unscoped write before ta-8cv.)
 */
interface DraftStore {
    /** The stored draft of [sessionId] on [origin], or "" when there is none. */
    suspend fun read(origin: String, sessionId: String): String

    /** Store [text] for [sessionId] on [origin]; an empty text removes the entry. A refused command no editor has seen yet is kept after it. */
    suspend fun write(origin: String, sessionId: String, text: String)

    /** W129: [write] by an editor whose text covers the refusals up to [seen]: only later ones are kept after it. */
    suspend fun edit(origin: String, sessionId: String, text: String, seen: Long) = write(origin, sessionId, text)

    /**
     * W129: add a refused command's [text] to the draft and record [key], in one step. False (nothing changed) when [key] is
     * already recorded. The ONLY way a refused text reaches a draft.
     */
    suspend fun appendRefused(origin: String, sessionId: String, key: String, text: String): Boolean

    /** W129: the refusals of [sessionId] that no editor has taken yet, oldest first, as they change. */
    fun refused(origin: String, sessionId: String): Flow<List<RefusedAppend>> = emptyFlow()

    /** W129: an editor holds the draft with every refusal up to [seq]. */
    suspend fun markShown(origin: String, sessionId: String, seq: Long) {}

    /** W129: the newest refusal recorded for [sessionId] (0 = none): the stored draft covers it. */
    suspend fun revision(origin: String, sessionId: String): Long = 0

    /** W129: every key [appendRefused] has recorded on [origin]: its pending record is done with. */
    suspend fun refusedKeys(origin: String): Set<String> = emptySet()

    suspend fun clear(origin: String, sessionId: String) = write(origin, sessionId, "")

    /** lib/draft-preferences.mjs readDraftPreferences, for [origin]: a non-object or junk value reads as {}. */
    suspend fun readDraftPreferences(origin: String): JsObj

    /** lib/draft-preferences.mjs writeDraftPreferences, for [origin]. */
    suspend fun writeDraftPreferences(origin: String, preferences: JsObj)

    companion object {
        /** DataStore's file for the drafts (under `files/datastore/`), excluded from backup. */
        const val FILE_NAME = "tether_drafts.preferences_pb"

        /** chat-view.tsx:1568 draftStorageKey. */
        fun webKey(sessionId: String): String = "tether:draft:$sessionId"

        /** The stored key: [webKey] inside [origin]'s namespace. [origin] must be canonical. */
        fun key(origin: String, sessionId: String): String {
            require(serverOrigin(origin) == origin) { "not a canonical server origin" }
            return "$origin|${webKey(sessionId)}"
        }

        /** ta-8cv: the draft preferences' key inside [origin]'s namespace. [origin] must be canonical. */
        fun prefsKey(origin: String): String {
            require(serverOrigin(origin) == origin) { "not a canonical server origin" }
            return "$origin|${DraftPreferences.DRAFT_PREFS_KEY}"
        }

        /** A pre-T7.1 unscoped draft key. */
        fun isLegacyKey(name: String): Boolean = name.startsWith("tether:draft:")

        /** ta-8cv: the unscoped draft-preferences record (dropped, never read). */
        fun isLegacyPrefsKey(name: String): Boolean = name == DraftPreferences.DRAFT_PREFS_KEY
    }
}

private val Context.tetherDraftDataStore: DataStore<Preferences> by preferencesDataStore(name = DraftStore.FILE_NAME.removeSuffix(".preferences_pb"))

class DataStoreDraftStore internal constructor(private val store: DataStore<Preferences>) : DraftStore {
    constructor(context: Context) : this(context.applicationContext.tetherDraftDataStore)

    override suspend fun read(origin: String, sessionId: String): String =
        store.data.first().asMap()[stringPreferencesKey(DraftStore.key(origin, sessionId))] as? String ?: ""

    override suspend fun write(origin: String, sessionId: String, text: String) = change { RefusalLedger(it, origin).write(sessionId, text, null) }

    override suspend fun edit(origin: String, sessionId: String, text: String, seen: Long) = change { RefusalLedger(it, origin).write(sessionId, text, seen) }

    override suspend fun appendRefused(origin: String, sessionId: String, key: String, text: String): Boolean {
        var added = false
        change { added = RefusalLedger(it, origin).append(sessionId, key, text) }
        return added
    }

    /**
     * Read again after each finished write, never [DataStore.data] as a flow: one that starts while a write is going on
     * reads the old file under the new version number and then drops the written value as already seen.
     */
    override fun refused(origin: String, sessionId: String): Flow<List<RefusedAppend>> =
        finished.map { RefusalLedger(strings(store.data.first()), origin).unshown(sessionId) }.distinctUntilChanged()

    override suspend fun markShown(origin: String, sessionId: String, seq: Long) = change { RefusalLedger(it, origin).markShown(sessionId, seq) }

    override suspend fun revision(origin: String, sessionId: String): Long = RefusalLedger(strings(store.data.first()), origin).revision(sessionId)

    override suspend fun refusedKeys(origin: String): Set<String> = RefusalLedger(strings(store.data.first()), origin).keys()

    private fun strings(prefs: Preferences): HashMap<String, String> =
        HashMap<String, String>().also { out -> prefs.asMap().forEach { (k, v) -> if (v is String) out[k.name] = v } }

    /** One DataStore edit, which is the one writer of every draft: [block] works on a copy and what it changed is put back. */
    private suspend fun change(block: (MutableMap<String, String>) -> Unit) {
        try {
            store.edit { prefs ->
                dropLegacy(prefs)
                val before = strings(prefs)
                val after = HashMap(before).also(block)
                before.keys.filter { it !in after }.forEach { prefs.remove(stringPreferencesKey(it)) }
                after.forEach { (name, value) -> if (before[name] != value) prefs[stringPreferencesKey(name)] = value }
            }
        } finally {
            finished.update { it + 1 }
        }
    }

    override suspend fun readDraftPreferences(origin: String): JsObj {
        val raw = store.data.first().asMap()[stringPreferencesKey(DraftStore.prefsKey(origin))] as? String ?: return JsObj.EMPTY
        return try {
            JsCodec.parse(raw) as? JsObj ?: JsObj.EMPTY
        } catch (_: RuntimeException) {
            JsObj.EMPTY // malformed — start clean, never crash (draft-preferences.mjs:17-19)
        }
    }

    override suspend fun writeDraftPreferences(origin: String, preferences: JsObj) {
        val key = stringPreferencesKey(DraftStore.prefsKey(origin))
        store.edit { prefs ->
            dropLegacy(prefs)
            prefs[key] = JsCodec.stringify(preferences)
        }
    }

    /** Unscoped records (pre-T7.1 drafts, pre-ta-8cv preferences) belong to no server: dropped. */
    private fun dropLegacy(prefs: MutablePreferences) {
        prefs.asMap().keys.filter { DraftStore.isLegacyKey(it.name) || DraftStore.isLegacyPrefsKey(it.name) }.forEach { prefs.remove(it) }
    }

    companion object {
        /** W129: finished draft writes. One for all instances: the client writes through one and the screen watches another. */
        private val finished = MutableStateFlow(0L)

        /** A store on an explicit file (tests; the app uses the Context constructor). */
        fun create(file: File, scope: CoroutineScope): DataStoreDraftStore =
            DataStoreDraftStore(PreferenceDataStoreFactory.create(scope = scope) { file })
    }
}

/**
 * W129: the draft of a session and the refused commands added to it, over one map of stored strings. An append is one entry
 * `<origin>|tether:refused:<seq>` = key, session, text; `<origin>|tether:refusedShown:<sessionId>` is the newest one an
 * editor holds. The newest [KEPT] entries stay, so a key already added is known after the text was edited away.
 */
private class RefusalLedger(private val map: MutableMap<String, String>, private val origin: String) {
    private class Entry(val seq: Long, val key: String, val sessionId: String, val text: String)

    private val entryPrefix = "$origin|tether:refused:"
    private fun shownName(sessionId: String) = "$origin|tether:refusedShown:$sessionId"

    private fun entries(): List<Entry> = map.entries.mapNotNull { (name, value) ->
        if (!name.startsWith(entryPrefix)) return@mapNotNull null
        val seq = name.substring(entryPrefix.length).toLongOrNull() ?: return@mapNotNull null
        val parts = value.split('\n', limit = 3)
        if (parts.size == 3) Entry(seq, parts[0], parts[1], parts[2]) else null
    }.sortedBy { it.seq }

    private fun shown(sessionId: String): Long = map[shownName(sessionId)]?.toLongOrNull() ?: 0

    private fun put(sessionId: String, text: String) {
        val name = DraftStore.key(origin, sessionId)
        if (text.isEmpty()) map.remove(name) else map[name] = text
    }

    fun write(sessionId: String, text: String, seen: Long?) {
        val floor = seen ?: shown(sessionId)
        put(sessionId, entries().filter { it.sessionId == sessionId && it.seq > floor }.fold(text) { draft, e -> appendRefusedText(draft, e.text) })
    }

    fun append(sessionId: String, key: String, text: String): Boolean {
        val all = entries()
        if (all.any { it.key == key }) return false
        put(sessionId, appendRefusedText(map[DraftStore.key(origin, sessionId)] ?: "", text))
        map["$entryPrefix${(all.lastOrNull()?.seq ?: 0) + 1}"] = "$key\n$sessionId\n$text"
        all.take((all.size + 1 - KEPT).coerceAtLeast(0)).forEach { map.remove("$entryPrefix${it.seq}") }
        return true
    }

    fun unshown(sessionId: String): List<RefusedAppend> {
        val floor = shown(sessionId)
        return entries().filter { it.sessionId == sessionId && it.seq > floor }.map { RefusedAppend(it.seq, it.text) }
    }

    fun markShown(sessionId: String, seq: Long) {
        if (seq > shown(sessionId)) map[shownName(sessionId)] = seq.toString()
    }

    fun revision(sessionId: String): Long = entries().lastOrNull { it.sessionId == sessionId }?.seq ?: 0

    fun keys(): Set<String> = entries().mapTo(HashSet()) { it.key }

    private companion object {
        const val KEPT = 200
    }
}

/** Process-local drafts (previews, and the view-model default). */
class InMemoryDraftStore : DraftStore {
    private val drafts = HashMap<String, String>()
    private val draftPreferences = HashMap<String, JsObj>()
    private val changes = MutableStateFlow(0L)

    private fun <T> locked(origin: String, block: RefusalLedger.() -> T): T = synchronized(drafts) { RefusalLedger(drafts, origin).block() }

    private fun <T> changed(origin: String, block: RefusalLedger.() -> T): T = locked(origin, block).also { changes.value += 1 }

    override suspend fun read(origin: String, sessionId: String): String =
        synchronized(drafts) { drafts[DraftStore.key(origin, sessionId)] ?: "" }

    override suspend fun write(origin: String, sessionId: String, text: String) {
        DraftStore.key(origin, sessionId)
        changed(origin) { write(sessionId, text, null) }
    }

    override suspend fun edit(origin: String, sessionId: String, text: String, seen: Long) = changed(origin) { write(sessionId, text, seen) }

    override suspend fun appendRefused(origin: String, sessionId: String, key: String, text: String): Boolean =
        changed(origin) { append(sessionId, key, text) }

    override fun refused(origin: String, sessionId: String): Flow<List<RefusedAppend>> =
        changes.map { locked(origin) { unshown(sessionId) } }.distinctUntilChanged()

    override suspend fun markShown(origin: String, sessionId: String, seq: Long) = changed(origin) { markShown(sessionId, seq) }

    override suspend fun revision(origin: String, sessionId: String): Long = locked(origin) { revision(sessionId) }

    override suspend fun refusedKeys(origin: String): Set<String> = locked(origin) { keys() }

    override suspend fun readDraftPreferences(origin: String): JsObj {
        val key = DraftStore.prefsKey(origin)
        return synchronized(drafts) { draftPreferences[key] ?: JsObj.EMPTY }
    }

    override suspend fun writeDraftPreferences(origin: String, preferences: JsObj) {
        val key = DraftStore.prefsKey(origin)
        synchronized(drafts) { draftPreferences[key] = preferences }
    }
}
