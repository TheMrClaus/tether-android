package com.tether.app.ui.settings

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import com.tether.app.client.ClaudeSetupApi
import com.tether.app.client.SetupAccount
import com.tether.app.client.SetupAnswer
import com.tether.app.client.SetupInstructions
import com.tether.app.client.SetupSkill
import com.tether.app.client.SetupSkillAccount
import com.tether.app.client.SetupSkillHand
import com.tether.app.client.SetupSkillProblem
import com.tether.app.client.SetupSkills
import com.tether.app.client.SetupView
import com.tether.app.client.SetupWho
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
import org.robolectric.annotation.Config

private const val MINE = "claude-work"
private val ACCOUNTS = listOf(SetupAccount(MINE, "Work"), SetupAccount("other", "Home"))

private class SkillPages(private val old: Boolean = false, private val primary: String? = null, private val empty: Boolean = false) : ClaudeSetupApi by ClaudeSetupApi.Unavailable {
    val calls = mutableListOf<String>()
    var readable = true
    private val list = SetupSkills(
        true,
        listOf(SetupSkill("alpha", SetupWho.everyone()), SetupSkill("beta", SetupWho.everyone(listOf(MINE)), 1)),
        listOf(
            SetupSkillAccount(
                MINE, "converted", listOf("alpha"),
                hand = listOf(SetupSkillHand("alpha", "folder"), SetupSkillHand("mine", "folder")),
                problems = listOf(SetupSkillProblem("taken", "alpha")),
            ),
            SetupSkillAccount("other", "whole", listOf("alpha", "beta"), has = listOf("alpha", "beta")),
        ),
        primary = primary,
    )
    override suspend fun view(origin: String) =
        SetupAnswer.Ok(SetupView(1, 65536, ACCOUNTS, emptyList(), instructions = SetupInstructions(who = SetupWho.everyone())))
    override suspend fun skills(origin: String): SetupAnswer<SetupSkills> = when {
        old -> SetupAnswer.Failed(404)
        empty -> SetupAnswer.Ok(list.copy(skills = emptyList(), primaryKeeps = true))
        else -> SetupAnswer.Ok(list.copy(readable = readable))
    }
    override suspend fun saveSkill(origin: String, name: String, rev: Int, who: SetupWho): SetupAnswer<SetupSkills> {
        calls += "save $name $rev"
        return SetupAnswer.Ok(list)
    }
    override suspend fun chooseSkill(origin: String, name: String, accountId: String, choice: String, rev: Int): SetupAnswer<SetupSkills> {
        calls += "choice $name $accountId $choice $rev"
        return SetupAnswer.Ok(list)
    }
}

@RunWith(org.robolectric.RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class SharedSetupSkillsScreenTest : SettingsShotBase() {
    private fun show(api: SkillPages, entity: String): SharedSetupController {
        val setup = SharedSetupController(api, "https://tether.example", CoroutineScope(Dispatchers.Unconfined)).also { it.refresh() }
        val skin = TetherSkin.Studio
        store.seed(PreferenceKeys.THEME_MODE to skin.mode.id)
        val stored = runBlocking { store.prefs.preferences.first() }
        val state = SettingsDialogState(SettingsTab.Engines, GeneralDraft.of(stored), RuntimeDeskRoute(RuntimeDeskDestinations.Accounts, entity, RuntimeDeskLevel.Detail))
        val accounts = FakeAccounts().binding()
        rule.setContent {
            SettingsUnderTest(store.prefs, state, mode = skin.mode, layout = TetherLayoutClass.Phone, initialPreferences = stored, claudeAccounts = accounts, sharedSetup = SharedSetupBinding(setup))
        }
        rule.waitForIdle()
        return setup
    }

    private fun openBeta() {
        rule.onNodeWithTag(SetupSkillTags.skill("beta")).performScrollTo().performClick()
        rule.waitForIdle()
    }

    @Test fun theListShowsWhoGetsEachSkillAndOpensOne() {
        show(SkillPages(), RuntimeDeskEntities.SharedSetup)
        rule.onNodeWithText("All except Work").performScrollTo()
        rule.onNodeWithText("1 account needs your choice").performScrollTo()
        rule.onNodeWithTag(SetupSkillTags.skill("beta")).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(SetupRuleTags.tick(MINE)).performScrollTo()
    }

    @Test fun aTakenNameIsAskedOnTheAccountPage() {
        val api = SkillPages()
        show(api, RuntimeDeskEntities.account("claude", MINE))
        rule.onNodeWithText("Work has its own skill alpha").performScrollTo()
        rule.onNodeWithTag(SetupSkillTags.share("mine")).performScrollTo()
        rule.onNodeWithTag(SetupSkillTags.keep("alpha")).performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(listOf("choice alpha $MINE keep-mine 0"), api.calls)
    }

    @Test fun aServerWithoutSkillsHasNoSection() {
        show(SkillPages(old = true), RuntimeDeskEntities.SharedSetup)
        rule.onAllNodesWithText("Which Claude accounts get each skill in your shared folder.").assertCountEquals(0)
    }

    @Test fun ctrlSSavesASkillAsOnTheWeb() {
        val api = SkillPages()
        show(api, RuntimeDeskEntities.SharedSetup)
        openBeta()
        rule.onNodeWithTag(SetupRuleTags.tick(MINE)).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(SetupRuleTags.Page).performKeyInput {
            keyDown(Key.CtrlLeft)
            keyDown(Key.S)
            keyUp(Key.S)
            keyUp(Key.CtrlLeft)
        }
        rule.waitForIdle()
        assertEquals(listOf("save beta 1"), api.calls)
    }

    @Test fun untickingThePrimarySaysWhereItsNewSkillsStay() {
        val line = "Skills added in Home from now on stay there until you share them."
        show(SkillPages(primary = "other"), RuntimeDeskEntities.SharedSetup)
        openBeta()
        rule.onAllNodesWithText(line).assertCountEquals(0)
        rule.onNodeWithTag(SetupRuleTags.tick("other")).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText(line).performScrollTo()
    }

    @Test fun anEmptyListSaysWhyAPrimaryWithAnUntickedSkillAddsNothing() {
        show(SkillPages(empty = true), RuntimeDeskEntities.SharedSetup)
        rule.onNodeWithText("No shared skills yet. A skill added in the primary account's own folder", substring = true).performScrollTo()
    }

    @Test fun aSkillPageWithoutASharedFolderHasOnlyTheWarning() {
        val api = SkillPages()
        val setup = show(api, RuntimeDeskEntities.SharedSetup)
        openBeta()
        rule.onAllNodesWithTag(SetupRuleTags.Save).assertCountEquals(1)
        api.readable = false
        setup.refresh()
        rule.waitForIdle()
        rule.onNodeWithText("Tether has no shared skills folder it can read.", substring = true).performScrollTo()
        rule.onAllNodesWithTag(SetupRuleTags.Save).assertCountEquals(0)
        rule.onAllNodesWithTag(SetupRuleTags.tick(MINE)).assertCountEquals(0)
    }
}
