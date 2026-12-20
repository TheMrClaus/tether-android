package com.tether.app.ui.files

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import com.tether.app.client.MAX_EDIT_BYTES
import com.tether.app.client.WorkspaceFileEntry
import com.tether.app.client.FilesResult
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.mode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.performClick
import com.tether.app.client.WorkspaceFiles
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** L7b D3-19..26 behaviour on the phone layout (w390) and the row popup's rules. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-xhdpi")
class PhoneFilesTest {
    @get:Rule val rule = createComposeRule()

    private fun opened(entries: List<WorkspaceFileEntry>? = null, dir: String = FilesFixtures.ROOT): FileBrowserState {
        val files = FakeFiles().apply {
            listings[dir] = FilesResult.Ok(if (entries == null) FilesFixtures.listing(dir) else FilesFixtures.listing(dir, entries))
        }
        return FileBrowserState(files, FakePlatform(), CoroutineScope(Dispatchers.Unconfined)).apply { cwd = dir; open() }
    }

    private fun show(state: FileBrowserState) {
        rule.setContent { TetherTheme(TetherSkin.Studio.mode) { FileBrowserFrame(state, onClose = {}, onUpload = {}, env = FilesFixtures.env) } }
        rule.waitForIdle()
    }

    @Test fun theTitleBandShowsTheFolderAndTheItemCount() {
        show(opened())
        rule.onNodeWithText("Workspace files").assertIsDisplayed()
        rule.onNodeWithText("parity-app · 4 items").assertIsDisplayed()
    }

    @Test fun theFooterShowsThePathAndTheFolderAndFileCounts() {
        val state = opened()
        show(state)
        rule.onNodeWithTag(FileBrowserTags.ListFooter).assertIsDisplayed()
        rule.onNodeWithTag(FileBrowserTags.ListFooterCounts).assertTextEquals(FileListView.footerCounts(state.listing!!.entries))
        rule.onNodeWithTag(FileBrowserTags.ListFooterPath).assertIsDisplayed()
    }

    @Test fun upIsDisabledAtTheRoot() {
        show(opened(dir = "/"))
        rule.onNodeWithTag(PhoneFileTags.Up).assertIsNotEnabled()
    }

    @Test fun upIsEnabledInAFolder() {
        show(opened())
        rule.onNodeWithTag(PhoneFileTags.Up).assertIsEnabled()
    }

    @Test fun aLongPathCollapsesToTheEllipsisAndTheLastTwoCrumbs() {
        show(opened())
        rule.onNodeWithContentDescription("Show full path").assertIsDisplayed()
        rule.onNodeWithText("main").assertDoesNotExist()
        rule.onNodeWithText("parity-app").assertIsDisplayed()
        rule.onNodeWithContentDescription("Show full path").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("tmp").assertIsDisplayed()
    }

    @Test fun theExpandedPathStaysExpandedAcrossFolders() {
        val s = opened()
        show(s)
        s.toggleCrumbs()
        s.loadDirectory(FilesFixtures.ROOT)
        assertTrue(s.crumbsExpanded)
    }

    @Test fun aFilterWithNoMatchShowsTheStateAndClearFilterRestoresTheList() {
        val s = opened()
        show(s)
        rule.onNodeWithTag(PhoneFileTags.Filter).performTextInput("zzz")
        rule.waitForIdle()
        rule.onNodeWithText("No items match “zzz”.").assertIsDisplayed()
        rule.onNodeWithText("Clear filter").performClick()
        rule.waitForIdle()
        assertEquals("", s.filter)
        rule.onNodeWithText("README.md").assertIsDisplayed()
    }

    @Test fun theFilterClearsOnEveryFolderLoadAndTheSortStays() {
        val s = opened()
        s.updateFilter("rea")
        s.selectSort(FileSort.Size)
        s.loadDirectory(FilesFixtures.ROOT)
        assertEquals("", s.filter)
        assertEquals(FileSort.Size, s.sort)
    }

    @Test fun uploadIsPrimaryAndDisabledWhileUploading() {
        val files = FakeFiles().apply {
            listings[FilesFixtures.ROOT] = FilesResult.Ok(FilesFixtures.listing())
            gates["upload"] = kotlinx.coroutines.CompletableDeferred()
        }
        val s = FileBrowserState(files, FakePlatform(), CoroutineScope(Dispatchers.Unconfined)).apply { cwd = FilesFixtures.ROOT; open() }
        s.upload(listOf(PickedUpload("photo.png", bytesSource(byteArrayOf(1)))))
        show(s)
        rule.onNodeWithText("Uploading…").assertIsNotEnabled()
    }

    @Test fun theMoreKeyOpensThePopupWithTheNameAndTheItems() {
        show(opened())
        rule.onNodeWithContentDescription("Actions for README.md").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(PhoneFileTags.item(FileAction.Rename)).assertIsDisplayed()
        rule.onNodeWithTag(PhoneFileTags.item(FileAction.Delete)).assertIsDisplayed()
    }

    @Test fun thePopupOffersEditOnlyForTextUnderFiveMiBAndSaveShareOnlyForFiles() {
        val h = FileActionHandlers({}, {})
        fun e(n: String, size: Long, dir: Boolean = false) = WorkspaceFileEntry(n, "/w/$n", size, 1.0, dir)
        assertEquals(
            listOf(FileAction.Edit, FileAction.Rename, FileAction.Copy, FileAction.Move, FileAction.Save, FileAction.Share, FileAction.Delete),
            fileActionsFor(e("a.ts", 10), h),
        )
        assertFalse(FileAction.Edit in fileActionsFor(e("a.ts", MAX_EDIT_BYTES + 1), h))
        assertFalse(FileAction.Edit in fileActionsFor(e("a.png", 10), h))
        assertEquals(listOf(FileAction.Rename, FileAction.Copy, FileAction.Move, FileAction.Delete), fileActionsFor(e("d", 0, dir = true), h))
        assertTrue(FileAction.Edit in fileActionsFor(e("a.ts", MAX_EDIT_BYTES.toLong()), h))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun copiedShowsForOneAndAHalfSecondsThenGoes() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val s = FileBrowserState(FakeFiles(), FakePlatform(), CoroutineScope(dispatcher))
        s.markPathCopied()
        assertTrue(s.copiedPath)
        advanceTimeBy(1_400)
        runCurrent()
        assertTrue(s.copiedPath)
        advanceTimeBy(200)
        runCurrent()
        assertFalse(s.copiedPath)
    }

    @Test fun theFilterFieldDrawsTheTwoDpFocusFrameOnlyWhileFocused() {
        show(opened())
        fun frame() = rule.onNodeWithTag(PhoneFileTags.FilterFrame).fetchSemanticsNode().config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.StateDescription)
        org.junit.Assert.assertEquals("plain", frame())
        rule.onNodeWithTag(PhoneFileTags.Filter).performClick()
        rule.waitForIdle()
        org.junit.Assert.assertEquals("framed", frame())
    }

    @Test fun thePreviewHeaderGroupsTheLineCountLike1234Lines() {
        val dir = FilesFixtures.ROOT
        val entry = FilesFixtures.file("big.ts", 2468)
        val files = FakeFiles().apply {
            listings[dir] = FilesResult.Ok(FilesFixtures.listing(dir, listOf(entry)))
            texts[entry.path] = FilesResult.Ok("x\n".repeat(1234))
        }
        val s = FileBrowserState(files, FakePlatform(), CoroutineScope(Dispatchers.Unconfined)).apply { cwd = dir; open() }
        s.selectFile(entry)
        show(s)
        rule.onNodeWithText("2.4 KB · 1,234 lines", substring = true).assertIsDisplayed()
    }

    @Test fun aNotUtf8FileShowsTheViewOnlyFooterAndNoEditKey() {
        val dir = FilesFixtures.ROOT
        val entry = FilesFixtures.file("odd.txt", 10)
        val base = FakeFiles().apply { listings[dir] = FilesResult.Ok(FilesFixtures.listing(dir, listOf(entry))) }
        val files = object : WorkspaceFiles by base {
            override suspend fun readTextChecked(path: String, listedSize: Long) = FilesResult.Ok(com.tether.app.client.TextRead("a\uFFFDb", notUtf8 = true))
            override suspend fun editRoute() = com.tether.app.client.EditRoute.Present
        }
        val s = FileBrowserState(files, FakePlatform(), CoroutineScope(Dispatchers.Unconfined)).apply { cwd = dir; open() }
        s.selectFile(entry)
        show(s)
        rule.onNodeWithText("View only · not UTF-8").assertIsDisplayed()
        rule.onNodeWithTag(PhoneFileTags.Edit).assertDoesNotExist()
    }
}
