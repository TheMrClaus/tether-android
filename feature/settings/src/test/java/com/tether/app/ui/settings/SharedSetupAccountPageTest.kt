package com.tether.app.ui.settings

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.client.ClaudeSetupApi
import com.tether.app.client.SetupAccount
import com.tether.app.client.SetupAnswer
import com.tether.app.client.SetupHand
import com.tether.app.client.SetupInstructions
import com.tether.app.client.SetupLine
import com.tether.app.client.SetupOwn
import com.tether.app.client.SetupOwnReply
import com.tether.app.client.SetupRule
import com.tether.app.client.SetupTarget
import com.tether.app.client.SetupView
import com.tether.app.client.SetupWho
import com.tether.app.protocol.i18n.I18n
import com.tether.app.ui.components.TetherLayoutClass
import com.tether.app.ui.prefs.PreferenceKeys
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.mode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

private const val WORK = "claude-work"
private val ENTITY = RuntimeDeskEntities.account("claude", WORK)

private fun rule(name: String, line: String, who: SetupWho, paths: List<String>? = null, targets: List<SetupTarget> = emptyList()) =
    SetupRule(name, name, "$name.md", line, paths = paths, who = who, targets = targets)

private val VIEW = SetupView(
    1, 65536,
    listOf(SetupAccount(WORK, "Work"), SetupAccount("other", "Home")),
    listOf(
        rule("short-answers", "Answer in short sentences. Put the result first, then the details.", SetupWho.everyone()),
        rule("typescript-style", "Use named exports. Do not add a comment that repeats the code.", SetupWho.everyone(), listOf("**/*.ts", "**/*.tsx")),
        rule("dates-in-lisbon-time", "Write times in Lisbon time and say so.", SetupWho.everyone(), targets = listOf(SetupTarget(WORK, "own", "9"))),
        rule("client-tone", "Write to this client formally, and never mention prices.", SetupWho.only(listOf(WORK))),
    ),
    hand = listOf(SetupHand(WORK, "ticket-format.md", "Start every ticket with the user's words.", sha256 = "2", adoptable = true)),
    instructions = SetupInstructions(exists = true, lines = 13, who = SetupWho.everyone(), accounts = listOf(SetupLine(WORK, "yes"))),
    own = listOf(SetupOwn(WORK, exists = true, lines = 4, sha256 = "o")),
)

private class AccountPageSetup : ClaudeSetupApi by ClaudeSetupApi.Unavailable {
    override suspend fun view(origin: String) = SetupAnswer.Ok(VIEW)
    override suspend fun own(origin: String, accountId: String) =
        SetupAnswer.Ok(SetupOwnReply(VIEW.own[0], "This is the work account. Use the company glossary."))
}

private fun controller() =
    SharedSetupController(AccountPageSetup(), "https://tether.example", CoroutineScope(Dispatchers.Unconfined)).also { it.refresh() }

private fun ComposeContentTestRule.showAccount(store: PrefsStore, skin: TetherSkin, setup: SharedSetupController): SettingsDialogState {
    store.seed(PreferenceKeys.THEME_MODE to skin.mode.id)
    val stored = runBlocking { store.prefs.preferences.first() }
    val state = SettingsDialogState(SettingsTab.Engines, GeneralDraft.of(stored), RuntimeDeskRoute(RuntimeDeskDestinations.Accounts, ENTITY, RuntimeDeskLevel.Detail))
    val accounts = FakeAccounts().binding()
    setContent {
        SettingsUnderTest(store.prefs, state, mode = skin.mode, layout = TetherLayoutClass.Phone, initialPreferences = stored, claudeAccounts = accounts, sharedSetup = SharedSetupBinding(setup))
    }
    waitForIdle()
    return state
}

@RunWith(org.robolectric.RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class SharedSetupAccountPageTest : SettingsShotBase() {
    @Test fun ownInstructionsOpenFromTheAccountAndBackReturnsToIt() {
        val setup = controller()
        val state = rule.showAccount(store, TetherSkin.Studio, setup)
        rule.onNodeWithTag(SetupAccountTags.Own).performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(RuntimeDeskEntities.SharedSetup, state.route.entity)
        rule.onNodeWithTag(SetupRuleTags.Page).assertExists()
        rule.onNodeWithText("Cancel").performClick()
        rule.waitForIdle()
        assertEquals(ENTITY, state.route.entity)
        rule.onAllNodesWithTag(SetupRuleTags.Page).assertCountEquals(0)
    }

    @Test fun shareAsksInTheRowAndRemoveSaysWhatStays() {
        val setup = controller()
        rule.showAccount(store, TetherSkin.Studio, setup)
        rule.onNodeWithTag(SetupAccountTags.share("client-tone")).performScrollTo().performClick()
        rule.onNodeWithText("Share with all accounts").performScrollTo().assertExists()
        rule.onNodeWithText("The rule only this account has stays in Shared setup, not in use.").performScrollTo().assertExists()
    }
}

/** The device's Back and the page's own Back both ask before unsaved text is left (web review 3's path). */
@RunWith(org.robolectric.RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class SharedSetupBackTest {
    private val tmp = org.junit.rules.TemporaryFolder()
    private val store = PrefsStore(tmp)
    private val compose = androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @get:org.junit.Rule val chain: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(tmp).around(store).around(compose)

    private fun typed(): Pair<SharedSetupController, SettingsDialogState> {
        val setup = controller()
        val state = compose.showAccount(store, TetherSkin.Studio, setup)
        compose.onNodeWithTag(SetupAccountTags.Own).performScrollTo().performClick()
        compose.waitForIdle()
        compose.runOnUiThread { setup.edit { it.copy(text = "typed and not saved") } }
        compose.waitForIdle()
        return setup to state
    }

    private fun asked(setup: SharedSetupController, state: SettingsDialogState) {
        compose.waitForIdle()
        org.junit.Assert.assertTrue(setup.asking)
        assertEquals(RuntimeDeskEntities.SharedSetup, state.route.entity)
        assertEquals("typed and not saved", (setup.page as SetupPage.Editor).draft.text)
        compose.onNodeWithText("Close without saving").assertExists()
    }

    @Test fun systemBackAsks() {
        val (setup, state) = typed()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        asked(setup, state)
    }

    @Test fun theTopBarBackAsks() {
        val (setup, state) = typed()
        compose.onNodeWithContentDescription("Back to", substring = true).performClick()
        asked(setup, state)
    }
}

enum class SharedSetupAccountShot(val id: String) { Account("shared-setup-account"), Share("shared-setup-share"), Own("shared-setup-own") }

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h2200dp-420dpi")
class SharedSetupAccountScreenshotTest(private val shot: SharedSetupAccountShot, private val skin: TetherSkin, private val language: String) : SettingsShotBase() {
    @Test fun page() = I18n.use(language) {
        val setup = controller()
        rule.showAccount(store, skin, setup)
        when (shot) {
            SharedSetupAccountShot.Account -> Unit
            SharedSetupAccountShot.Share -> setup.ask("client-tone")
            SharedSetupAccountShot.Own -> rule.onNodeWithTag(SetupAccountTags.Own).performClick()
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(
            "src/test/screenshots/${shot.id}/${skin.id}-$language.png",
            roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)),
        )
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}-{2}")
        fun params(): List<Array<Any>> = SharedSetupAccountShot.entries.flatMap { shot ->
            listOf(TetherSkin.Studio, TetherSkin.StudioDark).flatMap { skin -> listOf(I18n.ENGLISH, I18n.PT_BR).map { arrayOf<Any>(shot, skin, it) } }
        }
    }
}
