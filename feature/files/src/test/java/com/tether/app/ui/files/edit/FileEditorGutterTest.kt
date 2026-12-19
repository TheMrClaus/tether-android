package com.tether.app.ui.files.edit

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What the gutter and the block fields DRAW (the rendered numbers and text), not only what the document holds. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class FileEditorGutterTest {
    @org.junit.Before fun unconfinedSyntax() { com.tether.app.ui.files.syntaxDispatcher = kotlinx.coroutines.Dispatchers.Unconfined; editDebounceMs = 0 }
    @get:Rule val rule = createComposeRule()

    private val path = "$ROOT/app.log"
    private val lines = 2000
    private val text = (0 until lines).joinToString("\n", postfix = "\n") { "row " + it.toString().padStart(4, '0') + " abcdefghij" }

    private var state: FileEditorState? = null

    private fun open(): FileEditorState {
        val files = FakeFiles()
        files.editOpens[path] = EditOpen.Ok(EditRead(path, path, false, text.length.toLong(), "1", "a".repeat(64), "lf", false, true, 420, text))
        val state = FileEditorState(files, path, "app.log", text.length.toLong(), CoroutineScope(Dispatchers.Unconfined)).also { it.open() }
        rule.setContent {
            TetherTheme(TetherSkin.Studio.mode) {
                CompositionLocalProvider(LocalReducedMotion provides true, LocalSvgDispatcher provides Dispatchers.Unconfined) {
                    Box(Modifier.fillMaxSize()) { FileEditorScreen(state, onClose = {}, showKeys = false) }
                }
            }
        }
        rule.waitUntil(20_000) { state.phase == EditorPhase.Ready }
        rule.waitForIdle()
        check(state.document!!.blockCount >= 3) { "the fixture must be several blocks" }
        this.state = state
        return state
    }

    /** The numbers block [i]'s gutter draws, one entry per layout row ("-" = no number). */
    private fun gutter(i: Int): List<String> =
        rule.onNodeWithTag(FileEditorMoreTags.gutter(i)).fetchSemanticsNode().config[SemanticsProperties.StateDescription].split(",")

    /** Scrolls so the join before block [i] is on screen with a few rows of block i-1 above it. */
    private fun showJoin(i: Int) {
        // The caret goes to the block first: the editor keeps the caret row in view, so a caret left at the top would pull the list back.
        val doc = checkNotNull(state).document!!
        doc.placeCaret(doc.blockStart(i))
        state!!.touch()
        rule.waitForIdle()
        rule.onNodeWithTag(FileEditorTags.Body).performScrollToIndex(i)
        rule.waitForIdle()
        rule.onNodeWithTag(FileEditorTags.Body).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -400f) }
        rule.waitForIdle()
    }

    private fun fieldText(i: Int): String =
        rule.onNodeWithTag(FileEditorTags.block(i)).fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)!!.text

    @Test fun aBlockJoinShowsNoBlankRowAndEveryLineOneNumber() {
        val state = open()
        val doc = state.document!!
        showJoin(1)
        val before = gutter(0)
        val after = gutter(1)
        val inBlock0 = doc.blockText(0).count { it == '\n' }
        assertEquals("block 0 draws one row per line", inBlock0, before.size)
        assertEquals((1..inBlock0).map { it.toString() }, before)
        assertEquals("the next row carries the next number", (inBlock0 + 1).toString(), after.first())
        assertFalse("no row without a number in unwrapped lines", (before + after).contains("-"))
    }

    @Test fun aLineBreakTypedInABlockRenumbersEveryLaterBlockAtOnce() {
        val state = open()
        val doc = state.document!!
        // A line break typed through the field at the very top (it moves every later line down by one).
        doc.placeCaret(0)
        doc.paste("\n")
        state.touch()
        rule.waitForIdle()
        showJoin(1)
        assertEquals((doc.firstLine(1) + 1).toString(), gutter(1).first())
        assertEquals((doc.blockText(0).count { it == '\n' }).toString(), gutter(0).last())
    }

    @Test fun aLineBreakTypedInOneBlockRenumbersAVisibleNextBlockAtOnce() {
        val state = open()
        val doc = state.document!!
        showJoin(1)
        // A line break typed in block 0 while block 1 is composed and on screen.
        doc.placeCaret(doc.blockStart(1) - 3)
        doc.paste("\n")
        state.touch()
        rule.waitForIdle()
        assertEquals((doc.firstLine(1) + 1).toString(), gutter(1).first())
        assertEquals(doc.blockText(1).removeSuffix("\n"), fieldText(1).removeSuffix("\n"))
    }

    @Test fun aMultiLineInsertTheDocumentMovesIntoTheNextBlockShowsAtOnce() {
        val state = open()
        val doc = state.document!!
        showJoin(1)
        doc.paste("NEW-A\nNEW-B\n")
        state.touch()
        rule.waitForIdle()
        assertTrue(doc.blockText(1).startsWith("NEW-A\nNEW-B\n"))
        assertEquals(doc.blockText(1).removeSuffix("\n"), fieldText(1).removeSuffix("\n"))
        // The rendered rows follow the new text too (the gutter draws one number per line of the field's layout).
        assertEquals(doc.blockText(1).removeSuffix("\n").count { it == '\n' } + 1, gutter(1).size)
        assertEquals("201", gutter(1).first())
    }

    @Test fun theMetaLineKeepsTheThousandsSeparator() {
        val big = "x\n".repeat(35_462) + "target\n"
        val files = FakeFiles()
        files.editOpens[path] = EditOpen.Ok(EditRead(path, path, false, big.length.toLong(), "1", "a".repeat(64), "lf", false, true, 420, big))
        val state = FileEditorState(files, path, "app.log", big.length.toLong(), CoroutineScope(Dispatchers.Unconfined)).also { it.open() }
        val doc = state.document!!
        doc.placeCaret(doc.lineStartOffset(35_462))
        assertTrue(metaLine(state), metaLine(state).startsWith("Line 35,463, col 1 "))
    }

    @Test fun findOpenedOnASelectionPutsTheCaretAtTheEndOfTheQuery() {
        val state = open()
        val doc = state.document!!
        doc.select(0, 3)
        state.find.open()
        rule.waitForIdle()
        val sel = rule.onNodeWithTag(FindTags.Query).fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]
        assertEquals("row", state.find.options.query)
        assertEquals(TextRange(3), sel)
    }
}
