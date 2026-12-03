package com.tether.app.ui.draft.launcher

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import com.tether.app.client.WorktreeSourceInfo
import com.tether.app.client.WorktreeField
import com.tether.app.protocol.tree.JsBool
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsStr
import com.tether.app.ui.components.FixedKeyboardInset
import com.tether.app.ui.components.LocalKeyboardInset
import com.tether.app.ui.draft.DraftComposerFrame
import com.tether.app.ui.draft.DraftComposerTags
import com.tether.app.ui.draft.DraftSheetActions
import com.tether.app.ui.draft.WorktreeDetails
import com.tether.app.ui.draft.WorktreeTags
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.mode
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Focus-driven scrolling keeps the 4dp focus ring whole (design/w10d-a-p56-notes.md :18). Focus moves the way a D-pad
 * moves it (real TAB key events through the focus manager), never by a manual scroll. Each case has a negative control
 * that turns [ringRoom] off through [LocalRingRoomOn] and must see the clip.
 */
abstract class FocusRingScrollBase : LauncherDesignBase() {
    protected val ring = 4.dp

    private var inputMode: androidx.compose.ui.input.InputModeManager? = null

    protected fun showRoom(keyboard: Dp, on: Boolean, w: Dp? = null, h: Dp? = null) {
        val i = build()
        rule.setContent {
            TetherTheme(TetherSkin.Studio.mode) {
                CompositionLocalProvider(LocalKeyboardInset provides FixedKeyboardInset(keyboard), LocalRingRoomOn provides on) {
                    inputMode = androidx.compose.ui.platform.LocalInputModeManager.current
                    Box(if (w != null && h != null) Modifier.size(w, h) else Modifier.fillMaxSize()) {
                        DraftComposerFrame(i, DraftSheetActions(), layout = com.tether.app.ui.components.TetherLayoutClass.Phone, sheet = true)
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    /** TAB until [done] holds, at most [max] presses (the D-pad's route to a control). */
    protected fun tabUntil(max: Int = 60, key: Key = Key.Tab, done: () -> Boolean) {
        var n = 0
        while (!done() && n++ < max) {
            rule.onRoot().performKeyInput { pressKey(key) }
            rule.waitForIdle()
        }
        assertTrue("focus reached the target within $max TABs", done())
    }

    protected fun focusedHas(tag: String): Boolean =
        rule.onAllNodes(isFocused(), useUnmergedTree = true).fetchSemanticsNodes().any { n ->
            generateSequence(n) { it.parent }.any { it.config.getOrNull(SemanticsProperties.TestTag) == tag }
        }

    protected fun stripTiles() = matching(Regex("launcher-harness-[a-z0-9-]+")).filter { !it.startsWith("launcher-harness-logo-") && it != HARNESS_STRIP_TAG }

    protected fun wholeIn(node: DpRect, viewport: DpRect, label: String) {
        assertTrue("$label: ring whole at the start: ${node.left} - 4 vs ${viewport.left}", node.left - ring >= viewport.left - 0.5.dp)
        assertTrue("$label: ring whole at the end: ${node.right} + 4 vs ${viewport.right}", node.right + ring <= viewport.right + 0.5.dp)
        assertTrue("$label: ring whole at the top: ${node.top} - 4 vs ${viewport.top}", node.top - ring >= viewport.top - 0.5.dp)
        assertTrue("$label: ring whole at the bottom: ${node.bottom} + 4 vs ${viewport.bottom}", node.bottom + ring <= viewport.bottom + 0.5.dp)
    }

    protected fun isWhole(node: DpRect, viewport: DpRect) =
        node.left - ring >= viewport.left - 0.5.dp && node.right + ring <= viewport.right + 0.5.dp &&
            node.top - ring >= viewport.top - 0.5.dp && node.bottom + ring <= viewport.bottom + 0.5.dp

    /** D-pad right to the last strip tile; returns its bounds and the strip's viewport. */
    protected fun focusLastTile(on: Boolean): Pair<DpRect, DpRect> {
        showRoom(0.dp, on)
        val last = stripTiles().last()
        val viewport = unclipped(HARNESS_STRIP_TAG)
        assertTrue("the last tile starts out of the strip's room: ${unclipped(last)} in $viewport", !isWhole(unclipped(last), viewport))
        // Keyboard mode is set directly (a tile takes focus only there); focus starts on the first tile, then D-pad right walks the strip.
        rule.runOnIdle { inputMode!!.requestInputMode(androidx.compose.ui.input.InputMode.Keyboard) }
        rule.onNodeWithTag(stripTiles().first()).performSemanticsAction(SemanticsActions.RequestFocus)
        rule.waitForIdle()
        tabUntil(key = Key.DirectionRight) { focusedHas(last) }
        return unclipped(last) to viewport
    }

    protected fun focusName(on: Boolean): Pair<DpRect, DpRect> {
        showRoom(340.dp, on)
        val viewport = bounds(LauncherBodyTags.Options).let { DpRect(it.left, it.top, it.right, it.bottom) }
        assertTrue("the Name cell starts below the room", !isWhole(unclipped(DraftComposerTags.NameRow), viewport))
        // The first TAB of a fresh sheet lands on the Session name field.
        tabUntil { focusedHas(DraftComposerTags.NameRow) && rule.onAllNodes(isFocused() and hasSetTextAction(), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        return unclipped(DraftComposerTags.NameRow) to viewport
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class LauncherFocusScrollStripTest : FocusRingScrollBase() {
    @Test fun aTileFocusScrollsIntoViewKeepsItsWholeRing() {
        val (tile, viewport) = focusLastTile(on = true)
        wholeIn(tile, viewport, "last strip tile after D-pad focus")
    }

    @Test fun negativeControlWithoutRingRoomTheTileLandsFlushAndTheRingIsCut() {
        val (tile, viewport) = focusLastTile(on = false)
        assertTrue("without the fix the ring is cut: $tile in $viewport", !isWhole(tile, viewport))
    }
}

/** A keyboard whose height the test changes after the sheet is up (the device opens it after focus lands). */
class MovingKeyboardInset(start: Dp) : com.tether.app.ui.components.KeyboardInset {
    var height by androidx.compose.runtime.mutableStateOf(start)

    @androidx.compose.runtime.Composable
    override fun current(): Dp = height
}

/** Inset 0, focus the Session name, THEN the keyboard opens: the cell and its ring must be revealed again (V finding A and B). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w393dp-h660dp-420dpi")
class LauncherFocusScrollKeyboardAfterFocusTest : FocusRingScrollBase() {
    private fun focusThenOpenKeyboard(): Triple<DpRect, DpRect, DpRect> {
        val inset = MovingKeyboardInset(0.dp)
        val i = build()
        rule.setContent {
            TetherTheme(TetherSkin.Studio.mode) {
                CompositionLocalProvider(LocalKeyboardInset provides inset) {
                    Box(Modifier.size(393.dp, 660.dp)) {
                        DraftComposerFrame(i, DraftSheetActions(), layout = com.tether.app.ui.components.TetherLayoutClass.Phone, sheet = true)
                    }
                }
            }
        }
        rule.waitForIdle()
        tabUntil { focusedHas(DraftComposerTags.NameRow) && rule.onAllNodes(isFocused() and hasSetTextAction(), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        rule.runOnIdle { inset.height = 340.dp }
        rule.waitForIdle()
        val viewport = bounds(LauncherBodyTags.Options).let { DpRect(it.left, it.top, it.right, it.bottom) }
        return Triple(unclipped(DraftComposerTags.NameRow), viewport, unclipped(DraftComposerTags.PromptBox))
    }

    @Test fun theNameCellIsRevealedAgainWhenTheKeyboardOpensAfterFocus() {
        val (cell, viewport, box) = focusThenOpenKeyboard()
        wholeIn(cell, viewport, "Session name cell, keyboard opened after focus")
        // 4dp ring room inside the scroll + the 8dp fixed gap: 12dp of body between the cell and the prompt box.
        assertTrue("12dp between the cell and the prompt box: ${cell.bottom} vs ${box.top}", cell.bottom + 12.dp <= box.top + 0.5.dp)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class LauncherFocusScrollNameTest : FocusRingScrollBase() {
    @Test fun focusingTheSessionNameKeepsTheCellAndItsRingInTheOptionsViewport() {
        val (cell, viewport) = focusName(on = true)
        wholeIn(cell, viewport, "Session name cell after D-pad focus")
    }

    @Test fun negativeControlWithoutRingRoomTheCellIsLeftCut() {
        val (cell, viewport) = focusName(on = false)
        assertTrue("without the fix the cell is cut: $cell in $viewport", !isWhole(cell, viewport))
    }
}

/** The worktree details (Base / New branch), hosted in a short scroll the way the launcher's options are. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class LauncherFocusScrollWorktreeTest {
    @get:Rule val rule: ComposeContentTestRule = androidx.compose.ui.test.junit4.createComposeRule()

    private val form = JsObj.EMPTY.with("useWorktree" to JsBool.TRUE, "worktreeMode" to JsStr("branch-off"))

    private fun show(on: Boolean) {
        rule.setContent {
            TetherTheme(TetherSkin.Studio.mode) {
                CompositionLocalProvider(LocalRingRoomOn provides on) {
                    Box(Modifier.size(412.dp, 300.dp).padding(horizontal = 12.dp)) {
                        Column(Modifier.testTag("room").height(150.dp).verticalScroll(rememberScrollState())) {
                            Box(Modifier.height(260.dp))
                            WorktreeDetails(form, WorktreeSourceInfo(isRepo = true), { _, _ -> })
                            Box(Modifier.height(12.dp))
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun focusBaseThenNewBranch(): Pair<DpRect, DpRect> {
        val viewport = rule.onNodeWithTag("room").getUnclippedBoundsInRoot()
        val base = WorktreeTags.field(WorktreeField.BaseRef)
        var n = 0
        while (n++ < 10 && rule.onAllNodes(isFocused(), useUnmergedTree = true).fetchSemanticsNodes().none { it.config.getOrNull(SemanticsProperties.TestTag) == base }) {
            rule.onRoot().performKeyInput { pressKey(Key.Tab) }
            rule.waitForIdle()
        }
        val field = rule.onNodeWithTag(base, useUnmergedTree = true).getUnclippedBoundsInRoot()
        return field to DpRect(viewport.left, viewport.top, viewport.right, viewport.bottom)
    }

    @Test fun focusingBaseKeepsItsRingInView() {
        show(on = true)
        val (field, viewport) = focusBaseThenNewBranch()
        assertTrue("Base field + 4dp inside the scroll: $field in $viewport", field.top - 4.dp >= viewport.top - 0.5.dp && field.bottom + 4.dp <= viewport.bottom + 0.5.dp)
    }

    @Test fun negativeControlWithoutRingRoomBaseLandsFlush() {
        show(on = false)
        val (field, viewport) = focusBaseThenNewBranch()
        assertTrue("without the fix the ring is cut: $field in $viewport", !(field.top - 4.dp >= viewport.top - 0.5.dp && field.bottom + 4.dp <= viewport.bottom + 0.5.dp))
    }
}
