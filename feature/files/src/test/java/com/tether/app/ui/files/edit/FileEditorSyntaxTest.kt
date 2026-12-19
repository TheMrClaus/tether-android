package com.tether.app.ui.files.edit

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.graphics.Color
import com.tether.app.client.EditOpen
import com.tether.app.client.EditRead
import com.tether.app.ui.files.FakeFiles
import com.tether.app.ui.files.FilesFixtures.ROOT
import com.tether.app.ui.files.LocalSvgDispatcher
import com.tether.app.ui.files.SyntaxHighlighter
import com.tether.app.ui.theme.LocalReducedMotion
import com.tether.app.ui.theme.SyntaxPalette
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

/** D3-29: the editor's syntax colours keep every offset, and its 2 dp accent frame shows while the editor has focus. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-xhdpi")
class FileEditorSyntaxTest {
    @org.junit.Before fun unconfinedSyntax() { com.tether.app.ui.files.syntaxDispatcher = kotlinx.coroutines.Dispatchers.Unconfined; editDebounceMs = 0 }
    @get:Rule val rule = createComposeRule()

    @Test fun syntaxSpansColourTheBlockWithoutMovingAnyOffset() {
        val text = "export const a = 'x';\n"
        val spans = SyntaxHighlighter.highlight(text, "a.ts", SyntaxHighlighter.Flavour.Editor)
        val shown = CrDisplay("lf", Color.Gray, false, SyntaxPalette.Light, spans, 0).filter(AnnotatedString(text)).text
        assertEquals(text, shown.text)
        val keyword = shown.spanStyles.firstOrNull { it.item.color == SyntaxPalette.Light.keyword && it.start == 0 }
        assertTrue("export is a keyword colour", keyword != null)
        // The same block seen from the middle of a document: offsets are document offsets minus the block start.
        val moved = CrDisplay("lf", Color.Gray, false, SyntaxPalette.Light, spans.map { it.copy(start = it.start + 100, end = it.end + 100) }, 100).filter(AnnotatedString(text)).text
        assertEquals(shown.spanStyles.map { it.start to it.end }, moved.spanStyles.map { it.start to it.end })
    }

    /** Security F1 (R5): the editor's pass never runs on the main thread, at any size; it goes through the syntax dispatcher. */
    @Test fun theEditorLexesOffTheMainThread() {
        val path = "$ROOT/a.ts"
        val text = "const a = 1;\n"
        val files = FakeFiles()
        files.editOpens[path] = EditOpen.Ok(EditRead(path, path, false, text.length.toLong(), "1", "a".repeat(64), "lf", false, true, 420, text))
        val state = FileEditorState(files, path, "a.ts", text.length.toLong(), CoroutineScope(Dispatchers.Unconfined)).also { it.open() }
        val threads = java.util.Collections.synchronizedList(mutableListOf<String>())
        val exec = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "syntax-test") }
        com.tether.app.ui.files.syntaxDispatcher = object : kotlinx.coroutines.CoroutineDispatcher() {
            override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: Runnable) { exec.execute { threads += Thread.currentThread().name; block.run() } }
        }
        try {
            rule.setContent {
                TetherTheme(TetherSkin.Studio.mode) {
                    CompositionLocalProvider(LocalReducedMotion provides true, LocalSvgDispatcher provides Dispatchers.Unconfined) {
                        Box(Modifier.fillMaxSize()) { FileEditorScreen(state, onClose = {}, showKeys = false) }
                    }
                }
            }
            rule.waitUntil(20_000) { state.phase == EditorPhase.Ready }
            rule.waitUntil(20_000) { threads.isNotEmpty() }
            assertEquals(listOf("syntax-test"), threads.distinct())
        } finally {
            exec.shutdownNow()
        }
    }

    /** R6: a caret move bumps the state revision, never the text version; it must not start another lexing pass. */
    @Test fun aCaretMoveDoesNotRelex() {
        val path = "$ROOT/a.ts"
        val text = "const a = 1;\nconst b = 2;\n"
        val files = FakeFiles()
        files.editOpens[path] = EditOpen.Ok(EditRead(path, path, false, text.length.toLong(), "1", "a".repeat(64), "lf", false, true, 420, text))
        val state = FileEditorState(files, path, "a.ts", text.length.toLong(), CoroutineScope(Dispatchers.Unconfined)).also { it.open() }
        val passes = java.util.concurrent.atomic.AtomicInteger()
        com.tether.app.ui.files.syntaxDispatcher = object : kotlinx.coroutines.CoroutineDispatcher() {
            override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: Runnable) { passes.incrementAndGet(); block.run() }
        }
        rule.setContent {
            TetherTheme(TetherSkin.Studio.mode) {
                CompositionLocalProvider(LocalReducedMotion provides true, LocalSvgDispatcher provides Dispatchers.Unconfined) {
                    Box(Modifier.fillMaxSize()) { FileEditorScreen(state, onClose = {}, showKeys = false) }
                }
            }
        }
        rule.waitUntil(20_000) { state.phase == EditorPhase.Ready }
        rule.waitUntil(20_000) { passes.get() >= 1 }
        rule.waitForIdle()
        val before = passes.get()
        val rev = state.revision
        state.document!!.placeCaret(5)
        state.touch()
        state.document!!.placeCaret(14)
        state.touch()
        rule.waitForIdle()
        assertTrue("the revision moved", state.revision > rev)
        assertEquals("no pass for a caret move", before, passes.get())
        state.document!!.userEdit(0, 0, "x")
        state.touch()
        rule.waitForIdle()
        assertTrue("an edit does start one", passes.get() > before)
    }

    /** R6: never two passes at once (a cancelled one may still be inside a native regex call). */
    @Test fun theSyntaxDispatcherRunsOnePassAtATime() {
        val d = com.tether.app.ui.files.newSyntaxDispatcher()
        val running = java.util.concurrent.atomic.AtomicInteger()
        val peak = java.util.concurrent.atomic.AtomicInteger()
        val done = java.util.concurrent.CountDownLatch(8)
        repeat(8) {
            d.dispatch(kotlin.coroutines.EmptyCoroutineContext, Runnable {
                peak.accumulateAndGet(running.incrementAndGet()) { a, b -> maxOf(a, b) }
                Thread.sleep(30)
                running.decrementAndGet()
                done.countDown()
            })
        }
        assertTrue(done.await(20, java.util.concurrent.TimeUnit.SECONDS))
        assertEquals(1, peak.get())
    }

    @Test fun theFrameShowsOnlyWhileTheEditorHasFocus() {
        val path = "$ROOT/a.ts"
        val text = "const a = 1;\n"
        val files = FakeFiles()
        files.editOpens[path] = EditOpen.Ok(EditRead(path, path, false, text.length.toLong(), "1", "a".repeat(64), "lf", false, true, 420, text))
        val state = FileEditorState(files, path, "a.ts", text.length.toLong(), CoroutineScope(Dispatchers.Unconfined)).also { it.open() }
        rule.setContent {
            TetherTheme(TetherSkin.Studio.mode) {
                CompositionLocalProvider(LocalReducedMotion provides true, LocalSvgDispatcher provides Dispatchers.Unconfined) {
                    Box(Modifier.fillMaxSize()) { FileEditorScreen(state, onClose = {}, showKeys = false) }
                }
            }
        }
        rule.waitUntil(20_000) { state.phase == EditorPhase.Ready }
        rule.waitForIdle()
        fun frame() = rule.onNodeWithTag(FileEditorMoreTags.Frame).fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)
        assertEquals("plain", frame())
        rule.onNodeWithTag(FileEditorTags.block(0)).performClick()
        rule.waitForIdle()
        assertEquals("framed", frame())
    }
}
