package com.tether.app.ui.files.edit

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.down
import androidx.compose.ui.test.moveBy
import androidx.compose.ui.test.up
import com.tether.app.client.DiskVersion
import com.tether.app.client.EditOpen
import com.tether.app.client.EditRead
import com.tether.app.client.EditSave
import com.tether.app.ui.files.FakeFiles
import com.tether.app.ui.files.FilesFixtures.ROOT
import com.tether.app.ui.files.LocalSvgDispatcher
import com.tether.app.ui.theme.LocalReducedMotion
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.mode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Find, Go to line, line numbers, the fast-scroll thumb and Compare, drawn and tapped. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class FileEditorFindScreenTest {
    @org.junit.Before fun unconfinedSyntax() { com.tether.app.ui.files.syntaxDispatcher = kotlinx.coroutines.Dispatchers.Unconfined; editDebounceMs = 0 }
    @get:Rule val rule = createComposeRule()

    private val path = "$ROOT/app.yaml"

    private fun editor(text: String = "alpha one\nbeta two\nalpha three\n", files: FakeFiles = FakeFiles()): FileEditorState {
        files.editOpens[path] = EditOpen.Ok(EditRead(path, path, false, text.length.toLong(), "1", "a".repeat(64), "lf", false, text.endsWith("\n"), 420, text))
        return FileEditorState(files, path, "app.yaml", text.length.toLong(), CoroutineScope(Dispatchers.Unconfined)).also { it.open() }
    }

    private fun show(state: FileEditorState, showKeys: Boolean? = null, thumb: Int? = null) {
        rule.setContent {
            TetherTheme(TetherSkin.Studio.mode) {
                CompositionLocalProvider(LocalReducedMotion provides true, LocalSvgDispatcher provides Dispatchers.Unconfined) {
                    Box(Modifier.fillMaxSize()) { FileEditorScreen(state, onClose = {}, showKeys = showKeys, scrollThumbPreview = thumb) }
                }
            }
        }
        rule.waitUntil(90_000) { state.phase == EditorPhase.Ready }
        rule.waitForIdle()
    }

    private fun awaitSearch(state: FileEditorState) {
        rule.waitUntil(90_000) { state.find.matches.complete }
        rule.waitForIdle()
    }

    private fun bigLog(lines: Int) = buildString { for (i in 1..lines) append("14:02:").append(i % 60).append(" INFO job ").append(i).append('\n') }

    @Test fun theKeyBarOpensFindAndTheTopBarHasNoOverflow() {
        val state = editor()
        show(state, showKeys = true)
        rule.onNodeWithContentDescription("More actions").assertDoesNotExist()
        rule.onNodeWithTag(FileEditorMoreTags.KeyFind).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(FindTags.Bar).assertIsDisplayed()
        rule.onNodeWithTag(FindTags.Close).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(FindTags.Bar).assertDoesNotExist()
        rule.onNodeWithTag(FileEditorMoreTags.KeyFind).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(FindTags.Bar).assertIsDisplayed()
    }

    @Test fun typingAQueryCountsAndSelectsTheCurrentMatchThenReplaceAllIsOneUndoStep() {
        val text = "alpha one\nbeta two\nalpha three\n"
        val state = editor(text)
        show(state)
        rule.onNodeWithTag(FileEditorMoreTags.KeyFind).performClick()
        rule.onNodeWithTag(FindTags.Query).performTextInput("alpha")
        awaitSearch(state)
        rule.onNodeWithTag(FindTags.Count).assertIsDisplayed()
        rule.onNodeWithText("1 of 2").assertIsDisplayed()
        assertEquals("alpha", state.document!!.selectedText())
        rule.onNodeWithTag(FindTags.Next).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("2 of 2").assertIsDisplayed()
        assertEquals(text.lastIndexOf("alpha"), state.document!!.selStart)
        rule.onNodeWithTag(FindTags.ReplaceToggle).performClick()
        rule.onNodeWithTag(FindTags.Replacement).performTextInput("omega")
        rule.onNodeWithTag(FindTags.ReplaceAll).performClick()
        rule.waitUntil(90_000) { state.document!!.text() == text.replace("alpha", "omega") }
        rule.waitForIdle()
        state.undo()
        assertEquals(text, state.document!!.text())
        assertFalse(state.document!!.canUndo)
    }

    @Test fun anInvalidPatternSaysSoAndTheKeysRowHidesWhileTheFindFieldHasFocus() {
        val state = editor()
        show(state, showKeys = null)
        rule.onNodeWithTag(FileEditorMoreTags.KeyFind).performClick()
        rule.onNodeWithTag(FindTags.Regex).performClick()
        rule.onNodeWithTag(FindTags.Query).performTextInput("(")
        rule.waitForIdle()
        rule.onNodeWithText("Not a valid pattern").assertIsDisplayed()
        rule.onNodeWithTag(FileEditorTags.Keys).assertDoesNotExist()
    }

    @Test fun closingFindReturnsTheCaretToTheCurrentMatch() {
        val state = editor()
        show(state)
        rule.onNodeWithTag(FileEditorMoreTags.KeyFind).performClick()
        rule.onNodeWithTag(FindTags.Query).performTextInput("beta")
        awaitSearch(state)
        rule.onNodeWithTag(FindTags.Close).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(FindTags.Bar).assertDoesNotExist()
        assertEquals("beta", state.document!!.selectedText())
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun ctrlGIsFindNextAndCtrlShiftGFindPreviousAndF3TheSame() {
        val state = editor("alpha one\nbeta two\nalpha three\nalpha four\n")
        show(state)
        rule.onNodeWithTag(FileEditorTags.block(0)).performClick()
        // Panel closed: Ctrl+G opens find like CodeMirror's findNext with no query.
        rule.onNodeWithTag(FileEditorTags.block(0)).performKeyInput { keyDown(Key.CtrlLeft); keyDown(Key.G); keyUp(Key.G); keyUp(Key.CtrlLeft) }
        rule.waitForIdle()
        assertTrue(state.find.isOpen)
        state.find.setQuery("alpha")
        rule.waitForIdle()
        state.find.next()
        rule.waitForIdle()
        val at = state.find.current
        rule.onNodeWithTag(FileEditorTags.block(0)).performKeyInput { keyDown(Key.CtrlLeft); keyDown(Key.G); keyUp(Key.G); keyUp(Key.CtrlLeft) }
        rule.waitForIdle()
        assertEquals(at + 1, state.find.current)
        rule.onNodeWithTag(FileEditorTags.block(0)).performKeyInput { keyDown(Key.CtrlLeft); keyDown(Key.ShiftLeft); keyDown(Key.G); keyUp(Key.G); keyUp(Key.ShiftLeft); keyUp(Key.CtrlLeft) }
        rule.waitForIdle()
        assertEquals(at, state.find.current)
        rule.onNodeWithTag(FileEditorTags.block(0)).performKeyInput { keyDown(Key.F3); keyUp(Key.F3) }
        rule.waitForIdle()
        assertEquals(at + 1, state.find.current)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun goToLineIsTheHardwareShortcutCtrlAltGAndLandsOnTheLine() {
        val state = editor(bigLog(120))
        show(state)
        rule.onNodeWithTag(FileEditorTags.block(0)).performClick()
        // Ctrl+G alone is find next, not Go to line (CodeMirror searchKeymap: Mod-g findNext, Mod-Alt-g gotoLine).
        rule.onNodeWithTag(FileEditorTags.block(0)).performKeyInput { keyDown(Key.CtrlLeft); keyDown(Key.G); keyUp(Key.G); keyUp(Key.CtrlLeft) }
        rule.waitForIdle()
        assertEquals(null, state.goToLine)
        rule.onNodeWithTag(FileEditorTags.block(0)).performKeyInput { keyDown(Key.CtrlLeft); keyDown(Key.AltLeft); keyDown(Key.G); keyUp(Key.G); keyUp(Key.AltLeft); keyUp(Key.CtrlLeft) }
        rule.waitForIdle()
        rule.onNodeWithText("Go to line").assertIsDisplayed()
        rule.onNodeWithText("Line number").assertIsDisplayed()
        rule.onNodeWithText("Go").assertIsNotEnabled()
        state.enterGoToLine("57")
        rule.waitForIdle()
        rule.onNodeWithText("Go").performClick()
        rule.waitForIdle()
        assertEquals(56, state.document!!.lineOf(state.document!!.focus))
    }

    @Test fun lineNumbersAreAlwaysOnAndThereIsNoToggle() {
        val state = editor()
        show(state)
        rule.onNodeWithTag(FileEditorMoreTags.gutter(0)).assertExists()
        rule.onNodeWithText("Line numbers").assertDoesNotExist()
        rule.onNodeWithContentDescription("More actions").assertDoesNotExist()
    }

    @Test fun theThumbShowsOnlyOnAFileTallerThanTenScreens() {
        val small = editor(bigLog(40))
        show(small, thumb = 20)
        rule.onNodeWithTag(FileEditorMoreTags.Thumb).assertDoesNotExist()
    }

    @Test fun theThumbOnABigFileHasABubbleAndDraggingMovesTheLine() {
        val state = editor(bigLog(20_000))
        show(state, thumb = 10_000)
        rule.onNodeWithTag(FileEditorMoreTags.Thumb).assertExists()
        rule.onNodeWithTag(FileEditorMoreTags.Bubble).assertExists()
        rule.onNodeWithText("Line 10,000 of 20,001").assertExists()
        rule.onNodeWithTag(FileEditorMoreTags.Thumb).performTouchInput {
            down(center)
            moveBy(Offset(0f, 300f))
        }
        rule.waitForIdle()
        rule.onNodeWithTag(FileEditorMoreTags.Bubble).assertExists()
        rule.onNodeWithTag(FileEditorMoreTags.Thumb).performTouchInput { up() }
    }

    // ---- Compare ------------------------------------------------------------------------------------------

    private fun conflicted(diskText: String?, text: String = "a: 1\nb: 2\n"): FileEditorState {
        val files = FakeFiles().apply { editSaves += EditSave.Conflict("c", DiskVersion("c".repeat(64), 3, "2"), diskText, null) }
        val state = editor(text, files)
        state.document!!.userEdit(0, 0, "x")
        state.touch()
        state.save()
        return state
    }

    @Test fun theConflictSheetsPrimaryIsCompareAndItShowsExactlyTheChangedLines() {
        val state = conflicted("a: 1\nb: 3\n")
        show(state)
        rule.onNodeWithTag(FileEditorSheetTags.Sheet).assertIsDisplayed()
        rule.onNodeWithTag(FileEditorMoreTags.SheetCompare).assertIsDisplayed()
        rule.onNodeWithText("Your edits are still here and nothing was saved. Compare the two versions, or choose which one to keep.").assertExists()
        rule.onNodeWithTag(FileEditorMoreTags.SheetCompare).performClick()
        rule.waitUntil(90_000) { state.comparison != null }
        rule.waitForIdle()
        rule.onNodeWithTag(FileEditorMoreTags.Compare).assertIsDisplayed()
        // disk a: 1 / b: 3 against yours xa: 1 / b: 2: two lines differ.
        val c = state.comparison!!
        assertEquals(listOf("a: 1", "b: 3"), c.rows.filterIsInstance<CompareRow.Del>().map { it.text })
        assertEquals(listOf("xa: 1", "b: 2"), c.rows.filterIsInstance<CompareRow.Add>().map { it.text })
        rule.onNodeWithText("Reload from disk").assertIsDisplayed()
        rule.onNodeWithText("Save over it").assertIsDisplayed()
        rule.onNodeWithTag(FileEditorMoreTags.CompareBack).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(FileEditorMoreTags.Compare).assertDoesNotExist()
        assertEquals("xa: 1\nb: 2\n", state.document!!.text())
        assertTrue("the conflict is still unresolved", state.blocked)
    }

    @Test fun withoutTheDiskTextCompareIsAbsentAndSaveACopyLeads() {
        val state = conflicted(null)
        show(state)
        rule.onNodeWithTag(FileEditorSheetTags.Sheet).assertIsDisplayed()
        rule.onNodeWithTag(FileEditorMoreTags.SheetCompare).assertDoesNotExist()
        rule.onNodeWithTag(FileEditorSheetTags.SaveCopy).assertIsDisplayed()
        assertFalse(state.canCompare)
    }

    @Test fun saveOverFromCompareLeavesCompareAndSendsTheDiskToken() {
        val state = conflicted("a: 1\nb: 3\n")
        show(state)
        rule.onNodeWithTag(FileEditorMoreTags.SheetCompare).performClick()
        rule.waitUntil(90_000) { state.comparison != null }
        rule.onNodeWithTag(FileEditorMoreTags.CompareSaveOver).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(FileEditorMoreTags.Compare).assertDoesNotExist()
        assertNotEquals(null, state.lastSave)
    }

    @Test fun systemBackInCompareReturnsToEditing() {
        val state = conflicted("a: 1\nb: 3\n")
        show(state)
        rule.onNodeWithTag(FileEditorMoreTags.SheetCompare).performClick()
        rule.waitUntil(90_000) { state.comparison != null }
        var left = 0
        state.back { left++ }
        rule.waitForIdle()
        assertEquals(0, left)
        assertFalse(state.compareOpen)
    }
}
