package com.tether.app.ui.settings

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.tether.app.client.ClaudeCredential
import com.tether.app.client.FixedRouteHttp
import com.tether.app.client.UsageJson
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val ID = "claude-work"

/** Leaving the account page drops a pasted one-year token, although the page stays composed. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class ClaudeYearTokenLeaveTest {
    private val tmp = TemporaryFolder()
    private val store = PrefsStore(tmp)
    private val compose = createComposeRule()

    @get:Rule val chain: RuleChain = RuleChain.outerRule(tmp).around(store).around(compose)

    private val account = RuntimeDeskRoute(RuntimeDeskDestinations.Accounts, RuntimeDeskEntities.account("claude", ID), RuntimeDeskLevel.Detail)
    private val state = SettingsDialogState(route = account)

    private fun fields() = compose.onAllNodesWithTag(YearTokenTags.token(ID), useUnmergedTree = true).fetchSemanticsNodes().size

    private fun typeAToken() {
        val reading = UsageJson.accounts(
            FixedRouteHttp.parseObject("""{"ok":true,"generatedAt":1,"codex":[],"claude":[{"id":"$ID","label":"Work","managed":true}]}""")!!,
        )!!.claude.single().copy(credentialInUse = ClaudeCredential.Login)
        val seed = YearTokenSeed(readings = mapOf(ID to reading), pasting = ID)
        compose.setContent {
            SettingsUnderTest(store.prefs, state, claudeAccounts = AccountsShot.Loaded.binding().copy(yearSeed = seed))
        }
        compose.waitUntil(5_000) { fields() == 1 }
        compose.onNodeWithTag(YearTokenTags.token(ID), useUnmergedTree = true).performScrollTo().performTextReplacement("tok")
        compose.waitForIdle()
    }

    private fun returnAndExpectNoDraft() {
        compose.waitForIdle()
        compose.runOnIdle { state.route = account }
        compose.waitForIdle()
        assertEquals(0, fields())
    }

    @Test fun backDropsTheDraft() {
        typeAToken()
        compose.onNodeWithContentDescription("Back to Accounts").performClick()
        returnAndExpectNoDraft()
    }

    @Test fun anotherDestinationDropsTheDraft() {
        typeAToken()
        compose.runOnIdle { state.route = state.route.selectDestination(RuntimeDeskDestinations.Preferences) }
        returnAndExpectNoDraft()
    }
}
