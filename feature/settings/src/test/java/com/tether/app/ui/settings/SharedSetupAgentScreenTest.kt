package com.tether.app.ui.settings

import android.text.InputType
import android.view.inputmethod.EditorInfo
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.client.ClaudeSetupApi
import com.tether.app.client.SetupAccount
import com.tether.app.client.SetupAgentAccount
import com.tether.app.client.SetupAgentList
import com.tether.app.client.SetupAnswer
import com.tether.app.client.SetupHand
import com.tether.app.client.SetupInstructions
import com.tether.app.client.SetupLine
import com.tether.app.client.SetupRule
import com.tether.app.client.SetupRuleDeleted
import com.tether.app.client.SetupRuleReply
import com.tether.app.client.SetupRuleSaved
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
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

private const val HOST = "https://tether.example"
private const val MINE = "claude-work"

private const val TEXT = "---\nname: reviewer\ndescription: Reviews my changes before I commit\n---\nRead the diff and say what is wrong."

private fun agent(id: String, about: String, who: SetupWho, targets: List<SetupTarget> = emptyList()) =
    SetupRule(id, id, "$id.md", "---", who = who, targets = targets, agentName = id, description = about)

private val AGENTS = listOf(
    agent("reviewer", "Reviews my changes before I commit", SetupWho.everyone()),
    agent("test-writer", "Writes the tests for what I changed", SetupWho.everyone(), listOf(SetupTarget(MINE, "own", reason = "same_name", file = "tests.md"))),
    agent("release-notes", "Writes the notes of a release", SetupWho.only(listOf(MINE))),
)

private val RULES = SetupView(
    1, 65536,
    listOf(SetupAccount(MINE, "Work"), SetupAccount("other", "Home")),
    listOf(SetupRule("short-answers", "short-answers", "short-answers.md", "Answer in short sentences.", who = SetupWho.everyone())),
    instructions = SetupInstructions(exists = true, lines = 13, who = SetupWho.everyone(), accounts = listOf(SetupLine(MINE, "yes"))),
)

/** The agents' routes of [AgentSetup]: what was asked, and the refusal a new agent meets. */
private class AgentRoutes(private val owner: AgentSetup) : ClaudeSetupApi by ClaudeSetupApi.Unavailable {
    override suspend fun rule(origin: String, id: String) = SetupAnswer.Ok(SetupRuleReply(owner.agents.first { it.id == id }, TEXT))
    override suspend fun create(origin: String, name: String, text: String, paths: List<String>?, who: SetupWho): SetupAnswer<SetupRuleSaved> {
        owner.calls += "create $name $paths"
        return SetupAnswer.Failed(400, "header_invalid")
    }
    override suspend fun delete(origin: String, id: String, rev: Int): SetupAnswer<SetupRuleDeleted> {
        owner.calls += "delete $id"
        owner.agents = owner.agents.filterNot { it.id == id }
        return SetupAnswer.Ok(SetupRuleDeleted())
    }
}

private class AgentSetup(private val old: Boolean = false, private val skipped: String? = null) : ClaudeSetupApi by ClaudeSetupApi.Unavailable {
    var agents = AGENTS
    val calls = mutableListOf<String>()
    override suspend fun view(origin: String) = SetupAnswer.Ok(RULES.copy(accounts = RULES.accounts.map { it.copy(skipped = skipped) }))
    override suspend fun agents(origin: String): SetupAnswer<SetupAgentList> =
        if (old) SetupAnswer.Failed(404) else SetupAnswer.Ok(
            SetupAgentList(
                RULES.accounts.map { SetupAgentAccount(it.id, skipped) },
                agents,
                hand = listOf(SetupHand(MINE, "explorer.md", "---", sha256 = "4", adoptable = true, agentName = "explorer", description = "Looks around the code")),
            ),
        )
    override val agentRoutes: ClaudeSetupApi = AgentRoutes(this)
}

private fun controllerOf(api: ClaudeSetupApi) = SharedSetupController(api, HOST, CoroutineScope(Dispatchers.Unconfined)).also { it.refresh() }

private fun ComposeContentTestRule.showDesk(store: PrefsStore, skin: TetherSkin, setup: SharedSetupController, entity: String, wrap: @Composable (@Composable () -> Unit) -> Unit = { it() }) {
    store.seed(PreferenceKeys.THEME_MODE to skin.mode.id)
    val stored = runBlocking { store.prefs.preferences.first() }
    val state = SettingsDialogState(SettingsTab.Engines, GeneralDraft.of(stored), RuntimeDeskRoute(RuntimeDeskDestinations.Accounts, entity, RuntimeDeskLevel.Detail))
    val accounts = FakeAccounts().binding()
    setContent {
        wrap {
            SettingsUnderTest(store.prefs, state, mode = skin.mode, layout = TetherLayoutClass.Phone, initialPreferences = stored, claudeAccounts = accounts, sharedSetup = SharedSetupBinding(setup))
        }
    }
    waitForIdle()
}

@RunWith(org.robolectric.RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class SharedSetupAgentScreenTest : SettingsShotBase() {
    private val api = AgentSetup()
    private fun show(setup: SharedSetupController) = rule.showDesk(store, TetherSkin.Studio, setup, RuntimeDeskEntities.SharedSetup)

    @OptIn(ExperimentalComposeUiApi::class)
    @Test fun theKeyboardDoesNotRewriteAnAgent() {
        var editor: EditorInfo? = null
        val setup = controllerOf(api)
        rule.showDesk(store, TetherSkin.Studio, setup, RuntimeDeskEntities.SharedSetup) { content ->
            InterceptPlatformTextInput({ request, _ ->
                editor = EditorInfo().also { request.createInputConnection(it) }
                awaitCancellation()
            }) { content() }
        }
        fun flags(tag: String): Int {
            rule.onNodeWithTag(tag).performScrollTo().performClick()
            rule.waitForIdle()
            return editor!!.inputType and (InputType.TYPE_TEXT_FLAG_AUTO_CORRECT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        }
        rule.runOnIdle { setup.openNew(kind = SetupKind.Agent) }
        assertEquals(0, flags(SetupRuleTags.Text))
        assertEquals(0, flags(SetupRuleTags.Name))
        rule.runOnIdle { setup.openNew() }
        rule.waitForIdle()
        assertEquals(InputType.TYPE_TEXT_FLAG_AUTO_CORRECT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, flags(SetupRuleTags.Text))
    }

    @Test fun aWhollySkippedAccountSaysWhyOnce() {
        rule.showDesk(store, TetherSkin.Studio, controllerOf(AgentSetup(skipped = "linked")), RuntimeDeskEntities.account("claude", MINE))
        rule.onAllNodesWithText(SetupText.skipLinked).assertCountEquals(1)
        rule.onNodeWithText(SetupText.accTitle).assertDoesNotExist()
    }

    @Test fun aHeaderRefusalIsSaidAndTheTextStays() {
        val setup = controllerOf(api)
        show(setup)
        rule.runOnIdle {
            setup.openNew(kind = SetupKind.Agent)
            setup.edit { it.copy(text = TEXT) }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(SetupRuleTags.Save).performClick()
        rule.onNodeWithText(SetupAgentText.readBadHeader).performScrollTo().assertExists()
        rule.runOnIdle {
            assertEquals(listOf("create reviewer null"), api.calls)
            assertEquals(TEXT, (setup.page as SetupPage.Editor).draft.text)
        }
    }

    @Test fun cancelWithUnsavedAgentTextAsksFirst() {
        val setup = controllerOf(api)
        show(setup)
        rule.runOnIdle {
            setup.openNew(kind = SetupKind.Agent)
            setup.edit { it.copy(text = TEXT) }
        }
        rule.onNodeWithText("Cancel").performClick()
        rule.onNodeWithText("Keep editing").performClick()
        rule.onNodeWithTag(SetupRuleTags.Page).assertExists()
        rule.onNodeWithText("Cancel").performClick()
        rule.onNodeWithText("Close without saving").performClick()
        rule.onNodeWithTag(SetupRuleTags.Page).assertDoesNotExist()
    }

    @Test fun deleteAsksAndTheRowGoes() {
        val setup = controllerOf(api)
        show(setup)
        rule.onNodeWithTag(SharedSetupTags.agent("reviewer")).performScrollTo().performClick()
        rule.onNodeWithTag(SetupRuleTags.Delete).performScrollTo().performClick()
        rule.onNodeWithTag(SetupRuleTags.DeleteGo).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(SharedSetupTags.agent("reviewer")).assertDoesNotExist()
        rule.runOnIdle { assertEquals(listOf("delete reviewer"), api.calls) }
    }

    @Test fun aSameNameFileIsSaidAndOffersNoChoice() {
        val setup = controllerOf(api)
        show(setup)
        rule.onNodeWithTag(SharedSetupTags.agent("test-writer")).performScrollTo().performClick()
        rule.onNodeWithText(SetupAgentText.sameNameTitle("Work")).assertExists()
        rule.onNodeWithText(SetupAgentText.sameNameBody("tests.md", "test-writer")).assertExists()
        rule.onNodeWithText(SetupAgentText.ownKeep).assertDoesNotExist()
        rule.runOnIdle { assertTrue(api.calls.isEmpty()) }
    }

    @Test fun aServerWithoutAgentsShowsTheRulesAlone() {
        val setup = controllerOf(AgentSetup(old = true))
        show(setup)
        rule.onNodeWithTag(SharedSetupTags.Add).assertExists()
        rule.onNodeWithTag(SharedSetupTags.rule("short-answers")).assertExists()
        rule.onNodeWithTag(SharedSetupTags.AddAgent).assertDoesNotExist()
        rule.onNodeWithText(SetupAgentText.libTitle).assertDoesNotExist()
        rule.onNodeWithText(SetupAgentText.libFailed).assertDoesNotExist()
    }

    @Test fun anAccountPageHasItsAgentsAndAddsOneForItself() {
        val setup = controllerOf(api)
        rule.showDesk(store, TetherSkin.Studio, setup, RuntimeDeskEntities.account("claude", MINE))
        rule.onNodeWithTag(SetupAccountTags.AddAgent).performScrollTo().performClick()
        rule.waitForIdle()
        rule.runOnIdle {
            val draft = (setup.page as SetupPage.Editor).draft
            assertEquals(SetupKind.Agent, draft.kind)
            assertEquals(SetupWho.only(listOf(MINE)), draft.who)
        }
    }
}

enum class SharedSetupAgentShot(val id: String) {
    Library("shared-setup-agents"), New("shared-setup-agent-new"), SameName("shared-setup-agent-same-name"), Account("shared-setup-agents-account")
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h2200dp-420dpi")
class SharedSetupAgentScreenshotTest(private val shot: SharedSetupAgentShot, private val skin: TetherSkin, private val language: String) : SettingsShotBase() {
    @Test fun page() = I18n.use(language) {
        val setup = controllerOf(AgentSetup())
        when (shot) {
            SharedSetupAgentShot.New -> {
                setup.openNew(kind = SetupKind.Agent)
                setup.edit { it.copy(text = TEXT) }
            }
            SharedSetupAgentShot.SameName -> setup.openRule("test-writer", kind = SetupKind.Agent)
            else -> Unit
        }
        val entity = if (shot == SharedSetupAgentShot.Account) RuntimeDeskEntities.account("claude", MINE) else RuntimeDeskEntities.SharedSetup
        rule.showDesk(store, skin, setup, entity)
        rule.onRoot().captureRoboImage(
            "src/test/screenshots/${shot.id}/${skin.id}-$language.png",
            roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)),
        )
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}-{2}")
        fun params(): List<Array<Any>> = SharedSetupAgentShot.entries.flatMap { shot ->
            listOf(TetherSkin.Studio, TetherSkin.StudioDark).flatMap { skin -> listOf(I18n.ENGLISH, I18n.PT_BR).map { arrayOf<Any>(shot, skin, it) } }
        }
    }
}
