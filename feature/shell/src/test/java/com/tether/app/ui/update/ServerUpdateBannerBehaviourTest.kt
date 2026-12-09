package com.tether.app.ui.update

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.tether.app.client.DeployState
import com.tether.app.client.ServerUpdateCopy
import com.tether.app.client.ServerUpdateState
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import com.tether.app.client.UpdateDeploy
import com.tether.app.client.UpdateDoc
import com.tether.app.client.UpdatePending
import com.tether.app.client.UpdateView
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

object ServerUpdateBannerStates {
    val doc = UpdateDoc(
        enabled = true, currentVersion = "v0.2.6", currentSha = "b".repeat(40), latestSha = "a".repeat(40), latestVersion = "v0.2.7", pending = UpdatePending.Yes,
        checkedAt = 1L, installedAhead = false, deployAvailable = true, notes = emptyList(), deploy = null,
    )
    val available = ServerUpdateState(doc = doc, view = UpdateView.Pending(false))
    val running = ServerUpdateState(doc = doc, view = UpdateView.Running(1, 6, "building", 1L, null, null, "v0.2.7", "u1"))
    val restarting = running.copy(view = UpdateView.Running(3, 6, "restarting", 1L, null, null, "v0.2.7", "u1"), outage = true)
    val done = ServerUpdateState(doc = doc.copy(currentVersion = "v0.2.7", pending = UpdatePending.No), view = UpdateView.Done("v0.2.7", 190L, "u1"))
    val failed = ServerUpdateState(doc = doc, view = UpdateView.Failed("Update failed", "The build failed. Nothing changed; still on v0.2.6.", "u1"))
}

/** The app-level banner: shown for a ready release and for a run going, done or failed; hidden for everything else; its key only opens. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class ServerUpdateBannerBehaviourTest {
    @get:Rule val compose = createComposeRule()
    private var opened = 0

    private fun show(state: ServerUpdateState) {
        compose.setContent { TetherTheme(ThemeMode.Dark) { ServerUpdateBanner(state, onOpen = { opened++ }) } }
        compose.waitForIdle()
    }

    private fun shown() = compose.onAllNodesWithTag(ServerUpdateBannerTags.Banner, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun words(): String {
        val out = StringBuilder()
        fun walk(n: androidx.compose.ui.semantics.SemanticsNode) { n.config.getOrNull(SemanticsProperties.Text)?.forEach { out.append(it.text).append(' ') }; n.children.forEach(::walk) }
        walk(compose.onNodeWithTag(ServerUpdateBannerTags.Banner, useUnmergedTree = true).fetchSemanticsNode())
        return out.toString()
    }

    private fun windowShown() = compose.onAllNodesWithTag(com.tether.app.ui.settings.ServerVersionTags.Window, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    @Test fun aReadyReleasesKeyOpensTheVersionWindowNotSettings() {
        var starts = 0
        compose.setContent { TetherTheme(ThemeMode.Dark) { ServerUpdateBanner(ServerUpdateBannerStates.available, onOpen = { opened++ }, onStart = { starts++ }) } }
        compose.waitForIdle()
        assertTrue(words().contains("Server update available: v0.2.7"))
        assertFalse(windowShown())
        compose.onNodeWithTag(ServerUpdateBannerTags.Action, useUnmergedTree = true).performClick()
        compose.waitForIdle()
        assertTrue(windowShown())
        assertEquals(0, opened)
        assertEquals(1, compose.onAllNodesWithTag(com.tether.app.ui.settings.ServerVersionTags.Link, useUnmergedTree = true).fetchSemanticsNodes().size.coerceAtMost(1))
        compose.onNodeWithTag(com.tether.app.ui.settings.ServerVersionTags.Update, useUnmergedTree = true).performClick()
        assertEquals(1, starts)
    }

    @Test fun aRunsKeyStillOpensSettings() {
        show(ServerUpdateBannerStates.running)
        compose.onNodeWithTag(ServerUpdateBannerTags.Action, useUnmergedTree = true).performClick()
        compose.waitForIdle()
        assertEquals(1, opened)
        assertFalse(windowShown())
    }

    @Test fun runningDoneAndFailedShow() {
        show(ServerUpdateBannerStates.running); assertTrue(words().contains("Building · step 2 of 6"))
    }

    @Test fun theRestartSaysServerRestarting() {
        show(ServerUpdateBannerStates.restarting); assertTrue(words().contains("Server restarting…"))
    }

    @Test fun doneNamesTheNewVersion() {
        show(ServerUpdateBannerStates.done); assertTrue(words().contains("Updated to v0.2.7"))
    }

    @Test fun failedShowsTheMessage() {
        show(ServerUpdateBannerStates.failed); assertTrue(words().contains("The build failed"))
    }

    @Test fun theFailedTitleSaysServerNotTheAppsOwnUpdate() {
        show(ServerUpdateBannerStates.failed)
        assertTrue(words().contains("Server update failed"))
        assertEquals("Server update failed, rolled back to v0.2.6", ServerUpdateCopy.bannerFailed("Update failed, rolled back to v0.2.6"))
    }

    private fun dismissShown() = compose.onAllNodesWithTag(ServerUpdateBannerTags.Dismiss, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    @Test fun theAvailableBannerCanBeDismissedWithA44dpLabelledControl() {
        var dismissedCount = 0
        compose.setContent { TetherTheme(ThemeMode.Dark) { ServerUpdateBanner(ServerUpdateBannerStates.available, onOpen = {}, onDismiss = { dismissedCount++ }) } }
        compose.waitForIdle()
        val node = compose.onNodeWithTag(ServerUpdateBannerTags.Dismiss, useUnmergedTree = true)
        val size = node.fetchSemanticsNode().size
        val target = with(compose.density) { 44.dp.roundToPx() }
        assertTrue(size.width >= target && size.height >= target)
        node.assertContentDescriptionEquals("Dismiss server update notice")
        node.performClick()
        assertEquals(1, dismissedCount)
    }

    @Test fun runningDoneAndFailedCannotBeDismissed() {
        for (s in listOf(ServerUpdateBannerStates.running, ServerUpdateBannerStates.restarting, ServerUpdateBannerStates.done, ServerUpdateBannerStates.failed)) {
            assertFalse(ServerUpdateBannerModel.of(s)!!.dismissible)
        }
        show(ServerUpdateBannerStates.running)
        assertFalse(dismissShown())
    }

    @Test fun aDismissedVersionHidesItsBannerOnlyAndANewerOneShowsAgain() {
        val v7 = ServerUpdateBannerStates.available
        assertEquals("v0.2.7", v7.availableKey)
        assertNull(ServerUpdateBannerModel.of(v7, dismissedKey = "v0.2.7"))
        assertNotNull(ServerUpdateBannerModel.of(v7, dismissedKey = "v0.2.6"))
        val v8 = v7.copy(doc = ServerUpdateBannerStates.doc.copy(latestVersion = "v0.2.8", latestSha = "c".repeat(40)))
        assertNotNull(ServerUpdateBannerModel.of(v8, dismissedKey = "v0.2.7"))
        // a run's own banners ignore a dismissed key
        assertNotNull(ServerUpdateBannerModel.of(ServerUpdateBannerStates.running, dismissedKey = "v0.2.7"))
        assertNotNull(ServerUpdateBannerModel.of(ServerUpdateBannerStates.failed, dismissedKey = "v0.2.7"))
    }

    @Test fun nothingShowsForIdleRefusedSignedOutUnsupportedOrANonDeployableServer() {
        val idle = ServerUpdateState(doc = ServerUpdateBannerStates.doc.copy(pending = UpdatePending.No), view = UpdateView.Idle)
        for (s in listOf(
            idle,
            ServerUpdateBannerStates.available.copy(refusal = "x"),
            ServerUpdateBannerStates.available.copy(signedOut = true),
            ServerUpdateBannerStates.available.copy(unsupported = true),
            ServerUpdateBannerStates.available.copy(doc = ServerUpdateBannerStates.doc.copy(deployAvailable = false)),
            ServerUpdateBannerStates.available.copy(doc = ServerUpdateBannerStates.doc.copy(installedAhead = true)),
            ServerUpdateBannerStates.available.copy(view = UpdateView.Pending(true)),
        )) assertFalse(ServerUpdateBannerModel.of(s) != null)
    }
}
