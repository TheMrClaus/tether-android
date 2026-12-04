package com.tether.app.ui.settings

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.down
import androidx.compose.ui.test.up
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

    /** A Browser read that waits for [gate]: the cold server's 300 ms, with the rows arriving after the first frame. */
    private class LateBrowser(val gate: kotlinx.coroutines.CompletableDeferred<Unit>) : com.tether.app.client.BrowserRuntimeSource {
        override suspend fun status(origin: String): com.tether.app.client.SecurityResult<com.tether.app.client.BrowserRuntimeStatus> {
            gate.await()
            return com.tether.app.client.SecurityResult.Ok(BrowserFixtures.MISSING, origin, null)
        }
    }

    private fun showWithLateBrowser(gate: kotlinx.coroutines.CompletableDeferred<Unit>): ServerUpdateController {
        val shot = SettingsShot.AdvancedServerUpdateAvailable
        store.seed(PreferenceKeys.THEME_MODE to TetherSkin.Studio.mode.id)
        val stored = runBlocking { store.prefs.preferences.first() }
        val controller = ServerUpdateController(ServerUpdateSource.Unavailable, { null }, CoroutineScope(Job()), seed = ServerUpdateStates.available)
        rule.setContent {
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            val browser = androidx.compose.runtime.remember { BrowserRuntimeController(LateBrowser(gate), ServerFixtures.ORIGIN, scope) }
            SettingsUnderTest(
                store.prefs,
                SettingsDialogState(shot.tab, GeneralDraft.of(stored), RuntimeDeskRoute.fromLegacyTab(shot.tab)),
                initialPreferences = stored,
                serverSettings = ServerShot.ServerUpdate.binding(),
                browser = BrowserBinding(browser),
                serverUpdate = controller,
            )
        }
        rule.waitForIdle()
        return controller
    }

    @Test fun theSectionStaysInViewWhenTheBrowserRowsArriveAfterThePress() {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val controller = showWithLateBrowser(gate)
        rule.runOnIdle { controller.requestOpen() }
        rule.waitForIdle()
        rule.onNodeWithTag(ServerUpdateTags.Update, useUnmergedTree = true).assertIsDisplayed()
        // the Browser rows land now and push the section down a screen
        gate.complete(Unit)
        rule.waitForIdle()
        rule.onNodeWithTag(ServerUpdateTags.Update, useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun aTouchByTheUserDuringThePendingWindowEndsTheRevealAndIsNotFoughtOver() {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val controller = showWithLateBrowser(gate)
        rule.runOnIdle { controller.requestOpen() }
        rule.waitForIdle()
        rule.onNodeWithTag(ServerUpdateTags.Update, useUnmergedTree = true).assertIsDisplayed()
        // the hand is on the tab (an empty edge, so no key is pressed): the reveal gives way
        rule.onRoot().performTouchInput { down(Offset(width - 2f, height / 2f)); up() }
        rule.waitForIdle()
        gate.complete(Unit)
        rule.waitForIdle()
        rule.onNodeWithTag(ServerUpdateTags.Update, useUnmergedTree = true).assertIsNotDisplayed()
    }
}
