package com.tether.app.nav

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import com.tether.app.client.ConnectionState
import com.tether.app.nav.NavTestClient.Companion.LISTED
import com.tether.app.ui.TetherViewModel
import com.tether.app.ui.UiRoot
import com.tether.app.ui.prefs.UiPrefs
import com.tether.app.ui.shell.ShellTags
import com.tether.app.ui.shell.TopBarDestination
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * T15.4 r2 through UiRoot, in the real order of a cold start from a session link: the app is
 * launched with the link while the stored settings are still loading and before any session list;
 * then the settings load; then the sessions arrive and the link opens its session. Like the web's
 * `?session=` on a cold load, the link wins the boot: the console shows Sessions throughout, never
 * the remembered Overview, and nothing is behind it, so Back leaves the app (T4.4).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp-240dpi")
class ColdStartLinkViewTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    // ta-coik.36: as the real client before its first read: signed out and unloaded (the shell is not
    // composed until the settings are known, so nothing of it shows, nor flashes, before).
    private val client = NavTestClient(configured = false, loaded = false, connection = ConnectionState.Connecting)

    private val vm: TetherViewModel get() = ViewModelProvider(rule.activity)[TetherViewModel::class.java]

    private fun selected(tag: String) =
        rule.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected) == true

    private fun onSessionsOnly() {
        rule.waitForIdle()
        assertTrue("Sessions is the view", selected(ShellTags.nav(TopBarDestination.Sessions)))
        assertFalse("the remembered Overview never shows", selected(ShellTags.nav(TopBarDestination.Overview)))
    }

    @Test fun aColdStartLinkWinsTheBootAndBackLeavesTheApp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        // The worst case: this install remembers the Overview, and has kept preferences.
        runPrefsWrite {
            UiPrefs(context).updatePreferences { it.copy(showThinking = true) }
            UiPrefs(context).setLastView(com.tether.app.client.serverOrigin(NavTestClient.PAIRED), "overview")
        }
        val sessions = client.sessionsFlow.value
        client.sessionsFlow.value = emptyList()
        val link = Intent(Intent.ACTION_VIEW, Uri.parse("tether://session/$LISTED"))
        rule.setContent { UiRoot(client = client, launchIntent = link) }
        rule.waitForIdle()
        assertEquals("the boot link is waiting for the settings", true, vm.bootLinkPending.value)

        // The stored settings load: the link is offered, and waits for its session as the console's
        // pending target (ta-coik.42, dashboard.tsx 90fbb9f :292; nothing is picked behind it).
        rule.runOnIdle {
            client.configuredFlow.value = true
            client.loadedFlow.value = true
        }
        rule.waitUntil(5_000) { rule.onAllNodes(androidx.compose.ui.test.hasTestTag(ShellTags.nav(TopBarDestination.Sessions))).fetchSemanticsNodes().isNotEmpty() }
        onSessionsOnly()
        assertEquals(LISTED, vm.pendingSessionId.value)
        assertEquals("ta-nrgn: the boot link is the cold link", LISTED, vm.coldLinkSessionId)
        assertEquals(null, vm.activeId.value)

        // The session list arrives: the link opens its session, still in Sessions.
        rule.runOnIdle {
            client.sessionsFlow.value = sessions
            client.connectionFlow.value = ConnectionState.Connected
        }
        onSessionsOnly()
        assertEquals(LISTED, vm.selectedSessionId.value)
        assertFalse("nothing is behind the linked session: Back leaves the app", rule.activity.onBackPressedDispatcher.hasEnabledCallbacks())
    }

    @Test fun withoutALinkTheRememberedOverviewIsTheBoot() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        runPrefsWrite { UiPrefs(context).setLastView(com.tether.app.client.serverOrigin(NavTestClient.PAIRED), "overview") }
        rule.setContent { UiRoot(client = client, launchIntent = null) }
        rule.runOnIdle {
            client.configuredFlow.value = true
            client.loadedFlow.value = true
        }
        rule.waitUntil(5_000) {
            rule.onNodeWithTag(ShellTags.nav(TopBarDestination.Overview)).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected) == true
        }
    }
}
