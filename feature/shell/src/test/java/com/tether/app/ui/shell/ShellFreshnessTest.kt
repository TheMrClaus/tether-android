package com.tether.app.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.client.ConnectionState
import com.tether.app.client.Freshness
import com.tether.app.client.SessionSync
import com.tether.app.ui.components.LinkBanner
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val NOW = 1_800_000_000_000L
private const val VERIFIED = NOW - 12 * 60_000L

/** A running session shown from a saved copy while the link is down (T13.2, no web reference). */
val offlineSession = ShellFixtures.idle.copy(status = "active")

fun offlineFreshness(sync: SessionSync = SessionSync(Freshness.Saved, VERIFIED)) = ShellFreshness(
    banner = LinkBanner.Offline,
    syncStates = mapOf(offlineSession.id to sync),
    listLive = false,
    now = NOW,
)

@Composable
private fun WithFreshness(freshness: ShellFreshness, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalShellFreshness provides freshness, content = content)
}

private fun ComposeContentTestRule.snapSync(expanded: Boolean, skin: TetherSkin) {
    mainClock.autoAdvance = false
    setContent {
        WithFreshness(offlineFreshness()) {
            if (expanded) ExpandedShellUnderTest(skin, PhoneShellState(), offlineSession) else ShellUnderTest(skin, PhoneShellState(), offlineSession)
        }
    }
    mainClock.advanceTimeBy(600)
    waitForIdle()
    onRoot().captureRoboImage(
        "src/test/screenshots/shell-sync-offline-font-1.3x/${skin.id}-${if (expanded) "tablet" else "phone"}.png",
        roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)),
    )
}

/** The banner, the header's freshness chip and its qualified status pill, phone, 1.3× font, both Studio skins. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi", fontScale = 1.3f)
class ShellSyncPhoneScreenshotTest(private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun shell() = rule.snapSync(expanded = false, skin)

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = TetherSkin.entries.map { arrayOf<Any>(it) }
    }
}

/** The same in the expanded shell (tablet, 1.3× font, both Studio skins). */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h800dp-mdpi", fontScale = 1.3f)
class ShellSyncExpandedScreenshotTest(private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun shell() = rule.snapSync(expanded = true, skin)

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = TetherSkin.entries.map { arrayOf<Any>(it) }
    }
}

/** T13.2: what TalkBack hears from the shell's freshness marks, and when they show. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class ShellFreshnessTest {
    @get:Rule val rule = createComposeRule()

    /** The bar's status line is named "<status>, <workspace>" (D1-01): its word is what these cases judge. */
    private fun statusWord(word: String) = SemanticsMatcher("status word $word") { node -> node.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull()?.startsWith("$word, ") == true }

    private fun description(text: String) = SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(text))

    @Test
    fun theBannerFollowsTheLink() {
        assertNull(ShellFreshness.bannerFor(ConnectionState.Connected))
        assertEquals(LinkBanner.Reconnecting, ShellFreshness.bannerFor(ConnectionState.Connecting))
        assertEquals(LinkBanner.Offline, ShellFreshness.bannerFor(ConnectionState.Disconnected))
        assertEquals(LinkBanner.Offline, ShellFreshness.bannerFor(ConnectionState.LocalNetworkBlocked))
        assertNull(ShellFreshness.bannerFor(ConnectionState.AuthRequired))
    }

    @Test
    fun offlineTheHeaderSaysWasRunningAndTheChipSaysHowOldTheCopyIs() {
        rule.setContent { WithFreshness(offlineFreshness()) { ShellUnderTest(TetherSkin.StudioDark, PhoneShellState(), offlineSession) } }
        rule.onNodeWithTag(ShellTags.LinkBanner).assert(description("Offline. Showing saved copies"))
        rule.onNodeWithTag(ShellTags.FreshnessChip).assert(description("Saved copy · updated 12 min ago"))
        rule.onNodeWithTag(ShellTags.SessionStatusLine).assert(statusWord("Was running"))
    }

    @Test
    fun aWaitingSessionFromASavedCopyNeverSaysItNeedsYouNow() {
        val waiting = offlineSession.copy(status = "waiting")
        rule.setContent { WithFreshness(offlineFreshness()) { ShellUnderTest(TetherSkin.StudioDark, PhoneShellState(), waiting) } }
        rule.onNodeWithTag(ShellTags.SessionStatusLine).assert(statusWord("Was waiting on you"))
    }

    @Test
    fun liveShowsNoMarkAndTheOrdinaryStatus() {
        val live = ShellFreshness(syncStates = mapOf(offlineSession.id to SessionSync(Freshness.Live, NOW)), listLive = true, now = NOW)
        rule.setContent { WithFreshness(live) { ShellUnderTest(TetherSkin.StudioDark, PhoneShellState(), offlineSession) } }
        rule.onNodeWithTag(ShellTags.LinkBanner).assertDoesNotExist()
        rule.onNodeWithTag(ShellTags.FreshnessChip).assertDoesNotExist()
        rule.onNodeWithTag(ShellTags.SessionStatusLine).assert(statusWord("Active"))
    }

    @Test
    fun catchingUpOnALiveLinkMarksTheCopyButNotTheStatus() {
        val catching = ShellFreshness(syncStates = mapOf(offlineSession.id to SessionSync(Freshness.CatchingUp, VERIFIED)), listLive = true, now = NOW)
        rule.setContent { WithFreshness(catching) { ShellUnderTest(TetherSkin.StudioDark, PhoneShellState(), offlineSession) } }
        rule.onNodeWithTag(ShellTags.FreshnessChip).assert(description("Catching up…"))
        rule.onNodeWithTag(ShellTags.SessionStatusLine).assert(statusWord("Active"))
    }

    // ---- r2 ----------------------------------------------------------------------------------------

    @Test
    fun theDefaultKnowsNothingSoItClaimsNothing() {
        // Item 4: an unprovided freshness never takes the list or a session as live.
        assertFalse(ShellFreshness.None.listLive)
        assertFalse(ShellFreshness.None.sessionLive(offlineSession.id))
        assertEquals(com.tether.app.ui.components.FreshnessCopy.SAVED, ShellFreshness.None.staleLabel(offlineSession.id))
    }

    /**
     * ta-coik.22 r2: the web's header End session is disabled only once the session exited
     * (workspace-header.tsx 90fbb9f :133). Offline it is live; its tap asks (or ends, per the
     * preference) and the client says the link is reconnecting while it is down.
     */
    @Test
    fun offlineTheRedEndSessionKeyIsLiveAsOnTheWeb() {
        val ends = mutableListOf<String>()
        rule.setContent { WithFreshness(offlineFreshness()) { ShellUnderTest(TetherSkin.Studio, PhoneShellState(), offlineSession, onEvent = { ends += it }) } }
        rule.sessionMenuNode(ShellTags.EndSessionKey).assertIsEnabled().performClick()
        rule.waitForIdle()
        assertEquals(listOf("end"), ends.filter { it == "end" })
    }

    /** ta-coik.22 r2: connected, the key is live whatever the session's copy, as on the web. */
    @Test
    fun connectedEndSessionIsLiveOnEveryCopy() {
        val ends = mutableListOf<String>()
        var freshness by androidx.compose.runtime.mutableStateOf(liveShellFreshness(offlineSession.id))
        rule.setContent { WithFreshness(freshness) { ShellUnderTest(TetherSkin.StudioDark, PhoneShellState(), offlineSession, onEvent = { ends += it }) } }
        rule.sessionMenuNode(ShellTags.EndSessionKey).assertIsEnabled()
        val cases = Freshness.entries.filter { it != Freshness.Live }.map { it.name to mapOf(offlineSession.id to SessionSync(it, VERIFIED)) } +
            ("missing entry" to emptyMap())
        var expected = 0
        for ((name, sync) in cases) {
            rule.runOnIdle { freshness = liveShellFreshness(offlineSession.id).copy(syncStates = sync) }
            rule.waitForIdle()
            rule.sessionMenuNode(ShellTags.EndSessionKey).assertIsEnabled().performClick()
            rule.waitForIdle()
            expected++
            assertEquals("$name: the tap acts", expected, ends.count { it == "end" })
        }
    }

    /** As on the web, an exited session's key is disabled. */
    @Test
    fun anExitedSessionsEndSessionKeyIsDisabled() {
        val ends = mutableListOf<String>()
        rule.setContent { WithFreshness(liveShellFreshness(offlineSession.id)) { ShellUnderTest(TetherSkin.Studio, PhoneShellState(), offlineSession.copy(status = "exited"), onEvent = { ends += it }) } }
        rule.sessionMenuNode(ShellTags.EndSessionKey).assertIsNotEnabled().performClick()
        rule.waitForIdle()
        assertTrue("end" !in ends)
    }

    @Test
    fun aClientThatReportsNoFreshnessKeepsTheLiveSetRuleForEndSession() {
        val none = ShellFreshness(listLive = true, liveSessions = setOf(offlineSession.id), reportsFreshness = false)
        assertTrue(none.sessionLive(offlineSession.id))
        assertFalse(none.copy(liveSessions = emptySet()).sessionLive(offlineSession.id))
        assertFalse("never without a live list", none.copy(listLive = false).sessionLive(offlineSession.id))
    }

    @Test
    fun aSavedCopysGaugeAndStatuslineSayWhatTheyReadFrom() {
        val metrics = com.tether.app.ui.statusline.TelemetryMetrics(contextPercent = 45.0)
        val label = offlineFreshness().staleLabel(offlineSession.id)
        assertEquals("Saved copy · updated 12 min ago", label)
        rule.setContent {
            com.tether.app.ui.theme.TetherTheme(choiceFor(TetherSkin.StudioDark)) {
                androidx.compose.foundation.layout.Column {
                    com.tether.app.ui.statusline.ContextGauge(metrics, onClick = {}, stale = label, modifier = androidx.compose.ui.Modifier.testTag("gauge"))
                    com.tether.app.ui.statusline.SessionStatusline(metrics, null, stale = label)
                }
            }
        }
        val gauge = rule.onNodeWithTag("gauge").fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()
        assertTrue(gauge, gauge.endsWith(", Saved copy · updated 12 min ago"))
        rule.onNode(description("Session telemetry, Saved copy · updated 12 min ago")).assertExists()
        assertNull("live: nothing qualifies the readings", liveShellFreshness(offlineSession.id).staleLabel(offlineSession.id))
    }
}
