package com.tether.app.ui.chat

import com.tether.app.protocol.i18n.I18n
import com.tether.app.client.DeclaredLengthSink
import com.tether.app.client.FilesResult
import com.tether.app.client.ToolMediaSource
import com.tether.app.client.WorkspaceFiles
import java.io.File
import java.io.OutputStream
import java.util.Base64
import java.util.concurrent.atomic.AtomicInteger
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
        I18n.use("pt-BR") {
            val drawn = mediaProgressText(MediaProgress(true, 2_100_000, 7_150_620))
            assertTrue(drawn, "2,1 MB" in drawn && "7,2 MB" in drawn)
        }
    }


    /** Half the bytes, then the line drops (no HTTP status) [cuts] times; [status] makes it an answer from the server. */
    private inner class Cut(private val cuts: Int, private val status: Int? = null) : WorkspaceFiles by WorkspaceFiles.Unavailable {
        var started = 0
        override suspend fun download(path: String, maxBytes: Long, sink: OutputStream): FilesResult<Long> {
            if (++started > cuts) {
                sink.write(png)
                return FilesResult.Ok(png.size.toLong())
            }
            sink.write(png, 0, png.size / 2)
            return FilesResult.Failed("gone", status)
        }
    }

    @Test fun aDownloadCutPartWayIsAskedForOnceMore() = runBlocking {
        val once = Cut(1)
        assertTrue(repo(once).prose(item("cut-once")) is MediaImage.Ok)
        assertEquals(2, once.started)
        val always = Cut(9)
        assertEquals(MediaImage.Failed, repo(always).prose(item("cut-always")))
        assertEquals(2, always.started)
        val refused = Cut(9, status = 500)
        assertEquals(MediaImage.Failed, repo(refused).prose(item("cut-answered")))
        assertEquals("an answer from the server is not asked again", 1, refused.started)
    }

    /** Half the bytes, then the app's own file refuses the rest (a full disk); the source says so with no status, as the real ones do. */
    private inner class DiskFull : WorkspaceFiles by WorkspaceFiles.Unavailable {
        var started = 0
        override suspend fun download(path: String, maxBytes: Long, sink: OutputStream): FilesResult<Long> {
            started++
            sink.write(png, 0, png.size / 2)
            sink.close() // the file now refuses every write, as a full disk does
            return try {
                sink.write(png, png.size / 2, png.size - png.size / 2)
                FilesResult.Ok(png.size.toLong())
            } catch (_: java.io.IOException) {
                FilesResult.Failed("No space left on device")
            }
        }
    }

    @Test fun aFullDiskIsNotACutConnection() = runBlocking {
        val full = DiskFull()
        assertEquals(MediaImage.Failed, withTimeout(10_000) { repo(full).prose(item("disk-full")) })
        assertEquals("a full disk is not downloaded a second time", 1, full.started)
        assertTrue("no part file left", File(cache, ToolMediaRepository.TMP_DIR).list().isNullOrEmpty())
    }

    /** "cut" paths: half the bytes, then [cutGate], then the line drops, once; every other path: the whole picture after [gate]. */
    private inner class Busy : WorkspaceFiles by WorkspaceFiles.Unavailable {
        val cuts = AtomicInteger()
        val others = AtomicInteger()
        val cutGate = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        override suspend fun download(path: String, maxBytes: Long, sink: OutputStream): FilesResult<Long> {
            if ("cut" in path) {
                if (cuts.incrementAndGet() > 1) {
                    sink.write(png)
                    return FilesResult.Ok(png.size.toLong())
                }
                sink.write(png, 0, png.size / 2)
                cutGate.await()
                return FilesResult.Failed("gone", null)
            }
            others.incrementAndGet()
            gate.await()
            sink.write(png)
            return FilesResult.Ok(png.size.toLong())
        }
    }

    private suspend fun untilTrue(what: () -> Boolean) = withTimeout(10_000) { while (!what()) kotlinx.coroutines.delay(5) }

    @Test fun aRetryNobodyWaitsForIsDropped() = runBlocking {
        // Scrolled away while it downloads: the cut is not asked for again.
        val away = Busy()
        val row = launch(Dispatchers.Default) { repo(away).prose(item("cut-away")) }
        untilTrue { away.cuts.get() == 1 }
        row.cancelAndJoin()
        away.cutGate.complete(Unit)
        kotlinx.coroutines.delay(MediaLimits.CUT_RETRY_MS + 1_000)
        assertEquals("nobody waits: no second download", 1, away.cuts.get())

        // Scrolled away while its retry waits for a slot behind two others: the retry is dropped.
        val busy = Busy()
        val repository = repo(busy, quietMs = 60_000)
        val waiting = launch(Dispatchers.Default) { repository.prose(item("cut-queued")) }
        untilTrue { busy.cuts.get() == 1 }
        val one = launch(Dispatchers.Default) { repository.prose(item("busy-one")) }
        untilTrue { busy.others.get() == 1 }
        val two = launch(Dispatchers.Default) { repository.prose(item("busy-two")) } // queued for the next free slot
        kotlinx.coroutines.delay(200)
        busy.cutGate.complete(Unit)
        untilTrue { busy.others.get() == 2 } // the cut's slot went to the one queued before its retry
        kotlinx.coroutines.delay(MediaLimits.CUT_RETRY_MS + 300) // the retry now waits for a slot
        waiting.cancelAndJoin()
        busy.gate.complete(Unit)
        withTimeout(10_000) { one.join(); two.join() }
        kotlinx.coroutines.delay(500)
        assertEquals("the queued retry nobody waits for never ran", 1, busy.cuts.get())
    }

    @Test fun aGapWhileTheAppWasFrozenIsNotSilence() {
        val clock = IdleClock(tickMs = 1_000, lastMs = 0, seen = 0)
        assertEquals(1_000L, clock.tick(1_000, 0))
        assertEquals("90 s asleep counts as two ticks", 3_000L, clock.tick(91_000, 0))
        assertEquals(0L, clock.tick(92_000, 1))
    }

    @Test fun aSignOutDuringADecodeKeepsNoFile() = runBlocking {
        val gif = Base64.getDecoder().decode("R0lGODlhAQABAIAAAAAAAP///yH/C05FVFNDQVBFMi4wAwEAAAAh+QQAGQAAACwAAAAAAQABAAACAkQBACH5BAAZAAAALAAAAAABAAEAAAICTAEAOw==")
        val files = object : WorkspaceFiles by WorkspaceFiles.Unavailable {
            override suspend fun download(path: String, maxBytes: Long, sink: OutputStream): FilesResult<Long> {
                sink.write(gif)
                return FilesResult.Ok(gif.size.toLong())
            }
        }
        val repository = ToolMediaRepository(ToolMediaSource.Unavailable, cache, origin, files = files, decode = { _, _, _ ->
            ToolMediaCache.sync(cache, signedIn = false, origin = null)
            MediaImage.Ok(ToolFixtures.checker(1, 1))
        })
        assertEquals(MediaImage.Failed, withTimeout(10_000) { repository.prose(item("late")) })
        kotlinx.coroutines.delay(200)
        assertTrue(ToolMediaCache.dirFor(cache, origin).list().isNullOrEmpty())
    }
}
