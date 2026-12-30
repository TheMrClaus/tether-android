package com.tether.app.ui.files

import android.net.Uri
import com.tether.app.client.FilesResult
import com.tether.app.client.ToolMediaResult
import com.tether.app.client.ToolMediaSource
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** W133: Download on a chat clip goes through the same Save path, fed by the tool-media fetch. */
@RunWith(RobolectricTestRunner::class)
class MediaDownloadsTest {
    private val src = "/api/tool-media/" + "a".repeat(64) + ".mp4"

    private fun source(result: ToolMediaResult) = object : ToolMediaSource {
        override suspend fun fetch(url: String, maxBytes: Long, sink: OutputStream): ToolMediaResult {
            if (result is ToolMediaResult.Ok) sink.write(ByteArray(result.bytes.toInt()) { 7 })
            return result
        }
    }

    @Test fun theClipsBytesAreTheDownload() = runBlocking {
        val out = ByteArrayOutputStream()
        val got = ToolMediaFiles(source(ToolMediaResult.Ok(3, "video/mp4")), 3).download(src, Long.MAX_VALUE, out)
        assertEquals(FilesResult.Ok(3L), got)
        assertEquals(3, out.size())
    }

    @Test fun aRefusedFetchSaysWhy() = runBlocking {
        val gone = ToolMediaFiles(source(ToolMediaResult.Failed(404)), null).download(src, Long.MAX_VALUE, ByteArrayOutputStream())
        assertEquals(404, (gone as FilesResult.Failed).status)
        val cut = ToolMediaFiles(source(ToolMediaResult.Failed()), null).download(src, Long.MAX_VALUE, ByteArrayOutputStream())
        assertEquals(true, (cut as FilesResult.Failed).unreachable)
    }
}
