package com.tether.app.ui.draft.launcher

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.tether.app.client.DraftComposerModel
import com.tether.app.ui.components.LocalReducedMotion
import com.tether.app.ui.components.TetherLayoutClass
import com.tether.app.ui.draft.DraftComposerFrame
import com.tether.app.ui.draft.DraftComposerTags
import com.tether.app.ui.draft.DraftFixtures
import com.tether.app.ui.draft.DraftSheetActions
import com.tether.app.ui.draft.DraftSheetInputs
import com.tether.app.ui.draft.DraftTestClient
import com.tether.app.ui.draft.HandoverComposerSeed
import com.tether.app.ui.draft.HandoverComposerShot
import com.tether.app.ui.draft.WorktreeTags
import com.tether.app.ui.draft.draftBrowserInputs
import com.tether.app.ui.draft.workspaceQuickPicks
import com.tether.app.ui.prefs.InMemoryDraftStore
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.choiceFor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * W10d-A T-F (D4, handover baseline per S7): in handover mode the launcher shows no isolation cell and no prompt, the harness
 * strip and the account cards still pick across providers, and while a request is pending the chips take no input.
 * T-I (Q8): while the catalog is pending the strip is a 44dp placeholder as tall as the loaded strip.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class LauncherHandoverAndStripTest {
    @get:Rule val rule = createComposeRule()
    private val job = Job()
    private var seed: HandoverComposerSeed? = null

    @After fun stop() {
        seed?.close()
        job.cancel()
    }

    private fun showHandover(shot: HandoverComposerShot, actions: DraftSheetActions) {
        val s = HandoverComposerSeed(shot).also { seed = it }
        rule.setContent {
            TetherTheme(choiceFor(TetherSkin.Studio)) {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    DraftComposerFrame(s.inputs(), actions, layout = TetherLayoutClass.Phone)
                }
            }
        }
        rule.waitForIdle()
    }

    private fun count(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().size

    @Test
    fun handoverShowsNoIsolationCellAndNoPrompt() {
        showHandover(HandoverComposerShot.Default, DraftSheetActions())
        assertEquals("no isolation select in handover mode", 0, count(WorktreeTags.Select))
        assertEquals("no worktree details", 0, count(WorktreeTags.Details))
        assertEquals("no prompt", 0, count(DraftComposerTags.Input))
        assertEquals("no in-box Send", 0, count(DraftComposerTags.Send))
        assertEquals("the folder note stands in", 1, count(DraftComposerTags.IsolationNote))
        assertEquals("the one CTA", 1, count(DraftComposerTags.HandoverCta))
    }

    @Test
    fun theStripAndTheCardsPickAcrossProviders() {
        val picked = mutableListOf<String>()
        showHandover(HandoverComposerShot.Default, DraftSheetActions(onSelectAccount = { picked += it }))
        // Every harness the server offers is selectable, whichever one the source was.
        for (provider in listOf("codex", "opencode", "pi", "claude")) {
            picked.clear()
            rule.onNodeWithTag(harnessTileTag(provider), useUnmergedTree = true).performClick()
            rule.waitForIdle()
            assertEquals("the $provider tile picks one account key: $picked", 1, picked.size)
            val provider0 = DraftFixtures.catalog.first { it.key == picked.single() }.provider
            assertEquals("the key belongs to the $provider harness", provider, provider0)
        }
        // The claude harness (the source) shows its cards; a card picks its own account.
        picked.clear()
        rule.onNodeWithTag(AccountCardsTags.card("personal"), useUnmergedTree = true).performClick()
        rule.waitForIdle()
        assertEquals(listOf("personal"), picked)
    }

    @Test
    fun whileHandingOverTheChipsTakeNoInput() {
        val picked = mutableListOf<String>()
        showHandover(HandoverComposerShot.Pending, DraftSheetActions(onSelectAccount = { picked += it }))
        rule.onNodeWithTag(harnessTileTag("codex"), useUnmergedTree = true).performClick()
        rule.onNodeWithTag(AccountCardsTags.card("personal"), useUnmergedTree = true).performClick()
        rule.waitForIdle()
        assertTrue("a pending handover takes no pick: $picked", picked.isEmpty())
    }

    // ---- T-I: the strip placeholder ----

    private fun inputsFor(pending: Boolean): DraftSheetInputs {
        val model = DraftComposerModel(DraftTestClient(failOnSend = true), InMemoryDraftStore(), CoroutineScope(Dispatchers.Unconfined + job), currentWorkspace = { null })
        model.onOrigin(DraftFixtures.ORIGIN)
        model.refresh()
        val state = model.state.value
        return DraftSheetInputs(
            state,
            draftBrowserInputs(state, if (pending) null else DraftFixtures.catalog, DraftFixtures.providers, com.tether.app.ui.chat.IcuJsCollator.forLocale(java.util.Locale.US), 0L),
            workspaceQuickPicks(emptyList(), "", DraftFixtures.ROOT, DraftFixtures.ROOT),
            DraftFixtures.ROOT,
            model.readiness(),
        )
    }

    private fun height(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).getBoundsInRoot().let { it.bottom - it.top }.value

    @Test
    fun aPendingCatalogDrawsA44dpPlaceholderAsTallAsTheLoadedStrip() {
        val pendingInputs = inputsFor(pending = true)
        val loadedInputs = inputsFor(pending = false)
        val loaded = androidx.compose.runtime.mutableStateOf(false)
        rule.setContent {
            TetherTheme { DraftComposerFrame(if (loaded.value) loadedInputs else pendingInputs, DraftSheetActions(), layout = TetherLayoutClass.Phone) }
        }
        rule.waitForIdle()
        assertEquals("the placeholder is drawn while the catalog is pending", 1, count(LauncherBlockTags.StripPlaceholder))
        assertEquals("no tiles yet", 0, count(HARNESS_STRIP_TAG))
        val pendingH = height(LauncherBlockTags.StripPlaceholder)
        rule.runOnUiThread { loaded.value = true }
        rule.waitForIdle()
        assertEquals("the loaded strip replaces it", 0, count(LauncherBlockTags.StripPlaceholder))
        val loadedH = height(HARNESS_STRIP_TAG)
        assertTrue("the placeholder holds at least the 44dp touch row: $pendingH", pendingH >= 44f)
        assertEquals("placeholder == loaded strip height", loadedH, pendingH, 0.5f)
    }
}
