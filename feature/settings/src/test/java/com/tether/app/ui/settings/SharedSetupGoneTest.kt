package com.tether.app.ui.settings

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.tether.app.client.ClaudeSetupApi
import com.tether.app.client.SetupAccount
import com.tether.app.client.SetupAnswer
import com.tether.app.client.SetupInstructions
import com.tether.app.client.SetupOwn
import com.tether.app.client.SetupOwnReply
import com.tether.app.client.SetupRule
import com.tether.app.client.SetupRuleReply
import com.tether.app.client.SetupView
import com.tether.app.client.SetupWho
import com.tether.app.ui.theme.TetherTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private class RemovedSetup : ClaudeSetupApi by ClaudeSetupApi.Unavailable {
    var accounts = listOf(SetupAccount("a", "Work"), SetupAccount("b", "Old"))
    private val only = SetupRule("r1", "tone", "tone.md", who = SetupWho.only(listOf("b")), rev = 1)

    override suspend fun view(origin: String) = SetupAnswer.Ok(
        SetupView(1, 65536, accounts, listOf(only), instructions = SetupInstructions(who = SetupWho.everyone()), own = listOf(SetupOwn("b", exists = true, sha256 = "o"))),
    )

    override suspend fun rule(origin: String, id: String) = SetupAnswer.Ok(SetupRuleReply(only, "Text."))

    override suspend fun own(origin: String, accountId: String) = SetupAnswer.Ok(SetupOwnReply(SetupOwn("b", exists = true, sha256 = "o"), "Own."))
}

/** The bar says why a draft for a removed account cannot be saved (the web's "gone" lines). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class SharedSetupGoneTest {
    @get:Rule val rule = createComposeRule()

    private fun removed(open: (SharedSetupController) -> Unit, said: String) {
        val api = RemovedSetup()
        val c = SharedSetupController(api, "https://tether.example", CoroutineScope(Dispatchers.Unconfined))
        c.refresh()
        open(c)
        c.edit { it.copy(text = "mine") }
        api.accounts = api.accounts.filterNot { it.id == "b" }
        c.refresh()
        rule.setContent { TetherTheme { SetupSaveBar(c, (c.page as SetupPage.Editor).draft) } }
        rule.onNodeWithText(said).assertExists()
        rule.onNodeWithTag(SetupRuleTags.Save).assertIsNotEnabled()
    }

    @Test fun aRuleWhoseOnlyAccountWasRemoved() =
        removed({ it.openRule("r1") }, "The only account this rule was for was removed. Choose who gets it, or copy your text.")

    @Test fun ownTextOfARemovedAccount() =
        removed({ it.openOwn("b") }, "This account was removed, so this text cannot be saved. You can still copy it.")
}
