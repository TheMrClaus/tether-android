package com.tether.app.ui.files

import com.tether.app.client.FilesCopy
import com.tether.app.client.FilesResult
import com.tether.app.client.RangeRead
import com.tether.app.client.WorkspaceFiles
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** D3-27 / D3-28: the viewer sheet's probe, meta, notices, footer rules and Open preview. */
@OptIn(ExperimentalCoroutinesApi::class)
class FileViewerStateTest {
    private class ViewerFiles : WorkspaceFiles by FakeFiles() {
        val ranges = mutableMapOf<String, FilesResult<RangeRead>>()
        val reads = mutableListOf<String>()
        var preview: FilesResult<String> = FilesResult.Failed("x")
        override suspend fun readRange(path: String, offset: Long, length: Int, pinnedOrigin: String?, serverWords: Boolean): FilesResult<RangeRead> {
            reads += "$path $length"
            return ranges[path] ?: FilesResult.Failed("Not here", 404)
        }
        override suspend fun previewLocation(path: String): FilesResult<String> = preview
    }

    private val files = ViewerFiles()
    private fun ok(bytes: ByteArray, total: Long? = bytes.size.toLong()) = FilesResult.Ok(RangeRead(bytes, total, "http://s"))
    private fun TestScope.viewer() = FileViewerState(files, FakePlatform(), CoroutineScope(StandardTestDispatcher(testScheduler)))
    private suspend fun TestScope.opened(path: String, line: Int? = null, lineEnd: Int? = null): FileViewerState =
        viewer().also { it.open(FileViewerRequest(path, line, null, lineEnd)); advanceUntilIdle() }

    @Test fun anEmptyFileOrARangePastTheEndIsEmpty() = runTest {
        files.ranges["/w/a.ts"] = ok(ByteArray(0), 0)
        val s = opened("/w/a.ts")
        assertTrue(s.probe is ViewerProbe.Empty)
        assertEquals("Text · 0 B", s.meta)
        assertTrue(s.canEdit)
    }

    @Test fun aNulInTheFirstBytesIsBinary() = runTest {
        files.ranges["/w/a.txt"] = ok(byteArrayOf(0x61, 0, 0x62))
        val s = opened("/w/a.txt")
        assertTrue(s.probe is ViewerProbe.Binary)
        assertEquals("File · 3 B", s.meta)
        assertFalse(s.canEdit)
    }

    @Test fun twoMegabytesAreCutAtTheLastNewlineWithTheNotice() = runTest {
        val line = "0123456789abcdef\n"
        val text = line.repeat(2 * 1_048_576 / line.length + 1).toByteArray()
        files.ranges["/w/big.txt"] = ok(text.copyOf(1_048_576), text.size.toLong())
        val s = opened("/w/big.txt")
        val p = s.probe as ViewerProbe.Text
        assertTrue(p.truncated)
        assertTrue(p.text.endsWith("\n"))
        assertTrue(s.notices.first().startsWith("Showing the first 1 MB of 2.0 MB"))
        assertFalse("no line count while truncated", s.meta.contains("lines"))
    }

    @Test fun aServerRefusalShowsItsStatusAndWords() = runTest {
        files.ranges["/w/a.ts"] = FilesResult.Failed("That file is not available.", 404)
        val s = opened("/w/a.ts")
        assertEquals(ViewerProbe.Error(404, "That file is not available."), s.probe)
    }

    @Test fun aDeadConnectionIsNetworkAndTryAgainReadsAgain() = runTest {
        files.ranges["/w/a.ts"] = FilesResult.Failed("Não foi possível alcançar o servidor.", unreachable = true)
        val s = opened("/w/a.ts")
        assertEquals(ViewerProbe.Network, s.probe)
        files.ranges["/w/a.ts"] = ok("x\n".toByteArray())
        s.retry()
        advanceUntilIdle()
        assertTrue(s.probe is ViewerProbe.Text)
        assertEquals(2, files.reads.size)
    }

    @Test fun textReadsAMegabyteAndOthersOneByte() = runTest {
        files.ranges["/w/a.ts"] = ok("x".toByteArray())
        files.ranges["/w/a.zip"] = ok(byteArrayOf(1), 900)
        opened("/w/a.ts")
        val other = opened("/w/a.zip")
        assertEquals(listOf("/w/a.ts 1048576", "/w/a.zip 1"), files.reads)
        assertEquals("ZIP file · 900 B", other.meta)
    }

    @Test fun metaStringsAndTheLineLabel() = runTest {
        files.ranges["/w/a.ts"] = ok("a\nb\nc\nd\n".toByteArray())
        assertEquals("Text · 8 B · 4 lines", opened("/w/a.ts").meta)
        assertEquals("Text · 8 B · 4 lines · Lines 2–3", opened("/w/a.ts", 2, 3).meta)
        files.ranges["/w/p.html"] = ok("<p>".toByteArray() + ByteArray(227) { 'x'.code.toByte() })
        assertEquals("HTML source · 230 B · 1 lines", opened("/w/p.html").meta)
    }

    @Test fun theViewerCountHasNoDigitGrouping() {
        val text = "x\n".repeat(1234)
        assertEquals(1234, FileViewerRules.lineCount(text))
        val meta = FileViewerRules.meta(FileViewerRequest("/w/a.txt"), ViewerProbe.Text(2468, text, false, false))
        assertTrue(meta, meta.endsWith("· 1234 lines"))
    }

    @Test fun aLineBeyondTheEndGetsItsNotice() = runTest {
        files.ranges["/w/a.ts"] = ok("a\nb\n".toByteArray())
        assertEquals("Line 9 is past the end of this file (2 lines).", opened("/w/a.ts", 9).notices.single())
    }

    @Test fun notUtf8IsFlaggedForARealBadByteButNotForACutCharacter() {
        val cutChar = ("é".repeat(1_100_000)).toByteArray().copyOf(1_048_577)
        val cut = FileViewerRules.textProbe(cutChar, 2_200_000L) as ViewerProbe.Text
        assertTrue(cut.truncated)
        assertFalse("a 1 MiB cut in the middle of a character stays valid UTF-8", cut.notUtf8)
        val bad = FileViewerRules.textProbe(byteArrayOf(0x61, 0xFF.toByte(), 0x62), 3) as ViewerProbe.Text
        assertTrue(bad.notUtf8)
        // not truncated: a trailing half character is a real error
        assertTrue((FileViewerRules.textProbe(byteArrayOf(0x61, 0xC3.toByte()), 2) as ViewerProbe.Text).notUtf8)
    }

    @Test fun editIsHiddenForANonUtf8FileWithTheViewOnlyNoticeFirst() = runTest {
        files.ranges["/w/a.txt"] = ok(byteArrayOf(0x61, 0xFF.toByte()))
        val s = opened("/w/a.txt")
        assertFalse(s.canEdit)
        assertTrue(s.notices.first().startsWith("View only: this file is not UTF-8 text"))
    }

    @Test fun kindsAndPreviewKeyOnlyForSvgAndHtml() {
        assertEquals(ViewerKind.Text, FileViewerRules.kindOf("Makefile"))
        assertEquals(ViewerKind.Text, FileViewerRules.kindOf("noext"))
        assertEquals(ViewerKind.Image, FileViewerRules.kindOf("a.svg"))
        assertEquals(ViewerKind.Other, FileViewerRules.kindOf("a.zip"))
        assertEquals(listOf(true, true, true, false, false), listOf("a.svg", "a.html", "a.HTM", "a.png", "a.ts").map(FileViewerRules::hasSandboxPreview))
    }

    @Test fun openPreviewHandsTheMintedUrlToTheOpenerOnly() = runTest {
        files.ranges["/w/p.html"] = ok("<p>".toByteArray())
        files.preview = FilesResult.Ok("http://s/preview/TOK/p.html")
        val s = opened("/w/p.html")
        val seen = mutableListOf<String>()
        s.openPreview { seen += it }
        advanceUntilIdle()
        assertEquals(listOf("http://s/preview/TOK/p.html"), seen)
        assertTrue("no token anywhere in the visible state", s.notices.none { it.contains("TOK") } && !s.meta.contains("TOK"))
    }

    @Test fun aRefusedPreviewShowsTheServersWordsAndOpensNothing() = runTest {
        files.ranges["/w/p.html"] = ok("<p>".toByteArray())
        files.preview = FilesResult.Failed("Open the preview from the Tether console.", 403)
        val s = opened("/w/p.html")
        val seen = mutableListOf<String>()
        s.openPreview { seen += it }
        advanceUntilIdle()
        assertTrue(seen.isEmpty())
        assertEquals("Open the preview from the Tether console.", s.notices.last())
    }

    @Test fun noPreviewKeyForAPlainTextFile() = runTest {
        files.ranges["/w/a.ts"] = ok("x".toByteArray())
        val s = opened("/w/a.ts")
        assertFalse(s.canPreview)
        assertNull(s.viewOnlyReason)
    }
}
