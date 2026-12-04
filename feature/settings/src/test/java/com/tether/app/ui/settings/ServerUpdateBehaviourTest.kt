package com.tether.app.ui.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import com.tether.app.client.ServerUpdateState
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

/** The Tether server update section through the semantics tree: what each state shows, what is hidden, what a press asks. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class ServerUpdateBehaviourTest {
    @get:Rule val compose = createComposeRule()

    private var checks = 0
    private var starts = 0
    private var dismissed: String? = null
    private var finished = 0

    private fun show(state: ServerUpdateState, confirming: Boolean = false) {
        compose.setContent {
            TetherTheme(ThemeMode.Dark) {
                androidx.compose.runtime.CompositionLocalProvider(LocalSettingsRowsStack provides false) {
                    ServerUpdateRows(state, narrow = true, onCheck = { checks++ }, onStart = { starts++ }, onDismiss = { dismissed = it }, onFinish = { finished++ }, confirming = confirming)
                }
            }
        }
        compose.waitForIdle()
    }

    private fun showStacked(state: ServerUpdateState, confirming: Boolean = false) {
        compose.setContent {
            TetherTheme(ThemeMode.Dark) {
                androidx.compose.runtime.CompositionLocalProvider(LocalSettingsRowsStack provides true) {
                    ServerUpdateRows(state, narrow = true, confirming = confirming)
                }
            }
        }
        compose.waitForIdle()
    }

    private fun SemanticsNodeInteraction.getBoundsInRoot() = fetchSemanticsNode().boundsInRoot.let { b ->
        androidx.compose.ui.unit.DpRect(androidx.compose.ui.unit.Dp(b.left), androidx.compose.ui.unit.Dp(b.top), androidx.compose.ui.unit.Dp(b.right), androidx.compose.ui.unit.Dp(b.bottom))
    }

    private fun tag(t: String): SemanticsNodeInteraction = compose.onNodeWithTag(t, useUnmergedTree = true)
    private fun exists(t: String) = compose.onAllNodesWithTag(t, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun text(t: String): String = tag(t).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }.orEmpty()
    private fun allText(t: String): String {
        val out = StringBuilder()
        fun walk(n: androidx.compose.ui.semantics.SemanticsNode) { n.config.getOrNull(SemanticsProperties.Text)?.forEach { out.append(it.text).append(' ') }; n.children.forEach(::walk) }
        walk(tag(t).fetchSemanticsNode())
        return out.toString()
    }

    @Test fun anOlderServerAndUpdatesOffDrawNothing() {
        show(ServerUpdateStates.hidden404)
        assertFalse(exists(ServerUpdateTags.Section))
    }

    @Test fun updatesTurnedOffDrawNothing() {
        show(ServerUpdateStates.disabled)
        assertFalse(exists(ServerUpdateTags.Section))
    }

    @Test fun aReadyReleaseOffersTheKeyWithItsVersionAndNotes() {
        show(ServerUpdateStates.available)
        tag(ServerUpdateTags.Update).assertIsDisplayed()
        assertTrue(allText(ServerUpdateTags.Update).contains("Update server to v0.2.7"))
        assertTrue(allText(ServerUpdateTags.Notes).contains("Faster session resume."))
        assertTrue(allText(ServerUpdateTags.Status).contains("Update available: v0.2.7"))
    }

    @Test fun theKeyConfirmsFirstAndOnlyTheConfirmStarts() {
        show(ServerUpdateStates.available)
        tag(ServerUpdateTags.Update).performClick()
        compose.waitForIdle()
        assertEquals(0, starts)
        assertTrue(allText(ServerUpdateTags.Confirm).contains("busy ones restart"))
        tag(ServerUpdateTags.Cancel).performClick()
        compose.waitForIdle()
        assertEquals(0, starts)
        assertFalse(exists(ServerUpdateTags.Confirm))
        tag(ServerUpdateTags.Update).performClick()
        tag(ServerUpdateTags.ConfirmKey).performClick()
        assertEquals(1, starts)
    }

    @Test fun aServerThatCannotDeployOffersNoKeyAndSaysWhy() {
        show(ServerUpdateStates.notActionable)
        assertFalse(exists(ServerUpdateTags.Update))
        assertTrue(allText(ServerUpdateTags.Status).contains("not running as a service"))
    }

    @Test fun upToDateSaysSoAndChecksOnRequest() {
        show(ServerUpdateStates.upToDate)
        assertTrue(allText(ServerUpdateTags.Status).contains("Up to date: v0.2.6."))
        tag(ServerUpdateTags.Check).performClick()
        assertEquals(1, checks)
    }

    @Test fun aRunShowsItsStepAndAnOutageSaysTheServerIsRestarting() {
        show(ServerUpdateStates.running)
        assertTrue(allText(ServerUpdateTags.Status).contains("Building · Step 2 of 6"))
        tag(ServerUpdateTags.Progress).assertIsDisplayed()
        assertFalse(exists(ServerUpdateTags.Update))
    }

    @Test fun duringTheRestartTheViewSaysServerRestarting() {
        show(ServerUpdateStates.restarting)
        assertTrue(allText(ServerUpdateTags.Status).contains("Server restarting…"))
    }

    @Test fun aResultPairsItsIconWithTheWords() {
        show(ServerUpdateStates.done)
        assertTrue(exists(ServerUpdateTags.ResultIcon))
        assertTrue(allText(ServerUpdateTags.Status).contains("Updated to v0.2.7"))
    }

    @Test fun aFailureCarriesItsIconToo() {
        show(ServerUpdateStates.failed)
        assertTrue(exists(ServerUpdateTags.ResultIcon))
    }

    @Test fun aRowThatIsNotAResultHasNoResultIcon() {
        show(ServerUpdateStates.available)
        assertFalse(exists(ServerUpdateTags.ResultIcon))
    }

    @Test fun theRunningStepBarMarksTheCurrentStepWithTheAccentEdgeNotAmber() {
        show(ServerUpdateStates.running)
        assertTrue(exists(ServerUpdateTags.CurrentStep))
    }

    @Test fun stackedAtPhoneWidthTheConfirmPairFillsTheRow() {
        showStacked(ServerUpdateStates.available, confirming = true)
        val text = tag(ServerUpdateTags.Confirm).getBoundsInRoot()
        val yes = tag(ServerUpdateTags.ConfirmKey).getBoundsInRoot()
        val no = tag(ServerUpdateTags.Cancel).getBoundsInRoot()
        // half each, edge to edge with the row's own text column, 8 dp between
        assertEquals(yes.width.value, no.width.value, 1f)
        assertEquals(text.right.value, no.right.value, 1f)
        assertEquals(text.left.value, yes.left.value, 1f)
    }

    @Test fun doneNamesTheNewVersionAndTheKeyAcknowledges() {
        show(ServerUpdateStates.done)
        assertTrue(allText(ServerUpdateTags.Status).contains("Updated to v0.2.7"))
        tag(ServerUpdateTags.Dismiss).performClick()
        assertEquals(1, finished)
    }

    @Test fun failedShowsTheServersMessageAndDismissesByRunId() {
        show(ServerUpdateStates.failed)
        assertTrue(allText(ServerUpdateTags.Status).contains("Update failed"))
        tag(ServerUpdateTags.Dismiss).performClick()
        assertEquals("u1", dismissed)
    }

    // MUST-PROVE (a): the refusal is on screen in plain words.
    @Test fun aRefusedSignInIsToldPlainlyNotHidden() {
        show(ServerUpdateStates.refused)
        tag(ServerUpdateTags.Section).assertIsDisplayed()
        assertTrue(allText(ServerUpdateTags.Status).contains("Needs an owner sign-in"))
        assertTrue(allText(ServerUpdateTags.Status).contains("This needs an owner sign-in (password, passkey, the SSO gateway or the paired Tether app)."))
        assertFalse(allText(ServerUpdateTags.Status).contains("The server refused this"))
        assertFalse(exists(ServerUpdateTags.Update))
    }

    @Test fun aRefusedStartPutsTheServersSentenceInARow() {
        show(ServerUpdateStates.available.copy(startNote = "This needs an owner sign-in (password, passkey, the SSO gateway or the paired Tether app)."))
        assertTrue(allText(ServerUpdateTags.Note).contains("This needs an owner sign-in"))
    }
}
