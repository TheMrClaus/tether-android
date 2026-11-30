package com.tether.app.client

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The editor's two routes against a MockWebServer "Tether" (lib/workspace-file-edit.ts answers) and their typed results. */
class FileEditRoutesTest {
    private val server = MockWebServer()
    private val noRedirects = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build()
    private lateinit var files: HttpWorkspaceFiles

    @Before fun setUp() {
        server.start()
        val auth = FilesAuthority.Paired(server.url("/")) { it.header("Authorization", "Bearer tthr_test") }
        files = HttpWorkspaceFiles(noRedirects, { auth })
    }

    @After fun tearDown() = server.shutdown()

    private fun json(code: Int, body: String) = MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body)

    private val sha = "a".repeat(64)
    private val readBody =
        """{"path":"/w/a.yaml","realPath":"/w/a.yaml","isLink":false,"size":9,"mtimeNs":"5","sha256":"$sha","eol":"lf","bom":true,"finalNewline":true,"mode":420,"text":"a: 1\nb: 2\n"}"""

    @Test fun olderServerAnswering404MeansNoEditRoute() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404))
        assertEquals(EditRoute.Absent, files.editRoute())
        val request = server.takeRequest(5, TimeUnit.SECONDS)!!
        assertEquals("HEAD", request.method)
        assertEquals("/api/files/edit", request.path)
        server.enqueue(MockResponse().setResponseCode(204))
        assertEquals(EditRoute.Present, files.editRoute())
        server.enqueue(MockResponse().setResponseCode(403))
        assertEquals(EditRoute.Unknown, files.editRoute())
    }

    @Test fun readSendsTheEncodedPathAndKeepsTheTokenAndText() = runBlocking {
        server.enqueue(json(200, readBody))
        val open = files.readForEdit("/w/a b.yaml") as EditOpen.Ok
        val request = server.takeRequest(5, TimeUnit.SECONDS)!!
        assertEquals("/api/files/edit?path=%2Fw%2Fa%20b.yaml", request.path)
        assertEquals("Bearer tthr_test", request.getHeader("Authorization"))
        assertEquals(sha, open.read.sha256)
        assertEquals("a: 1\nb: 2\n", open.read.text)
        assertTrue(open.read.bom)
        assertEquals(420, open.read.mode)
    }

    @Test fun viewOnlyReasonsCarryTheWebSentenceVerbatim() = runBlocking {
        val cases = mapOf(
            "too_large" to (413 to "View only: this file is larger than 5 MB, the editing limit."),
            "not_utf8" to (415 to "View only: this file is not UTF-8 text, so Tether does not edit it. Characters that are not UTF-8 show as �."),
            "binary" to (415 to "View only: this file is not text, so Tether does not edit it."),
            "not_writable" to (403 to "View only: the host account cannot write to this file."),
            "protected" to (403 to "View only: this is one of Tether's own files, which are not changed from here."),
        )
        for ((code, expected) in cases) {
            server.enqueue(json(expected.first, """{"code":"$code","error":"server words"}"""))
            val open = files.readForEdit("/w/x") as EditOpen.ViewOnly
            assertEquals(code, open.reason.code)
            assertEquals(expected.second, open.notice)
        }
    }

    @Test fun readRefusalsWithoutAViewOnlyMeaning() = runBlocking {
        server.enqueue(json(404, """{"code":"not_found","error":"That file is not available."}"""))
        assertEquals(EditOpen.Gone("That file is not available."), files.readForEdit("/w/x"))
        server.enqueue(MockResponse().setResponseCode(404).setBody("<html>Not Found</html>"))
        assertEquals(EditOpen.Unsupported, files.readForEdit("/w/x"))
        server.enqueue(json(401, "{}"))
        assertEquals(EditOpen.Error(FileEditCopy.SIGNED_OUT), files.readForEdit("/w/x"))
        server.enqueue(json(400, """{"code":"bad_request","error":"That path is not an editable file."}"""))
        assertEquals(EditOpen.Error("That path is not an editable file."), files.readForEdit("/w/x"))
    }

    @Test fun saveSendsTheTokenFromTheReadAndTheRawBytes() = runBlocking {
        server.enqueue(json(200, """{"sha256":"${"b".repeat(64)}","size":3,"mtimeNs":"9","mode":420,"inPlace":false,"realPath":"/w/a"}"""))
        val bytes = "é\n".toByteArray()
        val saved = files.saveEdit("/w/a b", bytes, base = sha, bom = true) as EditSave.Ok
        val request = server.takeRequest(5, TimeUnit.SECONDS)!!
        assertEquals("PUT", request.method)
        assertEquals("/api/files/save?path=%2Fw%2Fa%20b&base=$sha&bom=1", request.path)
        assertEquals("application/octet-stream", request.getHeader("Content-Type")!!.substringBefore(';'))
        assertArrayEquals(bytes, request.body.readByteArray())
        assertEquals("b".repeat(64), saved.sha256)
    }

    @Test fun saveRefusalsAreTyped() = runBlocking {
        val disk = """"current":{"sha256":"${"c".repeat(64)}","size":4,"mtimeNs":"7"}"""
        server.enqueue(json(409, """{"code":"conflict","error":"This file changed on disk since you opened it.",$disk,"text":"disk\n"}"""))
        val conflict = files.saveEdit("/w/a", byteArrayOf(), base = sha) as EditSave.Conflict
        assertEquals("disk\n", conflict.text)
        assertEquals("c".repeat(64), conflict.current.sha256)
        server.enqueue(json(409, """{"code":"conflict","error":"x",$disk,"compare":false,"reason":"not_utf8"}"""))
        val noCompare = files.saveEdit("/w/a", byteArrayOf(), base = sha) as EditSave.Conflict
        assertNull(noCompare.text)
        assertEquals(EditViewOnly.NotUtf8, noCompare.reason)
        server.enqueue(json(409, """{"code":"gone","error":"This file was deleted or moved since you opened it."}"""))
        assertEquals(EditSave.Gone("This file was deleted or moved since you opened it."), files.saveEdit("/w/a", byteArrayOf(), base = sha))
        server.enqueue(json(413, """{"code":"too_large","error":"The text is larger than 5 MB, the limit for saving here."}"""))
        assertEquals(EditSave.TooLarge(FileEditCopy.TOO_LARGE), files.saveEdit("/w/a", byteArrayOf(), base = sha))
        server.enqueue(json(403, """{"code":"not_writable","error":"The host account cannot write to this file."}"""))
        assertEquals(EditSave.ViewOnly(EditViewOnly.NotWritable, FileEditCopy.viewOnly(EditViewOnly.NotWritable)), files.saveEdit("/w/a", byteArrayOf(), base = sha))
        server.enqueue(json(500, """{"code":"write_failed","error":"The disk is full, so the file could not be written."}"""))
        assertEquals(EditSave.Error("The disk is full, so the file could not be written."), files.saveEdit("/w/a", byteArrayOf(), base = sha))
        server.enqueue(json(401, "{}"))
        assertEquals(EditSave.Error(FileEditCopy.SIGNED_OUT), files.saveEdit("/w/a", byteArrayOf(), base = sha))
        repeat(7) { server.takeRequest(5, TimeUnit.SECONDS) }
    }

    @Test fun saveForceAndCreateAndTheLocalLimit() = runBlocking {
        server.enqueue(json(200, "{}"))
        files.saveEdit("/w/a", byteArrayOf(1), base = null, force = "d".repeat(64), create = true)
        assertEquals("/api/files/save?path=%2Fw%2Fa&force=${"d".repeat(64)}&create=1", server.takeRequest(5, TimeUnit.SECONDS)!!.path)
        val over = ByteArray(MAX_EDIT_BYTES.toInt() + 1)
        assertEquals(EditSave.TooLarge(FileEditCopy.TOO_LARGE), files.saveEdit("/w/a", over, base = sha))
        assertEquals(1, server.requestCount)
    }
}
