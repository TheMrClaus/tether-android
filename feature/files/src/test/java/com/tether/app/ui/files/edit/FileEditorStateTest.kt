package com.tether.app.ui.files.edit

import com.tether.app.client.DiskVersion
import com.tether.app.client.EditOpen
import com.tether.app.client.EditRead
import com.tether.app.client.EditRoute
import com.tether.app.client.EditSave
import com.tether.app.client.EditViewOnly
import com.tether.app.client.FileEditCopy
import com.tether.app.client.FilesResult
import com.tether.app.client.WorkspaceFiles
import com.tether.app.ui.files.EditEntry
import com.tether.app.ui.files.FakeFiles
import com.tether.app.ui.files.FakePlatform
import com.tether.app.ui.files.FileBrowserState
import com.tether.app.ui.files.FilesFixtures
import com.tether.app.ui.files.FilesFixtures.ROOT
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The browser's Edit entry and the editor's open / dirty / save, over the scripted edit routes. */
class FileEditorStateTest {
    private val entry = FilesFixtures.file("app.yaml", 117)
    private var unknownOnPurpose = false
    private val token = "a".repeat(64)

    private fun read(text: String, eol: String = "lf", bom: Boolean = false) =
        EditRead(entry.path, entry.path, false, text.length.toLong(), "1", token, eol, bom, text.endsWith("\n"), 420, text)

    private fun browser(files: FakeFiles = FakeFiles()): Pair<FileBrowserState, FakeFiles> {
        if (files.editRouteAnswer == EditRoute.Unknown && !unknownOnPurpose) files.editRouteAnswer = EditRoute.Present
        files.listings[ROOT] = FilesResult.Ok(FilesFixtures.listing(entries = listOf(entry)))
        files.texts[entry.path] = FilesResult.Ok("a: 1\n")
        val state = FileBrowserState(files, FakePlatform(), CoroutineScope(Dispatchers.Unconfined)).apply {
            cwd = ROOT
            open()
            selectFile(entry)
        }
        return state to files
    }

    @Test fun anOlderServerWithoutTheRouteOffersNoEditAtAll() {
        val files = FakeFiles().apply { editRouteAnswer = EditRoute.Absent }
        val (state, _) = browser(files)
        assertEquals(EditEntry.None, state.editEntry(entry))
        state.openEditor(entry)
        assertNull(state.editor)
        assertFalse("readForEdit never asked" , files.calls.any { it.startsWith("readForEdit") })
    }

    @Test fun anUnknownRouteAnswerOffersNoEditEither() {
        unknownOnPurpose = true
        val files = FakeFiles()
        val (state, _) = browser(files)
        assertEquals(EditEntry.None, state.editEntry(entry))
    }

    @Test fun theRouteIsAskedOncePerBrowser() {
        val (state, files) = browser()
        state.selectFile(entry)
        state.selectFile(entry)
        assertEquals(1, files.editRouteAsks)
        assertEquals(EditEntry.Edit, state.editEntry(entry))
    }

    @Test fun aFileOverTheLimitIsViewOnlyWithoutAnyRequest() {
        val big = FilesFixtures.file("events.log", 6L * 1024 * 1024)
        val (state, files) = browser()
        state.selectFile(big)
        assertEquals(EditEntry.ViewOnly("View only: this file is larger than 5 MB, the editing limit."), state.editEntry(big))
        state.openEditor(big)
        assertNull(state.editor)
        assertFalse(files.calls.any { it.startsWith("readForEdit") })
    }

    @Test fun aFileBetweenOneAndFiveMebibytesStillOffersEdit() {
        val mid = FilesFixtures.file("server.log", 3L * 1024 * 1024)
        val (state, _) = browser()
        state.selectFile(mid)
        assertEquals(EditEntry.Edit, state.editEntry(mid))
    }

    @Test fun aRefusalAtOpenBringsTheUserBackToThePreviewWithTheReasonAndNoEdit() {
        val files = FakeFiles()
        files.editOpens[entry.path] = EditOpen.ViewOnly(EditViewOnly.NotWritable, FileEditCopy.viewOnly(EditViewOnly.NotWritable))
        val (state, _) = browser(files)
        state.openEditor(entry)
        assertNull("nothing half-opens", state.editor)
        assertEquals(EditEntry.ViewOnly("View only: the host account cannot write to this file."), state.editEntry(entry))
    }

    @Test fun aServerThatAnswersTheOpenWith404MeansNoEditFromThenOn() {
        val files = FakeFiles()
        files.editOpens[entry.path] = EditOpen.Unsupported
        val (state, _) = browser(files)
        state.openEditor(entry)
        assertNull(state.editor)
        assertEquals(EditEntry.None, state.editEntry(entry))
    }

    @Test fun aFailedOpenShowsTheSentenceAndTryAgainReadsAgain() {
        val files = FakeFiles()
        files.editOpens[entry.path] = EditOpen.Error(FileEditCopy.OPEN_NETWORK)
        val (state, _) = browser(files)
        state.openEditor(entry)
        val editor = state.editor!!
        assertEquals(EditorPhase.Failed, editor.phase)
        assertEquals(FileEditCopy.OPEN_NETWORK, editor.openFailure)
        files.editOpens[entry.path] = EditOpen.Ok(read("a: 1\n"))
        editor.retry()
        assertEquals(EditorPhase.Ready, editor.phase)
        assertEquals(2, files.calls.count { it.startsWith("readForEdit") })
    }

    private fun opened(text: String = "a: 1\nb: 2\n", eol: String = "lf", bom: Boolean = false): Triple<FileBrowserState, FakeFiles, FileEditorState> {
        val files = FakeFiles()
        files.editOpens[entry.path] = EditOpen.Ok(read(text, eol, bom))
        val (state, _) = browser(files)
        state.openEditor(entry)
        return Triple(state, files, state.editor!!)
    }

    @Test fun editedIsAnExactCompareSoTypingAndDeletingBackIsNotEdited() {
        val (_, _, editor) = opened()
        val doc = editor.document!!
        assertFalse(editor.dirty)
        doc.userEdit(3, 3, "9"); editor.touch()
        assertTrue(editor.dirty)
        doc.userEdit(3, 4, ""); editor.touch()
        assertFalse(editor.dirty)
    }

    @Test fun saveSendsTheTokenFromTheReadAndTheExactBytesWithTheFilesBom() {
        val (_, files, editor) = opened("é\n", bom = true)
        editor.document!!.userEdit(0, 0, "x"); editor.touch()
        editor.save()
        val sent = files.savedEdits.single()
        assertEquals(token, sent.base)
        assertEquals(true, sent.bom)
        assertArrayEquals("xé\n".toByteArray(), sent.body)
    }

    @Test fun anOkSaveMakesTheFileCleanKeepsTheNewTokenAndSaysSaved() {
        val (_, files, editor) = opened()
        val doc = editor.document!!
        doc.userEdit(0, 0, "x"); editor.touch()
        assertTrue(editor.dirty)
        editor.save()
        assertFalse(editor.dirty)
        assertTrue(editor.snack!!, Regex("Saved at \\d\\d:\\d\\d \\u00B7 line endings and file mode kept").matches(editor.snack!!))
        assertEquals("f".repeat(64), editor.baseToken)
        doc.userEdit(0, 0, "y"); editor.touch()
        editor.save()
        assertEquals("f".repeat(64), files.savedEdits.last().base)
    }

    @Test fun aRefusedSaveKeepsEveryEditAndSurfacesTheTypedResultWithTheServersSentence() {
        val (_, files, editor) = opened()
        editor.document!!.userEdit(0, 0, "x"); editor.touch()
        val results = listOf(
            EditSave.Conflict("This file changed on disk since you opened it.", DiskVersion("c".repeat(64), 3, "2"), "disk\n", null),
            EditSave.Gone("This file was deleted or moved since you opened it."),
            EditSave.TooLarge(FileEditCopy.TOO_LARGE),
            EditSave.ViewOnly(EditViewOnly.NotWritable, FileEditCopy.viewOnly(EditViewOnly.NotWritable)),
            EditSave.Error("The disk is full, so the file could not be written."),
        )
        val sentences = listOf(
            "This file changed on disk since you opened it.",
            "This file was deleted or moved since you opened it.",
            FileEditCopy.TOO_LARGE,
            "View only: the host account cannot write to this file.",
            "The disk is full, so the file could not be written.",
        )
        results.forEachIndexed { n, result ->
            files.editSaves += result
            editor.save()
            assertEquals(result, editor.lastSave)
            assertEquals(sentences[n], editor.saveRow)
            assertTrue("edits stay", editor.dirty)
            assertEquals("xa: 1\nb: 2\n", editor.document!!.text())
            assertNull(editor.snack)
        }
        // The token is still the one from the read: nothing was saved.
        assertEquals(token, editor.baseToken)
    }

    @Test fun discardGoesBackToDiskAndUndoBringsTheEditsBack() {
        val (_, _, editor) = opened()
        editor.document!!.userEdit(0, 0, "xyz"); editor.touch()
        editor.discard()
        assertFalse(editor.dirty)
        assertEquals("a: 1\nb: 2\n", editor.document!!.text())
        editor.undo()
        assertEquals("xyza: 1\nb: 2\n", editor.document!!.text())
        assertNotNull(editor.document)
    }

    @Test fun closingAfterASaveReadsThePreviewAgain() {
        val (state, files, editor) = opened()
        editor.document!!.userEdit(0, 0, "x"); editor.touch()
        editor.save()
        val before = files.calls.count { it.startsWith("readText") }
        state.closeEditor()
        assertNull(state.editor)
        assertEquals(before + 1, files.calls.count { it.startsWith("readText") })
    }
}
