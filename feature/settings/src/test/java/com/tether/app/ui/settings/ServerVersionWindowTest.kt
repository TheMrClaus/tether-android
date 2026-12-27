package com.tether.app.ui.settings

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.tether.app.client.ServerUpdateCopy
import com.tether.app.client.ServerUpdateState
import com.tether.app.client.UpdatePending
import com.tether.app.client.UpdateView
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The server version window: what it shows with an update, without one, for an older server; the Settings row opens it. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class ServerVersionWindowTest {
    @get:Rule val compose = createComposeRule()

    private val opened = mutableListOf<String>()
    private var starts = 0
    private val uri = object : UriHandler { override fun openUri(uri: String) { opened += uri } }

    private fun rows(state: ServerUpdateState) {
        compose.setContent {
            TetherTheme(ThemeMode.Dark) {
                CompositionLocalProvider(LocalSettingsRowsStack provides false, LocalUriHandler provides uri) {
                    ServerUpdateRows(state, narrow = true, onStart = { starts++ })
                }
            }
        }
        compose.waitForIdle()
    }

    private fun exists(t: String) = compose.onAllNodesWithTag(t, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun allText(t: String): String {
        val out = StringBuilder()
        fun walk(n: SemanticsNode) { n.config.getOrNull(SemanticsProperties.Text)?.forEach { out.append(it.text).append(' ') }; n.children.forEach(::walk) }
        compose.onAllNodesWithTag(t, useUnmergedTree = true).fetchSemanticsNodes().forEach(::walk)
        return out.toString()
    }

    // ── the model ──

    @Test fun anUpdateShowsTheNotesBothVersionsAndTheGitHubLinks() {
        val m = ServerVersionModel.of(ServerUpdateStates.available) as ServerVersionModel.Update
        assertEquals("What's changed", m.title)
        assertEquals("v0.2.6", m.from)
        assertEquals("v0.2.7", m.to)
        assertEquals(listOf("What's new", "Bug fixes"), m.groups.map { it.title })
        assertEquals(listOf(listOf("Faster session resume."), listOf("Fewer restarts after an update.")), m.groups.map { it.notes })
        assertEquals(emptyList<String>(), m.notes)
        assertEquals(
            listOf(
                GithubLink("https://github.com/TheMrClaus/tether/releases/tag/v0.2.7", "v0.2.7 on GitHub"),
                GithubLink("https://github.com/TheMrClaus/tether/releases/tag/v0.2.6", "v0.2.6 on GitHub"),
            ),
            m.links,
        )
        assertNull(m.notice)
        assertEquals("Update to v0.2.7", m.updateLabel)
    }

    @Test fun anOlderServerWithoutVersionsShowsTheFlatNotes() {
        val old = ServerUpdateStates.available.copy(doc = ServerUpdateStates.doc.copy(versions = emptyList()))
        val m = ServerVersionModel.of(old) as ServerVersionModel.Update
        assertEquals(emptyList<Any>(), m.groups)
        assertEquals(listOf("Faster session resume.", "Fewer restarts after an update."), m.notes)
    }

    @Test fun theUpdateWindowTitlesItsNoteGroupsWhatsNewAndBugFixes() {
        rows(ServerUpdateStates.available)
        compose.onNodeWithTag(ServerVersionTags.Open, useUnmergedTree = true).performClick()
        compose.waitForIdle()
        val heads = compose.onAllNodes(isHeading(), useUnmergedTree = true).fetchSemanticsNodes()
            .flatMap { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } }
        assertEquals(listOf("What's new", "Bug fixes"), heads.filter { it == "What's new" || it == "Bug fixes" })
        assertEquals(2, compose.onAllNodesWithTag(ServerVersionTags.Group, useUnmergedTree = true).fetchSemanticsNodes().size)
        assertTrue(allText(ServerVersionTags.Group).contains("Fewer restarts after an update."))
    }

    /** AI-A1b: the stale note is known by its flag; the words here are not the client's own. */
    @Test fun aStaleStartIsSaidInTheHeadAndNotAsARefusal() {
        val note = "Saiu uma versão mais nova; esta é a última."
        rows(ServerUpdateStates.available.copy(startNote = note, startStale = true))
        compose.onNodeWithTag(ServerVersionTags.Open, useUnmergedTree = true).performClick()
        compose.waitForIdle()
        fun drawn(text: String) = compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().size
        assertEquals(1, drawn("A newer version came out; this is the latest."))
        // The Settings row behind the window keeps its own line; the window adds none.
        assertEquals(1, drawn(note))
    }

    @Test fun anUpdateThatCannotBeInstalledSaysWhyAndOffersNoKey() {
        val ahead = ServerUpdateStates.available.copy(doc = ServerUpdateStates.doc.copy(installedAhead = true, currentVersion = "v0.2.0+bc5dc2f"))
        val m = ServerVersionModel.of(ahead) as ServerVersionModel.Update
        assertEquals(ServerUpdateCopy.AHEAD, m.notice)
        assertEquals("https://github.com/TheMrClaus/tether/commit/bc5dc2f", m.links.last().href)
    }

    @Test fun noUpdateShowsTheRunningVersionsOwnNotesAndItsGitHubPage() {
        val m = ServerVersionModel.of(ServerUpdateStates.currentWithNotes) as ServerVersionModel.About
        assertEquals("You're on v0.2.7", m.title)
        assertEquals(listOf("What's new", "Bug fixes"), m.groups.map { it.title })
        assertNull(m.empty)
        assertEquals(listOf(GithubLink("https://github.com/TheMrClaus/tether/releases/tag/v0.2.7", "v0.2.7 on GitHub")), m.links)
    }

    @Test fun anOlderServerWithoutCurrentNotesShowsTheVersionAndTheLinkOnly() {
        val m = ServerVersionModel.of(ServerUpdateStates.upToDate) as ServerVersionModel.About
        assertEquals("You're on v0.2.6", m.title)
        assertTrue(m.groups.isEmpty())
        assertNull(m.empty)
        assertEquals(1, m.links.size)
    }

    @Test fun aServerThatKnowsNoNotesSaysSo() {
        val none = ServerUpdateStates.upToDate.copy(doc = ServerUpdateStates.upToDate.doc!!.copy(currentNotes = emptyList()))
        assertEquals(ServerVersionModel.NO_NOTES, (ServerVersionModel.of(none) as ServerVersionModel.About).empty)
        val failed = none.copy(doc = none.doc!!.copy(pending = UpdatePending.Unknown))
        assertEquals(ServerVersionModel.CHECK_FAILED, (ServerVersionModel.of(failed) as ServerVersionModel.About).empty)
    }

    @Test fun aDevelopmentBuildLinksItsCommit() {
        val dev = ServerUpdateStates.upToDate.copy(doc = ServerUpdateStates.upToDate.doc!!.copy(currentVersion = "v0.2.0+ead7fca"))
        val m = ServerVersionModel.of(dev) as ServerVersionModel.About
        assertEquals(ServerVersionModel.DEV_BUILD, m.empty)
        assertEquals(GithubLink("https://github.com/TheMrClaus/tether/commit/ead7fca", "This build's commit on GitHub"), m.links.single())
    }

    // ── the Settings row opens it ──

    @Test fun theSettingsRowsVersionOpensTheWindowWithNotes() {
        rows(ServerUpdateStates.currentWithNotes)
        assertFalse(exists(ServerVersionTags.Window))
        assertTrue(allText(ServerVersionTags.Open).contains("v0.2.7"))
        compose.onNodeWithTag(ServerVersionTags.Open, useUnmergedTree = true).performClick()
        compose.waitForIdle()
        assertTrue(exists(ServerVersionTags.Window))
        assertTrue(allText(ServerVersionTags.Group).contains("Fixed a blank Usage page."))
        assertFalse(exists(ServerVersionTags.Update))
        compose.onNodeWithTag(ServerVersionTags.Link, useUnmergedTree = true).performClick()
        assertEquals(listOf("https://github.com/TheMrClaus/tether/releases/tag/v0.2.7"), opened)
        compose.onNodeWithTag(ServerVersionTags.Close, useUnmergedTree = true).performClick()
        compose.waitForIdle()
        assertFalse(exists(ServerVersionTags.Window))
    }

    @Test fun withAnUpdateTheRowOpensTheWindowAndItsKeyStartsTheUpdate() {
        rows(ServerUpdateStates.available)
        compose.onNodeWithTag(ServerVersionTags.Open, useUnmergedTree = true).performClick()
        compose.waitForIdle()
        assertTrue(allText(ServerVersionTags.Group).contains("Faster session resume."))
        assertEquals(2, compose.onAllNodesWithTag(ServerVersionTags.Link, useUnmergedTree = true).fetchSemanticsNodes().size)
        compose.onNodeWithTag(ServerVersionTags.Update, useUnmergedTree = true).performClick()
        assertEquals(1, starts)
    }

    @Test fun anOlderServersWindowHasNoNotesAndNoEmptyLine() {
        rows(ServerUpdateStates.upToDate)
        compose.onNodeWithTag(ServerVersionTags.Open, useUnmergedTree = true).performClick()
        compose.waitForIdle()
        assertTrue(exists(ServerVersionTags.Window))
        assertFalse(exists(ServerVersionTags.Group))
        assertFalse(exists(ServerVersionTags.Empty))
        assertTrue(exists(ServerVersionTags.Link))
    }

    @Test fun theWindowStaysOpenAndShowsTheProgressOnceTheRunIsGoing() {
        compose.mainClock.autoAdvance = false
        var state by androidx.compose.runtime.mutableStateOf(ServerUpdateStates.available)
        compose.setContent {
            TetherTheme(ThemeMode.Dark) {
                CompositionLocalProvider(LocalUriHandler provides uri) {
                    var open by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(true) }
                    if (open) ServerVersionWindow(state, onStart = {}, onDismiss = { open = false })
                }
            }
        }
        compose.mainClock.advanceTimeBy(100)
        assertTrue(exists(ServerVersionTags.Window))
        assertTrue(exists(ServerVersionTags.Update))
        state = ServerUpdateStates.running
        compose.mainClock.advanceTimeBy(100)
        // D1-09: one window carries every state (update-badge.tsx:77,442): the stepper replaces the notes, the window stays.
        assertTrue(exists(ServerVersionTags.Window))
        assertTrue(exists(ServerVersionTags.Steps))
        assertFalse(exists(ServerVersionTags.Update))
    }
}
