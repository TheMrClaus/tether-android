package com.tether.app.ui.settings

import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.protocol.i18n.I18n
import com.tether.app.protocol.model.AccountAuthState
import com.tether.app.protocol.model.SignInTarget
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.ThemeMode
import com.tether.app.ui.theme.VisualStyle
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private fun signedOut(method: String = "sign_in", turn: String = "t1") =
    AccountAuthState("expired", turn, SignInTarget("codex", "codex-host-default", method))

/** W149: the notice of a signed-out chat. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-xhdpi")
class ChatSignInTest : SettingsShotBase() {
    private var auth by mutableStateOf<AccountAuthState?>(signedOut())
    private var turn by mutableStateOf("t1")
    private var shown by mutableStateOf(true)
    private val notice = ChatNotice()
    private val routes = mutableListOf<RuntimeDeskRoute>()

    private fun show(source: SignInCli, mode: ThemeMode = ThemeMode.Dark): ProviderCliController {
        // On the main looper, so the test moves the polls' clock.
        val controller = ProviderCliController(source, ServerFixtures.ORIGIN, CoroutineScope(Dispatchers.Main.immediate)) { 1_800_000_000_000L }
        controller.load()
        rule.mainClock.autoAdvance = false
        rule.setContent {
            TetherTheme(mode, VisualStyle.LiquidGlass) {
                Box(Modifier.fillMaxWidth().background(LocalTetherTokens.current.css.tiTranscript).padding(16.dp)) {
                    if (shown) SignedOutNotice(controller, { true }, notice, auth, turn) { routes += it }
                }
            }
        }
        settle()
        return controller
    }

    private fun settle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5))
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
    }

    private fun press(tag: String) {
        rule.onNodeWithTag(tag, useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick)
        settle()
    }

    private fun count(text: String) = rule.onAllNodes(hasText(text, substring = true), useUnmergedTree = true).fetchSemanticsNodes().size
    private fun top(text: String) = rule.onAllNodes(hasText(text, substring = true), useUnmergedTree = true).fetchSemanticsNodes().first().positionInRoot.y
    private fun picture(name: String) = rule.onRoot().captureRoboImage(
        "src/test/screenshots/chat-signin/$name.png",
        roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)),
    )

    private fun runTheWholeSignIn(mode: ThemeMode, suffix: String, instruction: String, done: String) {
        val source = SignInCli()
        show(source, mode)
        picture("signed-out-$suffix")
        press(ChatSignInTags.SignIn)
        assertEquals(listOf("start codex codex-host-default"), source.calls)
        rule.onNodeWithTag(ChatSignInTags.SignIn).assertDoesNotExist()
        // The instruction names the code too, so the code's own line is matched whole.
        val code = rule.onAllNodes(hasText("WDJB-MJHT"), useUnmergedTree = true).fetchSemanticsNodes().single().positionInRoot.y
        assertTrue("instruction, code, link", top(instruction) < code && code < top("auth.openai.com"))
        rule.onNodeWithTag(ProviderCliTags.CancelLogin, useUnmergedTree = true).assertTouchHeightIsEqualTo(48.dp)
        rule.onNodeWithTag(ProviderCliTags.OpenLink, useUnmergedTree = true).assertTouchHeightIsEqualTo(48.dp)
        rule.onNodeWithTag(ProviderCliTags.CancelLogin, useUnmergedTree = true).assertExists()
        picture("link-and-code-$suffix")
        // The server clears the state before the phone hears of the success.
        auth = null
        settle()
        rule.onNodeWithTag(ProviderCliTags.OpenLink, useUnmergedTree = true).assertExists()
        source.start = "success"
        source.codexIn = true
        settle()
        assertTrue(count(done) > 0)
        rule.onNodeWithTag(ProviderCliTags.OpenLink, useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag(ChatSignInTags.SignIn).assertDoesNotExist()
        picture("signed-in-$suffix")
        turn = "t2"
        settle()
        rule.onNodeWithTag(ChatSignInTags.Notice).assertDoesNotExist()
    }

    @Test fun signInRunsInTheChatDark() = runTheWholeSignIn(ThemeMode.Dark, "dark", "Open the sign-in link and enter code", "You can send your message again.")

    @Test fun signInRunsInTheChatLight() = runTheWholeSignIn(ThemeMode.Light, "light", "Open the sign-in link and enter code", "You can send your message again.")

    @Test fun signInRunsInTheChatPortuguese() = I18n.use(I18n.PT_BR) {
        runTheWholeSignIn(ThemeMode.Dark, "pt-BR", "Abra o link de acesso e digite o código", "Já pode enviar sua mensagem novamente.")
    }

    @Test fun antigravityAsksForTheCodeBackInPortuguese() = I18n.use(I18n.PT_BR) {
        auth = AccountAuthState("expired", "t1", SignInTarget("antigravity", "antigravity-host-default", "sign_in"))
        show(SignInCli(start = "awaiting-code"))
        press(ChatSignInTags.SignIn)
        assertEquals("no English instruction", 0, count("authorize access"))
        assertTrue(count("Cole o código…") > 0)
        picture("paste-field-pt-BR")
    }

    @Test fun cancelBringsTheButtonBack() {
        show(SignInCli())
        rule.onNodeWithTag(ChatSignInTags.SignIn).assertTouchHeightIsEqualTo(48.dp)
        press(ChatSignInTags.SignIn)
        press(ProviderCliTags.CancelLogin)
        rule.onNodeWithTag(ProviderCliTags.OpenLink, useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag(ChatSignInTags.SignIn).assertExists()
        assertNull(notice.open)
    }

    @Test fun theSignInGoesOnWhileAnotherChatIsShown() {
        val source = SignInCli()
        show(source)
        press(ChatSignInTags.SignIn)
        shown = false
        settle()
        source.start = "success"
        source.codexIn = true
        auth = null
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(30))
        shown = true
        settle()
        assertTrue(count("Signed in to Codex.") > 0)
        assertEquals("one sign-in", 1, source.calls.size)
    }

    @Test fun aFailedSignInDoesNotKeepSignedOutOnceTheServerIsClear() {
        val source = SignInCli()
        show(source)
        press(ChatSignInTags.SignIn)
        source.start = "error"
        settle()
        // Failed while the account is still signed out: the notice stays, to try again.
        rule.onNodeWithTag(ChatSignInTags.SignIn).assertExists()
        // He signs in on the computer: the next good turn clears the server's state.
        auth = null
        turn = "t2"
        settle()
        rule.onNodeWithTag(ChatSignInTags.Notice).assertDoesNotExist()
        assertNull(notice.open)
    }

    @Test fun anApiKeyOpensTheAccountInSettings() {
        auth = signedOut("api_key")
        show(SignInCli())
        rule.onNodeWithTag(ChatSignInTags.SignIn).assertDoesNotExist()
        press(ChatSignInTags.UpdateKey)
        assertEquals(RuntimeDeskDestinations.Accounts, routes.single().destination)
        assertEquals("account:codex:codex-host-default", routes.single().entity)
    }
}
