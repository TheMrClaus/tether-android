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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.getBoundsInRoot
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

    private fun bounds(t: String) = compose.onNodeWithTag(t, useUnmergedTree = true).getBoundsInRoot()

    @Test fun theCardHangsUnderTheBarWithTheWebsInsets() {
        show(ServerUpdateStates.available)
        // update-badge.module.css:550-558: top 3.375rem + 0.5rem = 62dp, 10dp from each side.
        val w = bounds(ServerVersionTags.Window)
        assertEquals(62f, w.top.value, 1f)
        assertEquals(10f, w.left.value, 1f)
        assertEquals(412f - 10f, w.right.value, 1f)
    }

    @Test fun theVersionsLineSitsRightUnderTheTitleInTheHead() {
        show(ServerUpdateStates.available)
        val title = bounds(ServerVersionTags.Title)
        val versions = bounds(ServerVersionTags.Versions)
        assertTrue("under the title", versions.top >= title.bottom - 1.dp)
        assertTrue("within 8dp of it", versions.top - title.bottom < 8.dp)
        assertTrue("the notes follow the head", compose.onAllNodesWithTag(ServerVersionTags.Group, useUnmergedTree = true).onFirst().getBoundsInRoot().top > versions.bottom)
        assertEquals("the head's 20dp inset", 30f, versions.left.value, 1f)
    }

    @Test fun theUpdateKeyReadsUpdateToAndIsAtLeast144dpWide() {
        show(ServerUpdateStates.available)
        assertEquals("Update to v0.2.7", text(ServerVersionTags.Update))
        assertTrue(bounds(ServerVersionTags.Update).width >= 144.dp - 1.dp)
    }

    @Test fun theResultLineAndLinkShareTheTitlesColumnAndTheFootKeysAreWide() {
        show(ServerUpdateStates.done)
        val title = bounds(ServerVersionTags.Title)
        assertEquals(title.left.value, bounds(ServerVersionTags.Detail).left.value, 0.5f)
        assertEquals(title.left.value, bounds(ServerVersionTags.Link).left.value, 0.5f)
        assertTrue("Done is 144dp", bounds(ServerVersionTags.Update).width >= 144.dp - 1.dp)
    }

    @Test fun aFailedFootKeyIs120dpWideAndTheLineKeepsTheWebsThreeLineClamp() {
        show(ServerUpdateStates.failed)
        assertTrue(bounds(ServerVersionTags.Close).width >= 120.dp - 1.dp)
        assertEquals(3, RESULT_LINE_MAX)
        assertEquals(bounds(ServerVersionTags.Title).left.value, bounds(ServerVersionTags.Detail).left.value, 0.5f)
    }

    @Test fun theGithubLinkDrawsNoExternalLinkGlyph() {
        show(ServerUpdateStates.available)
        // The row is exactly its text: an icon after the text would widen it.
        val row = compose.onAllNodesWithTag(ServerVersionTags.Link, useUnmergedTree = true).onFirst()
        val text = row.onChildren().onFirst()
        assertEquals(text.getBoundsInRoot().width.value, row.getBoundsInRoot().width.value, 0.5f)
        assertEquals("no glyph beside the words", 1, row.onChildren().fetchSemanticsNodes().size)
    }

    @Test fun everyOpeningChecksTheServerOnce() {
        var checks = 0
        compose.mainClock.autoAdvance = false
        compose.setContent {
            TetherTheme(ThemeMode.Dark) { ServerVersionWindow(ServerUpdateStates.available, onStart = {}, onDismiss = {}, onCheck = { checks++ }) }
        }
        compose.mainClock.advanceTimeBy(100)
        assertEquals(1, checks)
    }

    /** F1: the window shows a run or a result whatever the banner rule says (refused read, signed out, no self-update). */
    @Test fun aRunShowsEvenWhenTheBannerRuleWouldHideIt() {
        val s = ServerUpdateStates.running.copy(doc = ServerUpdateStates.running.doc!!.copy(deployAvailable = false))
        assertTrue(ServerVersionModel.of(s) is ServerVersionModel.Running)
        val pendingRefused = ServerUpdateStates.available.copy(view = UpdateView.Pending(true))
        assertTrue(ServerVersionModel.of(pendingRefused) is ServerVersionModel.Update)
    }
}
