package com.tether.app.ui.settings

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollTo
import com.tether.app.ui.prefs.PreferenceKeys
import com.tether.app.ui.theme.ThemeMode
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
 * T10.1 (components/settings-dialog.tsx): the tabs, General's Save draft (Save writes it, Cancel
 * and Close drop it), Appearance applied on click (T15.5's mode setting and the sign-in screen),
 * the restart banner, and the panels the later slices fill in.
 *
 * ta-b72: the v2 rule. Under the v1 rule's unconfined composition dispatcher, the draft's seed
 * (read on the store's IO thread) was written on that thread, and the recomposer could miss it for
 * good: the draft was set but General stayed drawn not-ready (probe: at least 12 of 280 openings;
 * none of 360 under v2), so a tap on Use current was dropped. v2 dispatches that write to the
 * test thread.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class SettingsBehaviourTest {
    private val tmp = TemporaryFolder()
    private val store = PrefsStore(tmp)
    private val compose = createComposeRule()

    @get:Rule val chain: RuleChain = RuleChain.outerRule(tmp).around(store).around(compose)

    private var closes = 0
    private val state = SettingsDialogState()

    private fun show(restartRequired: Boolean = false, current: String = CURRENT) {
        compose.setContent {
            SettingsUnderTest(store.prefs, state, restartRequired = restartRequired, currentWorkspace = current, onClose = { closes++ })
        }
        // The draft is seeded from the store's first read.
        compose.waitUntil(5_000) { state.draft != null }
        compose.waitForIdle()
    }

    /** ta-b72: wait until [t] is drawn selected (Appearance draws the stored value, read back from the store after the write). */
    private fun waitSelected(t: String) =
        compose.waitUntil(5_000) { compose.onAllNodesWithTag(t).fetchSemanticsNodes().singleOrNull()?.config?.getOrNull(SemanticsProperties.Selected) == true }

    private fun toggle(toggle: GeneralToggle) = compose.onNodeWithTag(SettingsPanelTags.toggle(toggle))

    private fun waitClosed(count: Int = 1) = compose.waitUntil(5_000) { closes == count }

    /**
     * r3: flip a General switch by its own click action (not a tap at the row's centre, whose
     * neighbour is the tip's 48dp touch area), then wait until the draft holds the flip.
     */
    private fun flip(t: GeneralToggle) {
        val before = state.draft?.isOn(t)
        toggle(t).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil(5_000) { state.draft?.isOn(t) == (before == false) }
    }

    /** r3: wait until the store holds every one of [expected], rather than reading it once right after the close. */
    private fun waitStored(vararg expected: Pair<String, Any?>) {
        compose.waitUntil(5_000) { store.storedFor().let { raw -> expected.all { (k, v) -> raw[k] == v } } }
        val raw = store.storedFor()
        for ((k, v) in expected) assertEquals(k, v, raw[k])
    }

    @Test fun theSevenDestinationsDrillIntoTheirPanels() {
        show()
        compose.onNodeWithContentDescription("Back", substring = true).performClick()
        RuntimeDeskDestinations.items.forEach { item ->
            compose.onNodeWithText(item.label)
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
                .assertHasClickAction()
        }
        compose.onNodeWithText("Preferences").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Startup").assertExists()
        compose.onNodeWithText("Sign-in screen").assertExists()
        compose.onNodeWithText("Sessions opened on this phone").assertExists()
        compose.onNodeWithContentDescription("Back", substring = true).performClick()
        compose.onNodeWithText("Access & devices").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Paired devices").assertExists()
        // T10.4: the web's SignInSecuritySection headings (the slot's "Sign-in security" is gone).
        compose.onNodeWithText("Passkeys").performScrollTo().assertExists()
        compose.onNodeWithText("Signed-in sessions").performScrollTo().assertExists()
    }

    /**
     * Every panel is drawn when its tab is chosen (ta-coik.21: the last "coming later" slot, Advanced's
     * GitHub connection, is ported, and the slot itself is gone).
     */
    @Test fun everyDestinationHasAControlledDetail() {
        show()
        compose.onNodeWithContentDescription("Back", substring = true).performClick()
        val uniqueContent = mapOf(
            RuntimeDeskDestinations.Preferences to "Startup",
            RuntimeDeskDestinations.AccessDevices to "Passkeys",
            RuntimeDeskDestinations.HostsNodes to NodesCopy.TITLE,
            RuntimeDeskDestinations.Engines to EngineRows.TITLE,
            RuntimeDeskDestinations.Accounts to "Provider accounts",
            RuntimeDeskDestinations.SessionsRouting to MetadataRows.GENERATION,
            RuntimeDeskDestinations.ServerIntegrations to "Server settings",
        )
        RuntimeDeskDestinations.items.forEach { item ->
            compose.onNodeWithText(item.label).performClick()
            if (item.id == RuntimeDeskDestinations.Engines) compose.onNodeWithText("Claude Code").performClick()
            if (item.id == RuntimeDeskDestinations.Accounts) compose.onNodeWithText("Connect accounts").performClick()
            compose.waitForIdle()
            compose.onNodeWithText(uniqueContent.getValue(item.id)).performScrollTo().assertExists()
            compose.onNodeWithContentDescription("Back", substring = true).performClick()
            if (RuntimeDeskDestinations.hasEntities(item.id)) compose.onNodeWithContentDescription("Back", substring = true).performClick()
            compose.waitForIdle()
        }
    }

    @Test fun aToggleEditsTheDraftAndOnlySaveWritesIt() {
        show()
        toggle(GeneralToggle.ShowEndedSessions).assertIsOn()
        flip(GeneralToggle.ShowEndedSessions)
        flip(GeneralToggle.ConfirmBeforeEnd)
        flip(GeneralToggle.ShowThinking)
        compose.waitForIdle()
        toggle(GeneralToggle.ShowEndedSessions).assertIsOff()
        toggle(GeneralToggle.ConfirmBeforeEnd).assertIsOff()
        toggle(GeneralToggle.ShowThinking).assertIsOn()
        // Nothing is stored before Save.
        assertEquals(emptyMap<String, Any>(), store.stored())

        compose.onNodeWithTag(SettingsDialogTags.Save).performClick()
        waitStored(PreferenceKeys.SHOW_ENDED_SESSIONS to false, PreferenceKeys.CONFIRM_BEFORE_END to false, PreferenceKeys.SHOW_THINKING to true)
        assertEquals("Save stays in Runtime Desk", 0, closes)
        compose.onNodeWithTag(SettingsDialogTags.Save).assertDoesNotExist()
    }

    @Test fun cancelAndCloseDropTheDraft() {
        show()
        flip(GeneralToggle.ConfirmBeforeEnd)
        compose.onNodeWithTag(SettingsDialogTags.Cancel).performClick()
        assertEquals(0, closes)
        toggle(GeneralToggle.ConfirmBeforeEnd).assertIsOn()
        compose.onNodeWithContentDescription("Return to workspace").performClick()
        waitClosed(1)
        assertEquals(emptyMap<String, Any>(), store.stored())
    }

    /** settings-dialog.tsx:2005: the caption shows the kept folder, else "Workspace root". */
    @Test fun useCurrentTakesTheCurrentWorkspaceIntoTheDraft() {
        store.seed(PreferenceKeys.DEFAULT_WORKSPACE to "")
        show()
        compose.onNodeWithText("Workspace root").assertExists()
        compose.onNodeWithTag(SettingsPanelTags.UseCurrent).performClick()
        // ta-b72 (load flake): the tap reached the draft, and the caption is WAITED on, not read once.
        compose.waitUntil(5_000) { state.draft?.defaultWorkspace == CURRENT }
        compose.waitUntil(5_000) { compose.onAllNodesWithText(CURRENT, substring = true).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(CURRENT, substring = true).assertExists()
        compose.onNodeWithText("Workspace root").assertDoesNotExist()
        assertEquals("nothing written before Save", null, store.storedFor()[PreferenceKeys.DEFAULT_WORKSPACE])
        compose.onNodeWithTag(SettingsDialogTags.Save).performClick()
        waitStored(PreferenceKeys.DEFAULT_WORKSPACE to CURRENT)
    }

    /** A stored folder is server text: drawn by the code-label rule, a hidden control as a token. */
    @Test fun theStoredFolderIsDrawnSafely() {
        store.seed(PreferenceKeys.DEFAULT_WORKSPACE to "/srv/re\u202Epo")
        show()
        // ta-dh1 r2 (load flake): the seed reached the model, and the panel is WAITED on, not read
        // once: the draft is written from a coroutine, and waitForIdle can return before the
        // recomposer has been told of that write, so one read could still see "Workspace root".
        assertEquals("/srv/re\u202Epo", state.draft?.defaultWorkspace)
        fun texts() = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true)
            .fetchSemanticsNodes().flatMap { it.config[SemanticsProperties.Text].map { t -> t.text } }
        compose.waitUntil(5_000) { texts().any { it.startsWith("/srv/re") } }
        val shown = texts()
        assertTrue("the folder is shown: $shown", shown.any { it.startsWith("/srv/re") })
        assertTrue("the bidi override must not reach the screen raw: $shown", shown.none { '\u202E' in it })
    }

    /**
     * settings-dialog.tsx:2015-2064, 2452-2456: Appearance applies at once and Save keeps it (the
     * draft never rolls the theme back to the one showing when Settings opened).
     */
    @Test fun appearanceAppliesAtOnceAndSaveKeepsIt() {
        show()
        flip(GeneralToggle.ShowThinking)
        compose.onNodeWithTag(SettingsPanelTags.themeMode(ThemeMode.Dark)).performScrollTo().performClick()
        compose.waitUntil(5_000) { store.storedFor()[PreferenceKeys.THEME_MODE] == "dark" }
        waitSelected(SettingsPanelTags.themeMode(ThemeMode.Dark))
        compose.onNodeWithTag(SettingsPanelTags.themeMode(ThemeMode.Dark)).assertIsSelected()
        compose.onNodeWithTag(SettingsPanelTags.loginVariant("retro")).performScrollTo().performClick()
        compose.waitUntil(5_000) { store.storedFor()[PreferenceKeys.LOGIN_VARIANT] == "retro" }
        // The General draft is still unsaved (the appearance write keeps the stored value).
        assertEquals(false, store.storedFor()[PreferenceKeys.SHOW_THINKING])

        compose.onNodeWithTag(SettingsDialogTags.Save).performClick()
        waitStored(PreferenceKeys.THEME_MODE to "dark", PreferenceKeys.LOGIN_VARIANT to "retro", PreferenceKeys.SHOW_THINKING to true)
    }

    /**
     * T15.5 (moved from the interim sheet's AppearanceSettingsTest): only Studio's lighting is
     * offered, a fresh install follows the system, and a 0.7.x-0.8.0 family + mode reads as its
     * mode; a pick stores the mode alone.
     */
    @Test fun appearanceOffersTheThreeModesAndMigratesARetiredFamily() {
        store.seed(PreferenceKeys.THEME_FAMILY to "tactile", PreferenceKeys.THEME_MODE to "dark", PreferenceKeys.LEGACY_THEME to "night")
        show()
        compose.waitForIdle()
        for (mode in listOf("Light", "Dark", "Follow system")) compose.onNodeWithText(mode).assertExists()
        for (retired in listOf("Tactile Console", "Precision Machine", "THEME")) {
            assertEquals(retired, 0, compose.onAllNodesWithText(retired).fetchSemanticsNodes().size)
        }
        waitSelected(SettingsPanelTags.themeMode(ThemeMode.Dark))
        compose.onNodeWithTag(SettingsPanelTags.themeMode(ThemeMode.Dark)).assertIsSelected()
        compose.onNodeWithTag(SettingsPanelTags.themeMode(ThemeMode.Light)).performClick()
        compose.waitUntil(5_000) { store.storedFor()[PreferenceKeys.THEME_MODE] == "light" }
        val raw = store.stored()
        assertEquals(null, raw[PreferenceKeys.THEME_FAMILY])
        assertEquals(null, raw[PreferenceKeys.LEGACY_THEME])
        waitSelected(SettingsPanelTags.themeMode(ThemeMode.Light))
        compose.onNodeWithTag(SettingsPanelTags.themeMode(ThemeMode.Light)).assertIsSelected()
    }

    /** D3-07 (sd.tsx:1018-1058): two sign-in rows, the selected one's tick shown, arrow keys select and wrap. */
    @Test fun theSignInRowsShowTheTickAndTheArrowKeysWrap() {
        show()
        compose.waitForIdle()
        val vector = compose.onNodeWithTag(SettingsPanelTags.loginVariant("default")).performScrollTo()
        vector.assertIsSelected()
        vector.assert(androidx.compose.ui.test.hasAnyDescendant(androidx.compose.ui.test.hasText("Vector sign-in")))
        compose.onNodeWithTag(SettingsPanelTags.loginVariant("retro")).performScrollTo().performClick()
        compose.waitUntil(5_000) { store.storedFor()[PreferenceKeys.LOGIN_VARIANT] == "retro" }
        // Down from Retro wraps to Vector, then Down again reaches Retro (selection follows focus).
        compose.onNodeWithTag(SettingsPanelTags.loginVariant("retro")).performSemanticsAction(SemanticsActions.RequestFocus)
        compose.onNodeWithTag(SettingsPanelTags.loginVariant("retro")).performKeyInput { pressKey(Key.DirectionDown) }
        compose.waitUntil(5_000) { store.storedFor()[PreferenceKeys.LOGIN_VARIANT] == "default" }
        compose.onNodeWithTag(SettingsPanelTags.loginVariant("default")).performKeyInput { pressKey(Key.DirectionDown) }
        compose.waitUntil(5_000) { store.storedFor()[PreferenceKeys.LOGIN_VARIANT] == "retro" }
    }

    @Test fun signInArrowTargetsWrapBothWays() {
        assertEquals(1, SignInChoiceNav.target(2, 0, Key.DirectionDown))
        assertEquals(0, SignInChoiceNav.target(2, 1, Key.DirectionRight))
        assertEquals(1, SignInChoiceNav.target(2, 0, Key.DirectionUp))
        assertEquals(1, SignInChoiceNav.target(2, 0, Key.DirectionLeft))
        assertEquals(null, SignInChoiceNav.target(2, 0, Key.Enter))
    }

    @Test fun aFreshInstallFollowsTheSystemAndTheDefaultSignIn() {
        show()
        compose.waitForIdle()
        compose.onNodeWithTag(SettingsPanelTags.themeMode(ThemeMode.System)).assertIsSelected()
        compose.onNodeWithTag(SettingsPanelTags.loginVariant("default")).assertIsSelected()
        compose.onNodeWithTag(SettingsPanelTags.loginVariant("retro")).assertIsNotSelected()
    }

    /** settings-dialog.tsx:1998-2002: shown only while the server says a restart is needed, on every tab. */
    @Test fun theRestartBannerFollowsRestartRequired() {
        show(restartRequired = true)
        compose.onNodeWithTag(SettingsDialogTags.RestartBanner).assertExists()
        compose.onNodeWithText(RESTART_REQUIRED).assertExists()
        compose.runOnUiThread { state.route = RuntimeDeskRoute(RuntimeDeskDestinations.ServerIntegrations, level = RuntimeDeskLevel.Detail) }
        compose.waitForIdle()
        compose.onNodeWithTag(SettingsDialogTags.RestartBanner).assertExists()
    }

    @Test fun noBannerWithoutARestartPending() {
        show(restartRequired = false)
        compose.onNodeWithTag(SettingsDialogTags.RestartBanner).assertDoesNotExist()
    }

    /** The tip is the web's words, announced as the control's name, and opens on a tap. */
    @Test fun aTipOpensOnATap() {
        show()
        val tip = GeneralToggle.ConfirmBeforeEnd.tip
        compose.onNodeWithTag(SettingsTags.TipBubble, useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithContentDescription(tip).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(SettingsTags.TipBubble, useUnmergedTree = true).assertExists()
        // Tapping the tip does not flip the switch it sits in.
        toggle(GeneralToggle.ConfirmBeforeEnd).assertIsOn()
    }
}
