package com.tether.app.ui.files.edit

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextRange
import com.tether.app.client.EditOpen
import com.tether.app.client.EditRead
import com.tether.app.ui.files.FakeFiles
import com.tether.app.ui.files.FilesFixtures.ROOT
import com.tether.app.ui.files.LocalSvgDispatcher
import com.tether.app.ui.theme.LocalReducedMotion
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.mode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The field itself: a caret put mid-block (as a tap or a selection handle would) is where typing lands. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class FileEditorFieldTest {
    @org.junit.Before fun unconfinedSyntax() { com.tether.app.ui.files.syntaxDispatcher = kotlinx.coroutines.Dispatchers.Unconfined; editDebounceMs = 0 }
    @get:Rule val rule = createComposeRule()

    @Test fun typingAtAMidBlockCaretInTheFieldLandsThereAndNotAtTheBlockStart() {
        val text = (1..600).joinToString("") { "row %04d abcdefghij\n".format(it) }
        val path = "$ROOT/big.txt"
        val files = FakeFiles()
        files.editOpens[path] = EditOpen.Ok(EditRead(path, path, false, text.length.toLong(), "1", "a".repeat(64), "lf", false, true, 420, text))
        val editor = FileEditorState(files, path, "big.txt", text.length.toLong(), CoroutineScope(Dispatchers.Unconfined)).also { it.open() }
        val doc = editor.document!!
        assertTrue("the file must span blocks", doc.blockCount >= 2)
        rule.setContent {
            TetherTheme(TetherSkin.Studio.mode) {
                CompositionLocalProvider(LocalReducedMotion provides true, LocalSvgDispatcher provides Dispatchers.Unconfined) {
                    Box(Modifier.fillMaxSize()) { FileEditorScreen(editor, onClose = {}) }
                }
            }
        }
        rule.onNodeWithTag(FileEditorTags.Body).performScrollToIndex(1)
        rule.waitForIdle()
        val inBlock = 25
        rule.onNodeWithTag(FileEditorTags.block(1)).performTextInputSelection(TextRange(inBlock))
        rule.waitForIdle()
        rule.onNodeWithTag(FileEditorTags.block(1)).performTextInput("QQQ")
        rule.waitForIdle()
        val at = doc.blockStart(1) + inBlock
        assertEquals(text.substring(0, at) + "QQQ" + text.substring(at), doc.text())
    }
}
