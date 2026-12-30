package com.tether.app.ui.files

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.protocol.i18n.I18n
import com.tether.app.ui.theme.LocalReducedMotion
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.mode
import com.tether.app.ui.video.LocalVideoSurfaceEnabled
import com.tether.app.ui.video.VideoPhase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

enum class MediaShot(val id: String, val path: String, val language: String? = null) {
    Video("file-viewer-video", "/mnt/data/clip.mp4"),
    Audio("file-viewer-audio", "/mnt/data/take.mp3"),
    Unplayable("file-viewer-unplayable", "/mnt/data/clip.mkv"),
    Saving("file-viewer-saving", "/mnt/data/clip.mp4"),
    SavingLong("file-viewer-saving-long", "/mnt/data/Gameplay-Highlights-Light-Spear-Extended.mp4"),
    SavingLongPtBr("file-viewer-saving-long-pt-br", "/mnt/data/Gameplay-Highlights-Light-Spear-Extended.mp4", "pt-BR"),
}

/** W133: the viewer sheet on a video, a sound file, a file that cannot be played and a save under way. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-xhdpi")
class FilesViewerMediaScreenshotTest(private val shot: MediaShot, private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun shoot() {
        val language = shot.language
        if (language == null) capture() else I18n.use(language) { capture() }
    }

    private fun capture() {
        val files = FakeFiles().apply { virtualFiles[shot.path] = 18_000_000L }
        val platform = FakePlatform()
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val viewer = FileViewerState(files, platform, scope, FileSaves(scope))
        viewer.open(FileViewerRequest(shot.path))
        rule.waitUntil(20_000) { platform.players.isNotEmpty() }
        val player = platform.players.single()
        if (shot == MediaShot.Unplayable) player.fail() else player.phase = VideoPhase.Ready(1280, 720)
        if (shot == MediaShot.Saving || shot == MediaShot.SavingLong || shot == MediaShot.SavingLongPtBr) {
            platform.savePercent = 40
            viewer.saveTo(android.net.Uri.parse("content://test/doc"))
        }
        rule.setContent {
            TetherTheme(skin.mode) {
                CompositionLocalProvider(LocalReducedMotion provides true, LocalVideoSurfaceEnabled provides false) {
                    Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0x5710192C)).testTag("files-shot"), contentAlignment = Alignment.BottomCenter) {
                        FileViewerSheet(viewer, onDownload = {}, onOpenPreview = {})
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("files-shot").captureRoboImage(
            "src/test/screenshots/${shot.id}/${skin.id}-390.png",
            roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)),
        )
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = MediaShot.entries.flatMap { s -> listOf(TetherSkin.Studio, TetherSkin.StudioDark).map { arrayOf<Any>(s, it) } }
    }
}
