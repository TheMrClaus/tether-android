package com.tether.app.ui.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.tether.app.client.ServerUpdateController
import com.tether.app.client.ServerUpdateSource
import com.tether.app.ui.prefs.PreferenceKeys
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.mode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The banner's Review/View opens Settings on Advanced and brings the server update section into view (it sits below Network, Authentication, Storage and Browser). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class ServerUpdateRevealTest {
    private val tmp = TemporaryFolder()
    private val store = PrefsStore(tmp)
    private val rule = createComposeRule()

    @get:Rule val chain: RuleChain = RuleChain.outerRule(tmp).around(store).around(rule)

    @Test fun aBannerPressBringsTheSectionIntoView() {
        val shot = SettingsShot.AdvancedServerUpdateAvailable
        store.seed(PreferenceKeys.THEME_MODE to TetherSkin.Studio.mode.id)
        val stored = runBlocking { store.prefs.preferences.first() }
        val controller = ServerUpdateController(ServerUpdateSource.Unavailable, { null }, CoroutineScope(Job()), seed = ServerUpdateStates.available)
        rule.setContent {
            SettingsUnderTest(
                store.prefs,
                SettingsDialogState(shot.tab, GeneralDraft.of(stored), RuntimeDeskRoute.fromLegacyTab(shot.tab)),
                initialPreferences = stored,
                serverSettings = ServerShot.ServerUpdate.binding(),
                serverUpdate = controller,
            )
        }
        rule.waitForIdle()
        // opened by hand: the section is far down the tab, not in frame
        rule.onNodeWithTag(ServerUpdateTags.Update, useUnmergedTree = true).assertIsNotDisplayed()
        rule.runOnIdle { controller.requestOpen() }
        rule.waitForIdle()
        rule.onNodeWithTag(ServerUpdateTags.Update, useUnmergedTree = true).assertIsDisplayed()
    }
}
