package com.tether.app.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import com.tether.app.client.PROMPT_SUGGESTIONS_MIN_PROTOCOL
import com.tether.app.client.PromptSuggestionCopy
import com.tether.app.client.ServerSetting
import com.tether.app.ui.settings.ServerFixtures.json
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** v188: the Advanced tab's "Suggested next message" row shows the server's value, writes its own key, and is absent below 188 or when the key is absent. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class PromptSuggestionsRowBehaviourTest {
    private val tmp = TemporaryFolder()
    private val store = PrefsStore(tmp)
    private val compose = createComposeRule()

    @get:Rule val chain: RuleChain = RuleChain.outerRule(tmp).around(store).around(compose)

    private val state = SettingsDialogState(SettingsTab.Advanced)
    private var binding by mutableStateOf(ServerSettingsBinding.None)
    private var settings = ServerFixtures.settingsJson(overrides = mapOf("promptSuggestions" to true))

    private fun show(writer: ServerSettingsWriter, protocol: Int?) {
        binding = ServerFixtures.binding(view = ServerFixtures.view(settings), writer = writer, serverProtocol = protocol)
        compose.setContent { SettingsUnderTest(store.prefs, state, serverSettings = binding) }
        compose.waitUntil(5_000) { state.draft != null }
        compose.runOnUiThread { state.route = RuntimeDeskRoute(RuntimeDeskDestinations.SessionsRouting, level = RuntimeDeskLevel.Detail) }
        compose.waitForIdle()
    }

    private fun row() = compose.onNodeWithTag(ServerSettingsTags.row(ServerSetting.PromptSuggestions), useUnmergedTree = true)
    private fun rows() = compose.onAllNodesWithTag(ServerSettingsTags.row(ServerSetting.PromptSuggestions), useUnmergedTree = true)

    @Test fun theRowShowsTheServersStateAndFlipsIt() {
        val writer = RecordingWriter { patch ->
            settings = ServerFixtures.applied(settings, patch)
            binding = binding.copy(settings = ServerFixtures.view(settings), replies = binding.replies + 1)
        }
        show(writer, PROMPT_SUGGESTIONS_MIN_PROTOCOL)
        row().performScrollTo().assertIsOn()
        row().performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil(5_000) { writer.patches.isNotEmpty() }
        assertEquals(listOf(json("""{"type":"set-server-settings","settings":{"promptSuggestions":false}}""")), writer.frames())
        compose.waitForIdle()
        row().assertIsOff()
    }

    @Test fun anOffSettingShowsOff() {
        settings = ServerFixtures.settingsJson(overrides = mapOf("promptSuggestions" to false))
        show(RecordingWriter(), PROMPT_SUGGESTIONS_MIN_PROTOCOL)
        row().performScrollTo().assertIsOff()
    }

    @Test fun aServerBelow188DrawsNoRow() {
        show(RecordingWriter(), protocol = PROMPT_SUGGESTIONS_MIN_PROTOCOL - 1)
        rows().assertCountEquals(0)
    }

    @Test fun aServerThatSendsNoKeyDrawsNoRowEvenAt188() {
        settings = ServerFixtures.settingsJson()
        show(RecordingWriter(), PROMPT_SUGGESTIONS_MIN_PROTOCOL)
        rows().assertCountEquals(0)
    }

    @Test fun theRowCarriesTheWebsLabelAndCaption() {
        val r = AdvancedRows.promptSuggestions
        assertEquals("Suggested next message", r.label)
        assertEquals(PromptSuggestionCopy.CAPTION, r.description)
        assertEquals(PromptSuggestionCopy.TIP, r.tip)
    }

    // L7a Q4 (sd.tsx:3072-3076): restart, steer, fallback, Keep logins fresh, Suggested next message, then auto-archive.
    @Test fun theLifecycleRowsKeepTheWebsOrder() {
        settings = ServerFixtures.settingsJson(overrides = mapOf(
            "promptSuggestions" to true, ServerSetting.RestartResumeMessage.key to true, ServerSetting.ClaudeTokenRotation.key to true,
        ))
        show(RecordingWriter(), 191)
        val order = listOf(
            ServerSetting.RestartResumeMessage, ServerSetting.QueueSteerMode, ServerSetting.ClaudeModelFallback,
            ServerSetting.ClaudeTokenRotation, ServerSetting.PromptSuggestions, ServerSetting.AutoArchiveIdleDays,
        )
        val ys = order.map { compose.onNodeWithTag(ServerSettingsTags.row(it), useUnmergedTree = true).fetchSemanticsNode().positionInRoot.y }
        assertEquals("rows out of order: $ys", ys.sorted(), ys)
        assertEquals(order.size, ys.distinct().size)
    }
}
