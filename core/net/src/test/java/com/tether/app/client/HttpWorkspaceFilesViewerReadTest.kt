package com.tether.app.client

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Judge #5 (streaming UTF-8 verdict on the wire) and the viewer probe's error words (D3-27). */
class HttpWorkspaceFilesViewerReadTest {
    private val server = MockWebServer()
    private lateinit var files: HttpWorkspaceFiles

    @Before fun setUp() {
        server.start()
        val authority = FilesAuthority.Paired(server.url("/")) { it.header("Authorization", "Bearer tthr_test") }
        files = HttpWorkspaceFiles(OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build(), { authority })
    }

    @After fun tearDown() = server.shutdown()

    private fun body(bytes: ByteArray) = MockResponse().setResponseCode(206).setBody(Buffer().write(bytes))

    @Test fun aMegabyteCutInTheMiddleOfACharacterIsStillUtf8() {
        val bytes = "é".repeat(600_000).toByteArray().copyOf(1_048_575)
        server.enqueue(body(bytes))
        val read = runBlocking { files.readTextChecked("/w/a.txt", 1_200_000) } as FilesResult.Ok
        assertFalse(read.value.notUtf8)
    }

    @Test fun aRealInvalidByteIsFlagged() {
        server.enqueue(body(byteArrayOf(0x61, 0xFF.toByte(), 0x62)))
        val read = runBlocking { files.readTextChecked("/w/a.txt", 3) } as FilesResult.Ok
        assertTrue(read.value.notUtf8)
    }

    @Test fun aRangeRefusalCarriesTheServersJsonWordsAndStatus() {
        server.enqueue(MockResponse().setResponseCode(404).setHeader("Content-Type", "application/json").setBody("""{"error":"That file is not available."}"""))
        val r = runBlocking { files.readRange("/w/a.txt", 0, 1, serverWords = true) } as FilesResult.Failed
        assertEquals("That file is not available.", r.message)
        assertEquals(404, r.status)
    }
}
