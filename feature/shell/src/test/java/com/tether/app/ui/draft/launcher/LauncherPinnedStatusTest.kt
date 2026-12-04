package com.tether.app.ui.draft.launcher

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import com.tether.app.client.DraftComposerState
import com.tether.app.client.DraftSetupConfirmation
import com.tether.app.client.Handover
import com.tether.app.client.SetupApproval
import com.tether.app.client.WorktreeSourceInfo
import com.tether.app.protocol.tree.JsBool
import com.tether.app.protocol.tree.JsStr
import com.tether.app.ui.components.FixedKeyboardInset
import com.tether.app.ui.components.LocalKeyboardInset
import com.tether.app.ui.draft.DraftComposerFrame
import com.tether.app.ui.draft.DraftComposerTags
import com.tether.app.ui.draft.DraftSheetActions
import com.tether.app.ui.draft.DraftSheetInputs
import com.tether.app.ui.draft.HandoverComposerShot
import com.tether.app.ui.draft.HandoverComposerSeed
import com.tether.app.ui.draft.WorktreeTags
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.mode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Fix round 1 (DD B1, B2, N2): the one-line statuses are pinned between the options' viewport and the prompt box, the options
 * never sit flush on the prompt box, the setup panel and the worktree details are brought into view when they appear.
 * The options are long on purpose (three Claude accounts, the short phone, the keyboard up), so the old placement (the end of the
 * scroll) leaves every status below the fold.
 */
abstract class PinnedStatusBase : LauncherDesignBase() {
    protected fun with(i: DraftSheetInputs, draft: DraftComposerState = i.draft, notice: String? = i.notice) = DraftSheetInputs(
        draft, i.browser, i.quickPicks, i.workspaceRoot, i.readiness, notice, i.browserOpen, i.options, i.v151, i.usage, i.usageFailed, i.providerLabels,
    )

    protected val approval = SetupApproval(
        mode = "checkout-pr", baseRef = "refs/tether/pull/42", commit = "0123456789abcdef0123456789abcdef01234567",
        commands = listOf("pnpm install --frozen-lockfile", "pnpm run build"), teardown = emptyList(), portScript = null, portScriptSha256 = null,
        hiddenCharacters = false, consent = "sha256:" + "ab".repeat(32),
    )

    protected fun options(): DpRect = rule.onNodeWithTag(LauncherBodyTags.Options, useUnmergedTree = true).getUnclippedBoundsInRoot()

    /** The status is drawn in the band between the options' viewport and the prompt box, and inside the window. */
    protected fun pinned(tag: String) {
        val viewport = options()
        val node = unclipped(tag)
        // The prompt box, or (a handover has none) the footer bar.
        val box = unclipped(if (exists(DraftComposerTags.PromptBox)) DraftComposerTags.PromptBox else DraftComposerTags.Composer)
        assertTrue("$tag is shown", exists(tag))
        assertTrue("$tag starts under the options viewport: ${node.top} vs ${viewport.bottom}", node.top >= viewport.bottom - 0.5.dp)
        assertTrue("$tag ends above the prompt box or footer: ${node.bottom} vs ${box.top}", node.bottom <= box.top + 0.5.dp)
        val window = rule.onNodeWithTag(DraftComposerTags.Sheet, useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("$tag is inside the window: $node in $window", node.top >= window.top && node.bottom <= window.bottom)
    }

    /** The options really overflow here: the scroll can still move forward. */
    protected fun assertOverflows() {
        val content = rule.onNodeWithTag(LauncherBodyTags.Options, useUnmergedTree = true).fetchSemanticsNode().config
        val axis = content[androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange]
        assertTrue("the options overflow (scroll ${axis.value()} of ${axis.maxValue()})", axis.value() < axis.maxValue())
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w393dp-h660dp-420dpi")
class LauncherPinnedStatusTest : PinnedStatusBase() {
    private fun showShort(i: DraftSheetInputs) = showWith(i, keyboard = 340.dp, w = 393.dp, h = 660.dp)

    @Test fun anErrorIsPinnedUnderTheOptionsWhateverTheyHold() {
        val i = build()
        showShort(with(i, i.draft.copy(error = "Launch failed: the folder is not available.")))
        assertOverflows()
        pinned(DraftComposerTags.Error)
    }

    @Test fun theAttachmentNoticeIsPinnedToo() {
        val i = build()
        showShort(with(i, notice = "Only images and text files can be attached."))
        assertOverflows()
        pinned(DraftComposerTags.Notice)
    }

    @Test fun theSetupCheckIsPinnedUnderTheOptions() {
        val i = build()
        showShort(with(i, i.draft.copy(setupChecking = true)))
        assertOverflows()
        pinned(DraftComposerTags.SetupChecking)
    }

    @Test fun theNotARepositoryLineIsPinnedUnderTheOptions() {
        val i = build()
        val form = i.draft.form.with("useWorktree" to JsBool.TRUE, "worktreeMode" to JsStr("branch-off"))
        showShort(with(i, i.draft.copy(form = form, worktreeSource = WorktreeSourceInfo(cwd = "/srv/plain", isRepo = false))))
        assertOverflows()
        pinned(WorktreeTags.NotRepo)
    }

    @Test fun theHandoverBlockedLineIsPinnedUnderTheOptions() {
        val seed = HandoverComposerSeed(HandoverComposerShot.Blocked)
        showShort(seed.inputs())
        pinned(DraftComposerTags.Blocked)
        seed.close()
    }
}

/** DD B2: a cut list keeps a visible gap above the prompt box (4dp ring room inside the scroll + 8dp fixed outside it). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w393dp-h660dp-420dpi")
class LauncherOptionsGapTest : PinnedStatusBase() {
    @Test fun theViewportEndsEightDpAboveThePromptBoxAndTheLastItemAtRestIsTwelveAbove() {
        showWith(build(), keyboard = 340.dp, w = 393.dp, h = 660.dp)
        assertOverflows()
        val viewport = options()
        val box = unclipped(DraftComposerTags.PromptBox)
        assertEquals("options viewport -> prompt box (a cut list)", 8f, (box.top - viewport.bottom).value, 0.5f)
        rule.onNodeWithTag(LauncherBodyTags.Options, useUnmergedTree = true).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 100000f) }
        rule.waitForIdle()
        // The last grid row ends with the taller of its two cells (the Mode cell grows with the Auto chip).
        val lastBottom = maxOf(unclipped(DraftComposerTags.NameRow).bottom, unclipped(com.tether.app.ui.draft.DraftOptionsTags.Mode).bottom)
        assertEquals("last item at rest -> prompt box", 12f, (box.top - lastBottom).value, 0.5f)
    }
}

/** The Expanded card (>= 768dp): the block gap to the prompt box is 16 at rest (4 ring room + 12 fixed) and 12 when the list is cut. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h800dp-420dpi")
class LauncherOptionsGapExpandedTest : PinnedStatusBase() {
    private fun check(w: Dp, h: Dp) {
        showWith(build(), w = w, h = h, layout = com.tether.app.ui.components.TetherLayoutClass.Expanded, sheet = false)
        assertOverflows()
        val viewport = options()
        val box = unclipped(DraftComposerTags.PromptBox)
        assertEquals("expanded $w: options viewport -> prompt box (a cut list)", 12f, (box.top - viewport.bottom).value, 0.5f)
        rule.onNodeWithTag(LauncherBodyTags.Options, useUnmergedTree = true).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 100000f) }
        rule.waitForIdle()
        val lastBottom = maxOf(unclipped(DraftComposerTags.NameRow).bottom, unclipped(com.tether.app.ui.draft.DraftOptionsTags.Mode).bottom)
        assertEquals("expanded $w: last item at rest -> prompt box", 16f, (box.top - lastBottom).value, 0.5f)
    }

    @Test fun at1280TheViewportEndsTwelveDpAboveTheBoxAndTheLastItemAtRestIsSixteenAbove() = check(1280.dp, 420.dp)

    @Test fun justAt768TheGapIsTheSame() = check(768.dp, 420.dp)
}

/** DD B1: the setup panel stays in the scroll and is brought into view when it appears (412 x 915, the options overflow). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class LauncherSetupInViewTest : PinnedStatusBase() {
    @Test fun theSetupConfirmationIsBroughtIntoViewWhenItAppears() {
        val i = build()
        var current by mutableStateOf(i)
        rule.setContent {
            TetherTheme(TetherSkin.Studio.mode) {
                CompositionLocalProvider(LocalKeyboardInset provides FixedKeyboardInset(0.dp)) {
                    Box(Modifier.fillMaxSize()) { DraftComposerFrame(current, DraftSheetActions(), layout = com.tether.app.ui.components.TetherLayoutClass.Phone, sheet = true) }
                }
            }
        }
        rule.waitForIdle()
        assertOverflows()
        assertTrue("the panel is not drawn yet", !exists(DraftComposerTags.SetupConfirm))
        rule.runOnIdle { current = with(i, i.draft.copy(setupConfirmation = DraftSetupConfirmation(approval, prNumber = 42, branch = null))) }
        rule.waitForIdle()
        val viewport = options()
        val panel = unclipped(DraftComposerTags.SetupConfirm)
        assertTrue("the panel's top is inside the viewport: ${panel.top} in $viewport", panel.top >= viewport.top - 0.5.dp && panel.top < viewport.bottom - 48.dp)
    }
}

/** DD N2: Isolation turning a worktree mode on brings the details into view. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class LauncherWorktreeInViewTest : PinnedStatusBase() {
    @Test fun theDetailsComeIntoViewWhenIsolationIsTurnedOn() {
        val i = build()
        var current by mutableStateOf(i)
        rule.setContent {
            TetherTheme(TetherSkin.Studio.mode) {
                CompositionLocalProvider(LocalKeyboardInset provides FixedKeyboardInset(0.dp)) {
                    Box(Modifier.fillMaxSize()) { DraftComposerFrame(current, DraftSheetActions(), layout = com.tether.app.ui.components.TetherLayoutClass.Phone, sheet = true) }
                }
            }
        }
        rule.waitForIdle()
        val form = i.draft.form.with("useWorktree" to JsBool.TRUE, "worktreeMode" to JsStr("branch-off"))
        val repo = WorktreeSourceInfo(cwd = "/srv/ws", isRepo = true, defaultBaseRef = "origin/main", branches = listOf("origin/main", "main"))
        rule.runOnIdle { current = with(i, i.draft.copy(form = form, worktreeSource = repo)) }
        rule.waitForIdle()
        val viewport = options()
        val base = unclipped(WorktreeTags.field(com.tether.app.client.WorktreeField.BaseRef))
        assertTrue("the Base field is inside the viewport: $base in $viewport", base.top >= viewport.top - 0.5.dp && base.bottom <= viewport.bottom + 0.5.dp)
    }
}
