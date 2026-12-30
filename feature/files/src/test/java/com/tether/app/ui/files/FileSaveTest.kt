package com.tether.app.ui.files

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.tether.app.client.ConnectionState
import com.tether.app.client.FilesResult
import com.tether.app.client.WorkspaceFiles
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** W133: Save to device streams into the chosen document, says how far it is, and outlives the screen. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class FileSaveTest {
    private class Docs(var out: OutputStream = ByteArrayOutputStream()) : DocumentTarget {
        var opened = false
        var deleted = false
        var name: String? = null
        var size: Long? = 0
        val grants = mutableListOf<String>()
        override fun hold(uri: Uri) {
            grants += "hold"
        }
        override fun release(uri: Uri) {
            grants += "release"
        }
        override fun nameOf(uri: Uri): String? = name
        override fun sizeOf(uri: Uri): Long? = size
        override fun openForWrite(uri: Uri, truncate: Boolean): OutputStream = out.also { opened = true }
        override fun delete(uri: Uri) {
            deleted = true
        }
    }

    private val docs = Docs()
    private val platform = AndroidBrowserPlatform(ApplicationProvider.getApplicationContext(), docs, background = { it() })
    private val entry = FilesFixtures.file("clip.mp4", 8)
    private val target = Uri.parse("content://docs.example/document/1")

    private fun files(body: suspend (maxBytes: Long, sink: OutputStream) -> FilesResult<Long>): WorkspaceFiles =
        object : WorkspaceFiles by FakeFiles() {
            override suspend fun download(path: String, maxBytes: Long, sink: OutputStream) = body(maxBytes, sink)
        }

    @Test fun theBytesGoIntoTheDocumentAsTheyArriveWithNoCapAndAPercent() = runBlocking {
        val seen = mutableListOf<Int?>()
        var cap = 0L
        var midway = 0
        val source = files { max, sink ->
            cap = max
            (sink as com.tether.app.client.DeclaredLengthSink).declaredLength(8)
            sink.write(ByteArray(4) { 1 })
            midway = (docs.out as ByteArrayOutputStream).size()
            sink.write(ByteArray(4) { 2 })
            FilesResult.Ok(8L)
        }
        assertEquals(FilesResult.Ok(8L), platform.saveTo(source, entry, target) { seen += it })
        assertEquals(Long.MAX_VALUE, cap)
        assertEquals(4, midway)
        assertEquals(listOf<Int?>(0, 50, 100), seen)
    }

    @Test fun aDownloadThatStopsPartWayDeletesThePartialFile() = runBlocking {
        val source = files { _, sink ->
            sink.write(1)
            FilesResult.Failed("gone", unreachable = true)
        }
        platform.saveTo(source, entry, target)
        assertTrue(docs.deleted)
    }

    @Test fun aFullDiskSaysSoAndLeavesNoFile() = runBlocking {
        docs.out = object : OutputStream() {
            override fun write(b: Int) = throw IOException("write failed: ENOSPC (No space left on device)")
        }
        // The HTTP client folds a sink's IOException into its own failure, as the real one does.
        val source = files { _, sink ->
            try {
                sink.write(1)
                FilesResult.Ok(1L)
            } catch (_: IOException) {
                FilesResult.Failed("gone", unreachable = true)
            }
        }
        assertEquals(FilesResult.Failed(AndroidBrowserPlatform.DISK_FULL), platform.saveTo(source, entry, target))
        assertTrue(docs.deleted)
    }

    @Test fun theSavedNameIsTheOneChosenInTheDialogWhenTheProviderTellsIt() = runBlocking {
        assertNull(platform.savedName(target))
        docs.name = "holiday (1).mp4"
        assertEquals("holiday (1).mp4", platform.savedName(target))
        docs.name = " "
        assertNull(platform.savedName(target))
    }

    private fun stopsPartWay() = files { _, sink ->
        sink.write(1)
        FilesResult.Failed("gone")
    }

    @Test fun aFailedOverwriteKeepsTheExistingFileAndSaysSo() = runBlocking {
        docs.size = 120
        val result = platform.saveTo(stopsPartWay(), entry, target)
        assertFalse(docs.deleted)
        assertEquals(FilesResult.Failed("gone " + AndroidBrowserPlatform.LEFT_INCOMPLETE), result)
    }

    @Test fun aDocumentThatMayNotBeOursIsKeptAndSaidSo() = runBlocking {
        docs.size = null
        assertEquals(FilesResult.Failed("gone " + AndroidBrowserPlatform.LEFT_INCOMPLETE), platform.saveTo(stopsPartWay(), entry, target))
        val refused = files { _, _ -> FilesResult.Failed("no") }
        assertEquals(FilesResult.Failed("no " + AndroidBrowserPlatform.LEFT_UNKNOWN), platform.saveTo(refused, entry, target))
        assertFalse(docs.deleted)
    }

    private fun TestScope.saves() = FileSaves(CoroutineScope(StandardTestDispatcher(testScheduler)))

    @Test fun aSaveShowsItsPercentAndCancelRemovesThePartialFile() = runTest {
        val saves = saves()
        val source = files { _, sink ->
            (sink as com.tether.app.client.DeclaredLengthSink).declaredLength(4)
            sink.write(1)
            awaitCancellation()
        }
        val job = saves.start(platform, source, entry, target)
        advanceUntilIdle()
        // The platform writes on an IO thread.
        while (saves.running.value.firstOrNull()?.percent != 25) Thread.sleep(5)
        saves.cancel(saves.running.value.single().id)
        job.join()
        assertTrue(saves.running.value.isEmpty())
        assertTrue(docs.deleted)
    }

    @Test fun closingTheViewerDoesNotStopItsSave() = runTest {
        val saves = saves()
        val gate = CompletableDeferred<Unit>()
        val source = files { _, sink ->
            gate.await()
            sink.write(7)
            FilesResult.Ok(1L)
        }
        val job = saves.start(platform, source, entry, target)
        val viewer = FileViewerState(source, platform, this, saves)
        viewer.close()
        gate.complete(Unit)
        job.join()
        assertFalse(docs.deleted)
        assertArrayEquals(byteArrayOf(7), (docs.out as ByteArrayOutputStream).toByteArray())
        assertNull(saves.running.value.firstOrNull())
    }

    private fun oneByte() = files { _, sink ->
        sink.write(1)
        FilesResult.Ok(1L)
    }

    @Test fun aSaveNoScreenIsShowingIsToldAndKeptForTheNextScreenOnce() = runTest {
        val saves = saves()
        val told = mutableListOf<FinishedSave>()
        saves.onFinished = { told += it }
        saves.watch("viewer") { it == "/elsewhere" }
        saves.start(platform, oneByte(), entry, target).join()
        assertEquals(listOf(entry.name), told.map { it.name })
        assertEquals(told, saves.unseen.value)
        saves.seen(told.map { it.id })
        assertTrue(saves.unseen.value.isEmpty())
        saves.watch("viewer") { it == entry.path }
        saves.start(platform, oneByte(), entry, target).join()
        assertEquals("the notification is left either way", 2, told.size)
        assertTrue(saves.unseen.value.isEmpty())
    }

    @Test fun theViewerShowsItsOwnSaveAndAClosedOneLeavesItToTheApp() = runTest {
        val saves = saves()
        val file = FilesFixtures.file("notes.bin", 1)
        val viewer = FileViewerState(oneByte(), platform, this, saves)
        viewer.open(FileViewerRequest(file.path))
        saves.start(platform, oneByte(), file, target).join()
        assertTrue(saves.unseen.value.isEmpty())
        viewer.close()
        saves.start(platform, oneByte(), file, target).join()
        assertEquals(1, saves.unseen.value.size)
    }

    @Test fun anEmptyPathIsNeverRequestedAndTheDocumentIsLeftAlone() = runTest {
        val saves = saves()
        val source = files { _, _ -> throw AssertionError("requested") }
        val result = saves.start(platform, source, entry.copy(path = ""), target).await().getOrThrow()
        assertEquals(FilesResult.Failed(FileSaves.NOTHING_SAVED), result)
        assertFalse(docs.opened)
        assertFalse(docs.deleted)
        assertEquals(listOf<String?>(FileSaves.NOTHING_SAVED), saves.unseen.value.map { it.failure })
    }

    @Test fun aSignOutMidSaveStopsItSaysWhyAndKeepsWhatWasUnsaid() = runTest {
        val saves = saves()
        val told = mutableListOf<FinishedSave>()
        saves.onFinished = { told += it }
        saves.lost()
        val job = saves.start(platform, files { _, sink ->
            sink.write(1)
            awaitCancellation()
        }, entry, target)
        advanceUntilIdle()
        // The platform writes on an IO thread.
        while (!docs.opened) Thread.sleep(5)
        saves.cancelAll(FileSaves.SIGNED_OUT)
        job.join()
        assertTrue(docs.deleted)
        assertTrue(saves.running.value.isEmpty())
        assertEquals(listOf<String?>(FileSaves.NOTHING_SAVED, FileSaves.SIGNED_OUT), saves.unseen.value.map { it.failure })
        assertEquals(listOf(entry.name), told.drop(1).map { it.name })
    }

    @Test fun theGrantOnTheDocumentIsHeldFromTheStartToTheEnd() = runTest {
        val saves = saves()
        val gate = CompletableDeferred<Unit>()
        val source = files { _, sink ->
            gate.await()
            sink.write(7)
            FilesResult.Ok(1L)
        }
        val job = saves.start(platform, source, entry, target)
        assertEquals(listOf("hold"), docs.grants)
        gate.complete(Unit)
        job.join()
        assertEquals(listOf("hold", "release"), docs.grants)
    }

    @Test fun aCancelledOverwriteSaysTheFileMayBeIncomplete() = runTest {
        val saves = saves()
        docs.size = 120
        docs.name = "old.mp4"
        val job = saves.start(platform, files { _, sink ->
            sink.write(1)
            awaitCancellation()
        }, entry, target)
        advanceUntilIdle()
        while (!docs.opened) Thread.sleep(5)
        saves.cancel(saves.running.value.single().id)
        assertEquals(FilesResult.Failed(AndroidBrowserPlatform.LEFT_INCOMPLETE), job.await().getOrThrow())
        assertFalse(docs.deleted)
        assertEquals(listOf("old.mp4" to AndroidBrowserPlatform.LEFT_INCOMPLETE), saves.unseen.value.map { it.name to it.failure })
    }

    @Test fun aSaveRestoredAfterAColdStartWaitsForTheSignInThenSaves() = runTest {
        val saves = saves()
        val signIn = MutableStateFlow<Boolean?>(null)
        saves.signIn = signIn
        var started = 0
        saves.onStarted = { started++ }
        val job = saves.start(platform, oneByte(), entry, target)
        advanceTimeBy(29_000)
        runCurrent()
        assertFalse(docs.opened)
        assertEquals(1, started)
        assertEquals(listOf(entry.name), saves.running.value.map { it.name })
        signIn.value = true
        assertEquals(FilesResult.Ok(1L), job.await().getOrThrow())
        assertArrayEquals(byteArrayOf(1), (docs.out as ByteArrayOutputStream).toByteArray())
        assertFalse(docs.deleted)
    }

    @Test fun aSignInThatNeverLoadsIsSaidAndTheEmptyFileRemoved() = runTest {
        val saves = saves()
        saves.signIn = MutableStateFlow<Boolean?>(null)
        val job = saves.start(platform, files { _, _ -> throw AssertionError("requested") }, entry, target)
        advanceTimeBy(29_999)
        runCurrent()
        assertEquals(1, saves.running.value.size)
        assertEquals(FilesResult.Failed(FileSaves.SIGN_IN_SLOW), job.await().getOrThrow())
        assertEquals(30_000L, testScheduler.currentTime)
        assertTrue(docs.deleted)
        assertEquals(listOf<String?>(FileSaves.SIGN_IN_SLOW), saves.unseen.value.map { it.failure })
    }

    @Test fun aSaveFoundSignedOutSaysSoAtOnce() = runTest {
        val saves = saves()
        saves.signIn = MutableStateFlow<Boolean?>(false)
        val job = saves.start(platform, files { _, _ -> throw AssertionError("requested") }, entry, target)
        assertEquals(FilesResult.Failed(FileSaves.NOT_SIGNED_IN), job.await().getOrThrow())
        assertEquals(0L, testScheduler.currentTime)
        assertTrue(docs.deleted)
    }

    @Test fun theFirstSignInLoadedAfterAColdStartStopsNoSave() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val saves = saves()
            val signIn = MutableStateFlow<Boolean?>(null)
            saves.signIn = signIn
            val identity = MutableStateFlow<String?>(null)
            FileBrowserViewModel(FakeFiles(), FakePlatform(), identity, saves)
            val job = saves.start(platform, oneByte(), entry, target)
            runCurrent()
            identity.value = "https://a#1"
            signIn.value = true
            assertEquals(FilesResult.Ok(1L), job.await().getOrThrow())
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test fun signInIsUnknownUntilTheStoredSessionIsLoaded() {
        val of = { stored: Boolean, loaded: Boolean, configured: Boolean, link: ConnectionState -> FileBrowserViewModel.signIn(stored, loaded, configured, link) }
        assertNull(of(false, false, false, ConnectionState.Disconnected))
        assertNull(of(true, false, true, ConnectionState.Disconnected))
        assertEquals(true, of(true, true, true, ConnectionState.Disconnected))
        assertEquals(false, of(true, false, false, ConnectionState.Disconnected))
        assertEquals(false, of(true, true, true, ConnectionState.AuthRequired))
    }

    /** Closing the sheet and then ending the scope the viewer runs in (the screen left) stops no save. */
    @Test fun leavingTheScreenDoesNotStopASaveStartedFromTheViewer() = runTest {
        val saves = saves()
        val gate = CompletableDeferred<Unit>()
        val source = files { _, sink ->
            gate.await()
            sink.write(7)
            FilesResult.Ok(1L)
        }
        val screen = CoroutineScope(StandardTestDispatcher(testScheduler) + Job())
        val viewer = FileViewerState(source, platform, screen, saves)
        viewer.saveTo(target, entry)
        advanceUntilIdle()
        viewer.close()
        screen.cancel()
        gate.complete(Unit)
        // The platform writes on an IO thread.
        while (saves.running.value.isNotEmpty()) {
            advanceUntilIdle()
            Thread.sleep(5)
        }
        assertFalse(docs.deleted)
        assertArrayEquals(byteArrayOf(7), (docs.out as ByteArrayOutputStream).toByteArray())
    }
}
