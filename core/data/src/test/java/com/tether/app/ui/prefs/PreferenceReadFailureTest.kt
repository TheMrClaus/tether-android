package com.tether.app.ui.prefs

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.tether.app.ui.theme.ThemeMode
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * ta-341b: a preferences read that fails falls back to the defaults, as the web's `readStored`
 * (hooks/use-preferences.ts) returns null when its storage throws and the snapshot falls to the defaults.
 */
class PreferenceReadFailureTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val a = "https://a.example:443"

    /** A store whose disk read fails with [failure] (the write is never reached). */
    private class UnreadableStore(private val failure: Throwable) : DataStore<Preferences> {
        override val data: Flow<Preferences> = flow { throw failure }
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences = throw failure
    }

    @Test
    fun anIoFailureOnReadReadsAsTheDefaults() = runBlocking {
        val prefs = UiPrefs.on(UnreadableStore(IOException("disk read failed")))
        val read = prefs.preferences.first()
        assertEquals(TetherPreferences.Default, read)
        assertEquals(ThemeMode.System, prefs.themeMode(flowOf(a)).first())
        assertTrue(prefs.pushEnabled.first())
    }

    @Test
    fun aFailureThatIsNotTheDisksIsNotHidden() {
        val prefs = UiPrefs.on(UnreadableStore(IllegalStateException("a bug")))
        assertThrows(IllegalStateException::class.java) { runBlocking { prefs.preferences.first() } }
    }

    @Test
    fun aCorruptFileIsReplacedByTheDefaultsAndWritesWorkAgain() = runBlocking {
        val file = File(tmp.root, "tether_ui_prefs.preferences_pb")
        file.writeBytes(byteArrayOf(0x7f, 0x01, 0x02, 0x03, 0x55, 0x66, 0x77))
        val job = Job()
        val store = PreferenceDataStoreFactory.create(
            corruptionHandler = uiPrefsCorruptionHandler,
            scope = CoroutineScope(Dispatchers.IO + job),
        ) { file }
        try {
            val prefs = UiPrefs.on(store)
            assertEquals(TetherPreferences.Default, prefs.preferences.first())
            prefs.setThemeMode(a, ThemeMode.Dark)
            assertEquals(ThemeMode.Dark, prefs.themeMode(flowOf(a)).first())
            store.edit { it[stringPreferencesKey("x")] = "y" }
            Unit
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun aCorruptionReadWithoutTheHandlerIsStillTheDefaultsToTheReader() = runBlocking {
        val prefs = UiPrefs.on(UnreadableStore(CorruptionException("unreadable")))
        assertEquals(TetherPreferences.Default, prefs.preferences.first())
    }

    /** A store that never answers: every read and write waits until its caller is cancelled. */
    private class StuckStore : DataStore<Preferences> {
        val entered = java.util.concurrent.CountDownLatch(2)
        override val data: Flow<Preferences> = flow {
            entered.countDown()
            kotlinx.coroutines.awaitCancellation()
        }
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            entered.countDown()
            kotlinx.coroutines.awaitCancellation()
        }
    }

    /** W121 PK-A r3 (security Low 3): the passkey offer's read and write never swallow their caller's cancellation. */
    @Test
    fun aCancelledPasskeyOfferReadOrWriteStaysCancelled() = runBlocking {
        val store = StuckStore()
        val prefs = UiPrefs.on(store)
        val carriedOn = java.util.concurrent.atomic.AtomicInteger()
        val read = launch(Dispatchers.Default) { prefs.passkeyOffer(a); carriedOn.incrementAndGet() }
        val write = launch(Dispatchers.Default) { prefs.setPasskeyOffer(a, PasskeyOfferState(quiet = true)); carriedOn.incrementAndGet() }
        assertTrue("both reached the store", store.entered.await(10, java.util.concurrent.TimeUnit.SECONDS))
        read.cancelAndJoin()
        write.cancelAndJoin()
        assertEquals("a cancelled caller does not carry on", 0, carriedOn.get())
    }
}
