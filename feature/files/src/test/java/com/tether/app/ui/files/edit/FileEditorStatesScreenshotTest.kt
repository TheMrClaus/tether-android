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
import com.tether.app.client.DiskVersion
import com.tether.app.client.EditOpen
import com.tether.app.client.EditRead
import com.tether.app.client.EditSave
import com.tether.app.ui.files.FakeFiles
import com.tether.app.ui.files.FilesFixtures.ROOT
import com.tether.app.ui.files.LocalSvgDispatcher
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
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val Shot = "file-editor-states-shot"
private const val YAML = "server:\n  port: 8080\n  host: 0.0.0.0\nlogging:\n  level: info\n  format: json\nfeatures:\n  search: true\n  exports: false\n"

/** The editor's outcome frames (conflict, kept, error, saved, guard, discarded, keyboard) at the web's phone viewport, Studio. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class FileEditorStatesScreenshotTest {
    @org.junit.Before fun unconfinedSyntax() { com.tether.app.ui.files.syntaxDispatcher = kotlinx.coroutines.Dispatchers.Unconfined; editDebounceMs = 0 }
    @get:Rule val rule = createComposeRule()

    private fun ComposeContentTestRule.shoot(name: String, skin: TetherSkin, content: @Composable () -> Unit) {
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

    private val path = "$ROOT/app.yaml"
    private val disk = DiskVersion("c".repeat(64), 9, "2")

    /** app.yaml with line 5 edited to `debug` (the S4A edit frame), opened over a scripted server. */
    private fun edited(files: FakeFiles = FakeFiles()): FileEditorState {
        files.editOpens[path] = EditOpen.Ok(EditRead(path, path, false, YAML.length.toLong(), "1", "a".repeat(64), "lf", false, true, 420, YAML))
        val editor = FileEditorState(files, path, "app.yaml", YAML.length.toLong(), CoroutineScope(Dispatchers.Unconfined), clock = { java.time.LocalTime.of(14, 32) }).also { it.open() }
        val at = YAML.indexOf("info")
        editor.document!!.userEdit(at, at + 4, "debug")
        editor.touch()
        return editor
    }

    private fun conflicted(): FileEditorState {
        val files = FakeFiles().apply { editSaves += EditSave.Conflict("This file changed on disk since you opened it.", disk, "disk\n", null) }
        return edited(files).also { it.save() }
    }

    @Test fun conflict() {
        val editor = conflicted()
        rule.shoot("file-editor-conflict", TetherSkin.Studio) { FileEditorScreen(editor, onClose = {}) }
    }

    @Test fun conflictKeptLight() {
        val editor = conflicted().also { it.dismissSheet() }
        rule.shoot("file-editor-conflict-kept", TetherSkin.Studio) { FileEditorScreen(editor, onClose = {}) }
    }

    @Test fun conflictKeptDark() {
        val editor = conflicted().also { it.dismissSheet() }
        rule.shoot("file-editor-conflict-kept", TetherSkin.StudioDark) { FileEditorScreen(editor, onClose = {}) }
    }

    @Test fun error() {
        val files = FakeFiles().apply { editSaves += EditSave.Error("The disk is full.") }
        val editor = edited(files).also { it.save() }
        rule.shoot("file-editor-error", TetherSkin.Studio) { FileEditorScreen(editor, onClose = {}) }
    }

    @Test fun saved() {
        val editor = edited().also { it.save() }
        rule.shoot("file-editor-saved", TetherSkin.Studio) { FileEditorScreen(editor, onClose = {}) }
    }

    @Test fun guard() {
        val editor = edited().also { it.guard {} }
        rule.shoot("file-editor-guard", TetherSkin.Studio) { FileEditorScreen(editor, onClose = {}) }
    }

    @Test fun discarded() {
        val editor = edited().also { it.discard() }
        rule.shoot("file-editor-discarded", TetherSkin.Studio) { FileEditorScreen(editor, onClose = {}) }
    }

    /** The IME inset cannot be drawn on the JVM: the edit keys row is forced, the keyboard itself is not in the frame. */
    @Test fun keyboardKeys() {
        val editor = edited()
        rule.shoot("file-editor-kb", TetherSkin.Studio) { FileEditorScreen(editor, onClose = {}, showKeys = true) }
    }

    /** The browser's New file: the editor on the created empty file (web file-edit-panel.tsx:371, 374, 469). */
    private fun newFile(): FileEditorState {
        val files = FakeFiles()
        val created = "$ROOT/todo.txt"
        files.editOpens[created] = EditOpen.Ok(EditRead(created, created, false, 0L, "1", "a".repeat(64), "lf", false, false, 420, ""))
        return FileEditorState(files, created, "todo.txt", 0L, CoroutineScope(Dispatchers.Unconfined), isNew = true).also { it.open() }
    }

    @Test fun newFileLight() {
        val editor = newFile()
        rule.shoot("file-editor-new-file", TetherSkin.Studio) { FileEditorScreen(editor, onClose = {}) }
    }

    @Test fun newFileDark() {
        val editor = newFile()
        rule.shoot("file-editor-new-file", TetherSkin.StudioDark) { FileEditorScreen(editor, onClose = {}) }
    }
}
