package com.tether.app.nav

import android.content.Context
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import com.tether.app.client.ConnectionState
import com.tether.app.client.SignedOutReason
import com.tether.app.client.TetherClient
import com.tether.app.nav.NavTestClient.Companion.LISTED
import com.tether.app.ui.TetherViewModel
import com.tether.app.ui.UiRoot
import com.tether.app.ui.prefs.UiPrefs
import com.tether.app.ui.shell.ShellTags
import com.tether.app.ui.shell.TopBarDestination
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * PK-5 through UiRoot: the server ends the sign-in (SessionExpired) while a chat is open; the sign-in
 * screen shows; after the next sign-in the app is back on that chat, in Sessions, not on the view this
 * install would boot to (the remembered Overview). The open chat lives in the view model
 * ([TetherViewModel.activeId]), which an ended sign-in does not reset (only a logout or another
 * server does), and the shell's boot resolves to Sessions for it (MainShell `linked`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp-240dpi")
class ExpiredSignInRestoreTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val nav = NavTestClient()
    private val reason = MutableStateFlow<SignedOutReason?>(null)
    private val client: TetherClient = object : TetherClient by nav {
        override val signedOutReason: StateFlow<SignedOutReason?> = reason
    }

    private val vm: TetherViewModel get() = ViewModelProvider(rule.activity)[TetherViewModel::class.java]

    private fun selected(destination: TopBarDestination) =
        rule.onAllNodes(hasTestTag(ShellTags.nav(destination))).fetchSemanticsNodes()
            .singleOrNull()?.config?.getOrNull(SemanticsProperties.Selected) == true

    private fun shellShown() = rule.onAllNodes(hasTestTag(ShellTags.nav(TopBarDestination.Sessions))).fetchSemanticsNodes().isNotEmpty()

    @Test fun afterAnEndedSignInTheNextSignInReturnsToTheOpenChat() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        // The worst case: this install boots to the Overview.
        runPrefsWrite { UiPrefs(context).setLastView(com.tether.app.client.serverOrigin(NavTestClient.PAIRED), "overview") }
        val sessions = nav.sessionsFlow.value
        rule.setContent { UiRoot(client = client, launchIntent = null) }
        rule.waitUntil(5_000) { shellShown() && selected(TopBarDestination.Overview) }

        // The operator opens a chat.
        rule.runOnIdle { vm.selectSession(LISTED) }
        rule.waitUntil(5_000) { selected(TopBarDestination.Sessions) }
        assertEquals(LISTED, vm.selectedSessionId.value)

        // The server ends the sign-in: the credential is dropped, the list goes, the sign-in screen shows.
        rule.runOnIdle {
            nav.configuredFlow.value = false
            nav.connectionFlow.value = ConnectionState.AuthRequired
            nav.sessionsFlow.value = emptyList()
            reason.value = SignedOutReason.SessionExpired
        }
        rule.waitUntil(5_000) { !shellShown() && rule.onAllNodes(hasText("expired", substring = true)).fetchSemanticsNodes().isNotEmpty() }

        // The next sign-in (a passkey or the password): the console comes back with its list.
        rule.runOnIdle {
            reason.value = null
            nav.sessionsFlow.value = sessions
            nav.signIn(NavTestClient.PAIRED)
        }
        rule.waitUntil(5_000) { shellShown() }
        rule.waitForIdle()
        assertTrue("back in Sessions, not the remembered Overview", selected(TopBarDestination.Sessions))
        assertEquals("the chat that was open", LISTED, vm.selectedSessionId.value)
        rule.onNodeWithTag(ShellTags.nav(TopBarDestination.Sessions)).assertExists()
    }
}
