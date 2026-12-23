package com.tether.app.ui.settings

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import com.tether.app.ui.prefs.PreferenceKeys
import com.tether.app.ui.theme.ThemeMode
import com.tether.app.ui.theme.VisualStyle
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** ta-hcps: Settings → Appearance "Liquid Glass" (web v0.2.40 settings-dialog.tsx:2643-2656). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class ClassicStyleSettingsTest {
    private val tmp = TemporaryFolder()
    private val store = PrefsStore(tmp)
    private val compose = createComposeRule()

    @get:Rule val chain: RuleChain = RuleChain.outerRule(tmp).around(store).around(compose)

    private val state = SettingsDialogState()

    private fun show() {
        compose.setContent {
            val style by store.prefs.visualStyle(flowOf(null)).collectAsState(VisualStyle.LiquidGlass)
            SettingsUnderTest(store.prefs, state, style = style)
        }
        compose.waitUntil(5_000) { state.draft != null }
        compose.waitForIdle()
    }

    private fun row() = compose.onNodeWithTag(SettingsPanelTags.LiquidGlass)

    private fun waitChecked(on: Boolean) = compose.waitUntil(5_000) {
        row().fetchSemanticsNode().config[SemanticsProperties.ToggleableState].name == if (on) "On" else "Off"
    }

    @Test
    fun theRowSitsUnderTheModeCardsWithTheWebsWordsAndAppliesAtOnce() {
        show()
        row().performScrollTo().assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)).assertIsOn()
        compose.onNodeWithText("Liquid Glass", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Frosted glass surfaces and floating pill chrome. Turn off for the classic flat theme.", useUnmergedTree = true).assertExists()
        val cards = compose.onNodeWithTag(SettingsPanelTags.themeMode(ThemeMode.System)).getUnclippedBoundsInRoot()
        val signIn = compose.onNodeWithText("Sign-in screen").getUnclippedBoundsInRoot()
        val bounds = row().getUnclippedBoundsInRoot()
        assertTrue("after the mode cards: $cards $bounds", bounds.top >= cards.bottom)
        assertTrue("before Sign-in screen: $bounds $signIn", bounds.bottom <= signIn.top)

        row().performClick()
        compose.waitUntil(5_000) { store.storedFor()[PreferenceKeys.VISUAL_STYLE] == "classic" }
        waitChecked(false)
        // Settings stays open under the flipped theme.
        row().assertIsOff()
        row().performClick()
        compose.waitUntil(5_000) { store.storedFor()[PreferenceKeys.VISUAL_STYLE] == "liquid-glass" }
        waitChecked(true)
        row().assertIsOn()
    }

    /** settings-dialog.tsx:2487: the General save keeps the live style. */
    @Test
    fun aGeneralSaveKeepsTheStyle() {
        show()
        val thinking = compose.onNodeWithTag(SettingsPanelTags.toggle(GeneralToggle.ShowThinking))
        thinking.performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil(5_000) { state.draft?.isOn(GeneralToggle.ShowThinking) == true }
        row().performScrollTo().performClick()
        waitChecked(false)
        compose.onNodeWithTag(SettingsDialogTags.Save).performClick()
        compose.waitUntil(5_000) { store.storedFor()[PreferenceKeys.SHOW_THINKING] == true }
        assertTrue(store.storedFor().toString(), store.storedFor()[PreferenceKeys.VISUAL_STYLE] == "classic")
    }
}
