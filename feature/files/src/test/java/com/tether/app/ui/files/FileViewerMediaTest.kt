package com.tether.app.ui.files

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** W133: a video or sound file behind a chat link gets a player, released with the sheet. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class FileViewerMediaTest {
    private val files = FakeFiles()
    private val platform = FakePlatform()

    private fun TestScope.opened(path: String): FileViewerState {
        files.virtualFiles[path] = 1_000_000L
        val state = FileViewerState(files, platform, CoroutineScope(StandardTestDispatcher(testScheduler)))
        state.open(FileViewerRequest(path))
        advanceUntilIdle()
        return state
    }

    @Test fun mediaKindsAreKnown() {
        for (name in listOf("a.mp4", "a.M4V", "a.webm", "a.mov", "a.mkv")) assertEquals(name, ViewerKind.Video, FileViewerRules.kindOf(name))
        for (name in listOf("a.mp3", "a.m4a", "a.aac", "a.wav", "a.ogg", "a.opus", "a.flac")) assertEquals(name, ViewerKind.Audio, FileViewerRules.kindOf(name))
        assertEquals(ViewerKind.Image, FileViewerRules.kindOf("a.apng"))
    }

    @Test fun aVideoLinkOpensAPlayerWithoutReadingTheFileWholeAndCloseReleasesIt() = runTest {
        val state = opened("/mnt/data/x.mp4")
        val player = platform.players.single()
        assertNotNull(state.player)
        assertEquals(listOf("readRange /mnt/data/x.mp4 0 1"), files.calls)
        state.close()
        assertEquals(1, player.releases)
        assertNull(state.player)
    }

    @Test fun aStreamThatFailsInFullScreenLeavesIt() = runTest {
        val state = opened("/w/a.mp4")
        state.fullscreen = true
        val player = platform.players.single()
        assertNotNull(state.fullPlayer)
        player.fail()
        assertNull(state.fullPlayer)
    }

    @Test fun openingAnotherFileReleasesTheFirstPlayer() = runTest {
        val state = opened("/w/a.mp3")
        files.virtualFiles["/w/b.wav"] = 10L
        state.open(FileViewerRequest("/w/b.wav"))
        advanceUntilIdle()
        assertEquals(listOf(1, 0), platform.players.map { it.releases })
    }
}
