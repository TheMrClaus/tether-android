package com.tether.app.ui.settings

import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.client.ClaudeSetupApi
import com.tether.app.client.SetupAccount
import com.tether.app.client.SetupFile
import com.tether.app.client.SetupInstructionsReply
import com.tether.app.client.SetupLine
import com.tether.app.client.SetupAnswer
import com.tether.app.client.SetupHand
import com.tether.app.client.SetupInstructions
import com.tether.app.client.SetupOffer
import com.tether.app.client.SetupRule
import com.tether.app.client.SetupRuleReply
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

private const val ORIGIN = "https://tether.example"

private class ListedSetup(private val answer: SetupAnswer<SetupView>) : ClaudeSetupApi by ClaudeSetupApi.Unavailable {
    override suspend fun view(origin: String) = answer
}

private val ACCOUNTS = listOf("Claude Code (default)", "Work", "Personal", "Studio", "Support", "Research", "Client A")
    .mapIndexed { i, label -> SetupAccount("a$i", label) }

private fun view(rules: List<SetupRule>, offers: List<SetupOffer> = emptyList(), hand: List<SetupHand> = emptyList()) =
    SetupView(1, 65536, ACCOUNTS, rules, hand, offers, SetupInstructions(exists = true, lines = 13, who = SetupWho.everyone()))

private fun rule(name: String, line: String, who: SetupWho, paths: List<String>? = null, targets: List<SetupTarget> = emptyList()) =
    SetupRule(name, name, "$name.md", line, paths = paths, who = who, targets = targets)

enum class SharedSetupShot(val id: String, val level: RuntimeDeskLevel, val view: SetupView) {
    First("shared-setup-first", RuntimeDeskLevel.Detail, view(emptyList(), offers = listOf(SetupOffer("short-answers.md", "1", ACCOUNTS.map { it.id })))),
    Library(
        "shared-setup-library",
        RuntimeDeskLevel.Detail,
        view(
            listOf(
                rule("short-answers", "Answer in short sentences. Put the result first, then the details.", SetupWho.everyone()),
                rule("dates-in-lisbon-time", "Write times in Lisbon time and say so.", SetupWho.everyone(), targets = listOf(SetupTarget("a1", "own"))),
                rule("typescript-style", "Use named exports. Do not add a comment that repeats the code.", SetupWho.only(listOf("a0", "a1", "a2")), listOf("**/*.ts", "**/*.tsx")),
                rule("client-tone", "Write to this client formally, and never mention prices.", SetupWho.only(listOf("a1"))),
                rule("short-answers-own", "Answer in one paragraph.", SetupWho.only(emptyList())),
            ),
            hand = listOf(SetupHand("a1", "ticket-format.md", "Start every ticket with the user's words.", sha256 = "2", adoptable = true), SetupHand("a2", "notes/old.md", reason = "subfolder")),
        ),
    ),
    Nav("shared-setup-nav", RuntimeDeskLevel.Entities, view(emptyList())),
}

private fun controller(answer: SetupAnswer<SetupView>) =
    SharedSetupController(ListedSetup(answer), ORIGIN, CoroutineScope(Dispatchers.Unconfined)).also { it.refresh() }

private fun ComposeContentTestRule.showSetup(store: PrefsStore, skin: TetherSkin, level: RuntimeDeskLevel, setup: SharedSetupController) {
    store.seed(PreferenceKeys.THEME_MODE to skin.mode.id)
    val stored = runBlocking { store.prefs.preferences.first() }
    val state = SettingsDialogState(SettingsTab.Engines, GeneralDraft.of(stored), RuntimeDeskRoute(RuntimeDeskDestinations.Accounts, RuntimeDeskEntities.SharedSetup, level))
    mainClock.autoAdvance = false
    setContent {
        SettingsUnderTest(store.prefs, state, mode = skin.mode, layout = TetherLayoutClass.Phone, initialPreferences = stored, sharedSetup = SharedSetupBinding(setup))
    }
    mainClock.advanceTimeBy(1_000)
    waitForIdle()
}

private val TYPED = rule(
    "typescript-style", "Use named exports. Do not add a comment that repeats the code.", SetupWho.only(listOf("a1", "a3")),
)

private val ASKS = rule("dates-in-lisbon-time", "Write times in Lisbon time and say so.", SetupWho.everyone(), targets = listOf(SetupTarget("a3", "changed", sha256 = "9")))

enum class SharedSetupPageShot(val id: String, val rule: SetupRule?) {
    New("shared-setup-new", null),
    Some("shared-setup-some", TYPED),
    Changed("shared-setup-changed", ASKS),
    Instructions("shared-setup-instructions", null),
    Hand("shared-setup-hand", null),
}

private val INSTRUCTIONS = SetupInstructions(
    path = "~/.claude/CLAUDE.md", exists = true, lines = 3, sha256 = "1", who = SetupWho.everyone(),
    accounts = ACCOUNTS.map { SetupLine(it.id, if (it.id == "a0") "always" else if (it.id == "a3") "inline" else "yes") },
)

private val HAND_GROUP = SetupHandGroup("ticket-format.md", "2", listOf("a1"), "Start every ticket with the user's words.", null)

private class PageSetup(private val shot: SharedSetupPageShot) : ClaudeSetupApi by ClaudeSetupApi.Unavailable {
    override suspend fun view(origin: String) = SetupAnswer.Ok(view(listOfNotNull(shot.rule)).copy(instructions = INSTRUCTIONS))
    override suspend fun instructions(origin: String) = SetupAnswer.Ok(
        SetupInstructionsReply(INSTRUCTIONS, "Answer in short sentences. Put the result first, then the reason.\n\nUse named exports."),
    )
    override suspend fun file(origin: String, accountId: String, file: String) =
        SetupAnswer.Ok(SetupFile("Start every ticket with the user's words."))
    override suspend fun rule(origin: String, id: String) = SetupAnswer.Ok(SetupRuleReply(shot.rule!!, shot.rule.firstLine))
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class SharedSetupPageScreenshotTest(private val shot: SharedSetupPageShot, private val skin: TetherSkin, private val language: String) : SettingsShotBase() {
    @Test fun page() = I18n.use(language) {
        val setup = SharedSetupController(PageSetup(shot), ORIGIN, CoroutineScope(Dispatchers.Unconfined)).also { it.refresh() }
        when {
            shot.rule != null -> setup.openRule(shot.rule.id)
            shot == SharedSetupPageShot.Instructions -> {
                setup.openInstructions()
                setup.edit { it.copy(listOpen = true) }
            }
            shot == SharedSetupPageShot.Hand -> {
                setup.openHand(HAND_GROUP)
                setup.askShare(true)
            }
            else -> {
                setup.openNew()
                setup.edit { it.copy(text = "Answer in short sentences. Put the result first, then the reason.") }
            }
        }
        rule.showSetup(store, skin, RuntimeDeskLevel.Detail, setup)
        rule.onRoot().captureRoboImage(
            "src/test/screenshots/${shot.id}/${skin.id}-$language.png",
            roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)),
        )
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}-{2}")
        fun params(): List<Array<Any>> = SharedSetupPageShot.entries.flatMap { shot ->
            listOf(TetherSkin.Studio, TetherSkin.StudioDark).flatMap { skin -> listOf(I18n.ENGLISH, I18n.PT_BR).map { arrayOf<Any>(shot, skin, it) } }
        }
    }
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class SharedSetupScreenshotTest(private val shot: SharedSetupShot, private val skin: TetherSkin, private val language: String) : SettingsShotBase() {
    @Test fun page() = I18n.use(language) {
        rule.showSetup(store, skin, shot.level, controller(SetupAnswer.Ok(shot.view)))
        rule.onRoot().captureRoboImage(
            "src/test/screenshots/${shot.id}/${skin.id}-$language.png",
            roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)),
        )
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}-{2}")
        fun params(): List<Array<Any>> = SharedSetupShot.entries.flatMap { shot ->
            listOf(TetherSkin.Studio, TetherSkin.StudioDark).flatMap { skin -> listOf(I18n.ENGLISH, I18n.PT_BR).map { arrayOf<Any>(shot, skin, it) } }
        }
    }
}

@RunWith(org.robolectric.RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class SharedSetupEntryTest : SettingsShotBase() {
    @Test fun aServerWithoutTheRoutesShowsNoRow() {
        rule.showSetup(store, TetherSkin.Studio, RuntimeDeskLevel.Entities, controller(SetupAnswer.Failed(404)))
        rule.onNodeWithTag(SharedSetupTags.Page).assertDoesNotExist()
        assertEquals(0, rule.onAllNodesWithText("Shared setup").fetchSemanticsNodes().size)
    }

    @Test fun addOpensAPageAndTheSyncRowOpensAccountSync() {
        val setup = controller(SetupAnswer.Ok(SharedSetupShot.Library.view))
        rule.showSetup(store, TetherSkin.Studio, RuntimeDeskLevel.Detail, setup)
        rule.mainClock.autoAdvance = true
        rule.onNodeWithTag(SharedSetupTags.Add).performClick()
        rule.onNodeWithTag(SetupRuleTags.Page).assertExists()
        rule.runOnIdle { setup.back() }
        rule.waitForIdle()
        rule.onNodeWithTag(SharedSetupTags.Sync).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(SharedSetupTags.Sync).assertIsNotDisplayed()
    }

    @Test fun cancelWithUnsavedTextAsksFirst() {
        val setup = controller(SetupAnswer.Ok(SharedSetupShot.Library.view))
        rule.showSetup(store, TetherSkin.Studio, RuntimeDeskLevel.Detail, setup)
        rule.mainClock.autoAdvance = true
        rule.runOnIdle {
            setup.openNew()
            setup.edit { it.copy(text = "Keep it short.") }
        }
        rule.onNodeWithText("Cancel").performClick()
        rule.onNodeWithText("Keep editing").performClick()
        rule.onNodeWithTag(SetupRuleTags.Page).assertExists()
        rule.onNodeWithText("Cancel").performClick()
        rule.onNodeWithText("Close without saving").performClick()
        rule.onNodeWithTag(SetupRuleTags.Page).assertDoesNotExist()
    }
}
