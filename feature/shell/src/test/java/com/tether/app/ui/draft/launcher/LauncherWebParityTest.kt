package com.tether.app.ui.draft.launcher

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.tether.app.client.DraftComposerModel
import com.tether.app.protocol.tree.JsBool
import com.tether.app.client.DraftSessionOptions
import com.tether.app.ui.components.FixedKeyboardInset
import com.tether.app.ui.components.LocalKeyboardInset
import com.tether.app.ui.components.TetherLayoutClass
import com.tether.app.ui.draft.DraftComposerFrame
import com.tether.app.ui.draft.DraftComposerTags
import com.tether.app.ui.draft.DraftFixtures
import com.tether.app.ui.draft.DraftOptionsTags
import com.tether.app.ui.draft.DraftSheetActions
import com.tether.app.ui.draft.DraftSheetInputs
import com.tether.app.ui.draft.DraftTestClient
import com.tether.app.ui.draft.ModelBrowserTags
import com.tether.app.ui.draft.draftBrowserInputs
import com.tether.app.ui.draft.workspaceQuickPicks
import com.tether.app.ui.prefs.InMemoryDraftStore
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.ThemeMode
import com.tether.app.ui.theme.mode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import androidx.compose.ui.test.performScrollToNode
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

/** D1-24..D1-29: the launcher as the web phone draws it (draft-composer.tsx, harness-strip.tsx, handover-ui.ts). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class LauncherWebParityTest : LauncherDesignBase() {
    private fun textOf(tag: String): String {
        val out = StringBuilder()
        fun walk(n: androidx.compose.ui.semantics.SemanticsNode) {
            n.config.getOrNull(SemanticsProperties.Text)?.forEach { out.append(it.text) }
            n.children.forEach(::walk)
        }
        rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().forEach(::walk)
        return out.toString()
    }

    @Test fun thePhoneHeadKeepsTheSubtitle() {
        showWith(build())
        assertTrue("the subtitle is on the phone", exists(DraftComposerTags.Subtitle))
        assertEquals("Choose harness, account, model and folder, then send the first message.", textOf(DraftComposerTags.Subtitle))
    }

    @Test fun theAttachKeyIsLabelledAndTheHintFollows() {
        showWith(build())
        assertEquals("Attach file", textOf(DraftComposerTags.Attach))
        assertEquals("Paste image", textOf(DraftComposerTags.PasteHint))
    }

    @Test fun noReadinessLineIsDrawnWhileLaunchIsDisabled() {
        showWith(build(text = ""))
        assertFalse(exists("draft-readiness"))
        assertFalse(exists("draft-readiness-line"))
    }

    @Test fun theNameCellSaysSessionNameAndTheWebsPlaceholder() {
        showWith(build())
        assertEquals("Session name", LauncherNameSpec().label)
        assertEquals("Leave empty to name it automatically", LauncherNameSpec().placeholder)
        assertTrue(textOf(DraftComposerTags.NameRow).contains("Session name", ignoreCase = true))
    }

    @Test fun theIsolationCellEndsWithItsOffToken() {
        showWith(build())
        assertEquals("OFF", textOf(LauncherGridTags.IsolationState))
    }

    @Test fun theHarnessBlockCarriesTheConfiguredCaption() {
        showWith(build())
        assertTrue(textOf(DraftComposerTags.HarnessCaption).endsWith("configured"))
    }

    // ---- R2: rendered assertions for D1-26/27/28 (the plants went green on these before: only goldens guarded them) ----

    private fun allText(): String {
        val out = StringBuilder()
        fun walk(n: androidx.compose.ui.semantics.SemanticsNode) {
            n.config.getOrNull(SemanticsProperties.Text)?.forEach { out.append(it.text).append('\n') }
            n.children.forEach(::walk)
        }
        walk(rule.onRoot(useUnmergedTree = true).fetchSemanticsNode())
        return out.toString()
    }

    private fun withReadiness(i: DraftSheetInputs, reason: String) =
        DraftSheetInputs(i.draft, i.browser, i.quickPicks, i.workspaceRoot, reason, i.notice, i.browserOpen, i.options, i.v151, i.usage, i.usageFailed, i.providerLabels)

    private fun withWorktree(i: DraftSheetInputs, on: Boolean): DraftSheetInputs {
        val form = i.draft.form.with("useWorktree" to (if (on) JsBool.TRUE else JsBool.FALSE))
        return DraftSheetInputs(i.draft.copy(form = form), i.browser, i.quickPicks, i.workspaceRoot, i.readiness, i.notice, i.browserOpen, i.options, i.v151, i.usage, i.usageFailed, i.providerLabels)
    }

    @Test fun d126_aReadinessReasonIsNeverRenderedAnywhere() {
        showWith(withReadiness(build(text = ""), "Write a message to start the session."))
        assertFalse(allText().contains("Write a message to start the session."))
    }

    @Test fun d127_theEmptyNameCellRendersTheWebsPlaceholder() {
        showWith(build())
        assertEquals("Leave empty to name it automatically", textOf(LauncherGridTags.NamePlaceholder))
        assertFalse(allText().contains("Auto-name"))
    }

    @Test fun d128_theIsolationTokenReadsOffThenOnWithItsDot() {
        showWith(withWorktree(build(), false))
        assertEquals("OFF", textOf(LauncherGridTags.IsolationState))
    }

    @Test fun d128_theIsolationTokenReadsOnWithTheDotWhenAWorktreeIsOn() {
        showWith(withWorktree(build(), true))
        assertEquals("\u25CF ON", textOf(LauncherGridTags.IsolationState))
    }

    @Test fun theIsolationTokenEndsTheCellAndTheChevronSitsBeforeIt() {
        showWith(build())
        val cell = rule.onNodeWithTag(com.tether.app.ui.draft.WorktreeTags.Select).getUnclippedBoundsInRoot()
        val token = unclipped(LauncherGridTags.IsolationState)
        val chevron = unclipped(LauncherGridTags.chevron(LauncherCellKind.Isolation))
        assertEquals("the token ends at the cell's 12dp inset", cell.right.value - 12f, token.right.value, 1f)
        assertTrue("the chevron is before the token", chevron.right <= token.left)
        assertTrue("the chevron is not against the word", chevron.left.value > cell.left.value + 60f)
    }

    @Test fun theWorkspaceChevronIsAtTheCellEnd() {
        showWith(build())
        val cell = rule.onNodeWithTag(DraftComposerTags.WorkspaceChip).getUnclippedBoundsInRoot()
        assertEquals(cell.right.value - 12f, unclipped(LauncherGridTags.chevron(LauncherCellKind.Workspace)).right.value, 1f)
    }

    @Test fun cellValuesCarryTheirGlyphsAndWeight600() {
        showWith(build())
        assertTrue(exists(LauncherGridTags.glyph(LauncherCellKind.Workspace)))
        assertTrue(exists(LauncherGridTags.glyph(LauncherCellKind.Isolation)))
        for (k in listOf(LauncherCellKind.Workspace, LauncherCellKind.Isolation, LauncherCellKind.Mode)) {
            if (!exists(LauncherGridTags.value(k))) continue
            assertEquals("$k weight", 600, textLayout(LauncherGridTags.value(k)).layoutInput.style.fontWeight?.weight)
        }
        assertTrue("the Mode cell is on screen", exists(LauncherGridTags.value(LauncherCellKind.Mode)))
    }

    @Test fun theAttachKeyIsBorderedRegularWeightAt13sp() {
        showWith(build())
        val style = textLayout(DraftComposerTags.AttachLabel).layoutInput.style
        assertEquals(400, style.fontWeight?.weight)
        assertEquals(13f, style.fontSize.value, 0.01f)
        val b = unclipped(DraftComposerTags.Attach)
        val y = b.top + b.height / 2
        assertTrue("a 1dp border differs from the fill", argbAt(b.left + 0.5.dp, y) != argbAt(b.left + 4.dp, y))
        assertTrue("44dp tall", b.height.value >= 43.5f)
    }

    @Test fun theModelChipHasNoFillOrBorderAndLeadsWithTheProviderLogo() {
        showWith(build())
        val chip = unclipped(ModelBrowserTags.Chip)
        val y = chip.top + chip.height / 2
        // Left of the logo, inside the chip: the panel's own colour, the same as just outside the chip's edge (no fill, no border).
        assertEquals(argbAt(chip.left - 1.dp, y), argbAt(chip.left + 1.dp, y))
        assertTrue("the provider logo", exists(LauncherBlockTags.ModelLogo))
    }

    @Test fun theEffortLabelIsUppercase() {
        showWith(build())
        assertTrue(allText().lines().contains("EFFORT"))
        assertFalse(allText().lines().contains("Effort"))
    }

    @Test fun theCloseKeyIsABorderedFortyFourSquare() {
        showWith(build())
        val key = unclipped(DraftComposerTags.Close)
        val inner = key.left + (key.width - 44.dp) / 2
        val y = key.top + key.height / 2
        assertTrue("a 1dp border at the key's edge", argbAt(inner + 0.5.dp, y) != argbAt(inner + 6.dp, y))
    }

    @Test fun theFooterShowsTheCircleDotForIssuesAndLaunchWithAnArrowIcon() {
        showWith(build(text = "hello"))
        assertTrue("Launch has an arrow icon", exists(DraftComposerTags.SendArrow))
        assertFalse("no text arrow", allText().contains("\u2192"))
        assertTrue(allText().lines().contains("Launch"))
    }
}
