package com.tether.app.ui.settings

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import com.tether.app.client.ServerSetting
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** W131: the default permission mode tip promises that a schedule with no mode runs in Auto only where the server does so (201). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class DefaultModeTipBehaviourTest {
    private val tmp = TemporaryFolder()
    private val store = PrefsStore(tmp)
    private val compose = createComposeRule()

    @get:Rule val chain: RuleChain = RuleChain.outerRule(tmp).around(store).around(compose)

    private val state = SettingsDialogState(SettingsTab.Advanced)

    private fun show(protocol: Int) {
        val binding = ServerFixtures.binding(serverProtocol = protocol)
        compose.setContent { SettingsUnderTest(store.prefs, state, serverSettings = binding) }
        compose.waitUntil(5_000) { state.draft != null }
        compose.runOnUiThread { state.route = RuntimeDeskRoute(RuntimeDeskDestinations.SessionsRouting, level = RuntimeDeskLevel.Detail) }
        compose.waitForIdle()
    }

    private fun tips(part: String) = compose.onAllNodes(hasContentDescription(part, substring = true), useUnmergedTree = true)

    @Test fun aServerBelow201IsNotPromisedAutoSchedules() {
        show(200)
        tips("such as a Control API create").assertCountEquals(1)
        tips("runs in Auto").assertCountEquals(0)
    }

    @Test fun a201ServerSaysSchedulesRunInAuto() {
        show(201)
        tips("a schedule you save with no mode runs in Auto").assertCountEquals(1)
    }
}
