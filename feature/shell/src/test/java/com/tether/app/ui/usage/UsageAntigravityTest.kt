package com.tether.app.ui.usage

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.tether.app.client.AccountsUsage
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The Antigravity card of Accounts & limits (tether usage-accounts-dialog.tsx `AntigravityCard`). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class UsageAntigravityTest {
    @get:Rule val compose = createComposeRule()

    private val env = UsageFixtures.env

    @Test fun theStateLinesAreTheWebs() {
        val row = UsageAntigravityFixtures.accounts().antigravity.single()
        assertNull(UsageAccountsModel.antigravityMessage(row))
        fun line(source: String, reason: String? = null) = UsageAccountsModel.antigravityMessage(row.copy(source = source, reason = reason))
        assertEquals("Sign in to Antigravity on the host (agy) to see usage", line("signed_out"))
        assertEquals("Usage limits are not reported for API-key sign-in", line("unavailable", "api_key"))
        assertEquals("Update agy to see usage", line("unavailable", "agy_version"))
        assertEquals("No Antigravity usage available right now — confirm agy is signed in, then retry.", line("unavailable", "log_dir"))
    }

    @Test fun creditsThrottleAndAge() {
        val data = UsageAntigravityFixtures.accounts()
        val row = data.antigravity.single()
        val gen = data.generatedAt
        assertEquals("Credits: 25", UsageAccountsModel.antigravityCredits(row))
        assertNull(UsageAccountsModel.antigravityCredits(row.copy(credits = 0.0)))
        assertEquals("Last reading 4m ago", UsageAccountsModel.antigravityAge(row, gen, env))
        assertNull(UsageAccountsModel.antigravityAge(row.copy(at = 0.0), gen, env))
        assertNull(UsageAccountsModel.antigravityThrottled(row, gen))
        assertNull(UsageAccountsModel.antigravityThrottled(row.copy(retryAfter = 0.0), gen))
        assertEquals("Asked agy moments ago — try again in 5s", UsageAccountsModel.antigravityThrottled(row.copy(retryAfter = gen + 4_200), gen))
    }

    @Test fun theSelectedAccountShowsItsGroupsAndRefreshesOnlyAntigravity() {
        val source = show(UsageAntigravityFixtures.accounts(), "usage:antigravity:default")

        compose.onNodeWithTag(AccountsTags.card("antigravity")).assertExists()
        compose.onNodeWithText("Plan: Pro").assertExists()
        compose.onNodeWithText("Gemini models").assertExists()
        compose.onNodeWithText("No limits reported for this group.").assertExists()
        compose.onNodeWithText("Credits: 25").assertExists()
        compose.onNodeWithText("Last reading 4m ago").assertExists()
        compose.onNodeWithTag(AccountsTags.card("default")).assertDoesNotExist()

        compose.onNodeWithTag(AccountsTags.update("antigravity")).performClick()
        compose.waitUntil(5_000) { source.of("accounts").isNotEmpty() }
        assertEquals("antigravity", source.of("accounts").single().a)
    }

    @Test fun theOverviewCountsItInItsOwnChip() {
        show(UsageAntigravityFixtures.accounts(), null)
        compose.onNodeWithTag(AccountsTags.chip("antigravity")).assertExists()
        compose.onNodeWithText("Antigravity (1)").assertExists()
        compose.onNodeWithTag(AccountsTags.card("antigravity")).assertExists()
    }

    @Test fun aServerWithoutTheEngineDrawsNothingOfIt() {
        show(UsageFixtures.accounts(), null)
        compose.onNodeWithTag(AccountsTags.chip("antigravity")).assertDoesNotExist()
        compose.onNodeWithTag(AccountsTags.card("antigravity")).assertDoesNotExist()
    }

    private fun show(payload: AccountsUsage, activeEntity: String?): FakeUsageSource {
        val source = FakeUsageSource()
        compose.setContent {
            TetherTheme(ThemeMode.Light) {
                CompositionLocalProvider(LocalUsageEnv provides env) {
                    val scope = rememberCoroutineScope()
                    val state = remember { UsageAccountsState(scope, { source }, { UsageFixtures.ORIGIN }, clock = { UsageFixtures.NOW }).also { it.seed(payload) } }
                    UsageAccountsContent(state, onUseCredit = {}, onUseGrant = {}, modifier = Modifier.fillMaxSize(), activeEntity = activeEntity)
                }
            }
        }
        return source
    }
}
