package com.tether.app.ui.chat

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.geometry.Offset
import androidx.test.espresso.Espresso
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.tether.app.protocol.helpers.StopProgramsUi.View
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * W122 DMN-4A (stop-programs-dialog.tsx): the danger key commits only from the list (press 2; "checking" and "stopping" keep it inert),
 * nothing closes the confirm while stopping, and each state has the web's keys.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class StopProgramsSheetBehaviourTest {
    @get:Rule val rule = createComposeRule()
    private var commits = 0
    private var checks = 0
    private var closes = 0
    private var view by mutableStateOf<View>(View.Checking)
    private var input: androidx.compose.ui.input.InputModeManager? = null

    private fun show(initial: View) {
        view = initial
        rule.setContent {
            ComposerHost(TetherSkin.Studio) {
                val im = androidx.compose.ui.platform.LocalInputModeManager.current
                androidx.compose.runtime.SideEffect { input = im }
                StopProgramsSheet(
                    view = view, name = StopProgramsFixtures.NAME, restartAvailable = true, identity = "s1" to 1, now = StopProgramsFixtures.NOW,
                    onCommit = { commits++ }, onCheck = { checks++ }, onClose = { closes++ },
                )
            }
        }
        rule.waitForIdle()
    }

    private fun key(name: String) = rule.onNodeWithTag(StopProgramsTags.key(name), useUnmergedTree = true)
    private fun keys(): List<String> = listOf("cancel", "commit", "done", "recheck", "close", "retry")
        .filter { rule.onAllNodesWithTag(StopProgramsTags.key(it), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }

    @Test fun theDangerKeyIsInertWhileCheckingAndStoppingAndCommitsOnceFromTheList() {
        show(View.Checking)
        key("commit").assertIsNotEnabled().performClick()
        rule.waitForIdle()
        assertEquals(0, commits)
        view = StopProgramsFixtures.view(StopProgramsShot.Stopping)
        rule.waitForIdle()
        key("commit").assertIsNotEnabled().performClick()
        rule.waitForIdle()
        assertEquals(0, commits)
        view = StopProgramsFixtures.view(StopProgramsShot.List)
        rule.waitForIdle()
        key("commit").assertIsEnabled().performClick()
        rule.waitForIdle()
        assertEquals(1, commits)
        assertEquals(0, checks)
    }

    @Test fun nothingClosesTheConfirmWhileStopping() {
        show(StopProgramsFixtures.view(StopProgramsShot.Stopping))
        key("cancel").assertIsNotEnabled()
        rule.onNodeWithContentDescription("Close", useUnmergedTree = true).performClick()
        rule.waitForIdle()
        assertEquals(0, closes)
        view = StopProgramsFixtures.view(StopProgramsShot.List)
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Close", useUnmergedTree = true).performClick()
        rule.waitForIdle()
        assertEquals(1, closes)
    }

    /** The keys in the web's footer (DOM) order; the phone stacks them column-reverse, so DOM order is bottom to top. */
    private fun domOrder(): List<String> = keys()
        .map { it to rule.onNodeWithTag(StopProgramsTags.key(it), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top }
        .sortedByDescending { it.second }.map { it.first }

    @Test fun eachStateHasTheWebsKeysInTheWebsOrderAndCheckAgainOnlyReRunsTheDryRun() {
        // stop-programs-dialog.tsx:187-220 (footer markup order), UNSORTED: busy/stopfailed close,recheck; noreply recheck,close.
        val table = mapOf(
            StopProgramsShot.Checking to listOf("cancel", "commit"),
            StopProgramsShot.List to listOf("cancel", "commit"),
            StopProgramsShot.Stopping to listOf("cancel", "commit"),
            StopProgramsShot.Empty to listOf("done"),
            StopProgramsShot.Done to listOf("done"),
            StopProgramsShot.Partial to listOf("recheck", "done"),
            StopProgramsShot.NoReply to listOf("recheck", "close"),
            StopProgramsShot.Busy to listOf("close", "recheck"),
            StopProgramsShot.StopFailed to listOf("close", "recheck"),
            StopProgramsShot.Error to listOf("close", "retry"),
            StopProgramsShot.Refused to listOf("close"),
        )
        show(View.Checking)
        for ((shot, expected) in table) {
            view = StopProgramsFixtures.view(shot)
            rule.waitForIdle()
            assertEquals(shot.id, expected, domOrder())
        }
        view = StopProgramsFixtures.view(StopProgramsShot.Busy)
        rule.waitForIdle()
        key("recheck").performClick()
        rule.waitForIdle()
        assertEquals(1, checks)
        assertEquals(0, commits)
    }

    // ---- Back and the scrim while stopping (web :99 close(), :146 onCancel preventDefault, :148 backdrop click -> close()) ----

    private fun scrimTap() {
        val sheet = rule.onNodeWithTag(StopProgramsTags.Sheet, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        rule.onNode(isRoot() and hasAnyDescendant(hasTestTag(StopProgramsTags.Sheet)), useUnmergedTree = true)
            .performTouchInput { click(Offset(width / 2f, sheet.top / 2f)) }
        rule.waitForIdle()
    }

    @Test fun backDoesNothingWhileStoppingThenClosesOnceFromTheList() {
        show(StopProgramsFixtures.view(StopProgramsShot.Stopping))
        Espresso.pressBack(); rule.waitForIdle()
        assertEquals(0, closes)
        view = StopProgramsFixtures.view(StopProgramsShot.List)
        rule.waitForIdle()
        Espresso.pressBack(); rule.waitForIdle()
        assertEquals(1, closes)
    }

    @Test fun aScrimTapDoesNothingWhileStoppingThenClosesOnceFromTheList() {
        show(StopProgramsFixtures.view(StopProgramsShot.Stopping))
        scrimTap()
        assertEquals(0, closes)
        view = StopProgramsFixtures.view(StopProgramsShot.List)
        rule.waitForIdle()
        scrimTap()
        assertEquals(1, closes)
    }

    // ---- Focus on entry per state (web :101-113, the design table) ----

    private fun entry(shot: StopProgramsShot, focused: String) {
        show(StopProgramsFixtures.view(shot))
        key(focused).assertIsFocused()
    }

    @Test fun focusOnEntryChecking() = entry(StopProgramsShot.Checking, "cancel")
    @Test fun focusOnEntryList() = entry(StopProgramsShot.List, "cancel")
    @Test fun focusOnEntryListWithTurnStartedTakesTheStopKey() = entry(StopProgramsShot.TurnStarted, "commit")
    @Test fun focusOnEntryEmpty() = entry(StopProgramsShot.Empty, "done")
    @Test fun focusOnEntryDone() = entry(StopProgramsShot.Done, "done")
    @Test fun focusOnEntryPartial() = entry(StopProgramsShot.Partial, "done")
    @Test fun focusOnEntryNoReply() = entry(StopProgramsShot.NoReply, "recheck")
    @Test fun focusOnEntryBusy() = entry(StopProgramsShot.Busy, "recheck")
    @Test fun focusOnEntryStopFailed() = entry(StopProgramsShot.StopFailed, "recheck")
    @Test fun focusOnEntryError() = entry(StopProgramsShot.Error, "retry")
    @Test fun focusOnEntryRefused() = entry(StopProgramsShot.Refused, "close")

    // Web :108 `if (view.state === "stopping") return`. Both keys are disabled while stopping here (the web's stay aria-disabled), so the
    // platform drops focus on its own; what the sheet owns is that it asks for none.
    @Test fun focusOnEntryStoppingAsksForNoKey() {
        assertEquals(null, stopProgramsEntryKey(StopProgramsFixtures.view(StopProgramsShot.Stopping)))
    }

    // Web :105 focuses the stop key only for turn === "started"; a running turn is the plain list, so Cancel.
    @Test fun focusOnEntryListWithARunningTurnTakesCancelNotTheStopKey() = entry(StopProgramsShot.ListTurn, "cancel")

    // The stop key is aria-disabled on the web (:187-200), not disabled: it reports disabled yet holds focus.
    @Test fun theStopKeyHoldsFocusThroughListToStoppingAndReportsDisabled() {
        entry(StopProgramsShot.TurnStarted, "commit")
        key("commit").assertIsEnabled()
        val listed = view as View.Listed
        view = View.Stopping(listed.programs, listed.moreIds, listed.total, listed.engineWarm, listed.turn)
        rule.waitForIdle()
        key("commit").assertIsFocused().assertIsNotEnabled()
        commits.let { assertEquals(0, it) }
        key("commit").performClick()
        rule.waitForIdle()
        assertEquals(0, commits)
    }

    @Test fun theStopKeyCanBeTabbedToWhileCheckingAndReportsDisabled() {
        show(View.Checking)
        rule.runOnUiThread { input!!.requestInputMode(androidx.compose.ui.input.InputMode.Keyboard) }
        key("commit").requestFocus()
        rule.waitForIdle()
        key("commit").assertIsFocused().assertIsNotEnabled()
    }

    @Test fun focusFollowsTheStateOnTheNextViewToo() {
        entry(StopProgramsShot.Checking, "cancel")
        view = StopProgramsFixtures.view(StopProgramsShot.Busy)
        rule.waitForIdle()
        key("recheck").assertIsFocused()
    }
}
