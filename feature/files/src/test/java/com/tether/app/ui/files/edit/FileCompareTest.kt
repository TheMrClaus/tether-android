package com.tether.app.ui.files.edit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Yours against the disk, as the web's conflict view shows it: exactly the changed lines, folds, counts. */
class FileCompareTest {
    private val disk = "server:\n  port: 9090\n  host: 0.0.0.0\nlogging:\n  level: info\n  format: json\nfeatures:\n  search: true\n  exports: false\n"
    private val yours = disk.replace("9090", "8080").replace("info", "debug").replace("exports: false", "exports: true")

    @Test fun showsExactlyTheChangedLinesAsDiskThenYours() {
        val c = FileCompare.compare(disk, yours)
        assertEquals(3, c.changedLines)
        assertFalse(c.identical)
        val del = c.rows.filterIsInstance<CompareRow.Del>().map { it.text }
        val add = c.rows.filterIsInstance<CompareRow.Add>().map { it.text }
        assertEquals(listOf("  port: 9090", "  level: info", "  exports: false"), del)
        assertEquals(listOf("  port: 8080", "  level: debug", "  exports: true"), add)
        // Every other line is plain context, in order, none dropped.
        assertEquals(9 - 3, c.rows.filterIsInstance<CompareRow.Ctx>().size)
        assertTrue(c.rows.none { it is CompareRow.More })
    }

    @Test fun anIdenticalPairHasNoChanges() {
        val c = FileCompare.compare(disk, disk)
        assertTrue(c.identical)
        assertEquals(0, c.changedLines)
    }

    @Test fun aRunOfMoreThanSixPlainLinesIsFolded() {
        val body = (1..40).joinToString("") { "row $it\n" }
        val c = FileCompare.compare("top\n$body" + "end\n", "TOP\n$body" + "end\n")
        val more = c.rows.filterIsInstance<CompareRow.More>()
        assertEquals(1, more.size)
        assertEquals(1, c.changedLines)
        // 41 plain lines after the change: 3 shown, the rest folded.
        assertEquals(41 - 3, more[0].count)
    }

    @Test fun aMissingFinalNewlineIsAChange() {
        val c = FileCompare.compare("a\nb\n", "a\nb")
        assertEquals(1, c.changedLines)
        assertEquals(listOf("b"), c.rows.filterIsInstance<CompareRow.Del>().map { it.text })
        assertEquals(listOf("b"), c.rows.filterIsInstance<CompareRow.Add>().map { it.text })
    }

    @Test fun insertedAndRemovedLinesCountTheLargerSide() {
        val c = FileCompare.compare("a\nb\nc\n", "a\nX\nY\nZ\nc\n")
        assertEquals(3, c.changedLines)
        assertEquals(1, c.rows.filterIsInstance<CompareRow.Del>().size)
        assertEquals(3, c.rows.filterIsInstance<CompareRow.Add>().size)
    }

    @Test fun aBigFileWithTwoEditsComparesFast() {
        val base = (1..60_000).joinToString("") { "line $it\n" }
        val edited = base.replace("line 100\n", "line one hundred\n").replace("line 59000\n", "")
        val t0 = System.nanoTime()
        val c = FileCompare.compare(base, edited)
        assertEquals(2, c.changedLines)
        assertTrue("took ${(System.nanoTime() - t0) / 1_000_000} ms", (System.nanoTime() - t0) / 1_000_000 < 5_000)
    }
}
