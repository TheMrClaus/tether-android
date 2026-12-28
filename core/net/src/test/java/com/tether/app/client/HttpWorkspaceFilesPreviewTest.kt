package com.tether.app.client

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** D3-28 (GH #339): the preview mint is a read-only 303; only a relative `/preview/` Location on the paired origin is accepted. */
class HttpWorkspaceFilesPreviewTest {
    private val server = MockWebServer()
    private val noRedirects = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build()
    private lateinit var files: HttpWorkspaceFiles

    @Before fun setUp() {
        server.start()
        val authority = FilesAuthority.Paired(server.url("/")) { it.header("Authorization", "Bearer tthr_test") }
        files = HttpWorkspaceFiles(noRedirects, { authority })
    }

    @After fun tearDown() = server.shutdown()

    private fun mint(location: String?, code: Int = 303): FilesResult<String> {
        server.enqueue(MockResponse().setResponseCode(code).apply { if (location != null) setHeader("Location", location) })
        return runBlocking { files.previewLocation("/w/my page.html") }
    }

    @Test fun relativePreviewLocationResolvesOnThePairedOrigin() {
        val result = mint("/preview/TOK/a/page.html") as FilesResult.Ok
        assertEquals(server.url("/preview/TOK/a/page.html").toString(), result.value)
    }

    @Test fun theMintReadsTheOriginOnceAndResolvesOnTheRequestsOwnUrl() {
        var reads = 0
        val first = FilesAuthority.Paired(server.url("/")) { it.header("Authorization", "Bearer tthr_test") }
        val other = FilesAuthority.Paired("http://127.0.0.1:1/".toHttpUrl()) { it.header("Authorization", "Bearer tthr_test") }
        val one = HttpWorkspaceFiles(noRedirects, { if (reads++ == 0) first else other })
        server.enqueue(MockResponse().setResponseCode(303).setHeader("Location", "/preview/TOK/a.html"))
        val result = runBlocking { one.previewLocation("/w/a.html") } as FilesResult.Ok
        assertEquals(server.url("/preview/TOK/a.html").toString(), result.value)
        assertEquals(1, reads)
    }

    @Test fun requestCarriesTheCredentialAndAnEncodedPathAndNoFetchMetadata() {
        mint("/preview/t/p.html")
        val request = server.takeRequest(5, TimeUnit.SECONDS)!!
        assertEquals("Bearer tthr_test", request.getHeader("Authorization"))
        assertEquals("/api/files/preview?path=%2Fw%2Fmy%20page.html", request.path)
        assertNull(request.getHeader("Sec-Fetch-Site"))
    }

    @Test fun anAbsoluteOrForeignLocationIsRefused() {
        for (bad in listOf("https://evil.example/preview/t/a.html", "//evil.example/preview/t/a.html", "http://127.0.0.1:1/preview/t/a.html")) {
            assertTrue(bad, mint(bad) is FilesResult.Failed)
        }
    }

    @Test fun aLocationOutsideThePreviewPrefixIsRefused() {
        for (bad in listOf("/api/files?path=x", "/other/t/a.html", "preview/t/a.html", "/previewx/t", "")) {
            assertTrue(bad, mint(bad) is FilesResult.Failed)
        }
        assertTrue(mint(null) is FilesResult.Failed)
    }

    @Test fun aRefusalShowsTheServersOwnMessage() {
        server.enqueue(MockResponse().setResponseCode(403).setBody("""{"error":"Open the preview from the Tether console."}"""))
        val result = runBlocking { files.previewLocation("/w/a.html") } as FilesResult.Failed
        assertEquals("Open the preview from the Tether console.", result.message)
        assertEquals(403, result.status)
    }

    @Test fun aDeadServerIsUnreachable() {
        server.shutdown()
        val result = runBlocking { files.previewLocation("/w/a.html") } as FilesResult.Failed
        assertEquals(FilesCopy.UNREACHABLE, result.message)
        assertTrue(result.unreachable)
    }
}
