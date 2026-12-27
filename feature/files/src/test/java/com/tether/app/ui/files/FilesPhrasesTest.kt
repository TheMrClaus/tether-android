package com.tether.app.ui.files

import org.junit.Assert.assertEquals
import org.junit.Test

/** The English of every counted and composed files sentence. */
class FilesPhrasesTest {
    @Test fun `list counts`() {
        assertEquals("0 folders", FilesPhrases.folders(0))
        assertEquals("1 folder", FilesPhrases.folders(1))
        assertEquals("2 folders", FilesPhrases.folders(2))
        assertEquals("1500 folders", FilesPhrases.folders(1500))
        assertEquals("0 files", FilesPhrases.files(0))
        assertEquals("1 file", FilesPhrases.files(1))
        assertEquals("2 files", FilesPhrases.files(2))
        assertEquals("1500 files", FilesPhrases.files(1500))
        assertEquals("0 items", FilesPhrases.items(0))
        assertEquals("1 items", FilesPhrases.items(1))
        assertEquals("2 items", FilesPhrases.items(2))
        assertEquals("1500 items", FilesPhrases.items(1500))
        assertEquals("src · 0 items", FilesPhrases.folderItems("src", 0))
        assertEquals("src · 1 items", FilesPhrases.folderItems("src", 1))
        assertEquals("src · 2 items", FilesPhrases.folderItems("src", 2))
        assertEquals("src · 1500 items", FilesPhrases.folderItems("src", 1500))
    }

    @Test fun `line counts`() {
        assertEquals("0 lines", FilesPhrases.lines(0))
        assertEquals("1 line", FilesPhrases.lines(1))
        assertEquals("2 lines", FilesPhrases.lines(2))
        assertEquals("1500 lines", FilesPhrases.lines(1500))
        assertEquals("0 lines", FilesPhrases.metaLines(0))
        assertEquals("1 lines", FilesPhrases.metaLines(1))
        assertEquals("2 lines", FilesPhrases.metaLines(2))
        assertEquals("1500 lines", FilesPhrases.metaLines(1500))
        assertEquals("0 lines changed", FilesPhrases.linesChanged(0))
        assertEquals("1 line changed", FilesPhrases.linesChanged(1))
        assertEquals("2 lines changed", FilesPhrases.linesChanged(2))
        assertEquals("1500 lines changed", FilesPhrases.linesChanged(1500))
        assertEquals("a.kt · 0 lines differ", FilesPhrases.linesDiffer("a.kt", 0))
        assertEquals("a.kt · 1 line differs", FilesPhrases.linesDiffer("a.kt", 1))
        assertEquals("a.kt · 2 lines differ", FilesPhrases.linesDiffer("a.kt", 2))
        assertEquals("a.kt · 1500 lines differ", FilesPhrases.linesDiffer("a.kt", 1500))
        assertEquals("0 unchanged lines", FilesPhrases.unchangedLines(0))
        assertEquals("1 unchanged line", FilesPhrases.unchangedLines(1))
        assertEquals("2 unchanged lines", FilesPhrases.unchangedLines(2))
        assertEquals("1500 unchanged lines", FilesPhrases.unchangedLines(1500))
        assertEquals("1,500 lines", FilesPhrases.lines(1500, "1,500"))
    }

    @Test fun `search and viewer`() {
        assertEquals("0 matches", FilesPhrases.matches(0, "0"))
        assertEquals("1 matches", FilesPhrases.matches(1, "1"))
        assertEquals("2 matches", FilesPhrases.matches(2, "2"))
        assertEquals("1500 matches", FilesPhrases.matches(1500, "1500"))
        assertEquals("Line 9 is past the end of this file (0 lines).", FilesPhrases.pastEnd(9, 0))
        assertEquals("Line 9 is past the end of this file (1 lines).", FilesPhrases.pastEnd(9, 1))
        assertEquals("Line 9 is past the end of this file (2 lines).", FilesPhrases.pastEnd(9, 2))
        assertEquals("Line 9 is past the end of this file (1500 lines).", FilesPhrases.pastEnd(9, 1500))
    }

    @Test fun `truncated and destination sentences`() {
        assertEquals("Showing the first 1 MB of 2 MB. Download the file to see all of it.", FilesPhrases.truncated("2 MB", canEdit = false))
        assertEquals("Showing the first 1 MB of 2 MB. Download the file to see all of it. Edit opens the whole file.", FilesPhrases.truncated("2 MB", canEdit = true))
        assertEquals("Move a.txt", FilesPhrases.destination(move = true, name = "a.txt"))
        assertEquals("Copy a.txt", FilesPhrases.destination(move = false, name = "a.txt"))
    }

    @Test fun `the six conflict sentences`() {
        assertEquals("Your edits are still here and nothing was saved. Compare the two versions, or choose which one to keep.", FilesPhrases.conflict(compare = true, tooLarge = false, notUtf8 = false))
        assertEquals("Your edits are still here and nothing was saved. Compare the two versions, or choose which one to keep. The file on disk is now larger than 5 MB, so the two versions cannot be compared here.", FilesPhrases.conflict(compare = true, tooLarge = true, notUtf8 = false))
        assertEquals("Your edits are still here and nothing was saved. Compare the two versions, or choose which one to keep. The file on disk is now not UTF-8 text, so the two versions cannot be compared here.", FilesPhrases.conflict(compare = true, tooLarge = false, notUtf8 = true))
        assertEquals("Your edits are still here and nothing was saved. Choose which version to keep.", FilesPhrases.conflict(compare = false, tooLarge = false, notUtf8 = false))
        assertEquals("Your edits are still here and nothing was saved. Choose which version to keep. The file on disk is now larger than 5 MB, so the two versions cannot be compared here.", FilesPhrases.conflict(compare = false, tooLarge = true, notUtf8 = false))
        assertEquals("Your edits are still here and nothing was saved. Choose which version to keep. The file on disk is now not UTF-8 text, so the two versions cannot be compared here.", FilesPhrases.conflict(compare = false, tooLarge = false, notUtf8 = true))
    }
}
