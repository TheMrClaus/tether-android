package com.tether.app.ui.shell

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.model.OverviewAttention
import com.tether.app.protocol.model.OverviewCard
import com.tether.app.protocol.model.OverviewFacets
import com.tether.app.protocol.model.OverviewPending
import com.tether.app.protocol.model.OverviewPendingPanel
import com.tether.app.protocol.model.OverviewWorkspace
import com.tether.app.protocol.model.OverviewWorkspaceFacet
import com.tether.app.protocol.overview.OverviewClientState
import com.tether.app.protocol.overview.OverviewData
import com.tether.app.protocol.overview.OverviewPhase
import com.tether.app.protocol.reduce.ev
import com.tether.app.protocol.reduce.foldTree
import com.tether.app.protocol.reduce.freshTree
import com.tether.app.testsupport.runPrefsWrite
import com.tether.app.ui.MainShell
import com.tether.app.ui.TetherViewModel
import com.tether.app.ui.overview.OverviewTags
import com.tether.app.ui.prefs.UiPrefs
import com.tether.app.ui.theme.LocalReducedMotion
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.VisualStyle
import com.tether.app.ui.theme.mode
import com.tether.app.ui.usage.snapUsage
import java.util.TimeZone
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

private fun exact() = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f))

// The real shell's Overview ages this against the wall clock: a fixed epoch would change the golden every day.
private val request = OverviewPending("s3", "r1", "approval", createdAt = System.currentTimeMillis() - 4 * 60_000, title = "Android session sync", provider = "claude", summary = "Run integration tests?")

private fun feed(): OverviewClientState {
    val ws = OverviewWorkspace("/w", "w")
    return OverviewClientState(
        phase = OverviewPhase.Live, feedId = "f", cursor = 1, awaitingSnapshot = false,
        data = OverviewData(
            page = 0, pageSize = 24, pageCount = 1, totalCards = 3,
            facets = OverviewFacets(workspaces = listOf(OverviewWorkspaceFacet("/w", "w", 3))),
            cards = listOf(
                OverviewCard("s3", title = "Android session sync", provider = "claude", workspace = ws, status = "waiting", attention = OverviewAttention("approval", "Approval needed: Bash"), pending = listOf(request)),
                OverviewCard("s2", title = "Protocol compatibility", provider = "claude", workspace = ws, status = "running"),
                OverviewCard("s1", title = "Docs and site", provider = "claude", workspace = ws, status = "ready"),
            ),
            pending = OverviewPendingPanel(listOf(request), 1, 0),
        ),
    )
}

private fun session(id: String, name: String) =
    AgentSession(id = id, provider = "claude", name = name, cwd = "/w", status = "ready", startedAt = 1, updatedAt = 1, historyId = "h-$id")

private fun conversation() = foldTree(
    freshTree(),
    ev("turn_started", "t1", ts = 1_000L) { put("idempotencyKey", "k-t1") },
    ev("user_message_accepted", "t1", ts = 1_000L) { put("text", "Run the integration tests and tell me what fails.") },
    ev("message_started", "t1", ts = 1_000L) { put("blockId", "t1:m0") },
    ev("message_completed", "t1", ts = 1_000L) { put("blockId", "t1:m0"); put("text", "All 42 tests pass.\n\n- reconnect: ok\n- protocol: ok") },
    ev("turn_end", "t1", ts = 1_000L) { put("outcome", "ok") },
)

/** The real shell over a fake client, classic, with fresh preferences; [ready] is the node that says it is up. */
private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.classicShell(skin: TetherSkin, ready: String, style: (VisualStyle) -> Unit) {
    val client = ShellConsentClient()
    client.show(session("s1", "parser-rewrite"), conversation())
    client.overviewState.value = feed()
    val vm = TetherViewModel(client)
    vm.selectSession("s1")
    val prefs = UiPrefs(ApplicationProvider.getApplicationContext())
    runPrefsWrite { prefs.updatePreferences { com.tether.app.ui.prefs.TetherPreferences.Default } }
    setContent {
        TetherTheme(skin.mode, VisualStyle.Classic) {
            style(LocalTetherTokens.current.style)
            CompositionLocalProvider(LocalReducedMotion provides true) { MainShell(vm, prefs) }
        }
    }
    // The stored preferences arrive off the main thread (ta-7njx): wait for the shell to be really up.
    waitUntil(5_000) { onAllNodesWithTag(ready).fetchSemanticsNodes().isNotEmpty() }
    waitForIdle()
}

/** ta-hcps: an open session with its composer, on a phone, with Liquid Glass off (web v0.2.40 `data-visual-style="classic"`). */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-420dpi")
class ClassicSessionGoldenTest(private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    private val zone = TimeZone.getDefault()

    @Before fun utc() = TimeZone.setDefault(TimeZone.getTimeZone("UTC"))

    @After fun restore() = TimeZone.setDefault(zone)

    @Test fun classicSession() {
        var seen: VisualStyle? = null
        rule.classicShell(skin, ShellTags.LinksKey) { seen = it }
        assertEquals(VisualStyle.Classic, seen)
        rule.onRoot().captureRoboImage("src/test/screenshots/classic-session/${skin.id}-phone.png", roborazziOptions = exact())
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = listOf(TetherSkin.Studio, TetherSkin.StudioDark).map { arrayOf<Any>(it) }
    }
}

/** ta-hcps: the tablet's Overview under the wide bar, beside the rail, with Liquid Glass off (web v0.2.40 `data-visual-style="classic"`). */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h800dp-mdpi")
class ClassicWideOverviewGoldenTest(private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    private val zone = TimeZone.getDefault()

    @Before fun utc() = TimeZone.setDefault(TimeZone.getTimeZone("UTC"))

    @After fun restore() = TimeZone.setDefault(zone)

    @Test fun classicWideOverview() {
        var seen: VisualStyle? = null
        rule.classicShell(skin, ShellTags.nav(TopBarDestination.Overview)) { seen = it }
        rule.onNodeWithTag(ShellTags.nav(TopBarDestination.Overview)).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(OverviewTags.Root).assertExists()
        assertEquals(VisualStyle.Classic, seen)
        rule.onRoot().captureRoboImage("src/test/screenshots/classic-shell-overview/${skin.id}-tablet.png", roborazziOptions = exact())
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = listOf(TetherSkin.Studio, TetherSkin.StudioDark).map { arrayOf<Any>(it) }
    }
}

/** ta-hcps: the usage page and its keys on a phone (studio light). */
@RunWith(org.robolectric.RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-420dpi")
class ClassicUsageGoldenTest {
    @get:Rule val rule = createComposeRule()

    @Test fun classicUsage() {
        var seen: VisualStyle? = null
        rule.snapUsage(
            com.tether.app.ui.usage.UsageShot.Page, TetherSkin.Studio, com.tether.app.ui.statusline.screenshots.ScreenSize.Phone, name = "classic-usage-page",
            style = VisualStyle.Classic, probe = { seen = LocalTetherTokens.current.style },
        )
        assertEquals(VisualStyle.Classic, seen)
    }
}
