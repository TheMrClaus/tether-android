package com.tether.app.ui.files

import com.tether.app.client.Utf8Stream
import com.tether.app.client.WorkspaceFileEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/** L7b D3-19/20/22/26 pure rules: sort, filter, kind, type label, crumb collapse, line counts, footer note, streaming UTF-8. */
class FileListViewTest {
    private fun dir(n: String) = WorkspaceFileEntry(n, "/w/$n", 4096, 1.0, true)
    private fun file(n: String, size: Long = 1, mtime: Double = 1.0) = WorkspaceFileEntry(n, "/w/$n", size, mtime, false)
    private fun names(l: List<WorkspaceFileEntry>) = l.map { it.name }

    @Test fun nameSortIsNaturalCaseInsensitiveFoldersFirst() {
        val all = listOf(file("file10"), file("File2"), dir("zeta"), file("apple"), dir("Alpha"))
        assertEquals(listOf("Alpha", "zeta", "apple", "File2", "file10"), names(FileListView.visible(all, FileSort.Name, "")))
    }

    @Test fun sizeSortIsLargerFirstAndModifiedNewerFirstWithFoldersFirst() {
        val all = listOf(file("a", 5, 3.0), file("b", 50, 1.0), dir("d"), file("c", 20, 2.0))
        assertEquals(listOf("d", "b", "c", "a"), names(FileListView.visible(all, FileSort.Size, "")))
        assertEquals(listOf("d", "a", "c", "b"), names(FileListView.visible(all, FileSort.Modified, "")))
    }

    @Test fun filterTrimsAndIgnoresCase() {
        val all = listOf(file("README.md"), file("notes.txt"), dir("src"))
        assertEquals(listOf("README.md"), names(FileListView.visible(all, FileSort.Name, "  rEAD ")))
        assertEquals(3, FileListView.visible(all, FileSort.Name, "   ").size)
        assertTrue(FileListView.visible(all, FileSort.Name, "zzz").isEmpty())
    }

    @Test fun footerCountsSayFolderAndFileSingularAndPlural() {
        assertEquals("1 folder · 3 files", FileListView.footerCounts(listOf(dir("a"), file("b"), file("c"), file("d"))))
        assertEquals("0 folders · 1 file", FileListView.footerCounts(listOf(file("b"))))
        assertEquals("2 folders · 0 files", FileListView.footerCounts(listOf(dir("a"), dir("b"))))
    }

    @Test fun startEllipsisKeepsTheTailLikeTheWebsRtlCut() {
        assertEquals("/w/work", FileListView.startEllipsis("/w/work") { it.length <= 20 })
        assertEquals("…work/l0-plain", FileListView.startEllipsis("/home/x/work/work/l0-plain") { it.length <= 14 })
    }

    @Test fun kindAndTypeLabel() {
        assertEquals(EntryKind.Folder, FileListView.kindOf(dir("src")))
        assertEquals(EntryKind.Text, FileListView.kindOf(file("a.ts")))
        assertEquals(EntryKind.Other, FileListView.kindOf(file("a.md")))
        assertEquals(EntryKind.Other, FileListView.kindOf(file("a.bin")))
        assertEquals(EntryKind.Image, FileListView.kindOf(file("a.png")))
        assertEquals(EntryKind.Video, FileListView.kindOf(file("a.mp4")))
        assertEquals("PNG image", FileListView.typeLabel(file("a.png")))
        assertEquals("MP4 video", FileListView.typeLabel(file("a.mp4")))
        assertEquals("TS", FileListView.typeLabel(file("a.ts")))
        assertEquals("File", FileListView.typeLabel(file("Makefile")))
        assertEquals("Folder", FileListView.typeLabel(dir("x")))
    }

    @Test fun crumbsCollapseOnlyWithMoreThanTwoAndNotExpanded() {
        assertFalse(FileListView.collapses(2, false))
        assertTrue(FileListView.collapses(3, false))
        assertFalse(FileListView.collapses(5, true))
    }

    @Test fun folderNameAndLineCounts() {
        assertEquals("l0-plain", FileListView.folderName("/var/tmp/work/l0-plain/"))
        assertEquals("/", FileListView.folderName("/"))
        assertEquals(4, FileListView.lineCount("a\nb\nc\nd\n"))
        assertEquals(1, FileListView.lineCount(""))
        assertEquals("1,234", FileListView.grouped(1234, Locale.US))
    }

    @Test fun footerNotePerCase() {
        assertEquals("Read-only", FileListView.footerNote(PreviewKind.Image, false, false))
        assertEquals("View only · not UTF-8", FileListView.footerNote(PreviewKind.Text, true, false))
        assertEquals("View only · over 5 MB", FileListView.footerNote(PreviewKind.Text, false, true))
        assertEquals("Preview · UTF-8", FileListView.footerNote(PreviewKind.Text, false, false))
    }

    @Test fun streamingUtf8PassesACutCharacterButFailsARealInvalidByte() {
        val text = "é".repeat(2_000_000).toByteArray(Charsets.UTF_8)
        val cut = text.copyOf(1_048_575) // an odd length cuts the last 2-byte character in half
        assertTrue(Utf8Stream.isValid(cut))
        assertFalse(Utf8Stream.isValid(byteArrayOf(0x61, 0xFF.toByte(), 0x62)))
        assertFalse(Utf8Stream.isValid(byteArrayOf(0xC3.toByte(), 0x28)))
    }
}
