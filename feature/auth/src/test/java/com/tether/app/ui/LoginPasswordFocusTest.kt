package com.tether.app.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performTextReplacement
import com.tether.app.client.InMemorySettings
import com.tether.app.client.LoginResult
import com.tether.app.client.PasskeyAuthenticator
import com.tether.app.client.PasskeyCeremony
import com.tether.app.client.RealTetherClient
import com.tether.app.client.SignInRequirements
import com.tether.app.client.TetherClient
import com.tether.app.ui.theme.LocalReducedMotion
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.ThemeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private class Probed(real: TetherClient, private val req: SignInRequirements) : TetherClient by real {
    override suspend fun signInRequirements(baseUrl: String): SignInRequirements = req
}

private object Offers : PasskeyAuthenticator {
    override val available: Boolean get() = true
    override suspend fun register(requestJson: String): PasskeyCeremony = throw AssertionError("never prompts")
    override suspend fun authenticate(requestJson: String): PasskeyCeremony = throw AssertionError("never prompts")
}

/** F3 (studio-login.tsx:142 `autoFocus={!showPasskey && !flow.usernameRequired}`): the password line takes focus on open. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class LoginPasswordFocusTest {
    @get:Rule val rule = createComposeRule()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @After fun tearDown() = scope.cancel()

    private fun open(req: SignInRequirements) {
        val client = Probed(RealTetherClient(settings = InMemorySettings(), httpClient = OkHttpClient(), scope = scope), req)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            TetherTheme(ThemeMode.Light) {
                CompositionLocalProvider(LocalReducedMotion provides true) { LoginScreen(client = client, surface = LoginSurface.Studio, passkeys = Offers) }
            }
        }
        rule.mainClock.advanceTimeBy(600)
        rule.waitForIdle()
        rule.onNode(hasSetTextAction() and hasAnyAncestor(hasContentDescription("Server URL"))).performTextReplacement("https://console.example.test")
        rule.mainClock.advanceTimeBy(1_500)
        rule.waitForIdle()
    }

    private fun password(): SemanticsNodeInteraction = rule.onNode(hasSetTextAction() and hasAnyAncestor(hasContentDescription("Dashboard password")))

    @Test fun thePasswordLineIsFocusedWhenNoPasskeyOrUsernameComesFirst() {
        open(SignInRequirements(usernameRequired = false, passwordLoginEnabled = true, passkeyCount = 0, passkeysUsable = false))
        password().assertIsFocused()
    }

    @Test fun aRequiredUsernameOrAnOfferedPasskeyKeepsItOff() {
        open(SignInRequirements(usernameRequired = true, passwordLoginEnabled = true, passkeyCount = 0, passkeysUsable = false))
        password().assertIsNotFocused()
    }
}
