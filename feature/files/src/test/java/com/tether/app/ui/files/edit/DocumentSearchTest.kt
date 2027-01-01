package com.tether.app.ui.files.edit

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import kotlin.coroutines.CoroutineContext

/** Find and replace over the one document: the stream, the cap, joins, regex, the pause, one undo step, the worker thread. */
class DocumentSearchTest {
    private fun lines(n: Int, width: Int = 30) = buildString { for (i in 0 until n) append("line ").append(i).append(' ').append("x".repeat(width)).append('\n') }

    private fun awaitUntil(what: String = "timed out", cond: () -> Boolean) {
        val end = System.currentTimeMillis() + 90_000
        while (!cond() && System.currentTimeMillis() < end) Thread.sleep(5)
        assertTrue(what, cond())
    }

    private fun finder(doc: EditorDocument, work: CoroutineDispatcher = Dispatchers.Default, changed: () -> Unit = {}) =
        FindState({ doc }, CoroutineScope(Dispatchers.Unconfined), work, changed)

    /** Runs Replace all and waits until it has landed (the screen is told after the text changed). */
    private fun replaceAllAndWait(doc: EditorDocument, query: String, replacement: String, vararg toggles: String) {
        val landed = java.util.concurrent.CountDownLatch(1)
        val armed = java.util.concurrent.atomic.AtomicBoolean(false)
        var before = -1
        // The search's own first selection may still be telling the screen on the worker thread: only a changed text counts.
        val find = finder(doc, changed = { if (armed.get() && doc.textVersion != before) landed.countDown() })
        find.search(query, *toggles)
        find.enterReplacement(replacement)
        before = doc.textVersion
        armed.set(true)
        find.replaceAll()
        assertTrue("replace all did not land", landed.await(90, java.util.concurrent.TimeUnit.SECONDS))
    }

    /** A clock that reads 0 once (the search starting) and 3 s on every later look: the regex limit passes at once. */
    private fun lateClock(): () -> Long {
        val calls = java.util.concurrent.atomic.AtomicInteger()
        return { if (calls.getAndIncrement() == 0) 0L else 3_000L }
    }

    private fun FindState.search(query: String, vararg toggles: String) {
        open()
        if ("case" in toggles) toggleMatchCase()
        if ("word" in toggles) toggleWholeWord()
        if ("regex" in toggles) toggleRegex()
        setQuery(query)
        awaitUntil("search did not finish") { matches.complete }
    }

    @Test fun plainTextCaseWholeWordAndRegex() {
        val text = "Timeout timeout TIMEOUT timeouts\n"
        assertEquals(4, DocumentSearch.search(text, FindOptions("timeout")).count)
        assertEquals(2, DocumentSearch.search(text, FindOptions("timeout", matchCase = true)).count)
        assertEquals(3, DocumentSearch.search(text, FindOptions("timeout", wholeWord = true)).count)
        assertEquals(4, DocumentSearch.search(text, FindOptions("time\\w+t", regex = true)).count)
        assertEquals(0, DocumentSearch.search(text, FindOptions("")).count)
    }

    @Test fun anInvalidPatternIsMarkedAndFindsNothing() {
        val doc = EditorDocument("abc\n")
        val find = finder(doc)
        find.open()
        find.toggleRegex()
        find.setQuery("(")
        assertTrue(find.invalid)
        assertEquals("", find.countText)
        assertEquals(DocumentSearch.Compiled.Invalid, DocumentSearch.compile(FindOptions("[", regex = true)))
    }

    @Test fun aMatchAcrossABlockJoinIsFound() {
        // One line far longer than a block is cut into pieces; the word sits right on the first join.
        val text = "x".repeat(BlockSplitter.TARGET - 3) + "needle" + "y".repeat(50) + "\n"
        val doc = EditorDocument(text)
        assertTrue("the text is in several blocks", doc.blockCount >= 2)
        val join = doc.blockStart(1)
        assertTrue("the word spans the join", BlockSplitter.TARGET - 3 < join && join < BlockSplitter.TARGET + 3)
        val find = finder(doc)
        find.search("needle")
        assertEquals(1, find.matches.count)
        assertEquals(BlockSplitter.TARGET - 3, find.matches.starts[0])
        assertEquals(BlockSplitter.TARGET + 3, find.matches.ends[0])
        assertEquals("needle", doc.selectedText())
    }

    @Test fun theCountStreamsInAndStopsAtTenThousandPlus() {
        val text = "ab\n".repeat(12_000)
        val batches = ArrayList<Int>()
        val result = DocumentSearch.search(text, FindOptions("ab")) { batches += it.count }
        assertEquals(10_000, result.count)
        assertTrue(result.capped)
        assertTrue("it streamed: more than the final batch", batches.size > 1)
        assertEquals(batches.sorted(), batches)
        val doc = EditorDocument(text)
        val find = finder(doc)
        find.search("ab")
        assertTrue(find.countText, find.countText.endsWith("of 10,000+"))
        assertEquals(10_000, find.matches.count)
        // Below the cap the count is plain.
        val small = finder(EditorDocument("ab\nab\nab\n"))
        small.search("ab")
        assertEquals("1 of 3", small.countText)
    }

    @Test fun theCountReadsThreeOfDotsWhileItStreamsThenTheTotal() {
        val partial = MatchList(intArrayOf(0, 5, 9), intArrayOf(2, 7, 11), 3, complete = false, capped = false)
        assertEquals("3 of …", FindState.countLabel(partial, 2))
        assertEquals("…", FindState.countLabel(MatchList.Empty, -1))
        val full = MatchList(IntArray(1204), IntArray(1204), 1204, complete = true, capped = false)
        assertEquals("3 of 1,204", FindState.countLabel(full, 2))
        val capped = MatchList(IntArray(10_000), IntArray(10_000), 10_000, complete = true, capped = true)
        assertEquals("3 of 10,000+", FindState.countLabel(capped, 2))
        assertEquals("No matches", FindState.countLabel(MatchList.Done, -1))
    }

    @Test fun aRegexSearchPausesAfterTwoSecondsAndKeepSearchingResumesIt() {
        val text = "12 ab ".repeat(8_000)
        val control = SearchControl(lateClock())
        var pausedAt = -1
        control.onPaused = { pausedAt = it }
        val done = java.util.concurrent.atomic.AtomicReference<MatchList>()
        val worker = Thread { done.set(DocumentSearch.search(text, FindOptions("\\d+", regex = true), control)) }
        worker.start()
        awaitUntil("never paused") { pausedAt >= 0 }
        assertEquals(pausedAt, control.pausedPercent)
        assertTrue(pausedAt in 0..100)
        assertTrue("paused, not finished", done.get() == null)
        control.resume()
        worker.join(90_000)
        assertEquals(8_000, done.get().count)
    }

    @Test fun aPlainTextSearchNeverPauses() {
        val text = "12 ab ".repeat(8_000)
        val control = SearchControl(lateClock())
        var paused = false
        control.onPaused = { paused = true }
        val r = DocumentSearch.search(text, FindOptions("12"), control)
        assertEquals(8_000, r.count)
        assertFalse(paused)
    }

    @Test fun closingFindCancelsAPausedSearch() {
        val text = "12 ab ".repeat(8_000)
        val control = SearchControl(lateClock())
        var paused = false
        control.onPaused = { paused = true }
        var cancelled = false
        val worker = Thread {
            try { DocumentSearch.search(text, FindOptions("\\d+", regex = true), control) } catch (_: kotlin.coroutines.cancellation.CancellationException) { cancelled = true }
        }
        worker.start()
        awaitUntil("never paused") { paused }
        control.cancel()
        worker.join(90_000)
        assertTrue(cancelled)
    }

    @Test fun theSearchRunsOnTheWorkerAndNeverOnTheCallersThread() {
        val seen = CopyOnWriteArrayList<String>()
        val exec = Executors.newSingleThreadExecutor { Thread(it, "find-worker") }
        val work = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) = exec.execute { seen += Thread.currentThread().name; block.run() }
        }
        try {
            val doc = EditorDocument(lines(200))
            val find = finder(doc, work)
            find.search("line")
            assertEquals(200, find.matches.count)
            assertTrue("the search was handed to the worker", seen.isNotEmpty())
            assertTrue(seen.all { it == "find-worker" })
            assertNotEquals(Thread.currentThread().name, "find-worker")
        } finally {
            exec.shutdownNow()
        }
    }

    @Test fun replaceAllIsOneUndoStepAndUndoRestoresTheExactText() {
        val original = lines(600)
        val doc = EditorDocument(original)
        replaceAllAndWait(doc, "line", "ROW")
        assertEquals(original.replace("line", "ROW"), doc.text())
        assertTrue(doc.undo())
        assertEquals(original, doc.text())
        assertFalse("one step only", doc.canUndo)
        assertTrue(doc.redo())
        assertEquals(original.replace("line", "ROW"), doc.text())
    }

    @Test fun replaceAllReachesPastTheCountCap() {
        val original = "ab\n".repeat(12_000)
        val doc = EditorDocument(original)
        replaceAllAndWait(doc, "ab", "c")
        assertEquals("c\n".repeat(12_000), doc.text())
    }

    @Test fun replaceOneIsOneStepEachAndMovesToTheNextMatch() {
        val doc = EditorDocument("foo bar foo bar foo\n")
        val find = finder(doc)
        find.search("foo")
        assertEquals("foo", doc.selectedText())
        assertEquals(0, doc.selStart)
        find.enterReplacement("X")
        find.replaceOne()
        assertEquals("X bar foo bar foo\n", doc.text())
        awaitUntil("next match not selected") { doc.selectedText() == "foo" && doc.selStart == 6 }
        find.replaceOne()
        assertEquals("X bar X bar foo\n", doc.text())
        assertTrue(doc.undo())
        assertEquals("X bar foo bar foo\n", doc.text())
        assertTrue(doc.undo())
        assertEquals("foo bar foo bar foo\n", doc.text())
    }

    @Test fun regexReplacementReadsGroups() {
        val doc = EditorDocument("a=1\nb=2\n")
        replaceAllAndWait(doc, "(\\w)=(\\d)", "\$2:\$1", "regex")
        assertEquals("1:a\n2:b\n", doc.text())
    }

    @Test fun nextAndPreviousWrapAndFollowTheSelection() {
        val doc = EditorDocument("k a k b k\n")
        val find = finder(doc)
        find.search("k")
        assertEquals(0, find.current)
        find.next(); assertEquals(1, find.current)
        find.next(); assertEquals(2, find.current)
        find.next(); assertEquals(0, find.current)
        find.previous(); assertEquals(2, find.current)
        assertEquals("3 of 3", find.countText)
    }

    // ---- Go to line and the gutter's running count -------------------------------------------------------

    @Test fun goToLineLandsOnTheRightBlockAndOffsetForEveryLine() {
        val text = lines(5_000, width = 25)
        val doc = EditorDocument(text)
        assertTrue(doc.blockCount > 10)
        var expected = 0
        for (line in 0 until 5_000) {
            assertEquals("line $line", expected, doc.lineStartOffset(line))
            expected = text.indexOf('\n', expected) + 1
        }
        // 5,000 lines and the empty one after the final newline, as the web counts them.
        assertEquals("past the end lands on the last line", doc.length, doc.lineStartOffset(99_999))
        assertEquals(0, doc.lineStartOffset(-3))
    }

    @Test fun goToLineSubmitMovesTheCaretAndClamps() {
        val files = com.tether.app.ui.files.FakeFiles()
        val path = "${com.tether.app.ui.files.FilesFixtures.ROOT}/a.log"
        val text = lines(300)
        files.editOpens[path] = com.tether.app.client.EditOpen.Ok(com.tether.app.client.EditRead(path, path, false, text.length.toLong(), "1", "a".repeat(64), "lf", false, true, 420, text))
        val state = FileEditorState(files, path, "a.log", text.length.toLong(), CoroutineScope(Dispatchers.Unconfined)).also { it.open() }
        state.openGoToLine()
        state.enterGoToLine("12x3")
        assertEquals("123", state.goToLine)
        state.submitGoToLine()
        assertEquals(null, state.goToLine)
        assertEquals(122, state.document!!.lineOf(state.document!!.focus))
        assertEquals(state.document!!.lineStartOffset(122), state.document!!.focus)
        state.openGoToLine(); state.enterGoToLine("99999"); state.submitGoToLine()
        assertEquals(300, state.document!!.lineOf(state.document!!.focus))
        state.openGoToLine(); state.enterGoToLine("0"); state.submitGoToLine()
        assertEquals(0, state.document!!.focus)
    }

    @Test fun lineNumbersStayRightAfterAMultiLinePasteInTheMiddleOfABlock() {
        val doc = EditorDocument(lines(400))
        val mid = doc.blockStart(2) + 40
        doc.placeCaret(mid)
        doc.paste("p1\np2\np3\n" + "q".repeat(9_000) + "\nlast\n")
        val text = doc.text()
        for (i in 0 until doc.blockCount) {
            val expected = text.substring(0, doc.blockStart(i)).count { it == '\n' }
            assertEquals("block $i first line", expected, doc.firstLine(i))
        }
        assertEquals(text.count { it == '\n' } + 1, doc.lineCount)
        assertEquals(text.indexOf("p2"), doc.lineStartOffset(doc.lineOf(text.indexOf("p2"))))
    }
}
