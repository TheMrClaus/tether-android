package com.tether.app.ui.files.edit

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.tether.app.client.EditOpen
import com.tether.app.client.EditRead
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** P3 D3-30 / D3-31: the key bar and "No changes" status, and the header's meta line (file-edit-panel.tsx:343-371, 487-491). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-xhdpi")
class FileEditorP3Test {
    @org.junit.Before fun unconfinedSyntax() { com.tether.app.ui.files.syntaxDispatcher = Dispatchers.Unconfined; editDebounceMs = 0 }
    @get:Rule val rule = createComposeRule()

    private fun editor(text: String, name: String = "main.ts", eol: String = "lf"): FileEditorState {
        val path = "$ROOT/$name"
        val files = FakeFiles()
        files.editOpens[path] = EditOpen.Ok(EditRead(path, path, false, text.length.toLong(), "1", "a".repeat(64), eol, false, text.endsWith("\n"), 420, text))
        return FileEditorState(files, path, name, text.length.toLong(), CoroutineScope(Dispatchers.Unconfined)).also { it.open() }
    }

    private fun show(state: FileEditorState, onClose: () -> Unit = {}) {
        rule.setContent {
            TetherTheme(TetherSkin.Studio.mode) {
                CompositionLocalProvider(LocalReducedMotion provides true, LocalSvgDispatcher provides Dispatchers.Unconfined) {
                    Box(Modifier.fillMaxSize()) { FileEditorScreen(state, onClose = onClose) }
                }
            }
        }
        rule.waitForIdle()
    }

    @Test fun theKeyBarIsAlwaysThereWhenReadyWithoutTheKeyboard() {
        show(editor("export function main() {\n  return 1;\n}\n"))
        rule.onNodeWithTag(FileEditorTags.Keys).assertIsDisplayed()
        for (k in listOf("Tab", "Outdent", "Undo", "Redo", "Find")) rule.onNodeWithText(k).assertIsDisplayed()
    }

    @Test fun undoAndRedoAreEnabledOnAFreshlyOpenedFileLikeTheWeb() {
        show(editor("a\n"))
        for (k in listOf("Tab", "Outdent", "Undo", "Redo", "Find")) rule.onNodeWithText(k).assertIsEnabled()
    }

    @Test fun aCleanFileSaysNoChanges() {
        show(editor("a\n"))
        rule.onNodeWithTag(FileEditorTags.Status).assertTextEquals("No changes")
    }

    @Test fun anEditedFileSaysHowManyLinesChanged() {
        val state = editor("a\nb\nc\n")
        show(state)
        state.document!!.userEdit(0, 0, "x")
        state.touch()
        rule.mainClock.advanceTimeBy(1000)
        rule.waitUntil(5000) { runCatching { rule.onNodeWithTag(FileEditorTags.Status).assertTextEquals("1 line changed") }.isSuccess }
    }

    @Test fun theStatusLineIsPure() {
        val state = editor("a\n")
        assertEquals("No changes", statusLine(state, null))
        state.document!!.userEdit(0, 0, "x")
        state.touch()
        assertEquals("Unsaved changes", statusLine(state, null))
        assertEquals("2 lines changed", statusLine(state, 2))
    }

    @Test fun theMetaLineFollowsTheWebOrderAndCountsLinesWithoutTheTrailingEmptyOne() {
        val state = editor("export function main() {\n  return 1;\n}\n")
        assertEquals("TypeScript · 3 lines · UTF-8 · LF · Line 1, column 1", metaLine(state))
        assertEquals("Text · empty · UTF-8 · LF · Line 1, column 1", metaLine(editor("", name = "n.txt")))
        assertEquals("Text · 1 line · UTF-8 · LF · no final newline · Line 1, column 1", metaLine(editor("a", name = "n.txt")))
    }

    @Test fun theCloseKeySitsInTheHeaderAndLeaves() {
        var left = 0
        show(editor("a\n"), onClose = { left++ })
        rule.onNodeWithContentDescription("Close file editor").performClick()
        rule.waitForIdle()
        assertEquals(1, left)
    }
}
