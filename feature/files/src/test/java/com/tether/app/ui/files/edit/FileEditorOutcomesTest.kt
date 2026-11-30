package com.tether.app.ui.files.edit

import com.tether.app.client.DiskVersion
import com.tether.app.client.EditOpen
import com.tether.app.client.EditRead
import com.tether.app.client.EditSave
import com.tether.app.client.FileEditCopy
import com.tether.app.ui.files.FakeFiles
import com.tether.app.ui.files.FilesFixtures.ROOT
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What each save outcome, the guard, Discard / Reload with Undo, Save a copy and New file do to the buffer. */
class FileEditorOutcomesTest {
    private val path = "$ROOT/app.yaml"
    private val token = "a".repeat(64)
    private val disk = DiskVersion("c".repeat(64), 9, "2")

    private fun read(text: String, eol: String = "lf", sha: String = token) =
        EditRead(path, path, false, text.length.toLong(), "1", sha, eol, false, text.endsWith("\n"), 420, text)

    private class Rig(val files: FakeFiles, val editor: FileEditorState)

    private fun rig(text: String = "a: 1\nb: 2\n", eol: String = "lf"): Rig {
        val files = FakeFiles()
        files.editOpens[path] = EditOpen.Ok(read(text, eol))
        val editor = FileEditorState(files, path, "app.yaml", text.length.toLong(), CoroutineScope(Dispatchers.Unconfined), clock = { java.time.LocalTime.of(14, 33) }).also { it.open() }
        return Rig(files, editor)
    }

    /** A 5 MiB text is cut and encoded off the main thread: wait for it. */
    private fun awaitUntil(cond: () -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (!cond() && System.currentTimeMillis() < end) Thread.sleep(10)
        assertTrue("timed out", cond())
    }

    private fun Rig.type(at: Int = 0, s: String = "x") {
        editor.document!!.userEdit(at, at, s)
        editor.touch()
    }

    // ---- the guard ----------------------------------------------------------------------------

    @Test fun backWithUnsavedEditsAsksFirstAndNeverLeaves() {
        val r = rig(); r.type()
        var left = 0
        r.editor.back { left++ }
        assertEquals("the guard blocks the close", 0, left)
        assertTrue(r.editor.guardOpen)
        // Back on the guard is Keep editing: still here, edits intact.
        r.editor.back { left++ }
        assertFalse(r.editor.guardOpen)
        assertEquals(0, left)
        assertEquals("xa: 1\nb: 2\n", r.editor.document!!.text())
    }

    @Test fun backOnACleanEditorLeavesAtOnce() {
        val r = rig()
        var left = 0
        r.editor.back { left++ }
        assertEquals(1, left)
        assertFalse(r.editor.guardOpen)
    }

    @Test fun leaveWithoutSavingLeavesAndSaveAndLeaveSavesFirst() {
        val a = rig(); a.type()
        var left = 0
        a.editor.back { left++ }
        a.editor.leaveWithoutSaving()
        assertEquals(1, left)
        assertTrue("nothing was written", a.files.savedEdits.isEmpty())

        val b = rig(); b.type()
        b.editor.back { left++ }
        b.editor.saveAndLeave()
        assertEquals(2, left)
        assertEquals("xa: 1\nb: 2\n", String(b.files.savedEdits.single().body))
    }

    @Test fun saveAndLeaveThatConflictsStaysAndShowsTheSheetWithEveryEdit() {
        val r = rig(); r.type()
        var left = 0
        r.files.editSaves += EditSave.Conflict("This file changed on disk since you opened it.", disk, "disk\n", null)
        r.editor.back { left++ }
        r.editor.saveAndLeave()
        assertEquals(0, left)
        assertFalse(r.editor.guardOpen)
        assertTrue(r.editor.sheetOpen)
        assertEquals("xa: 1\nb: 2\n", r.editor.document!!.text())
    }

    // ---- conflict, gone, error ----------------------------------------------------------------

    @Test fun aConflictKeepsEveryEditOpensTheSheetAndDismissingLeavesTheBandWithSaveOff() {
        val r = rig(); r.type()
        r.files.editSaves += EditSave.Conflict("This file changed on disk since you opened it.", disk, "disk\n", null)
        r.editor.save()
        assertTrue(r.editor.sheetOpen)
        assertTrue(r.editor.blocked)
        assertEquals("xa: 1\nb: 2\n", r.editor.document!!.text())
        assertTrue(r.editor.dirty)
        r.editor.back { error("left") }
        assertFalse("Back dismisses the sheet", r.editor.sheetOpen)
        assertTrue("and keeps the choice waiting", r.editor.blocked)
        // Ctrl+S / Save reopen the choices; nothing is written blind.
        r.editor.saveOrChoose()
        assertTrue(r.editor.sheetOpen)
        assertEquals(1, r.files.savedEdits.size)
    }

    @Test fun saveOverItSendsTheDiskTokenTheConflictReturnedAndASecondConflictComesBack() {
        val r = rig(); r.type()
        r.files.editSaves += EditSave.Conflict("c", disk, "disk\n", null)
        r.editor.save()
        r.files.editSaves += EditSave.Conflict("c", DiskVersion("d".repeat(64), 9, "3"), "disk2\n", null)
        r.editor.saveOver()
        assertEquals(disk.sha256, r.files.savedEdits.last().force)
        assertTrue("the disk moved again: the choice returns", r.editor.sheetOpen)
        assertEquals("d".repeat(64), (r.editor.lastSave as EditSave.Conflict).current.sha256)
        r.editor.saveOver()
        assertEquals("d".repeat(64), r.files.savedEdits.last().force)
        assertFalse(r.editor.blocked)
        assertFalse(r.editor.dirty)
        assertEquals("Saved over the changed file at 14:33", r.editor.snack)
    }

    @Test fun anOkSaveSaysTheTimeAndWhatWasKept() {
        val r = rig(); r.type()
        r.editor.save()
        assertEquals("Saved at 14:33 \u00B7 line endings and file mode kept", r.editor.snack)
    }

    @Test fun anInPlaceSaveSaysSo() {
        val r = rig(); r.type()
        r.files.editSaves += EditSave.Ok("f".repeat(64), 5, "1", 420, true, path)
        r.editor.save()
        assertEquals("Saved at 14:33 \u00B7 written in place to keep its links and owner", r.editor.snack)
    }

    @Test fun goneKeepsEveryEditAndSaveToTheSamePathCreatesWithoutABase() {
        val r = rig(); r.type()
        r.files.editSaves += EditSave.Gone("This file was deleted or moved since you opened it.")
        r.editor.save()
        assertTrue(r.editor.sheetOpen)
        assertTrue(r.editor.blocked)
        assertEquals("xa: 1\nb: 2\n", r.editor.document!!.text())
        r.editor.saveToSamePath()
        val sent = r.files.savedEdits.last()
        assertTrue(sent.create)
        assertNull(sent.base)
        assertFalse(r.editor.dirty)
        // The web's words for it (components/file-edit-panel.tsx saveToSamePath).
        assertEquals("Saved at 14:33 \u00B7 the file was created again", r.editor.snack)
    }

    @Test fun aSaveErrorKeepsTheEditsAndSaveStaysTheRetry() {
        val r = rig(); r.type()
        r.files.editSaves += EditSave.Error("The disk is full.")
        r.editor.save()
        assertEquals("The disk is full.", r.editor.saveRow)
        assertEquals("The disk is full. Your edits are still here.", errorBody(r.editor.saveRow!!))
        assertFalse("an error is not a choice", r.editor.blocked)
        assertTrue(r.editor.dirty)
        r.editor.save()
        assertEquals(2, r.files.savedEdits.size)
        assertFalse(r.editor.dirty)
    }

    @Test fun theNetworkSentenceIsNotGivenASecondEditsSentence() {
        assertEquals(FileEditCopy.NETWORK, errorBody(FileEditCopy.NETWORK))
    }

    @Test fun aTextOverTheLimitIsRefusedBeforeAnyRequestAndKeepsTheEdits() {
        val big = "x".repeat(5 * 1024 * 1024)
        val r = rig(big)
        awaitUntil { r.editor.document != null }
        r.type(0, "y")
        r.editor.save()
        awaitUntil { r.editor.lastSave != null }
        assertTrue(r.files.savedEdits.isEmpty())
        assertEquals(FileEditCopy.TOO_LARGE, r.editor.saveRow)
        assertTrue(r.editor.lastSave is EditSave.TooLarge)
        assertEquals(big.length + 1, r.editor.document!!.length)
    }

    // ---- Discard and Reload with Undo ---------------------------------------------------------

    @Test fun undoAfterDiscardRestoresTheExactDocumentEvenAfterTypingMore() {
        val r = rig(); r.type(0, "xyz"); r.type(4, "Q")
        val edits = r.editor.document!!.text()
        r.editor.discard()
        assertEquals("a: 1\nb: 2\n", r.editor.document!!.text())
        assertEquals("Changes discarded.", r.editor.snack)
        val undo = r.editor.snackUndo
        assertNotNull(undo)
        r.type(0, "ZZ")
        undo!!.invoke()
        assertEquals(edits, r.editor.document!!.text())
        assertTrue(r.editor.dirty)
    }

    @Test fun reloadFromDiskTakesTheDiskTextAndUndoBringsTheEditsBackAgainstTheNewBase() {
        val r = rig(); r.type()
        val newDisk = "a: 9\nz: 0\n"
        r.files.editOpens[path] = EditOpen.Ok(read(newDisk, sha = "e".repeat(64)))
        r.editor.reloadFromDisk()
        assertEquals(newDisk, r.editor.document!!.text())
        assertFalse(r.editor.dirty)
        assertEquals("e".repeat(64), r.editor.baseToken)
        assertEquals("Reloaded from disk. Your edits were replaced.", r.editor.snack)
        r.editor.snackUndo!!.invoke()
        assertEquals("xa: 1\nb: 2\n", r.editor.document!!.text())
        assertTrue("unsaved against the new base", r.editor.dirty)
        assertEquals(newDisk, r.editor.document!!.baselineText())
        assertEquals("e".repeat(64), r.editor.baseToken)
    }

    @Test fun reloadFromDiskOnACleanBufferHasNothingToUndo() {
        val r = rig()
        r.files.editOpens[path] = EditOpen.Ok(read("new\n", sha = "e".repeat(64)))
        r.editor.reloadFromDisk()
        assertEquals("new\n", r.editor.document!!.text())
        assertNull(r.editor.snackUndo)
    }

    @Test fun aReloadThatFindsTheFileGoneKeepsTheEditsAndOpensTheGoneChoices() {
        val r = rig(); r.type()
        r.files.editOpens[path] = EditOpen.Gone("That file is gone.")
        r.editor.reloadFromDisk()
        assertEquals("xa: 1\nb: 2\n", r.editor.document!!.text())
        assertTrue(r.editor.sheetOpen)
    }

    // ---- Save a copy and New file -------------------------------------------------------------

    @Test fun saveACopyWritesANewPathLeavesTheOriginalAndShowsTheCopyClean() {
        val r = rig(); r.type()
        r.editor.openCopyPrompt()
        assertEquals("app.edited.yaml", r.editor.namePrompt!!.value)
        r.editor.submitNamePrompt()
        val sent = r.files.savedEdits.single()
        assertEquals("$ROOT/app.edited.yaml", sent.path)
        assertTrue(sent.create)
        assertNull(sent.base)
        assertEquals("app.edited.yaml", r.editor.name)
        assertFalse(r.editor.dirty)
        assertEquals("Saved as app.edited.yaml. The original is unchanged.", r.editor.snack)
        assertTrue(r.editor.listingStale)
        assertTrue("no request ever wrote the original path", r.files.savedEdits.none { it.path == path })
    }

    @Test fun theCopyNameSkipsNamesThatAreTakenAndAnExistingNameIsRefusedWithTheServersText() {
        val r = rig(); r.type()
        r.files.takenPaths += "$ROOT/app.edited.yaml"
        r.editor.openCopyPrompt()
        assertEquals("app.edited-2.yaml", r.editor.namePrompt!!.value)
        r.editor.updateNamePrompt("taken.yaml")
        r.files.editSaves += EditSave.Exists("A file with that name already exists.")
        r.editor.submitNamePrompt()
        assertEquals("A file with that name already exists.", r.editor.namePrompt!!.error)
        assertTrue("the edits and the original name stay", r.editor.dirty)
        assertEquals("app.yaml", r.editor.name)
        r.editor.updateNamePrompt("a/b.yaml")
        r.editor.submitNamePrompt()
        assertEquals("A file name cannot contain a slash.", r.editor.namePrompt!!.error)
        assertEquals(1, r.files.savedEdits.size)
    }

    @Test fun newFileCreatesThenOpensTheEmptyFileLabelledNewFile() {
        val r = rig()
        val fresh = "$ROOT/notes.md"
        r.files.editOpens[fresh] = EditOpen.Ok(EditRead(fresh, fresh, false, 0, "1", "b".repeat(64), "none", false, false, 420, ""))
        r.editor.requestNewFile()
        assertEquals(EditorPromptKind.NewFile, r.editor.namePrompt!!.kind)
        r.editor.updateNamePrompt("notes.md")
        r.editor.submitNamePrompt()
        assertTrue(r.files.calls.any { it == "touch $ROOT notes.md" })
        assertEquals("notes.md", r.editor.name)
        assertTrue(r.editor.isNew)
        assertEquals("", r.editor.document!!.text())
        assertTrue(r.editor.listingStale)
    }

    @Test fun newFileOverUnsavedEditsAsksFirst() {
        val r = rig(); r.type()
        r.editor.requestNewFile()
        assertTrue(r.editor.guardOpen)
        assertNull(r.editor.namePrompt)
        r.editor.keepEditing()
        assertEquals("xa: 1\nb: 2\n", r.editor.document!!.text())
    }
}
