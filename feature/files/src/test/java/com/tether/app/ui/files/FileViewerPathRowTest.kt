package com.tether.app.ui.files

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.tether.app.ui.text.COPY_NOTICE_TAG
import com.tether.app.ui.theme.TetherTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** tth-8vog: the viewer's name, path row and meta line draw a hidden control as a token; Copy path copies the path itself. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w600dp-h1000dp-mdpi")
class FileViewerPathRowTest {
    @get:Rule val rule = createComposeRule()

    private fun drawn(): List<String> = rule.onAllNodes(androidx.compose.ui.test.isRoot().not(), useUnmergedTree = true).fetchSemanticsNodes()
        .flatMap { it.config.getOrElseNullable(SemanticsProperties.Text) { null }.orEmpty() }
        .map { it.text.replace("\u2060", "") }

    private fun open(path: String) {
        val viewer = FileViewerState(FakeFiles(), FakePlatform(), CoroutineScope(Dispatchers.Unconfined))
        viewer.open(FileViewerRequest(path))
        rule.setContent { TetherTheme { FileViewerSheet(viewer, onDownload = {}, onOpenPreview = {}) } }
        rule.waitForIdle()
    }

    @Test fun aBidiNameCannotReorderThePathRow() {
        val path = "/w/a\u202Efdp.sh"
        open(path)
        val shown = drawn()
        assertTrue(shown.toString(), "/w/a⟨U+202E⟩fdp.sh" in shown)
        assertTrue(shown.toString(), "a⟨U+202E⟩fdp.sh" in shown)
        assertFalse(shown.toString(), shown.any { '\u202E' in it })

        rule.onNodeWithTag(FileViewerTags.Copy).performClick()
        rule.waitForIdle()
        val clipboard = ApplicationProvider.getApplicationContext<Context>().getSystemService(ClipboardManager::class.java)
        assertEquals(path, clipboard.primaryClip!!.getItemAt(0).text.toString())
        assertTrue(rule.onAllNodes(hasTestTag(COPY_NOTICE_TAG), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun aBidiExtensionCannotReorderTheMetaLine() {
        open("/w/a.\u202Ebin")
        val shown = drawn()
        assertTrue(shown.toString(), shown.any { "⟨U+202E⟩BIN" in it })
        assertFalse(shown.toString(), shown.any { '\u202E' in it })
    }
}
