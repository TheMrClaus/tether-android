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
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.client.EditOpen
import com.tether.app.client.EditRead
import com.tether.app.client.FilesCopy
import com.tether.app.client.FilesResult
import com.tether.app.client.RangeRead
import com.tether.app.client.WorkspaceFiles
import com.tether.app.ui.files.edit.EditorPhase
import com.tether.app.ui.files.edit.FileEditorScreen
import com.tether.app.ui.files.edit.FileEditorState
import com.tether.app.ui.files.edit.FileEditorTags
import com.tether.app.ui.theme.LocalReducedMotion
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.mode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

enum class ViewerShot(val id: String) { Ts("file-viewer-ts"), Html("file-viewer-html"), Error("file-viewer-error"), Network("file-viewer-network"), Line("file-viewer-line"), Editor("file-editor-l0") }

private const val DIR = "/var/tmp/andpar-l0/work/work/l0-plain"
private const val TS = "export function main() {\n  console.log('hello, world');\n  return 1;\n}\n"
private const val HTML = "<!doctype html><html><head><meta charset=\"utf-8\"><title>L0 page</title></head><body><h1>Hello from the l0 fixture</h1><p>Tether.</p></body></html>"

/** D3-27 / D3-29 on the l0 fixture at 390x844@2x, each set beside its web capture (21a, 21b, 22). */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-xhdpi")
class FilesViewerScreenshotTest(private val shot: ViewerShot, private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    private class Served(val ranges: Map<String, FilesResult<RangeRead>>, val base: FakeFiles) : WorkspaceFiles by base {
        override suspend fun readRange(path: String, offset: Long, length: Int, pinnedOrigin: String?, serverWords: Boolean) = ranges[path] ?: FilesResult.Failed("x", 404)
        override suspend fun previewLocation(path: String): FilesResult<String> = FilesResult.Ok("http://x/preview/t/p")
    }

    private fun served(path: String, text: String) = FilesResult.Ok(RangeRead(text.toByteArray(), text.length.toLong(), "http://s"))

    @Test fun shoot() {
        syntaxDispatcher = Dispatchers.Unconfined
        com.tether.app.ui.files.edit.editDebounceMs = 0
        val ts = "$DIR/main.ts"
        val html = "$DIR/page.html"
        val base = FakeFiles().apply {
            editOpens[ts] = EditOpen.Ok(EditRead(ts, ts, false, TS.length.toLong(), "1", "a".repeat(64), "lf", false, true, 420, TS))
        }
        val files = Served(
            mapOf(
                ts to served(ts, TS), html to served(html, HTML),
                "$DIR/gone.ts" to FilesResult.Failed("That file is not available.", 404),
                "$DIR/off.ts" to FilesResult.Failed(FilesCopy.UNREACHABLE, unreachable = true),
            ),
            base,
        )
        val scope = CoroutineScope(Dispatchers.Unconfined)
        if (shot == ViewerShot.Editor) {
            val editor = FileEditorState(files, ts, "main.ts", TS.length.toLong(), scope).also { it.open() }
            rule.setContent {
                TetherTheme(skin.mode) {
                    CompositionLocalProvider(LocalReducedMotion provides true, LocalSvgDispatcher provides Dispatchers.Unconfined) {
                        Box(Modifier.fillMaxSize().background(LocalTetherTokens.current.mineral).testTag("files-shot")) { FileEditorScreen(editor, onClose = {}, showKeys = true) }
                    }
                }
            }
            rule.waitUntil(20_000) { editor.phase == EditorPhase.Ready }
            rule.waitForIdle()
            rule.onNodeWithTag(FileEditorTags.block(0)).performClick()
        } else {
            val viewer = FileViewerState(files, FakePlatform(), scope)
            when (shot) {
                ViewerShot.Ts -> viewer.open(FileViewerRequest(ts))
                ViewerShot.Html -> viewer.open(FileViewerRequest(html))
                ViewerShot.Error -> viewer.open(FileViewerRequest("$DIR/gone.ts", relative = true))
                ViewerShot.Network -> viewer.open(FileViewerRequest("$DIR/off.ts"))
                else -> viewer.open(FileViewerRequest(ts, 2, null, 3))
            }
            rule.setContent {
                TetherTheme(skin.mode) {
                    CompositionLocalProvider(LocalReducedMotion provides true) {
                        Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0x5710192C)).testTag("files-shot"), contentAlignment = Alignment.BottomCenter) {
                            FileViewerSheet(viewer, onDownload = {}, onOpenPreview = {})
                        }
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
        fun params(): List<Array<Any>> = ViewerShot.entries.flatMap { s -> listOf(TetherSkin.Studio, TetherSkin.StudioDark).map { arrayOf<Any>(s, it) } }
    }
}
