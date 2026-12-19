package com.tether.app.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.tether.app.client.EngineCard
import com.tether.app.client.ServerSetting
import com.tether.app.client.ServerSettingsPatch
import com.tether.app.ui.settings.ServerFixtures.json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** D3-48 (settings-dialog.tsx:2807-2836): the OpenCode Binary select above the Command row. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class OpencodeBinaryRowBehaviourTest {
    private val tmp = TemporaryFolder()
    private val store = PrefsStore(tmp)
    private val compose = createComposeRule()

    @get:Rule val chain: RuleChain = RuleChain.outerRule(tmp).around(store).around(compose)

    private val state = SettingsDialogState(SettingsTab.Engines)
    private var binding by mutableStateOf(ServerSettingsBinding.None)

    private fun show(command: String, protocol: Int? = 190, writer: ServerSettingsWriter = RecordingWriter(), forced: Map<String, Boolean> = emptyMap()) {
        val settings = ServerFixtures.applied(ServerFixtures.settingsJson(), json("""{"opencodeCommand":"$command"}"""))
        binding = ServerFixtures.binding(view = ServerFixtures.view(settings, envForced = forced), writer = writer, serverProtocol = protocol)
        compose.setContent { SettingsUnderTest(store.prefs, state, serverSettings = binding) }
        compose.waitUntil(5_000) { state.draft != null }
        compose.runOnUiThread { state.route = RuntimeDeskRoute(RuntimeDeskDestinations.Engines, EngineCard.Opencode.id, RuntimeDeskLevel.Detail) }
        compose.waitForIdle()
    }

    private fun select() = compose.onNodeWithContentDescription("OpenCode binary", useUnmergedTree = true)

    @Test fun autoWritesAnEmptyStringAndBundledWritesBundled() {
        val writer = RecordingWriter()
        show("opencode", writer = writer)
        select().performScrollTo().performClick()
        compose.waitForIdle()
        // "opencode" is a custom command: three options, the third is the display value.
        compose.onNodeWithContentDescription("Custom command").assertExists()
        compose.onNodeWithContentDescription("Auto — host first").performClick()
        compose.waitUntil(5_000) { writer.patches.isNotEmpty() }
        assertEquals(listOf(json("""{"type":"set-server-settings","settings":{"opencodeCommand":""}}""")), writer.frames())
    }

    @Test fun anEmptyCommandOffersTwoOptionsAndBundledDisablesTheCommandField() {
        show("")
        select().performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Bundled (@opencode/cli)").assertExists()
        compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("Custom command")).assertCountEquals(0)
    }

    @Test fun bundledDisablesTheCommandField() {
        show("bundled")
        compose.onNodeWithTag(ServerSettingsTags.input(ServerSetting.OpencodeCommand), useUnmergedTree = true).performScrollTo().assertIsNotEnabled()
    }

    @Test fun aServerBelow147DrawsNoBinaryRow() {
        show("", protocol = 146)
        compose.onAllNodesWithTag(EngineTags.OpencodeBinary, useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun thePatchIsAnEmptyStringNotNullAndCustomOrForcedWritesNothing() {
        val v = ServerFixtures.view(ServerFixtures.settingsJson())
        assertEquals(json("""{"opencodeCommand":""}"""), ServerSettingsPatch.opencodeBinary(v, ""))
        assertEquals(json("""{"opencodeCommand":"bundled"}"""), ServerSettingsPatch.opencodeBinary(v, "bundled"))
        assertNull(ServerSettingsPatch.opencodeBinary(v, "custom"))
        val forced = ServerFixtures.view(ServerFixtures.settingsJson(), envForced = mapOf("opencodeCommand" to true))
        assertNull(ServerSettingsPatch.opencodeBinary(forced, "bundled"))
        assertEquals("bundled", ServerSettingsPatch.opencodeBinaryValue("bundled"))
        assertEquals("custom", ServerSettingsPatch.opencodeBinaryValue("opencode"))
        assertEquals("", ServerSettingsPatch.opencodeBinaryValue(""))
        assertEquals(listOf("", "bundled"), EngineRows.binaryOptions("").map { it.value })
        assertEquals(listOf("", "bundled", "custom"), EngineRows.binaryOptions("opencode").map { it.value })
    }
}
