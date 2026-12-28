package com.tether.app.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.client.ServerSetting
import com.tether.app.protocol.i18n.I18n
import com.tether.app.ui.settings.ServerFixtures.json
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** v199: the silent tool call limit row (admin.silentTurn.*): the server's value, its own key back, hidden without the key; en and pt-BR. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class SilentToolLimitRowTest {
    private val tmp = TemporaryFolder()
    private val store = PrefsStore(tmp)
    private val compose = createComposeRule()

    @get:Rule val chain: RuleChain = RuleChain.outerRule(tmp).around(store).around(compose)

    private val state = SettingsDialogState(SettingsTab.Advanced)
    private var binding by mutableStateOf(ServerSettingsBinding.None)
    private var settings = ServerFixtures.settingsJson(overrides = mapOf("silentToolLimitMinutes" to 0, "restartResumeMessage" to true))

    private fun show(writer: ServerSettingsWriter) {
        binding = ServerFixtures.binding(view = ServerFixtures.view(settings), writer = writer, serverProtocol = 199)
        compose.setContent { SettingsUnderTest(store.prefs, state, serverSettings = binding) }
        compose.waitUntil(5_000) { state.draft != null }
        compose.runOnUiThread { state.route = RuntimeDeskRoute(RuntimeDeskDestinations.SessionsRouting, level = RuntimeDeskLevel.Detail) }
        compose.waitForIdle()
    }

    private fun row() = compose.onNodeWithTag(ServerSettingsTags.row(ServerSetting.SilentToolLimitMinutes), useUnmergedTree = true)
    private fun input() = compose.onNodeWithTag(ServerSettingsTags.input(ServerSetting.SilentToolLimitMinutes))

    @Test fun theLimitRoundTrips() {
        val writer = RecordingWriter { patch ->
            settings = ServerFixtures.applied(settings, patch)
            binding = binding.copy(settings = ServerFixtures.view(settings), replies = binding.replies + 1)
        }
        show(writer)
        row().performScrollTo()
        input().assertTextContains("0")
        input().performTextReplacement("120")
        input().performImeAction()
        compose.waitUntil(5_000) { writer.patches.isNotEmpty() }
        assertEquals(listOf(json("""{"type":"set-server-settings","settings":{"silentToolLimitMinutes":120}}""")), writer.frames())
        compose.waitForIdle()
        input().assertTextContains("120")
    }

    @Test fun aServerWithoutTheKeyDrawsNoRow() {
        settings = ServerFixtures.settingsJson(overrides = mapOf("restartResumeMessage" to true))
        show(RecordingWriter())
        compose.onAllNodesWithTag(ServerSettingsTags.row(ServerSetting.SilentToolLimitMinutes), useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun picture() {
        show(RecordingWriter())
        row().performScrollTo()
        compose.waitForIdle()
        row().captureRoboImage("src/test/screenshots/silent-tool-limit-row/phone.png")
    }

    @Test fun theWords() {
        val row = AdvancedRows.silentToolLimitMinutes
        assertEquals("Time limit for silent tool calls (minutes)", row.label)
        assertEquals("0 = no limit (default)", row.description)
        assertEquals("Stop a turn when a tool call has produced no output for this long. With no limit, a long command or wait runs until it ends or you press Stop. Applies to running sessions.", row.tip)
        assertEquals("0", row.placeholder)
        assertEquals("Message agents after a restart or a stall", AdvancedRows.restartResumeMessage.label)
    }

    @Test fun inPortuguese() = I18n.use(I18n.PT_BR) {
        val row = AdvancedRows.silentToolLimitMinutes
        assertEquals("Limite de tempo para ferramentas sem saída (minutos)", row.label)
        assertEquals("0 = sem limite (padrão)", row.description)
        assertEquals("Avisar os agentes após um reinício ou uma parada", AdvancedRows.restartResumeMessage.label)
    }
}
