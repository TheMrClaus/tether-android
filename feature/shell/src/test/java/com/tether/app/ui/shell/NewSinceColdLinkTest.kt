package com.tether.app.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import com.tether.app.client.TetherClient
import com.tether.app.protocol.model.HistorySession
import com.tether.app.testsupport.runPrefsWrite
import com.tether.app.ui.NewSinceEffect
import com.tether.app.ui.TetherViewModel
import com.tether.app.ui.chat.NewSinceHolder
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** ta-nrgn (dashboard.tsx:526, :1471-1472): the boot link is spent by the first open; no later tracker opens it cold again. */
@RunWith(RobolectricTestRunner::class)
@OptIn(ExperimentalTestApi::class)
class NewSinceColdLinkTest : NavigationBase(400, 800) {
    private val server = "https://a.example"

    @Test fun aNewTrackerDoesNotOpenTheLinkedSessionColdAgain() {
        val linked = session("s1", updatedAt = 320).copy(lastMessageAt = 300)
        val history = HistorySession(historyId = "h-s1", provider = "claude", name = "s1", cwd = "/w", updatedAt = 320)
        val discovered = MutableStateFlow(mapOf("/w" to listOf(history)))
        val withHistory = object : TetherClient by client {
            override val historiesByCwd get() = discovered
        }
        client.server.value = server
        client.sessions.value = listOf(linked)
        val model = TetherViewModel(withHistory)
        runPrefsWrite {
            for (origin in listOf("https://a.example:443", "https://b.example:443")) {
                prefs.updatePreferencesFor(origin) { it.copy(lastSeenSessions = mapOf("h-s1" to 150L)) }
            }
        }
        model.noteColdLink("s1")
        var shell by mutableStateOf(0)
        var holder = NewSinceHolder()
        rule.setContent { key(shell) { NewSinceEffect(model, prefs, linked, holder) } }
        rule.waitUntil(5_000) { holder.mark != null }

        // Another server and back: two new trackers.
        rule.runOnIdle { holder.mark = null; client.server.value = "https://b.example" }
        rule.waitForIdle()
        assertNull("another server", holder.mark)
        rule.runOnIdle { client.server.value = server }
        rule.waitForIdle()
        assertNull("and back", holder.mark)

        // A new shell body, and the launch intent offered again by a recreated activity.
        val second = NewSinceHolder()
        rule.runOnIdle { model.noteColdLink("s1"); holder = second; shell = 1 }
        rule.waitForIdle()
        assertNull("a recreated shell", second.mark)
    }
}
