package com.tether.app.ui.shell

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.IntSize
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.tether.app.client.ProviderCliJson
import com.tether.app.client.ProviderCliSource
import com.tether.app.client.SecurityResult
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.reduce.freshTree
import com.tether.app.ui.MainShell
import com.tether.app.ui.TetherViewModel
import com.tether.app.ui.prefs.PreferenceKeys
import com.tether.app.ui.prefs.UiPrefs
import com.tether.app.ui.settings.GeneralToggle
import com.tether.app.ui.settings.ProviderCliTags
import com.tether.app.ui.settings.SettingsDialogTags
import com.tether.app.ui.settings.SettingsPanelTags
import com.tether.app.ui.settings.SettingsTab
import com.tether.app.ui.theme.TetherTheme
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * T10.1 r2 (verifier F1): a rotation recreates the activity (MainActivity keeps no configChanges);
 * an open Settings comes back open, on its tab, with its unsaved draft, and nothing is written.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w600dp-h1000dp-mdpi")
class SettingsRotationTest {
    // ta-9dpl: the v2 rule (StandardTestDispatcher), as for every test reading IO-fed state (ta-b72):
    // under v1 the draft seed's DataStore read resumed the effect on the IO worker, which wrote the
    // draft off the main thread, and the recomposer could miss it for good (General stayed disabled).
    // ta-9dpl: the folder is the outer rule, deleted only once the composition is gone: a preference
    // write still on the disk at the end can no longer fail (and fail the test) under a live screen.
    val tmp = TemporaryFolder()
    val rule = createComposeRule()
    @get:Rule val chain: RuleChain = RuleChain.outerRule(tmp).around(rule)

    private val storeJob = Job()

    @After fun closeStore() = storeJob.cancel()

    private val window = object : WindowInfo {
        override val isWindowFocused: Boolean get() = true
        override val containerSize: IntSize get() = IntSize(600, 1000)
    }

    @Test fun anOpenSettingsAndItsDraftSurviveARecreation() {
        val client = ShellConsentClient().also {
            it.show(AgentSession(id = "s1", provider = "claude", name = "x", cwd = "/w", status = "active", startedAt = 1, updatedAt = 1), freshTree())
        }
        // The provider list is the server's: one with Codex on it.
        client.server.value = ORIGIN
        client.providerSource = object : ProviderCliSource by ProviderCliSource.Unavailable {
            override suspend fun overview(origin: String, forceRefresh: Boolean) = SecurityResult.Ok(OVERVIEW, ORIGIN, null)
        }
        val vm = TetherViewModel(client)
        val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + storeJob)) { File(tmp.root, "ui.preferences_pb") }
        val prefs = UiPrefs.on(store)
        val restorer = StateRestorationTester(rule)
        restorer.setContent { TetherTheme { CompositionLocalProvider(LocalWindowInfo provides window) { MainShell(vm, prefs) } } }
        rule.waitForIdle()
        rule.onAllNodesWithContentDescription("Settings")[0].performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(SettingsDialogTags.Dialog).assertExists()
        rule.onNodeWithText("Preferences").performClick()
        rule.waitForIdle()
        val tag = SettingsPanelTags.toggle(GeneralToggle.ConfirmBeforeEnd)
        // ta-9j0x: the toggle reads On (the default) before the preferences load, but is enabled only
        // once the draft is seeded from them; a tap before that is dropped.
        rule.waitUntil(20_000) { runCatching { rule.onNodeWithTag(tag).assertIsOn().assertIsEnabled() }.isSuccess }
        rule.onNodeWithTag(tag).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(tag).assertIsOff()
        rule.onNodeWithContentDescription("Back", substring = true).performClick()
        rule.onNodeWithText("Providers").performClick()
        rule.waitUntil(20_000) { rule.onAllNodesWithTag(ProviderCliTags.row("codex")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag(ProviderCliTags.row("codex")).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(ProviderCliTags.detail("codex")).assertExists()

        restorer.emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        rule.onNodeWithTag(SettingsDialogTags.Dialog).assertExists()
        rule.onNodeWithTag(ProviderCliTags.detail("codex")).assertExists()
        rule.onNodeWithContentDescription("Back", substring = true).performClick()
        rule.onNodeWithContentDescription("Back", substring = true).performClick()
        rule.onNodeWithText("Preferences").performClick()
        rule.onNodeWithText("Startup").assertExists()
        rule.onNodeWithTag(tag).assertIsOff()
        // Still a draft: the preference model was never saved (the shell's own last view aside).
        val stored = runBlocking { store.data.first().asMap().keys.map { it.name } }
        assertEquals(emptyList<String>(), stored.filter { it == PreferenceKeys.CONFIRM_BEFORE_END })
        // The same for this server's own view of it.
        assertTrue(runBlocking { prefs.preferencesFor(client.serverUrl).first() }.confirmBeforeEnd)
    }

    private companion object {
        const val ORIGIN = "https://server.example"
        val OVERVIEW = ProviderCliJson.overview(
            Json.parseToJsonElement(
                """{"providers":[{"id":"codex","label":"Codex CLI","binaryName":"codex","lastCheckedAt":1,"detected":{"found":true,"source":"path"},"accounts":[]}]}""",
            ).jsonObject,
        )!!
    }
}
