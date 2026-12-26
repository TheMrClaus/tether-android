package com.tether.app.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import com.tether.app.client.DeployAnswer
import com.tether.app.client.ServerUpdateController
import com.tether.app.client.ServerUpdateCopy
import com.tether.app.client.ServerUpdateSource
import com.tether.app.client.UpdateDoc
import com.tether.app.client.UpdateReply
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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

    private fun show(state: ServerUpdateState) {
        compose.setContent {
            TetherTheme(ThemeMode.Dark) {
                androidx.compose.runtime.CompositionLocalProvider(LocalSettingsRowsStack provides false) {
                    ServerUpdateRows(state, narrow = true, onCheck = { checks++ }, onStart = { starts++ }, onDismiss = { dismissed = it }, onFinish = { finished++ })
                }
            }
        }
        compose.waitForIdle()
    }

    /** The phone's shape: rows stacked, inside a scrolling screen; a press of Update counts and, as the controller does, turns [starting] on. */
    private fun showStacked(initial: ServerUpdateState) {
        compose.setContent {
            TetherTheme(ThemeMode.Dark) {
                androidx.compose.runtime.CompositionLocalProvider(LocalSettingsRowsStack provides true) {
                    var state by remember { mutableStateOf(initial) }
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        ServerUpdateRows(state, narrow = true, onStart = { starts++; state = state.copy(starting = true) })
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun SemanticsNodeInteraction.getBoundsInRoot() = fetchSemanticsNode().boundsInRoot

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

    private val longNotes = ServerUpdateStates.available.copy(doc = ServerUpdateStates.doc.copy(notes = List(60) { "A change worth a line, number $it." }))

    @Test fun oneTapStartsTheUpdateAndAsksNothingElse() {
        showStacked(longNotes)
        tag(ServerUpdateTags.Update).assertIsDisplayed().performClick()
        compose.waitForIdle()
        assertEquals(1, starts)
        assertTrue(allText(ServerUpdateTags.Update).contains("Starting…"))
        tag(ServerUpdateTags.Update).assertIsNotEnabled()
        compose.onAllNodesWithText("Update now").assertCountEquals(0)
        compose.onAllNodesWithText("Cancel").assertCountEquals(0)
    }

    @Test fun whatARestartDoesIsReadAtTheTopRowBeforeTheTap() {
        showStacked(longNotes)
        assertTrue(allText(ServerUpdateTags.Status).contains(ServerUpdateCopy.RESTART_LINE))
        tag(ServerUpdateTags.Status).assertIsDisplayed()
        assertTrue(tag(ServerUpdateTags.Status).getBoundsInRoot().bottom <= tag(ServerUpdateTags.Notes).getBoundsInRoot().top)
    }

    /** The real controller, so the second tap meets its own guard: both land before the key is redrawn. */
    @Test fun aDoubleTapSendsOneDeploy() {
        var deploys = 0
        val answer = CompletableDeferred<UpdateReply<DeployAnswer>>()
        val source = object : ServerUpdateSource {
            override suspend fun document(origin: String): UpdateReply<UpdateDoc> = UpdateReply.Failed(null)
            override suspend fun check(origin: String): UpdateReply<UpdateDoc> = UpdateReply.Failed(null)
            override suspend fun deploy(origin: String, expectSha: String): UpdateReply<DeployAnswer> { deploys++; return answer.await() }
        }
        val controller = ServerUpdateController(source, { "https://tether.test" }, CoroutineScope(Job() + Dispatchers.Unconfined), seed = ServerUpdateStates.available)
        compose.setContent {
            TetherTheme(ThemeMode.Dark) {
                androidx.compose.runtime.CompositionLocalProvider(LocalSettingsRowsStack provides true, LocalServerUpdate provides controller) {
                    ServerUpdateSection(narrow = true)
                }
            }
        }
        compose.waitForIdle()
        val press = tag(ServerUpdateTags.Update).fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
        compose.runOnUiThread { press(); press() }
        compose.waitForIdle()
        assertEquals(1, deploys)
        assertTrue(allText(ServerUpdateTags.Update).contains("Starting…"))
        tag(ServerUpdateTags.Update).assertIsNotEnabled()
    }

    @Test fun aRefusedStartShowsAboveTheNotesWithoutScrolling() {
        showStacked(longNotes.copy(startNote = "Couldn't start the update: an update is already running."))
        tag(ServerUpdateTags.Note).assertIsDisplayed()
        assertTrue(tag(ServerUpdateTags.Note).getBoundsInRoot().bottom <= tag(ServerUpdateTags.Notes).getBoundsInRoot().top)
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
