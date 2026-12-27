package com.tether.app.nav

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import com.tether.app.push.PushChannels
import com.tether.app.push.PushDeepLink
import com.tether.app.push.PushKind
import com.tether.app.push.PushMessage
import com.tether.app.push.PushMessageParser
import com.tether.app.ui.TetherViewModel
import com.tether.app.ui.UiRoot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** feature/settings `SettingsDialogTags.Dialog` (not on this module's classpath). */
private const val SETTINGS = "settings-dialog"

/** A `claude_signin` push: no session anywhere; its tap shows Accounts & limits, from a cold start and with the app open. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-420dpi")
class SignInNoticeTapTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val client = NavTestClient()
    private var launchIntent by mutableStateOf<Intent?>(null)
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        forgetRememberedChat()
    }

    private val vm: TetherViewModel get() = ViewModelProvider(rule.activity)[TetherViewModel::class.java]

    private val message: PushMessage.Visible
        get() = PushMessageParser.parse(
            mapOf("kind" to "claude_signin", "url" to "/?panel=accounts", "tag" to "tether-claude_signin-x"),
            "Claude sign-in ends soon",
            "Sign in again.",
        ) as PushMessage.Visible

    /** FCM's own tap while the app was in the background: the data map as extras. */
    private fun backgroundTap() = Intent(PushDeepLink.ACTION_SDK_CLICK).putExtra("kind", "claude_signin").putExtra("url", "/?panel=accounts")

    private fun assertAccountsShown() {
        rule.waitForIdle()
        rule.onNodeWithTag(SETTINGS).assertExists()
        assertFalse("taken once", vm.accountsLink.value)
        assertNull(vm.pendingSessionId.value)
    }

    @Test
    fun itShowsOnTheGeneralChannelAndBothTapsNameAccounts() {
        assertEquals(PushKind.ClaudeSignIn, message.kind)
        assertEquals(PushChannels.GENERAL, PushChannels.forKind(message.kind))
        val accounts = ParsedLink.Open(Destination.Accounts)
        assertEquals(accounts, DeepLinkIntents.parse(PushDeepLink.intentFor(context, message), NavTestClient.PAIRED))
        assertEquals(accounts, DeepLinkIntents.parse(backgroundTap(), NavTestClient.PAIRED))
        assertFalse(DeepLinkIntents.mayOpenSession(backgroundTap()))
        val signedOut = NavContext(signedIn = false, serverUrl = null, connected = false, sessionIds = emptySet())
        assertEquals(NavEffect.OpenAccounts, DeepLinkNavigator().offer(accounts, signedOut))
    }

    @Test
    fun aColdStartOpensAccountsAndLimits() {
        launchIntent = backgroundTap()
        rule.setContent { UiRoot(client = client, launchIntent = launchIntent) }
        assertAccountsShown()
    }

    @Test
    fun aTapWithTheAppOpenOpensAccountsAndLimits() {
        rule.setContent { UiRoot(client = client, launchIntent = launchIntent) }
        rule.waitForIdle()
        rule.onNodeWithTag(SETTINGS).assertDoesNotExist()
        rule.runOnUiThread { launchIntent = PushDeepLink.intentFor(context, message) }
        assertAccountsShown()
    }
}
