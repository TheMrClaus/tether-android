package com.tether.app.ui.files.edit

import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createComposeRule
import com.tether.app.client.EditOpen
import com.tether.app.client.EditRead
import com.tether.app.ui.files.FakeFiles
import com.tether.app.ui.files.FilesFixtures.ROOT
import com.tether.app.ui.theme.TetherTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The editor draws and speaks a file name with its hidden controls as tokens, as the viewer does. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class FileEditorHiddenNameTest {
    @org.junit.Before fun unconfinedSyntax() { com.tether.app.ui.files.syntaxDispatcher = Dispatchers.Unconfined; editDebounceMs = 0 }
    @get:Rule val rule = createComposeRule()

    private fun said(node: SemanticsNode): List<String> = node.config.let { c ->
        c.getOrElseNullable(SemanticsProperties.Text) { null }.orEmpty().map { it.text } +
            c.getOrElseNullable(SemanticsProperties.ContentDescription) { null }.orEmpty() +
            listOfNotNull(c.getOrElseNullable(SemanticsProperties.PaneTitle) { null })
    }

    private fun all(): List<String> = rule.onAllNodes(androidx.compose.ui.test.isRoot().not(), useUnmergedTree = true)
        .fetchSemanticsNodes().flatMap(::said).map { it.replace("\u2060", "") }

    @Test fun aBidiNameCannotReorderTheEditor() {
        val name = "a\u202Efdp.sh"
        val path = "$ROOT/$name"
        val files = FakeFiles()
        files.editOpens[path] = EditOpen.Ok(EditRead(path, path, false, 4, "1", "a".repeat(64), "lf", false, true, 420, "one\n"))
        val editor = FileEditorState(files, path, name, 4, CoroutineScope(Dispatchers.Unconfined)).also { it.open() }
        rule.setContent { TetherTheme { FileEditorScreen(editor, onClose = {}) } }
        rule.waitForIdle()
        val open = all()
        assertTrue(open.toString(), "a⟨U+202E⟩fdp.sh" in open)
        assertTrue(open.toString(), open.any { it == "Edit a⟨U+202E⟩fdp.sh" })
        assertFalse(open.toString(), open.any { '\u202E' in it })

        // The leave question names the file too.
        rule.runOnUiThread {
            editor.document!!.applyFieldEdit(0, "two\n", 0, 0)
            editor.touch()
            editor.back {}
        }
        rule.waitForIdle()
        val guard = all()
        assertTrue(guard.toString(), "Save your changes to a⟨U+202E⟩fdp.sh?" in guard)
        assertFalse(guard.toString(), guard.any { '\u202E' in it })
    }
}
