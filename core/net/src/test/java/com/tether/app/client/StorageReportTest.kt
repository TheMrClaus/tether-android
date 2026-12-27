package com.tether.app.client

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** D3-15 (components/storage-usage-section.tsx:11-43, lib/storage-usage.ts): the report's text and decode. */
class StorageReportTest {
    private fun obj(s: String) = Json.parseToJsonElement(s).jsonObject

    /** Values pinned from `node` running the web's own `formatStorageBytes` (JavaScript `toFixed`). */
    @Test fun bytesReadLikeTheWebs() {
        assertEquals("0 B", StorageText.bytes(0))
        assertEquals("1023 B", StorageText.bytes(1023))
        assertEquals("1.0 KB", StorageText.bytes(1024))
        assertEquals("1.5 KB", StorageText.bytes(1536))
        assertEquals("1.3 KB", StorageText.bytes(1280)) // the exact tie 1.25 rounds up, as toFixed does
        assertEquals("1017 KB", StorageText.bytes(1041408))
        assertEquals("1.1 MB", StorageText.bytes(1153434))
        assertEquals("100.0 KB", StorageText.bytes(102349)) // 99.95 KB: below 100, so one decimal, which rounds to 100.0
        assertEquals("1024 KB", StorageText.bytes(1048575))
        assertEquals("1.0 MB", StorageText.bytes(1048576))
        assertEquals("5.0 GB", StorageText.bytes(5368709120))
        assertEquals("3072 TB", StorageText.bytes(3377699720527872))
    }

    @Test fun bytesTakeADecimalCommaInPortuguese() {
        com.tether.app.protocol.i18n.I18n.use("pt-BR") {
            assertEquals("1,5 KB", StorageText.bytes(1536))
            assertEquals("1023 B", StorageText.bytes(1023))
            assertEquals("4.120 arquivos", StorageText.files(4120))
        }
        assertEquals("4120 files", StorageText.files(4120))
    }

    @Test fun errnoUnavailableAndPlurals() {
        assertEquals("permission denied (EACCES)", StorageText.errno("EACCES"))
        assertEquals("EWEIRD", StorageText.errno("EWEIRD"))
        assertEquals("foo: permission denied (EACCES)", StorageText.unavailable("foo (EACCES)"))
        assertEquals("foo: EWEIRD", StorageText.unavailable("foo (EWEIRD)"))
        assertEquals("no code here", StorageText.unavailable("no code here"))
        assertEquals("1 file", StorageText.files(1))
        assertEquals("2 files", StorageText.files(2))
        assertEquals("1 folder", StorageText.folders(1))
        assertEquals("0 folders", StorageText.folders(0))
    }

    @Test fun retentionByItsSource() {
        fun r(source: String, days: Long? = 30, detail: String? = null) = StorageRetention("a", "A", days, source, detail)
        assertEquals("Unknown", StorageText.retention(r("unknown", null)))
        assertEquals("Unknown (no settings file)", StorageText.retention(r("unknown", null, "no settings file")))
        assertEquals("20 days · own setting", StorageText.retention(r("own-setting", 20)))
        assertEquals("30 days · managed setting, overrides the account's own", StorageText.retention(r("managed")))
        assertEquals("30 days · CLI default, not set", StorageText.retention(r("cli-default")))
        assertEquals("30 days · CLI default, not set", StorageText.retention(r("whatever")))
    }

    @Test fun staleIsStrictlyOverTenMinutes() {
        val rep = StorageReportJson.report(obj(BODY))!!
        assertFalse(StorageText.stale(rep, rep.computedAt + 600_000))
        assertTrue(StorageText.stale(rep, rep.computedAt + 600_001))
    }

    @Test fun aBodyWithoutComputedAtOrRootsIsAFailure() {
        assertNull(StorageReportJson.report(obj("""{"roots":[]}""")))
        assertNull(StorageReportJson.report(obj("""{"computedAt":5}""")))
        assertNotNull(StorageReportJson.report(obj("""{"computedAt":5,"roots":[]}""")))
    }

    @Test fun theReportIsBounded() {
        val roots = (1..100).joinToString(",") { """{"id":"r$it","label":"R","path":"/p","owned":true,"present":true,"unreadable":[${(1..9).joinToString(",") { u -> """{"path":"/u$u","code":"EACCES"}""" }}]}""" }
        val rep = StorageReportJson.report(obj("""{"computedAt":5,"roots":[$roots]}"""))!!
        assertEquals(StorageReportJson.MAX_ROOTS, rep.roots.size)
        assertEquals(StorageReportJson.MAX_UNREADABLE_KEPT, rep.roots[0].unreadable.size)
        assertEquals(9, rep.roots[0].unreadableCount)
    }

    @Test fun theBodyDecodes() {
        val rep = StorageReportJson.report(obj(BODY))!!
        assertEquals(2, rep.roots.size)
        assertEquals("purged-automatically", rep.roots[1].reclaimable)
        assertEquals(listOf("A"), rep.roots[0].sharedWith)
        assertEquals(20L, rep.retention.single().days)
        assertEquals("own-setting", rep.retention.single().source)
        assertEquals(listOf("pi"), rep.retentionUnknownFor)
        assertEquals("boom (EIO)", rep.hostCodeUnavailable)
    }

    private companion object {
        const val BODY = """{"computedAt":1000000,"roots":[
          {"id":"state","label":"State","path":"/s","owned":true,"present":true,"apparentBytes":2048,"allocatedBytes":4096,"fileCount":3,"sharedWith":["A"],"incomplete":false,"unreadable":[],"reclaimable":null},
          {"id":"trash","label":"Trash","path":"/t","owned":true,"present":true,"apparentBytes":1,"allocatedBytes":1,"fileCount":1,"sharedWith":[],"incomplete":true,"unreadable":[],"reclaimable":"purged-automatically"}],
          "owned":{"apparentBytes":2049,"allocatedBytes":4097,"fileCount":4},"foreign":{"apparentBytes":0,"allocatedBytes":0,"fileCount":0},
          "reclaimable":{"estimate":true,"pictureTrash":{"apparentBytes":1,"allocatedBytes":1,"fileCount":1,"note":"purged-automatically"},"hostCode":{"dirs":0,"bytes":0,"unavailable":"boom (EIO)"}},
          "retention":[{"accountId":"claude","label":"Claude","owned":true,"configDir":null,"retention":{"days":20,"source":"own-setting","detail":null,"projectMayOverride":true}}],
          "retentionUnknownFor":["pi"]}"""
    }
}
