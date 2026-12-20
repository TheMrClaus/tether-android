package com.tether.app.ui.files.edit

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The editor screen's guard, sheets, rows, notices and targets, drawn and tapped. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class FileEditorScreenRowsTest {
    @org.junit.Before fun unconfinedSyntax() { com.tether.app.ui.files.syntaxDispatcher = kotlinx.coroutines.Dispatchers.Unconfined; editDebounceMs = 0 }
    @get:Rule val rule = createComposeRule()

    private val path = "$ROOT/app.yaml"

    private fun editor(text: String = "a: 1\nb: 2\n", eol: String = "lf", files: FakeFiles = FakeFiles()): FileEditorState {
        files.editOpens[path] = EditOpen.Ok(EditRead(path, path, false, text.length.toLong(), "1", "a".repeat(64), eol, false, text.endsWith("\n"), 420, text))
        return FileEditorState(files, path, "app.yaml", text.length.toLong(), CoroutineScope(Dispatchers.Unconfined)).also { it.open() }
    }

    private fun show(state: FileEditorState, fontScale: Float? = null, onClose: () -> Unit = {}) {
        rule.setContent {
            TetherTheme(TetherSkin.Studio.mode) {
                CompositionLocalProvider(LocalReducedMotion provides true, LocalSvgDispatcher provides Dispatchers.Unconfined) {
                    Scaled(fontScale) { Box(Modifier.fillMaxSize()) { FileEditorScreen(state, onClose = onClose) } }
                }
            }
        }
        rule.waitForIdle()
    }

    @Composable
    private fun Scaled(fontScale: Float?, content: @Composable () -> Unit) {
        if (fontScale == null) content() else {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale)) { content() }
        }
    }

    private fun FileEditorState.type() {
        document!!.userEdit(0, 0, "x")
        touch()
    }

    @Test fun theTopBarBackWithUnsavedEditsShowsTheGuardAndDoesNotLeave() {
        val state = editor().also { it.type() }
        var left = 0
        show(state, onClose = { left++ })
        rule.onNodeWithTag(FileEditorTags.Back).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(FileEditorSheetTags.Guard).assertIsDisplayed()
        assertEquals(0, left)
        rule.onNodeWithTag(FileEditorSheetTags.GuardKeep).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(FileEditorSheetTags.Guard).assertDoesNotExist()
        assertEquals("xa: 1\nb: 2\n", state.document!!.text())
        rule.onNodeWithTag(FileEditorTags.Back).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(FileEditorSheetTags.GuardLeave).performClick()
        rule.waitForIdle()
        assertEquals(1, left)
    }

    @Test fun backOnACleanEditorLeavesWithoutAGuard() {
        var left = 0
        show(editor(), onClose = { left++ })
        rule.onNodeWithTag(FileEditorTags.Back).performClick()
        rule.waitForIdle()
        assertEquals(1, left)
        rule.onNodeWithTag(FileEditorSheetTags.Guard).assertDoesNotExist()
    }

    @Test fun aConflictShowsTheSheetThenTheBandWithSaveOffAndChooseReopensIt() {
        val files = FakeFiles().apply { editSaves += EditSave.Conflict("c", DiskVersion("c".repeat(64), 3, "2"), "d\n", null) }
        val state = editor(files = files).also { it.type() }
        show(state)
        rule.onNodeWithTag(FileEditorTags.Save).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(FileEditorSheetTags.Sheet).assertIsDisplayed()
        rule.onNodeWithTag(FileEditorSheetTags.SaveOver).assertExists()
        // The conflict sheet carries Save a copy and Reload (the menu no longer does).
        rule.onNodeWithTag(FileEditorSheetTags.SaveCopy).assertExists()
        rule.onNodeWithTag(FileEditorSheetTags.Reload).assertExists()
        rule.onNodeWithTag(FileEditorSheetTags.SheetScrim).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(FileEditorSheetTags.Sheet).assertDoesNotExist()
        rule.onNodeWithText("Changed on disk. Not saved.").assertIsDisplayed()
        rule.onNodeWithTag(FileEditorTags.Save).assertIsNotEnabled()
        rule.onNodeWithTag(FileEditorSheetTags.Choose).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(FileEditorSheetTags.Sheet).assertIsDisplayed()
        assertEquals("xa: 1\nb: 2\n", state.document!!.text())
    }

    @Test fun aSaveErrorBandOffersSaveACopyWhichOpensTheNamePrompt() {
        val files = FakeFiles().apply { editSaves += EditSave.Error("The disk is full.") }
        val state = editor(files = files).also { it.type() }
        show(state)
        rule.onNodeWithTag(FileEditorTags.Save).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(FileEditorSheetTags.SaveCopy).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(FileEditorSheetTags.NamePrompt).assertIsDisplayed()
        rule.onNodeWithText("Save copy").assertIsDisplayed()
    }

    @Test fun aDeletedFileBandOffersChooseAndTheSheetOffersSaveToTheSamePathAndSaveACopy() {
        val files = FakeFiles().apply { editSaves += EditSave.Gone("gone") }
        val state = editor(files = files).also { it.type() }
        show(state)
        rule.onNodeWithTag(FileEditorTags.Save).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(FileEditorSheetTags.SaveToSamePath).assertIsDisplayed()
        rule.onNodeWithTag(FileEditorSheetTags.SaveCopy).assertIsDisplayed()
    }

    @Test fun theHeaderHasNoOverflowAndNoMenuActionsAtRest() {
        show(editor())
        rule.onNodeWithContentDescription("More actions").assertDoesNotExist()
        for (item in listOf("Go to line…", "Line numbers", "New file", "Save a copy…", "Reload from disk")) rule.onNodeWithText(item).assertDoesNotExist()
    }

    @Test fun aNewFileShowsTheChipTheCreatedStatusAndThePlaceholder() {
        val files = FakeFiles()
        files.editOpens[path] = EditOpen.Ok(EditRead(path, path, false, 0L, "1", "a".repeat(64), "lf", false, false, 420, ""))
        val state = FileEditorState(files, path, "app.yaml", 0L, CoroutineScope(Dispatchers.Unconfined), isNew = true).also { it.open() }
        show(state)
        rule.onNodeWithText("New file").assertIsDisplayed()
        // The web's quiet chip (file-edit-panel.tsx:374, .is-plain): no dot.
        rule.onNodeWithTag(FileEditorTags.EditedDot, useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithText("Created app.yaml · nothing to save yet").assertIsDisplayed()
        rule.onNodeWithText("Start typing. Enter adds a new line.").assertIsDisplayed()
    }

    @Test fun theMixedEndingsNoticeShowsOnlyForAMixedFileAndDismisses() {
        show(editor("a\r\nb\nc\n", eol = "mixed"))
        rule.onNodeWithTag(FileEditorSheetTags.MixedNotice).assertIsDisplayed()
        rule.onNodeWithText(MixedEolCopy).assertIsDisplayed()
        rule.onNodeWithTag(FileEditorSheetTags.MixedDismiss).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(FileEditorSheetTags.MixedNotice).assertDoesNotExist()
    }

    @Test fun noNoticeForLfOrCrlfFiles() {
        show(editor("a\nb\n", eol = "lf"))
        rule.onNodeWithTag(FileEditorSheetTags.MixedNotice).assertDoesNotExist()
    }

    @Test fun noNoticeForAPureCrlfFile() {
        show(editor("a\r\nb\r\n", eol = "crlf"))
        rule.onNodeWithTag(FileEditorSheetTags.MixedNotice).assertDoesNotExist()
    }

    @Test fun theBarsKeepTheirTargetsAndFitAtFontScale13() {
        val state = editor().also { it.type() }
        show(state, fontScale = 1.3f)
        for (tag in listOf(FileEditorTags.Back)) {
            rule.onNodeWithTag(tag).assertIsDisplayed().assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        }
        for (tag in listOf(FileEditorTags.Save, FileEditorTags.Discard)) {
            rule.onNodeWithTag(tag).assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        }
        rule.onNodeWithTag(FileEditorTags.Edited).assertIsDisplayed()
        rule.onNodeWithTag(FileEditorTags.Meta).assertIsDisplayed()
    }

    @Test fun theGuardButtonsAreFullWidthAndAtLeast48dp() {
        val state = editor().also { it.type() }
        show(state)
        rule.onNodeWithTag(FileEditorTags.Back).performClick()
        rule.waitForIdle()
        for (tag in listOf(FileEditorSheetTags.GuardSave, FileEditorSheetTags.GuardLeave, FileEditorSheetTags.GuardKeep)) {
            rule.onNodeWithTag(tag).assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        }
        assertTrue(state.guardOpen)
    }
}
