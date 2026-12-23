package com.tether.app.ui.prefs

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.tether.app.ui.theme.ThemeMode
import com.tether.app.ui.theme.VisualStyle
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** ta-hcps: the web's `visualStyle` preference (lib/theme-mode.ts v0.2.40), stored beside `themeMode`, per server. */
class VisualStylePreferenceTest {
    private companion object {
        const val A = "https://a.example:443"
        const val B = "http://192.168.1.20:4173"
    }

    @get:Rule
    val tmp = TemporaryFolder()

    private suspend fun <T> withPrefs(block: suspend (UiPrefs) -> T): T {
        val job = Job()
        val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { File(tmp.root, "p.preferences_pb") }
        return try {
            block(UiPrefs(store))
        } finally {
            job.cancelAndJoin()
        }
    }

    private suspend fun UiPrefs.styleOf(origin: String?) = visualStyle(flowOf(origin)).first()

    @Test
    fun theChoiceSurvivesARestartAndIsTheServersOwn() = runBlocking {
        withPrefs { prefs ->
            assertEquals(VisualStyle.LiquidGlass, prefs.styleOf(A))
            prefs.setVisualStyle(A, VisualStyle.Classic)
        }
        withPrefs { prefs ->
            assertEquals(VisualStyle.Classic, prefs.styleOf(A))
            assertEquals("another server keeps the default", VisualStyle.LiquidGlass, prefs.styleOf(B))
            assertEquals("the lighting is untouched", ThemeMode.System, prefs.themeMode(flowOf(A)).first())
            prefs.setVisualStyle(A, VisualStyle.LiquidGlass)
        }
        withPrefs { prefs -> assertEquals(VisualStyle.LiquidGlass, prefs.styleOf(A)) }
    }

    @Test
    fun aChoiceMadeWithNoServerSurvivesARestart() = runBlocking {
        withPrefs { it.setVisualStyle(null, VisualStyle.Classic) }
        withPrefs { assertEquals(VisualStyle.Classic, it.styleOf(null)) }
    }

    /** normalizeVisualStyle: only the exact "classic" opts out. */
    @Test
    fun anythingButClassicReadsAsLiquidGlass() {
        for (stored in listOf(null, "", "CLASSIC", "Classic", "classic ", "flat", "liquid-glass")) {
            assertEquals("$stored", VisualStyle.LiquidGlass, VisualStyle.fromId(stored))
            val record = if (stored == null) "{}" else """{"visualStyle":"$stored"}"""
            val perServer = TetherPreferences.parse(mapOf(PreferenceKeys.PREFERENCES_BY_ORIGIN_JSON to """{"$A":$record}"""))
            assertEquals("$stored", VisualStyle.LiquidGlass, perServer.forServer(A).visualStyle)
        }
        assertEquals(VisualStyle.Classic, VisualStyle.fromId("classic"))
        val stored = TetherPreferences.parse(mapOf(PreferenceKeys.PREFERENCES_BY_ORIGIN_JSON to """{"$A":{"visualStyle":"classic"}}"""))
        assertEquals(VisualStyle.Classic, stored.forServer(A).visualStyle)
        val junk = TetherPreferences.parse(mapOf(PreferenceKeys.PREFERENCES_BY_ORIGIN_JSON to """{"$A":{"visualStyle":true}}"""))
        assertEquals(VisualStyle.LiquidGlass, junk.forServer(A).visualStyle)
        assertEquals("liquid-glass", VisualStyle.LiquidGlass.id)
    }
}
