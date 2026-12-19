package com.tether.app.ui.files.edit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.client.EditOpen
import com.tether.app.client.EditRead
import com.tether.app.client.EditRoute
import com.tether.app.client.FilesResult
import com.tether.app.ui.files.FakeFiles
import com.tether.app.ui.files.FakePlatform
import com.tether.app.ui.files.FileBrowserFrame
import com.tether.app.ui.files.FileBrowserState
import com.tether.app.ui.files.FilesFixtures
import com.tether.app.ui.files.FilesFixtures.ROOT
import com.tether.app.ui.files.LocalSvgDispatcher
import com.tether.app.ui.theme.LocalReducedMotion
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.mode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val Shot = "file-editor-shot"
private const val YAML = "server:\n  port: 8080\n  host: 0.0.0.0\nlogging:\n  level: info\n  format: json\nfeatures:\n  search: true\n  exports: false\n"

private fun ComposeContentTestRule.capture(name: String, skin: TetherSkin, content: @Composable () -> Unit) {
    setContent {
        TetherTheme(skin.mode) {
            CompositionLocalProvider(LocalReducedMotion provides true, LocalSvgDispatcher provides Dispatchers.Unconfined) {
                Box(Modifier.fillMaxSize().background(LocalTetherTokens.current.mineral).testTag(Shot)) { content() }
            }
        }
    }
    waitForIdle()
    onNodeWithTag(Shot).captureRoboImage(
        "src/test/screenshots/$name/${skin.id}-phone.png",
        roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)),
    )
}

private fun previewOf(name: String, size: Long, text: String? = YAML): FileBrowserState {
    val entry = FilesFixtures.file(name, size)
    val files = FakeFiles().apply {
        editRouteAnswer = EditRoute.Present
        listings[ROOT] = FilesResult.Ok(FilesFixtures.listing(entries = listOf(entry)))
        if (text != null) texts[entry.path] = FilesResult.Ok(text)
    }
    return FileBrowserState(files, FakePlatform(), CoroutineScope(Dispatchers.Unconfined)).apply {
        cwd = ROOT
        sessionName = FilesFixtures.SESSION
        open()
        selectFile(entry)
    }
}

/** The editor's frames at the web's phone viewport (412x915), Studio. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class FileEditorScreenshotTest {
    @org.junit.Before fun unconfinedSyntax() { com.tether.app.ui.files.syntaxDispatcher = kotlinx.coroutines.Dispatchers.Unconfined; editDebounceMs = 0 }
    @get:Rule val rule = createComposeRule()

    private fun frame(state: FileBrowserState) = rule.capture(
        name = when {
            state.selected?.name == "app.yaml" -> "file-editor-preview"
            state.selected?.size == 3L * 1024 * 1024 -> "file-editor-preview-large"
            else -> "file-editor-viewonly"
        },
        skin = TetherSkin.Studio,
    ) { FileBrowserFrame(state, onClose = {}, onUpload = {}, env = FilesFixtures.env) }

    @Test fun preview() = frame(previewOf("app.yaml", 117))

    @Test fun previewLarge() = frame(previewOf("server.log", 3L * 1024 * 1024, text = null))

    @Test fun viewOnly() = frame(previewOf("events-archive.log", 6_500_000, text = null))

    private fun yamlRead() = EditRead("$ROOT/app.yaml", "$ROOT/app.yaml", false, YAML.length.toLong(), "1", "a".repeat(64), "lf", false, true, 420, YAML)

    private fun openEditor(open: EditOpen?, gate: Boolean = false, size: Long = 117, name: String = "app.yaml"): FileEditorState {
        val files = FakeFiles()
        val path = "$ROOT/$name"
        if (open != null) files.editOpens[path] = open
        if (gate) files.gates["readForEdit"] = CompletableDeferred()
        return FileEditorState(files, path, name, size, CoroutineScope(Dispatchers.Unconfined)).also { it.open() }
    }

    @Test fun loading() {
        val editor = openEditor(null, gate = true, size = 4_800_000, name = "server.log")
        rule.capture("file-editor-loading", TetherSkin.Studio) { FileEditorScreen(editor, onClose = {}, loadingDelayMs = 0) }
    }

    private fun edited(): FileEditorState {
        val editor = openEditor(EditOpen.Ok(yamlRead()))
        val doc = editor.document!!
        // Line 5, "  level: info" -> "  level: debug", caret at its end (col 15).
        val at = YAML.indexOf("info")
        doc.userEdit(at, at + 4, "debug")
        editor.touch()
        return editor
    }

    @Test fun editLight() {
        val editor = edited()
        rule.capture("file-editor-edit", TetherSkin.Studio) { FileEditorScreen(editor, onClose = {}) }
    }

    @Test fun editDark() {
        val editor = edited()
        rule.capture("file-editor-edit", TetherSkin.StudioDark) { FileEditorScreen(editor, onClose = {}) }
    }
}
