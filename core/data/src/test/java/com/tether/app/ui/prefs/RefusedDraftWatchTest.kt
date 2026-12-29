package com.tether.app.ui.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.tether.app.client.serverOrigin
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * W129: a box that starts watching WHILE a refused text is being written still gets it. The write is held open inside
 * the file's serializer, where DataStore has already counted it but the file is still the old one.
 */
class RefusedDraftWatchTest {
    @get:Rule val tmp = TemporaryFolder()

    private val origin = serverOrigin("https://tether.test")!!

    /** The next write stops here until released. */
    private class Hold {
        val writing = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
    }

    @Volatile private var hold: Hold? = null

    private val serializer = object : Serializer<Preferences> {
        override val defaultValue: Preferences = mutablePreferencesOf()

        override suspend fun readFrom(input: InputStream): Preferences {
            val data = DataInputStream(input)
            val prefs = mutablePreferencesOf()
            repeat(data.readInt()) { prefs[stringPreferencesKey(data.readUTF())] = data.readUTF() }
            return prefs
        }

        override suspend fun writeTo(t: Preferences, output: OutputStream) {
            hold?.let {
                hold = null
                it.writing.complete(Unit)
                it.release.await()
            }
            val data = DataOutputStream(output)
            data.writeInt(t.asMap().size)
            t.asMap().forEach { (key, value) ->
                data.writeUTF(key.name)
                data.writeUTF(value as String)
            }
            data.flush()
        }
    }

    private val job = Job()
    private val scope = CoroutineScope(Dispatchers.IO + job)
    private val data: DataStore<Preferences> by lazy { DataStoreFactory.create(serializer, scope = scope) { tmp.root.resolve("drafts") } }

    // As in the app: the client's instance writes, the screen's instance watches, over one DataStore.
    private val client by lazy { DataStoreDraftStore(data) }
    private val screen by lazy { DataStoreDraftStore(data) }

    @After fun tearDown() = runBlocking { job.cancelAndJoin() }

    /** Everything a box that starts watching in the middle of [write] is handed, once the write is over. */
    private fun watchedDuring(write: suspend () -> Unit): List<List<String>> = runBlocking {
        val held = Hold()
        hold = held
        val writer = launch(Dispatchers.IO) { write() }
        withTimeout(5_000) { held.writing.await() }
        val seen = CopyOnWriteArrayList<List<String>>()
        val watcher = launch(Dispatchers.IO) { screen.refused(origin, "a").collect { list -> seen.add(list.map { it.text }) } }
        withTimeout(5_000) { while (seen.isEmpty()) delay(5) } // it has read, before the write is done
        held.release.complete(Unit)
        withTimeout(5_000) { writer.join() }
        withTimeoutOrNull(3_000) { while (seen.last().isEmpty()) delay(5) }
        delay(200) // and nothing more follows
        watcher.cancelAndJoin()
        seen.toList()
    }

    @Test
    fun aTextRefusedWhileTheBoxStartsWatchingComesOnce() {
        runBlocking { client.write(origin, "a", "next") }
        val seen = watchedDuring { client.appendRefused(origin, "a", "k1", "/panel") }
        assertEquals(listOf(emptyList(), listOf("/panel")), seen)
        assertEquals("next\n/panel", runBlocking { screen.read(origin, "a") })
    }

    @Test
    fun whatIsTypedBeforeItArrivesKeepsItOnce() = runBlocking {
        client.write(origin, "a", "next")
        val seen = watchedDuring { client.appendRefused(origin, "a", "k1", "/panel") }
        screen.edit(origin, "a", "next and more", 0)
        assertEquals("next and more\n/panel", screen.read(origin, "a"))
        assertEquals(listOf("/panel"), seen.last())
    }

    /** The box was emptied (cleared or sent) without ever having had the text: that is not the text's removal. */
    @Test
    fun aBoxEmptiedBeforeItArrivesStillGetsIt() = runBlocking {
        client.write(origin, "a", "next")
        val held = Hold()
        hold = held
        val append = async(Dispatchers.IO) { client.appendRefused(origin, "a", "k1", "/panel") }
        withTimeout(5_000) { held.writing.await() }
        val send = async(Dispatchers.IO) { screen.edit(origin, "a", "", 0) }
        val first = async(Dispatchers.IO) { screen.refused(origin, "a").first { it.isNotEmpty() } }
        held.release.complete(Unit)
        withTimeout(5_000) {
            append.await()
            send.await()
            assertEquals(listOf("/panel"), first.await().map { it.text })
        }
        assertEquals("/panel", screen.read(origin, "a"))
    }

    /** The box had it, then was cleared or sent: it never comes back, also while that write is still going on. */
    @Test
    fun aTextTheBoxHadAndSentNeverComesBack() = runBlocking {
        client.appendRefused(origin, "a", "k1", "/panel")
        screen.markShown(origin, "a", 1)
        val seen = watchedDuring { screen.edit(origin, "a", "", 1) }
        assertEquals(listOf(emptyList<String>()), seen)
        assertEquals("", screen.read(origin, "a"))
    }

    @Test
    fun twoRefusalsOneAfterTheOtherComeInOrder() = runBlocking {
        client.write(origin, "a", "")
        val seen = watchedDuring {
            coroutineScopeBoth(
                { client.appendRefused(origin, "a", "k1", "/screen") },
                { client.appendRefused(origin, "a", "k2", "/panel") },
            )
        }
        assertEquals(setOf("/screen", "/panel"), seen.last().toSet())
        assertEquals(2, seen.last().size)
        assertEquals(seen.last().joinToString("\n"), screen.read(origin, "a"))
    }

    private suspend fun coroutineScopeBoth(one: suspend () -> Unit, two: suspend () -> Unit) = kotlinx.coroutines.coroutineScope {
        launch { one() }
        launch { two() }
        Unit
    }

    /** A new process reads the file: the text is offered until a box has had it. */
    @Test
    fun aNewProcessReadsWhatNoBoxHasHad() = runBlocking {
        client.appendRefused(origin, "a", "k1", "/panel")
        job.cancelAndJoin()
        val next = Job()
        try {
            val again = DataStoreDraftStore(
                DataStoreFactory.create(serializer, scope = CoroutineScope(Dispatchers.IO + next)) { tmp.root.resolve("drafts") },
            )
            assertEquals("/panel", again.read(origin, "a"))
            assertEquals(listOf("/panel"), withTimeout(5_000) { again.refused(origin, "a").first() }.map { it.text })
            again.markShown(origin, "a", 1)
            assertEquals(emptyList<Any>(), withTimeout(5_000) { again.refused(origin, "a").first() })
        } finally {
            next.cancelAndJoin()
        }
    }
}
