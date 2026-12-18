package com.tether.app.ui.settings

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.tether.app.client.ServerUpdateCopy
import com.tether.app.client.ServerUpdateState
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

/** D1-09 / D1-10: the update window's states and copy (update-badge.tsx UpdateWindow, lib/update-view.ts). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class ServerVersionWindowStatesTest {
    @get:Rule val compose = createComposeRule()

    private var finished = 0
    private var dismissedRuns = mutableListOf<String>()
    private var closed = 0
    private val uri = object : UriHandler { override fun openUri(uri: String) {} }

    private fun show(state: ServerUpdateState, now: Long = 120_000L) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            TetherTheme(ThemeMode.Dark) {
                CompositionLocalProvider(LocalUriHandler provides uri) {
                    ServerVersionWindow(state, onStart = {}, onDismiss = { closed++ }, onFinish = { finished++ }, onDismissRun = { dismissedRuns += it }, now = { now })
                }
            }
        }
        compose.mainClock.advanceTimeBy(100)
    }

    private fun exists(t: String) = compose.onAllNodesWithTag(t, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun text(t: String): String {
        val out = StringBuilder()
        fun walk(n: SemanticsNode) { n.config.getOrNull(SemanticsProperties.Text)?.forEach { out.append(it.text) }; n.children.forEach(::walk) }
        compose.onAllNodesWithTag(t, useUnmergedTree = true).fetchSemanticsNodes().forEach(::walk)
        return out.toString()
    }

    @Test fun runningShowsTheSixSegmentStepperThePhaseTheElapsedTimeAndTheKeepGoingLine() {
        show(ServerUpdateStates.running)
        assertTrue(exists(ServerVersionTags.Steps))
        assertEquals("Building  Step 2 of 6", text(ServerVersionTags.Phase))
        // started at 1 s, now 120 s: 1:59.
        assertEquals("1:59", text(ServerVersionTags.Elapsed))
        assertEquals("Building v0.2.7 next to the running version.", text(ServerVersionTags.Detail))
        assertEquals("You can close this; the update keeps going.", text(ServerVersionTags.Meta))
        assertTrue(text(ServerVersionTags.Versions).contains("v0.2.7"))
        assertTrue("the GitHub link", exists(ServerVersionTags.Link))
        assertFalse("no Update key while running", exists(ServerVersionTags.Update))
    }

    @Test fun anAvailableUpdateSaysCheckedAndTheRestartLine() {
        show(ServerUpdateStates.available, now = 1L + 5 * 60_000L)
        assertEquals("Checked 5 min ago", text(ServerVersionTags.Meta))
        assertEquals(ServerUpdateCopy.RESTART_LINE, text(ServerVersionTags.Restart))
        assertEquals("Checked just now", ServerUpdateCopy.checked(1L, 1L))
        assertEquals("Checked 2 h ago", ServerUpdateCopy.checked(0L, 2 * 3_600_000L + 5))
    }

    @Test fun doneShowsTheCheckTheTimeTakenAndDoneAcknowledgesIt() {
        show(ServerUpdateStates.done)
        val m = ServerVersionModel.of(ServerUpdateStates.done) as ServerVersionModel.Done
        assertEquals("Updated to v0.2.7", m.title)
        assertEquals("Took 3:10. The server is now on v0.2.7.", m.line)
        compose.onNodeWithTag(ServerVersionTags.Update, useUnmergedTree = true).performClick()
        assertEquals(1, finished)
        assertEquals(1, closed)
    }

    @Test fun failedShowsTheReasonAndClosingDismissesTheRun() {
        show(ServerUpdateStates.failed)
        assertEquals("The build failed. Nothing changed; still on v0.2.6.", text(ServerVersionTags.Detail))
        compose.onNodeWithTag(ServerVersionTags.Close, useUnmergedTree = true).performClick()
        assertEquals(listOf("u1"), dismissedRuns)
        assertEquals(1, closed)
    }

    @Test fun theCloseXClosesEveryState() {
        show(ServerUpdateStates.running)
        compose.onNodeWithTag(ServerVersionTags.CloseX, useUnmergedTree = true).performClick()
        assertEquals(1, closed)
        assertTrue(ServerUpdateStates.running.view is UpdateView.Running)
    }
}
