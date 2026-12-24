package com.tether.app.ui.chat

import com.tether.app.client.DeclaredLengthSink
import com.tether.app.client.FilesResult
import com.tether.app.client.ToolMediaSource
import com.tether.app.client.WorkspaceFiles
import java.io.File
import java.io.OutputStream
import java.util.Base64
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** ta-7qtd: a picture download outlives its row, a stuck one ends and blocks nobody, a sweep spares it. */
@RunWith(RobolectricTestRunner::class)
class MediaDownloadsTest {
    private val cache: File = RuntimeEnvironment.getApplication().cacheDir
    private val origin = "https://tether.test"
    private val png: ByteArray = Base64.getDecoder().decode(ComposerAttachmentFixtures.PNG_BASE64)

    /** A download per path: half the bytes, then [gate]; a path with "stuck" in it never sends another. */
    private inner class Slow : WorkspaceFiles by WorkspaceFiles.Unavailable {
        val started = java.util.Collections.synchronizedList(mutableListOf<String>())
        val gate = CompletableDeferred<Unit>()
        override suspend fun download(path: String, maxBytes: Long, sink: OutputStream): FilesResult<Long> {
            started += path
            (sink as? DeclaredLengthSink)?.declaredLength(png.size.toLong())
            sink.write(png, 0, png.size / 2)
            if ("stuck" in path) awaitCancellation()
            gate.await()
            sink.write(png, png.size / 2, png.size - png.size / 2)
            return FilesResult.Ok(png.size.toLong())
        }
    }

    private fun repo(files: WorkspaceFiles, quietMs: Long = 5_000, stallMs: Long = 60_000) =
        ToolMediaRepository(ToolMediaSource.Unavailable, cache, origin, files = files, quietMs = quietMs, stallMs = stallMs)

    private fun item(name: String) = ToolMediaItem(ToolMediaItem.KIND_IMAGE, "image/*", "/api/files?path=%2Ftmp%2F$name.png")

    private suspend fun Slow.awaitStarted(count: Int) = withTimeout(10_000) { while (started.size < count) kotlinx.coroutines.delay(5) }

    @Test fun aRowThatScrollsAwayAndBackJoinsTheSameDownload() = runBlocking {
        val files = Slow()
        val repository = repo(files)
        val away = launch(Dispatchers.Default) { repository.prose(item("back")) }
        files.awaitStarted(1)
        away.cancelAndJoin()
        val progress = MutableStateFlow<MediaProgress?>(null)
        val back = async(Dispatchers.Default) { repository.prose(item("back"), progress) }
        val seen = withTimeout(10_000) { progress.filterNotNull().first { it.received > 0 } }
        assertEquals(png.size.toLong(), seen.total)
        assertEquals((png.size / 2).toLong(), seen.received)
        files.gate.complete(Unit)
        assertTrue(withTimeout(10_000) { back.await() } is MediaImage.Ok)
        assertEquals("never started again", 1, files.started.size)
    }

    @Test fun aSilentDownloadEndsAndATapStartsItAgain() = runBlocking {
        val files = Slow()
        val repository = repo(files, quietMs = 50, stallMs = 400)
        assertEquals(MediaImage.Stalled, withTimeout(10_000) { repository.prose(item("stuck-one")) })
        assertEquals(MediaImage.Stalled, withTimeout(10_000) { repository.prose(item("stuck-one")) })
        assertEquals(2, files.started.size)
        assertTrue("no part file left", File(cache, ToolMediaRepository.TMP_DIR).list().isNullOrEmpty())
    }

    @Test fun stuckDownloadsDoNotHoldTheOthersUp() = runBlocking {
        val files = Slow().apply { gate.complete(Unit) }
        val repository = repo(files, quietMs = 50, stallMs = 60_000)
        val stuck = (1..MediaLimits.CONCURRENT_IMAGE_LOADS).map { n -> launch(Dispatchers.Default) { repository.prose(item("stuck-$n")) } }
        files.awaitStarted(MediaLimits.CONCURRENT_IMAGE_LOADS)
        assertTrue(withTimeout(10_000) { repository.prose(item("fine")) } is MediaImage.Ok)
        ToolMediaCache.sync(cache, signedIn = false, origin = null)
        stuck.forEach { withTimeout(10_000) { it.join() } }
    }

    @Test fun aSweepForTheSameSignInSparesTheDownloadAndASignOutEndsIt() = runBlocking {
        val files = Slow()
        val repository = repo(files)
        val tmp = File(cache, ToolMediaRepository.TMP_DIR)
        val kept = async(Dispatchers.Default) { repository.prose(item("swept")) }
        files.awaitStarted(1)
        ToolMediaCache.sync(cache, signedIn = true, origin = origin) // the app starting up
        assertEquals(1, tmp.list()!!.size)
        files.gate.complete(Unit)
        assertTrue(withTimeout(10_000) { kept.await() } is MediaImage.Ok)

        val other = Slow()
        val ended = async(Dispatchers.Default) { repo(other).prose(item("stuck-signed-out")) }
        other.awaitStarted(1)
        ToolMediaCache.sync(cache, signedIn = false, origin = null)
        assertEquals(MediaImage.Failed, withTimeout(10_000) { ended.await() })
        withTimeout(10_000) { while (!tmp.list().isNullOrEmpty()) kotlinx.coroutines.delay(5) }
    }

    @Test fun theWaitingWordsSayHowFar() {
        assertEquals("Waiting to load", mediaProgressText(MediaProgress()))
        assertEquals("Loading picture", mediaProgressText(MediaProgress(started = true)))
        assertEquals("Loading picture: 2.1 MB of 7.2 MB", mediaProgressText(MediaProgress(true, 2_100_000, 7_150_620)))
        assertEquals("Loading picture: 640 KB", mediaProgressText(MediaProgress(true, 640_000, null)))
    }
}
