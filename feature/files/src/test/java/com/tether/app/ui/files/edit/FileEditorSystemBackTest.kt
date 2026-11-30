package com.tether.app.ui.files.edit

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.tether.app.client.EditOpen
import com.tether.app.client.EditRead
import com.tether.app.client.EditRoute
import com.tether.app.client.FilesResult
import com.tether.app.ui.files.FakeFiles
import com.tether.app.ui.files.FakePlatform
import com.tether.app.ui.files.FileBrowserState
import com.tether.app.ui.files.FilesFixtures
import com.tether.app.ui.files.FilesFixtures.ROOT
import com.tether.app.ui.files.LocalSvgDispatcher
import com.tether.app.ui.files.WorkspaceFileBrowser
import com.tether.app.ui.theme.LocalReducedMotion
import com.tether.app.ui.theme.ThemeMode
import com.tether.app.ui.theme.TetherTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** System Back through the real file browser host: a dirty editor asks first; it never closes on the press. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class FileEditorSystemBackTest {
    @get:Rule val rule = createComposeRule()

    @Test fun systemBackOnADirtyEditorShowsTheGuardAndKeepsTheEditor() {
        val entry = FilesFixtures.file("app.yaml", 10)
        val files = FakeFiles().apply {
            editRouteAnswer = EditRoute.Present
            listings[ROOT] = FilesResult.Ok(FilesFixtures.listing(entries = listOf(entry)))
            texts[entry.path] = FilesResult.Ok("a: 1\n")
            editOpens[entry.path] = EditOpen.Ok(EditRead(entry.path, entry.path, false, 5, "1", "a".repeat(64), "lf", false, true, 420, "a: 1\n"))
        }
        val state = FileBrowserState(files, FakePlatform(), CoroutineScope(Dispatchers.Unconfined)).apply {
            cwd = ROOT
            open()
            selectFile(entry)
            openEditor(entry)
        }
        state.editor!!.document!!.userEdit(0, 0, "x")
        state.editor!!.touch()
        rule.setContent {
            TetherTheme(ThemeMode.Light) {
                CompositionLocalProvider(LocalReducedMotion provides true, LocalSvgDispatcher provides Dispatchers.Unconfined) { WorkspaceFileBrowser(state) }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(FileEditorTags.Back).assertIsDisplayed()
        // The real Back press, through the platform: it reaches the editor's window, not a dispatcher called by hand.
        androidx.test.espresso.Espresso.pressBack()
        rule.waitForIdle()
        rule.onNodeWithTag(FileEditorSheetTags.Guard).fetchSemanticsNode()
        assertNotNull("the editor stays open behind the guard", state.editor)
        assertEquals("xa: 1\n", state.editor!!.document!!.text())
        // Back on the guard is Keep editing.
        androidx.test.espresso.Espresso.pressBack()
        rule.waitForIdle()
        rule.onNodeWithTag(FileEditorSheetTags.Guard).assertDoesNotExist()
        assertNotNull(state.editor)
    }
}
