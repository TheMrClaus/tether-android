package com.tether.app.ui.settings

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
import com.tether.app.client.SetupInstructions
import com.tether.app.client.SetupSkill
import com.tether.app.client.SetupSkillAccount
import com.tether.app.client.SetupSkillHand
import com.tether.app.client.SetupSkills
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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val MAIN = "claude-default"
private const val WORK = "claude-work"
private const val FRESH = "claude-fresh"

private val SKILL_ACCOUNTS = listOf(
    SetupAccount(MAIN, "Claude Code (default)", isDefault = true),
    SetupAccount(WORK, "Claude Code (work)"),
    SetupAccount(FRESH, "Claude Code (fresh)"),
)

private val SKILLS = SetupSkills(
    readable = true,
    skills = listOf(
        SetupSkill("code-review", SetupWho.everyone()),
        SetupSkill("deploy-checks", SetupWho.everyone(listOf(FRESH)), 1),
        SetupSkill("release-notes", SetupWho.only(listOf(WORK)), 1),
    ),
    accounts = listOf(
        SetupSkillAccount(MAIN, "converted", has = listOf("code-review", "deploy-checks")),
        SetupSkillAccount(
            WORK, "converted",
            has = listOf("code-review", "deploy-checks", "release-notes"),
            hand = listOf(SetupSkillHand("client-reports", "folder")),
        ),
        SetupSkillAccount(FRESH, "converted", has = listOf("code-review")),
    ),
    primary = MAIN,
)

private class ShotSkills(private val reply: SetupSkills) : ClaudeSetupApi by ClaudeSetupApi.Unavailable {
    override suspend fun view(origin: String) =
        SetupAnswer.Ok(SetupView(1, 65536, SKILL_ACCOUNTS, emptyList(), instructions = SetupInstructions(who = SetupWho.everyone())))
    override suspend fun skills(origin: String) = SetupAnswer.Ok(reply)
}

abstract class SharedSetupSkillsShotBase : SettingsShotBase() {
    protected fun show(entity: String = RuntimeDeskEntities.SharedSetup, reply: SetupSkills = SKILLS) {
        val setup = SharedSetupController(ShotSkills(reply), "https://tether.example", CoroutineScope(Dispatchers.Unconfined)).also { it.refresh() }
        val skin = TetherSkin.Studio
        store.seed(PreferenceKeys.THEME_MODE to skin.mode.id)
        val stored = runBlocking { store.prefs.preferences.first() }
        val state = SettingsDialogState(SettingsTab.Engines, GeneralDraft.of(stored), RuntimeDeskRoute(RuntimeDeskDestinations.Accounts, entity, RuntimeDeskLevel.Detail))
        val accounts = FakeAccounts().binding()
        rule.setContent {
            SettingsUnderTest(store.prefs, state, mode = skin.mode, layout = TetherLayoutClass.Phone, initialPreferences = stored, claudeAccounts = accounts, sharedSetup = SharedSetupBinding(setup))
        }
        rule.waitForIdle()
    }

    /** The section ends the list: its last row brings it into view. */
    protected fun showLibrary() {
        show()
        rule.onNodeWithTag(SetupSkillTags.skill("release-notes")).performScrollTo()
    }

    /** One skill's page with the main account unticked and not saved. */
    protected fun showUnticked() {
        show()
        rule.onNodeWithTag(SetupSkillTags.skill("deploy-checks")).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(SetupRuleTags.tick(MAIN)).performScrollTo().performClick()
        rule.waitForIdle()
        // The account name is translated too, so only the end of the line is looked for.
        rule.onNodeWithText(SetupSkillText.mainStays("#").substringAfter("#"), substring = true).performScrollTo()
    }

    protected fun snap(id: String, language: String = I18n.ENGLISH) {
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(
            "src/test/screenshots/$id/${TetherSkin.Studio.id}-$language.png",
            roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)),
        )
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class SharedSetupSkillsScreenshotTest : SharedSetupSkillsShotBase() {
    @Test fun library() = I18n.use(I18n.ENGLISH) {
        showLibrary()
        snap("shared-setup-skills-library")
    }

    @Test fun untickedPage() = I18n.use(I18n.ENGLISH) {
        showUnticked()
        snap("shared-setup-skills-page")
    }

    @Test fun untickedPagePortuguese() = I18n.use(I18n.PT_BR) {
        showUnticked()
        snap("shared-setup-skills-page", I18n.PT_BR)
    }

    @Test fun account() = I18n.use(I18n.ENGLISH) {
        show(RuntimeDeskEntities.account("claude", WORK))
        rule.onNodeWithTag(SetupSkillTags.share("client-reports")).performScrollTo()
        snap("shared-setup-skills-account")
    }

    @Test fun emptyWithAPrimaryThatKeeps() = I18n.use(I18n.ENGLISH) {
        show(reply = SKILLS.copy(skills = emptyList(), accounts = SKILLS.accounts.map { it.copy(has = emptyList(), hand = emptyList()) }, primaryKeeps = true))
        rule.onNodeWithText(SetupSkillText.emptyKept).performScrollTo()
        snap("shared-setup-skills-empty")
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi", fontScale = 1.3f)
class SharedSetupSkillsLargeTextScreenshotTest : SharedSetupSkillsShotBase() {
    @Test fun library() = I18n.use(I18n.ENGLISH) {
        showLibrary()
        snap("shared-setup-skills-library-large")
    }
}
