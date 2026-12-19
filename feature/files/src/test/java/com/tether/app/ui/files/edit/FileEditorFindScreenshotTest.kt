package com.tether.app.ui.files.edit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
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

private const val Shot = "file-editor-find-shot"
private const val YAML = "server:\n  port: 8080\n  host: 0.0.0.0\nlogging:\n  level: info\n  format: json\nfeatures:\n  search: true\n  exports: false\n"
private val LOG = listOf(
    "14:02:10 INFO  worker 3 picked job 88412",
    "14:02:12 INFO  job 88412 fetched 12 rows",
    "14:02:14 WARN  upstream slow: 1 820 ms",
    "14:02:16 INFO  job 88412 done",
    "14:02:18 ERROR request timeout after 30 s, retry 1 of 3",
    "14:02:20 INFO  worker 1 picked job 88413",
    "14:02:22 INFO  cache hit ratio 0.94",
    "14:02:24 ERROR request timeout after 30 s, retry 2 of 3",
    "14:02:26 INFO  job 88413 done",
    "14:02:28 WARN  timeout budget at 80 %",
).joinToString("\n", postfix = "\n")

/** Find, replace, compare and the fast-scroll thumb at the web's phone viewport, Studio light and dark. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class FileEditorFindScreenshotTest {
    @org.junit.Before fun unconfinedSyntax() { com.tether.app.ui.files.syntaxDispatcher = kotlinx.coroutines.Dispatchers.Unconfined; editDebounceMs = 0 }
    @get:Rule val rule = createComposeRule()

    private fun ComposeContentTestRule.shoot(name: String, skin: TetherSkin, before: () -> Unit = {}, content: @Composable () -> Unit) {
        setContent {
            TetherTheme(skin.mode) {
                CompositionLocalProvider(LocalReducedMotion provides true, LocalSvgDispatcher provides Dispatchers.Unconfined) {
                    Box(Modifier.fillMaxSize().background(LocalTetherTokens.current.mineral).testTag(Shot)) { content() }
                }
            }
        }
        waitForIdle()
        before()
        onNodeWithTag(Shot).captureRoboImage(
            "src/test/screenshots/$name/${skin.id}-phone.png",
            roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)),
        )
    }

    private fun await(cond: () -> Boolean) {
        val end = System.currentTimeMillis() + 30_000
        while (!cond() && System.currentTimeMillis() < end) Thread.sleep(10)
        check(cond()) { "timed out" }
    }

    private fun open(path: String, name: String, text: String, files: FakeFiles = FakeFiles()): FileEditorState {
        files.editOpens[path] = EditOpen.Ok(EditRead(path, path, false, text.length.toLong(), "1", "a".repeat(64), "lf", false, text.endsWith("\n"), 420, text))
        val state = FileEditorState(files, path, name, text.length.toLong(), CoroutineScope(Dispatchers.Unconfined), clock = { java.time.LocalTime.of(14, 32) }).also { it.open() }
        await { state.phase == EditorPhase.Ready }
        return state
    }

    private fun logWithFind(replace: Boolean): FileEditorState {
        val state = open("$ROOT/server.log", "server.log", LOG)
        val doc = state.document!!
        doc.placeCaret(doc.lineStartOffset(6))
        state.find.open()
        state.find.setQuery("timeout")
        await { state.find.matches.complete }
        if (replace) { state.find.toggleReplace(); state.find.enterReplacement("deadline") }
        return state
    }

    @Test fun findLight() {
        val state = logWithFind(replace = false)
        rule.shoot("file-editor-find", TetherSkin.Studio) { FileEditorScreen(state, onClose = {}, showKeys = false) }
    }

    @Test fun findDark() {
        val state = logWithFind(replace = false)
        rule.shoot("file-editor-find", TetherSkin.StudioDark) { FileEditorScreen(state, onClose = {}, showKeys = false) }
    }

    @Test fun replace() {
        val state = logWithFind(replace = true)
        rule.shoot("file-editor-replace", TetherSkin.Studio) { FileEditorScreen(state, onClose = {}, showKeys = false) }
    }

    @Test fun compare() {
        val path = "$ROOT/app.yaml"
        val disk = YAML.replace("8080", "9090")
        val files = FakeFiles().apply { editSaves += EditSave.Conflict("This file changed on disk since you opened it.", DiskVersion("c".repeat(64), 9, "2"), disk, null) }
        val state = open(path, "app.yaml", YAML, files)
        val doc = state.document!!
        doc.userEdit(YAML.indexOf("info"), YAML.indexOf("info") + 4, "debug")
        doc.userEdit(doc.text().indexOf("false"), doc.text().indexOf("false") + 5, "true")
        state.touch()
        state.save()
        state.openCompare()
        await { state.comparison != null }
        rule.shoot("file-editor-compare", TetherSkin.Studio) { FileEditorScreen(state, onClose = {}) }
    }

    @Test fun big() {
        val text = buildString { for (i in 0 until 71_020) append("14:0").append(2 + (i shr 3) % 8).append(':').append(10 + i % 50).append(" INFO  job ").append(88_000 + i).append('\n') }.trimEnd('\n')
        val state = open("$ROOT/server.log", "server.log", text)
        val doc = state.document!!
        doc.placeCaret(doc.lineStartOffset(35_462))
        rule.shoot("file-editor-big", TetherSkin.Studio) { FileEditorScreen(state, onClose = {}, scrollThumbPreview = 35_463) }
    }

    /** R5: a line past the highlight cap stays plain while the short lines around it keep their colours (the web has no per-line cap). */
    @Test fun longLineNeighboursStayColoured() {
        val text = "{\n  \"name\": \"demo\",\n  \"blob\": \"${"abcd".repeat(700)}\",\n  \"ok\": true,\n  \"n\": 42\n}\n"
        val state = open("$ROOT/neighbours.json", "neighbours.json", text)
        rule.shoot("file-editor-longline-neighbours", TetherSkin.Studio) { FileEditorScreen(state, onClose = {}, showKeys = false) }
    }

    @Test fun longLine() {
        val route = "{\"path\":\"/orders/:id\",\"view\":\"order\",\"guard\":\"auth\"},"
        val long = buildString {
            append("{\"name\":\"demo-app\",\"version\":\"2.4.1\",\"routes\":[")
            while (length < 5_200) append(route)
            append("{\"path\":\"/help\",\"view\":\"help\"}],\"flags\":{\"search\":true,\"exports\":false,\"beta\":false},")
        }
        val text = "{\n$long\n"
        val state = open("$ROOT/bundle.min.json", "bundle.min.json", text)
        val doc = state.document!!
        check(doc.blockCount >= 3) { "the long line must be cut into pieces" }
        doc.userEdit(doc.text().indexOf("false,") , doc.text().indexOf("false,") + 5, "true")
        state.touch()
        doc.placeCaret(doc.blockStart(2))
        // The top rows are the tail of the first piece (no number: its line starts above); the join is five rows down.
        val scroll = {
            rule.onNodeWithTag(FileEditorTags.Body).performScrollToIndex(2)
            rule.waitForIdle()
            rule.onNodeWithTag(FileEditorTags.Body).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -5 * 24 * 2.625f) }
            rule.waitForIdle()
        }
        rule.shoot("file-editor-longline", TetherSkin.Studio, before = scroll) { FileEditorScreen(state, onClose = {}, showKeys = false) }
    }

    @Test fun joinAtLineBreak() {
        val text = (0 until 2000).joinToString("\n", postfix = "\n") { "row " + it.toString().padStart(4, '0') + " abcdefghij" }
        val state = open("$ROOT/app.log", "app.log", text)
        val doc = state.document!!
        check(doc.blockCount >= 3) { "the file must be several blocks" }
        doc.placeCaret(doc.blockStart(1))
        state.touch()
        // The join before block 1 sits at a line break, five rows down: the rows keep one 24 dp pitch and each number stays on its row.
        val scroll = {
            rule.onNodeWithTag(FileEditorTags.Body).performScrollToIndex(1)
            rule.waitForIdle()
            rule.onNodeWithTag(FileEditorTags.Body).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -5 * 24 * 2.625f) }
            rule.waitForIdle()
        }
        rule.shoot("file-editor-join", TetherSkin.Studio, before = scroll) { FileEditorScreen(state, onClose = {}, showKeys = false) }
    }
}
