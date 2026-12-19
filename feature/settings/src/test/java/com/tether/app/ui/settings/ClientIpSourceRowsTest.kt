package com.tether.app.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.tether.app.client.ServerSetting
import com.tether.app.ui.settings.ServerFixtures.json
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
 * L7c R6: Settings > Server & integrations > Authentication > "Client IP source" (settings-dialog.tsx:336-382): drawn only when the frame
 * carries the key, the web's words and options, each write the exact frame (a blank header is "", never null), read-only when the
 * environment pins it or TETHER_TRUSTED_PROXY overrides it (nothing is sent), and the warning with its fix line.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class ClientIpSourceRowsTest {
    private val tmp = TemporaryFolder()
    private val store = PrefsStore(tmp)
    private val compose = createComposeRule()

    @get:Rule val chain: RuleChain = RuleChain.outerRule(tmp).around(store).around(compose)

    private val state = SettingsDialogState(SettingsTab.Advanced)

    private fun show(binding: ServerSettingsBinding) {
        compose.setContent { SettingsUnderTest(store.prefs, state, serverSettings = binding) }
        compose.waitUntil(5_000) { state.draft != null }
        compose.waitForIdle()
    }

    private fun settings(vararg overrides: Pair<String, Any?>) = ServerFixtures.settingsJson(overrides = mapOf(*overrides))

    private fun binding(writer: RecordingWriter, settings: kotlinx.serialization.json.JsonObject = settings(), envForced: Map<String, Boolean> = mapOf("stateDir" to true), focus: Int = 0) =
        ServerFixtures.binding(view = ServerFixtures.view(settings, envForced = envForced), writer = writer, clientIpFocus = focus)

    private fun tag(t: String) = compose.onNodeWithTag(t, useUnmergedTree = true)

    private fun openSelect(label: String) {
        compose.onNodeWithContentDescription(label).performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun pick(label: String) {
        compose.onNodeWithContentDescription(label).performClick()
        compose.waitForIdle()
    }

    private fun texts(): List<String> {
        val out = mutableListOf<String>()
        fun walk(node: SemanticsNode) {
            node.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.let { out += it }
            node.children.forEach(::walk)
        }
        compose.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes().forEach(::walk)
        return out
    }

    @Test fun theRowIsAfterProxyTokenWithTheWebsWordsAndNoWarningByDefault() {
        show(binding(RecordingWriter()))
        tag(ServerSettingsTags.row(ServerSetting.ClientIpSource)).assertExists()
        val all = texts()
        assertTrue(all.indexOf("Proxy token") in 0 until all.indexOf("Client IP source"))
        assertTrue(all.any { it == "Detected on each request. Now: shared by all visitors." })
        compose.onAllNodesWithTag(ClientIpWarningTags.Box).assertCountEqualsCompat(0)
        compose.onAllNodesWithTag(ServerSettingsTags.row(ServerSetting.ClientIpHeader), useUnmergedTree = true).assertCountEqualsCompat(0)
    }

    @Test fun aFrameWithoutTheKeyDrawsNoRow() {
        val bare = ServerFixtures.settingsJson().let { kotlinx.serialization.json.JsonObject(it - "clientIpSource" - "clientIpStatus" - "clientIpHeader") }
        show(binding(RecordingWriter(), settings = bare))
        compose.onAllNodesWithTag(ServerSettingsTags.row(ServerSetting.ClientIpSource), useUnmergedTree = true).assertCountEqualsCompat(0)
    }

    @Test fun selectingASourceSendsTheWebsExactFrames() {
        val writer = RecordingWriter()
        show(binding(writer, settings("clientIpSource" to "cloudflare")))
        openSelect("Client IP source")
        pick("nginx")
        assertEquals(listOf(json("""{"type":"set-server-settings","settings":{"clientIpSource":"nginx","clientIpSourceConfirmed":true}}""")), writer.frames())
        assertTrue(writer.patches.all { it.second == ServerFixtures.ORIGIN })
        openSelect("Client IP source")
        pick("Auto (recommended)")
        assertEquals(json("""{"type":"set-server-settings","settings":{"clientIpSource":"auto","clientIpSourceConfirmed":true}}"""), writer.frames().last())
    }

    @Test fun somethingElseWithNoHeaderYetIsStillAQuestion() {
        val writer = RecordingWriter()
        show(binding(writer))
        openSelect("Client IP source")
        pick("Something else")
        assertEquals(listOf(json("""{"type":"set-server-settings","settings":{"clientIpSource":"custom"}}""")), writer.frames())
    }

    @Test fun theHeaderRowOnlyAppearsForCustomAndWritesAsTyped() {
        val writer = RecordingWriter()
        show(binding(writer, settings("clientIpSource" to "custom", "clientIpHeader" to "x-forwarded-for")))
        val input = tag(ServerSettingsTags.input(ServerSetting.ClientIpHeader))
        input.performScrollTo().performTextReplacement("X-Real-IP")
        input.performImeAction()
        assertEquals(listOf(json("""{"type":"set-server-settings","settings":{"clientIpHeader":"X-Real-IP","clientIpSourceConfirmed":true}}""")), writer.frames())
    }

    @Test fun aBlankHeaderIsTheEmptyStringNeverNull() {
        val writer = RecordingWriter()
        show(binding(writer, settings("clientIpSource" to "custom", "clientIpHeader" to "x-real-ip")))
        val input = tag(ServerSettingsTags.input(ServerSetting.ClientIpHeader))
        input.performScrollTo().performTextReplacement("")
        input.performImeAction()
        assertEquals(listOf(json("""{"type":"set-server-settings","settings":{"clientIpHeader":""}}""")), writer.frames())
        assertTrue("never JSON null", writer.frames().none { it.toString().contains("null") })
    }

    @Test fun anEnvironmentPinnedSourceIsReadOnlyAndSendsNothing() {
        val writer = RecordingWriter()
        show(binding(writer, settings("clientIpSource" to "nginx"), envForced = mapOf("stateDir" to true, "clientIpSource" to true)))
        assertTrue(texts().contains("Managed by environment."))
        compose.onNodeWithContentDescription("Client IP source").performScrollTo().assertIsNotEnabled()
        runCatching { compose.onNodeWithContentDescription("Client IP source").performClick() }
        assertTrue(writer.patches.isEmpty())
    }

    @Test fun aTrustedProxyOverrideLocksBothRowsToo() {
        val writer = RecordingWriter()
        val status = ServerFixtures.clientIpStatus(mode = "override", override = true, perVisitor = true, statusText = "Sign-in limits: per visitor")
        show(binding(writer, settings("clientIpSource" to "custom", "clientIpHeader" to "x-real-ip", "clientIpStatus" to status), envForced = emptyMap()))
        compose.onNodeWithContentDescription("Client IP source").performScrollTo().assertIsNotEnabled()
        tag(ServerSettingsTags.input(ServerSetting.ClientIpHeader)).performScrollTo().assertIsNotEnabled()
        assertEquals(2, texts().count { it == "Managed by environment." })
        assertTrue(writer.patches.isEmpty())
    }

    @Test fun theWarningNamesTheProblemAndItsFixFollowsTheMode() {
        val status = ServerFixtures.clientIpStatus(mode = "nginx", perVisitor = false, warning = "no_visitor_address")
        show(binding(RecordingWriter(), settings("clientIpSource" to "nginx", "clientIpStatus" to status)))
        tag(ClientIpWarningTags.Box).performScrollTo().assertExists()
        assertTrue(texts().contains("Your proxy isn't sending the visitor's address, so limits are shared."))
        assertTrue("nginx's description carries its line inline", texts().any { it.startsWith("Needs one line in your nginx config: ") })
        tag(ClientIpWarningTags.FixText).assertDoesNotExist()
        tag(ClientIpWarningTags.Fix).performClick()
        assertTrue(texts().any { it.startsWith("Add proxy_set_header X-Real-IP") && it.endsWith("then reload nginx.") })
    }

    @Test fun focusFromTheOverviewOpensTheFixAndBringsTheRowIntoView() {
        val status = ServerFixtures.clientIpStatus(mode = "cloudflare", perVisitor = false, warning = "no_visitor_address")
        show(binding(RecordingWriter(), settings("clientIpSource" to "cloudflare", "clientIpStatus" to status), focus = 1))
        tag(ClientIpWarningTags.FixText).assertExists()
        assertTrue(texts().contains("Point the tunnel straight at Tether so nothing in between replaces Cloudflare's address field."))
    }
}

private fun androidx.compose.ui.test.SemanticsNodeInteractionCollection.assertCountEqualsCompat(n: Int) = assertCountEquals(n)
