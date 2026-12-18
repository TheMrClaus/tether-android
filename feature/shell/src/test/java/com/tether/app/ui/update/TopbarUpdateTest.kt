package com.tether.app.ui.update

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.tether.app.client.ServerUpdateState
import com.tether.app.client.UpdateDoc
import com.tether.app.client.UpdatePending
import com.tether.app.client.UpdateView
import com.tether.app.ui.shell.LinkReadout
import com.tether.app.ui.shell.ShellTags
import com.tether.app.ui.shell.TopBarDestination
import com.tether.app.ui.shell.TopbarActions
import com.tether.app.ui.shell.TopbarFold
import com.tether.app.ui.shell.TopbarMenu
import com.tether.app.ui.shell.TopbarState
import com.tether.app.ui.shell.TetherTopbar
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The server states the update entry is drawn from. */
object TopbarUpdateFixtures {
    val doc = UpdateDoc(
        enabled = true, currentVersion = "v0.2.35", currentSha = "b".repeat(40), latestSha = "a".repeat(40), latestVersion = "v0.2.36", pending = UpdatePending.Yes,
        checkedAt = 1L, installedAhead = false, deployAvailable = true, notes = emptyList(), deploy = null,
    )
    val availableState = ServerUpdateState(doc = doc, view = UpdateView.Pending(false))
    val runningState = ServerUpdateState(doc = doc, view = UpdateView.Running(1, 6, "building", 1L, null, null, "v0.2.36", "u1"))
    val doneState = ServerUpdateState(doc = doc.copy(currentVersion = "v0.2.36", pending = UpdatePending.No), view = UpdateView.Done("v0.2.36", 15L, "u1"))
    val failedState = ServerUpdateState(doc = doc, view = UpdateView.Failed("Update failed", "The build failed.", "u1"))
    val currentState = ServerUpdateState(doc = doc.copy(pending = UpdatePending.No), view = UpdateView.Idle)
    val available = TopbarUpdate.of(availableState)
    val current = TopbarUpdate.of(currentState)
}

/** D1-08: the update's entry is the Menu (a red dot on its key, the server's version row with a circle); there is no banner. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class TopbarUpdateTest {
    @get:Rule val compose = createComposeRule()

    private var opened = 0

    private fun show(state: ServerUpdateState, menu: Boolean = true) {
        compose.setContent {
            TetherTheme(ThemeMode.Dark) {
                Box(Modifier.fillMaxSize()) {
                    val ui = TopbarState(current = TopBarDestination.Overview, link = LinkReadout.Connected, wide = false, menuOpen = menu)
                    val actions = TopbarActions(onOpenDrawer = {}, onLogout = {}, update = TopbarUpdate.of(state), onOpenUpdate = { opened++ })
                    val fold = androidx.compose.runtime.remember { TopbarFold() }
                    TetherTopbar(actions, ui, onToggleMenu = {}, fold = fold)
                    if (menu) TopbarMenu(actions, ui, onDismiss = {}, fold = fold)
                }
            }
        }
        compose.waitForIdle()
    }

    private fun exists(tag: String) = compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    @Test fun anUpdateWaitingPutsADotOnTheMenuKeyAndTheCircleOnTheVersionRowAndTheRowOpensTheWindow() {
        show(TopbarUpdateFixtures.availableState)
        assertTrue("the dot", exists(ShellTags.UpdateDot))
        assertTrue("the version row", exists(ShellTags.MenuVersion))
        val m = TopbarUpdate.of(TopbarUpdateFixtures.availableState)!!
        assertEquals("v0.2.35", m.version)
        assertEquals("Update available", m.hint)
        assertEquals("Tether v0.2.35. Update available: v0.2.36. Show what's changed", m.label)
        compose.onNodeWithTag(ShellTags.MenuVersion, useUnmergedTree = true).performClick()
        assertEquals(1, opened)
    }

    @Test fun noUpdateKeepsTheVersionRowAndNoDot() {
        show(TopbarUpdateFixtures.currentState)
        assertFalse("no dot", exists(ShellTags.UpdateDot))
        assertTrue("the version row stays", exists(ShellTags.MenuVersion))
        assertEquals("Version details", TopbarUpdate.of(TopbarUpdateFixtures.currentState)!!.hint)
    }

    @Test fun noServerVersionDrawsNoRow() {
        show(ServerUpdateState(), menu = true)
        assertFalse(exists(ShellTags.MenuVersion))
        assertNull(TopbarUpdate.of(ServerUpdateState()))
    }

    @Test fun theToneAndWordsFollowTheRun() {
        assertEquals(TopbarUpdate.Tone.Running, TopbarUpdate.of(TopbarUpdateFixtures.runningState)!!.tone)
        assertEquals("Update running", TopbarUpdate.of(TopbarUpdateFixtures.runningState)!!.hint)
        assertEquals(TopbarUpdate.Tone.Done, TopbarUpdate.of(TopbarUpdateFixtures.doneState)!!.tone)
        assertEquals("Updated, reload to finish", TopbarUpdate.of(TopbarUpdateFixtures.doneState)!!.hint)
        assertEquals("Update failed", TopbarUpdate.of(TopbarUpdateFixtures.failedState)!!.hint)
        assertNotNull(TopbarUpdate.of(TopbarUpdateFixtures.failedState))
    }

    /** F1 (update-badge.tsx:70 `visible = view.kind !== "idle"`): a refused, an ahead and a not-a-service update still draw the dot and the hint. */
    @Test fun everyNonIdleStateKeepsTheDotAndTheUpdateAvailableHint() {
        val doc = TopbarUpdateFixtures.doc
        val states = mapOf(
            "refused" to ServerUpdateState(doc = doc, view = UpdateView.Pending(true)),
            "ahead" to ServerUpdateState(doc = doc.copy(installedAhead = true), view = UpdateView.Pending(false)),
            "no self-update" to ServerUpdateState(doc = doc.copy(deployAvailable = false), view = UpdateView.Pending(false)),
        )
        for ((name, s) in states) {
            val u = TopbarUpdate.of(s)!!
            assertTrue("$name: the dot", u.visible)
            assertEquals("$name: the hint", "Update available", u.hint)
        }
        assertFalse("idle keeps no dot", TopbarUpdate.of(TopbarUpdateFixtures.currentState)!!.visible)
    }
}
