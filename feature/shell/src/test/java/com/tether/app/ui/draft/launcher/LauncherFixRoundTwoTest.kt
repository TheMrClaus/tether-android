package com.tether.app.ui.draft.launcher

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import com.tether.app.client.DraftSetupConfirmation
import com.tether.app.client.WorktreeField
import com.tether.app.client.WorktreeSourceInfo
import com.tether.app.protocol.tree.JsBool
import com.tether.app.protocol.tree.JsStr
import com.tether.app.ui.components.FixedKeyboardInset
import com.tether.app.ui.components.LocalKeyboardInset
import com.tether.app.ui.draft.DraftComposerFrame
import com.tether.app.ui.draft.DraftComposerTags
import com.tether.app.ui.draft.DraftFixtures
import com.tether.app.ui.draft.DraftOptionsTags
import com.tether.app.ui.draft.DraftSheetActions
import com.tether.app.ui.draft.DraftSheetInputs
import com.tether.app.ui.draft.SETUP_CONFIRM_READINESS
import com.tether.app.ui.draft.WorktreeTags
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.mode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Fix round 1, builder 11: the setup-confirm readiness line, the busy Launch's spinner, the worktree field's ring pixels. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class LauncherReadinessAndBusyTest : PinnedStatusBase() {
    private var current by mutableStateOf<DraftSheetInputs?>(null)

    private fun host(i: DraftSheetInputs) {
        current = i
        rule.setContent {
            TetherTheme(TetherSkin.Studio.mode) {
                CompositionLocalProvider(LocalKeyboardInset provides FixedKeyboardInset(0.dp)) {
                    Box(Modifier.fillMaxSize()) { DraftComposerFrame(current!!, DraftSheetActions(), layout = com.tether.app.ui.components.TetherLayoutClass.Phone, sheet = true) }
                }
            }
        }
        rule.waitForIdle()
    }

    @Test fun aPendingSetupConfirmationSaysWhyLaunchIsDisabledAndTheLineGoesWhenConfirmed() {
        val i = build(text = "go")
        host(i)
        assertFalse("no reason while Launch is ready", exists(DraftComposerTags.Readiness))
        rule.runOnIdle { current = with(i, i.draft.copy(setupConfirmation = DraftSetupConfirmation(approval, prNumber = 42, branch = null))) }
        rule.waitForIdle()
        assertTrue("the readiness line is shown", exists(DraftComposerTags.Readiness))
        tagged(DraftComposerTags.Readiness).assertTextEquals(SETUP_CONFIRM_READINESS)
        assertEquals("Review the project's setup above to launch", SETUP_CONFIRM_READINESS)
        tagged(DraftComposerTags.Send).assertIsNotEnabled()
        rule.runOnIdle { current = i }
        rule.waitForIdle()
        assertFalse("the line is gone once confirmed", exists(DraftComposerTags.Readiness))
    }

    @Test fun theBusyLaunchCarriesTheSpinnerAndTheIdleOneDoesNot() {
        val i = build(text = "go")
        host(i)
        assertFalse("idle: no spinner", exists(DraftComposerTags.SendBusy))
        rule.runOnIdle { current = with(i, i.draft.copy(creating = true)) }
        rule.waitForIdle()
        assertTrue("creating: spinner", exists(DraftComposerTags.SendBusy))
        val icon = unclipped(DraftComposerTags.SendBusy)
        assertEquals("16dp", 16f, (icon.right - icon.left).value, 0.5f)
        rule.runOnIdle { current = with(i, i.draft.copy(setupChecking = true)) }
        rule.waitForIdle()
        assertTrue("checking: spinner", exists(DraftComposerTags.SendBusy))
        rule.runOnIdle { current = i }
        rule.waitForIdle()
        assertFalse("idle again: gone", exists(DraftComposerTags.SendBusy))
    }

    /** DD-F3 / verifier C: the focused worktree field draws the launcher ring (accent) 2-4dp outside its own box. */
    @Test fun theFocusedWorktreeFieldDrawsTheLauncherRing() {
        val i = build()
        val form = i.draft.form.with("useWorktree" to JsBool.TRUE, "worktreeMode" to JsStr("branch-off"))
        val repo = WorktreeSourceInfo(cwd = "/srv/ws", isRepo = true, defaultBaseRef = "origin/main", branches = listOf("origin/main", "main"))
        host(with(i, i.draft.copy(form = form, worktreeSource = repo)))
        val tag = WorktreeTags.field(WorktreeField.BaseRef)
        val accent = TetherSkin.Studio.tokens.accent.toArgb()
        val box = unclipped(tag)
        val x = (box.left + box.right) / 2
        assertTrue("no ring before focus", argbAt(x, box.top - 3.dp) != accent)
        tagged(tag).performSemanticsAction(SemanticsActions.RequestFocus)
        rule.waitForIdle()
        val b = unclipped(tag)
        assertEquals("ring above the field", accent, argbAt((b.left + b.right) / 2, b.top - 3.dp))
        assertEquals("ring at its start", accent, argbAt(b.left - 3.dp, (b.top + b.bottom) / 2))
    }
}

/** DD B4 (spec section 6): the Auto chip sits beside the Mode value in a wide cell; the narrow case is LauncherAutoChip412Font13Test. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class LauncherAutoChipInlineTest : LauncherDesignBase() {
    @Test fun theChipSitsBesideTheModeValueWhenTheCellIsWide() {
        // Below protocol 151 there is no Name cell, so the Mode cell spans the whole row.
        showWith(build(options = LauncherFixtures.opencode(), v151 = false))
        val cell = unclipped(DraftOptionsTags.Mode)
        val chip = unclipped(DraftOptionsTags.Auto)
        assertTrue("the cell is wide: ${cell.right - cell.left}", cell.right - cell.left > 300.dp)
        // Inline the cell is label + one row of the 48dp chip (80dp); under the value it was 104dp.
        assertTrue("one line of content, not two: ${cell.bottom - cell.top}", cell.bottom - cell.top < 90.dp)
        assertTrue("the chip starts level with the value row: ${chip.top - cell.top}", chip.top - cell.top < 36.dp)
        assertTrue("the chip is beside the value, not under it: chip.left ${chip.left} cell.left ${cell.left}", chip.left > cell.left + 60.dp)
        assertTrue("and inside the cell", chip.right <= cell.right && chip.top >= cell.top && chip.bottom <= cell.bottom + 0.5.dp)
    }
}

/** DD N1: on first composition the selected harness tile is whole inside the strip, Reasonix (off-screen before) and OpenCode (cut before). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class LauncherSelectedTileInViewTest : LauncherDesignBase() {
    private fun entry(id: String) = com.tether.app.client.ProviderCatalogEntry(
        id, id, "ready", listOf(com.tether.app.protocol.SessionModelOption("m1", id)), label = id,
    )

    private fun assertWhole(provider: String) {
        val strip = unclipped(HARNESS_STRIP_TAG)
        val tile = unclipped(harnessTileTag(provider))
        assertTrue("$provider is whole in the strip: $tile in $strip", tile.left >= strip.left && tile.right <= strip.right)
    }

    @Test fun reasonixIsInView() {
        showWith(build(options = LauncherFixtures.reasonix(), catalog = DraftFixtures.catalog + entry("reasonix"), pick = "reasonix" to "m1"))
        assertWhole("reasonix")
    }

    @Test fun opencodeIsInView() {
        showWith(build(options = LauncherFixtures.opencode(), catalog = DraftFixtures.catalog.map { if (it.provider == "opencode") entry("opencode") else it }, pick = "opencode" to "m1"))
        assertWhole("opencode")
    }

    @Test fun theFirstSelectedTileStaysOnTheEdge() {
        showWith(build())
        val strip = unclipped(HARNESS_STRIP_TAG)
        val tile = unclipped(harnessTileTag("claude"))
        assertTrue("claude stays first: ${tile.left} vs ${strip.left}", tile.left - strip.left < 8.dp)
    }
}
