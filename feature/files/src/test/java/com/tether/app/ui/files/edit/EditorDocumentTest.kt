package com.tether.app.ui.files.edit

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The block model: one continuous document over many blocks (spec 3.3.1), exact to the byte. */
class EditorDocumentTest {
    private fun lines(n: Int, width: Int = 30, end: String = "\n") = buildString { for (i in 0 until n) append("line ").append(i).append(' ').append("x".repeat(width)).append(end) }

    private val samples = mapOf(
        "lf" to lines(900),
        "crlf" to lines(900, end = "\r\n"),
        "mixed" to lines(300) + lines(300, end = "\r\n") + "tail\rcarriage\r",
        "bom char kept as text" to "﻿" + lines(400),
        "no final newline" to lines(500).trimEnd('\n'),
        "empty" to "",
        "one newline" to "\n",
        "long line" to "a".repeat(9_500) + "\n" + "b b b ".repeat(2_000) + "\nend",
        "unicode" to "😀é\n".repeat(3_000),
    )

    @Test fun everyShapeRoundTripsExactly() {
        for ((name, text) in samples) {
            val doc = EditorDocument(text, "lf")
            assertEquals(name, text, doc.text())
            assertEquals(name, text.length, doc.length)
            assertArrayEquals(name, text.toByteArray(), doc.text().toByteArray())
            assertEquals(name, text, BlockSplitter.split(text).joinToString(""))
        }
    }

    @Test fun blocksStayNearTheTargetAndPreferLineEnds() {
        val doc = EditorDocument(lines(900))
        assertTrue(doc.blockCount > 3)
        for (i in 0 until doc.blockCount) {
            assertTrue(doc.blockText(i).length <= BlockSplitter.TARGET)
            if (i < doc.blockCount - 1) assertTrue("block $i ends at a line end", doc.blockText(i).endsWith('\n'))
        }
    }

    @Test fun aLongLineIsConsecutivePiecesAndTheSavedTextIsUnchanged() {
        val long = "word ".repeat(5_000) + "\nnext\n"
        val doc = EditorDocument(long)
        assertTrue(doc.blockCount >= 6)
        // A piece cuts after a space in its last 200 characters, so a join reads like a word wrap.
        assertTrue(doc.blockText(0).endsWith(" "))
        assertEquals(long, doc.text())
        // The next piece starts mid-line: no line number on its first row.
        assertFalse(doc.startsLine(1))
        assertEquals(1, doc.lineOf(doc.length - 1))
    }

    @Test fun lineNumbersRunAcrossBlocksAndFollowEdits() {
        val doc = EditorDocument(lines(900))
        val last = doc.blockCount - 1
        assertEquals(900 - doc.blockText(last).count { it == '\n' }, doc.firstLine(last))
        assertEquals(900, doc.lineCount - 1)
        doc.userEdit(0, 0, "a\nb\n")
        assertEquals(902, doc.lineCount - 1)
        assertEquals(902 - doc.blockText(last).count { it == '\n' }, doc.firstLine(doc.blockCount - 1))
    }

    @Test fun typingAtAMidBlockOffsetLandsThereNotAtTheBlockStart() {
        val text = lines(900)
        val doc = EditorDocument(text)
        val offset = doc.blockStart(2) + 1234
        val caret = doc.fieldCaretFor(offset)
        assertEquals(2, caret.block)
        assertEquals(1234, caret.inBlock)
        // The field types 50 characters at ITS caret (in-block offset 1234); the document must take them there.
        val typed = "0123456789".repeat(5)
        val old = doc.blockText(caret.block)
        val next = old.substring(0, caret.inBlock) + typed + old.substring(caret.inBlock)
        doc.applyFieldEdit(caret.block, next, caret.inBlock + typed.length, caret.inBlock + typed.length)
        assertEquals(text.substring(0, offset) + typed + text.substring(offset), doc.text())
        assertEquals(offset + typed.length, doc.focus)
    }

    @Test fun editsAcrossABlockJoinAreOneStepAndUndoRestoresTheBytes() {
        val text = lines(900)
        val doc = EditorDocument(text)
        val join = doc.blockStart(1)
        doc.userEdit(join - 20, join + 20, "REPLACED")
        assertEquals(text.substring(0, join - 20) + "REPLACED" + text.substring(join + 20), doc.text())
        assertTrue(doc.isDirty())
        assertTrue(doc.undo())
        assertEquals(text, doc.text())
        assertFalse(doc.isDirty())
        assertEquals(join + 20, doc.focus)
        assertTrue(doc.redo())
        assertEquals(text.substring(0, join - 20) + "REPLACED" + text.substring(join + 20), doc.text())
    }

    @Test fun oneHistoryAcrossBlocksInOrder() {
        var t = 0L
        val doc = EditorDocument(lines(900), "lf") { t }
        val original = doc.text()
        doc.userEdit(5, 5, "A")
        t += 5_000
        doc.userEdit(doc.length - 3, doc.length - 3, "B")
        t += 5_000
        doc.userEdit(doc.blockStart(1) + 2, doc.blockStart(1) + 2, "C")
        doc.undo()
        assertFalse("C" in doc.text().substring(doc.blockStart(1), doc.blockStart(1) + 20))
        doc.undo()
        doc.undo()
        assertEquals(original, doc.text())
        assertFalse(doc.canUndo)
    }

    @Test fun typingCoalescesInsideThePauseAndBreaksAfterIt() {
        var t = 0L
        val doc = EditorDocument("", "lf") { t }
        "hello".forEachIndexed { i, c -> t += 100; doc.userEdit(i, i, c.toString(), coalesce = true) }
        t += 5_000
        doc.userEdit(5, 5, "!", coalesce = true)
        assertEquals("hello!", doc.text())
        doc.undo()
        assertEquals("hello", doc.text())
        doc.undo()
        assertEquals("", doc.text())
    }

    @Test fun historyKeepsAtLeastOneHundredSteps() {
        var t = 0L
        val doc = EditorDocument("", "lf") { t += 10_000; t }
        repeat(150) { doc.userEdit(doc.length, doc.length, "x") }
        repeat(150) { assertTrue(doc.undo()) }
        assertEquals("", doc.text())
    }

    @Test fun multiLinePasteResplitsAndPutsTheCaretAfterIt() {
        val doc = EditorDocument("start\nend")
        val big = lines(2_000)
        doc.placeCaret(6)
        val blocksBefore = doc.blockCount
        doc.paste(big)
        assertEquals("start\n" + big + "end", doc.text())
        assertTrue(doc.blockCount > blocksBefore + 5)
        assertEquals(6 + big.length, doc.focus)
        assertFalse(doc.hasSelection)
        doc.undo()
        assertEquals("start\nend", doc.text())
    }

    @Test fun selectionAcrossABlockJoinCopiesCutsAndPastesAsDocumentText() {
        val text = lines(900)
        val doc = EditorDocument(text)
        val join = doc.blockStart(1)
        doc.select(join - 15, join + 15)
        assertEquals(text.substring(join - 15, join + 15), doc.selectedText())
        // The wash is drawn in each block the range touches, in that block's own coordinates.
        assertEquals(doc.blockText(0).length - 15 until doc.blockText(0).length, doc.selectionInBlock(0))
        assertEquals(0 until 15, doc.selectionInBlock(1))
        assertEquals(null, doc.selectionInBlock(2))
        val cut = doc.cut()
        assertEquals(text.substring(join - 15, join + 15), cut)
        assertEquals(text.removeRange(join - 15, join + 15), doc.text())
        doc.paste(cut)
        assertEquals(text, doc.text())
        doc.selectAll()
        assertEquals(text, doc.selectedText())
        doc.paste("x")
        assertEquals("x", doc.text())
        doc.undo()
        assertEquals(text, doc.text())
    }

    @Test fun editedIsAnExactCompareSoTypingAndDeletingBackIsClean() {
        val doc = EditorDocument("abc\n")
        assertFalse(doc.isDirty())
        doc.userEdit(1, 1, "Z")
        assertTrue(doc.isDirty())
        doc.userEdit(1, 2, "")
        assertFalse(doc.isDirty())
        doc.userEdit(0, 0, "q")
        doc.markSaved()
        assertFalse(doc.isDirty())
        doc.userEdit(0, 1, "")
        assertTrue(doc.isDirty())
    }

    @Test fun crlfFilesKeepPairsWholeAndTakeCrlfBreaks() {
        val doc = EditorDocument("a\r\nb\r\n", "crlf")
        doc.userEdit(2, 2, "\n")
        assertEquals("a\r\n\r\nb\r\n", doc.text())
        // Backspace after the break removes the whole pair, never the LF alone.
        doc.userEdit(2, 3, "")
        assertEquals("a\r\nb\r\n", doc.text())
        doc.placeCaret(doc.length)
        doc.paste("x\ny")
        assertEquals("a\r\nb\r\nx\r\ny", doc.text())
    }

    @Test fun mixedFilesKeepEachEndingAndNewLinesAreLf() {
        val text = "a\r\nb\nc\r\n"
        val doc = EditorDocument(text, "mixed")
        doc.userEdit(0, 0, "n\r\n")
        assertEquals("n\na\r\nb\nc\r\n", doc.text())
    }

    @Test fun aFiveMebibyteFileSplitsJoinsEditsAndUndoesToTheSameBytes() {
        val sb = StringBuilder()
        var i = 0
        while (sb.length < 5 * 1024 * 1024 - 100) {
            sb.append(if (i % 997 == 0) "wide ".repeat(1_200) else "row $i é 😀 ${"z".repeat(i % 80)}").append(if (i % 5 == 0) "\r\n" else "\n")
            i++
        }
        val text = sb.toString()
        val bytes = text.toByteArray()
        val doc = EditorDocument(text, "mixed")
        assertTrue(doc.blockCount > 1000)
        assertArrayEquals(bytes, doc.text().toByteArray())
        doc.userEdit(doc.length / 2, doc.length / 2 + 5_000, "edited\n".repeat(3))
        assertTrue(doc.isDirty())
        doc.undo()
        assertFalse(doc.isDirty())
        assertArrayEquals(bytes, doc.text().toByteArray())
    }
}
