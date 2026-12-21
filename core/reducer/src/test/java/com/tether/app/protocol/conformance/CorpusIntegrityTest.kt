package com.tether.app.protocol.conformance

import com.tether.app.protocol.tree.JsArr
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.num
import com.tether.app.protocol.tree.str
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** T2.1 H0: corpus integrity (sha256 + protocolVersion) and the canonical serializer self-test. */
class CorpusIntegrityTest {

    private val manifest = CanonicalJson.manifest
    private val files = (manifest["files"] as JsArr).map { it as JsObj }

    @Test
    fun protocolVersionIs193() {
        // ta-d3tj.10 (R1): the reducer + helpers corpora moved to tether 83ac0ea5 (v191, L6b-1); AND-122 OCB-A: 134f24ae (v192); ta-2g74: c06d0904 (v193, GH #347 sidebar-order cases; no reducer or event change).
        assertEquals(193.0, manifest["protocolVersion"].num)
    }

    @Test
    fun everyManifestFileMatchesItsSha256() {
        val mismatches = files.mapNotNull { entry ->
            val path = entry["path"].str!!
            val file = File(CanonicalJson.corpusDir, path)
            if (!file.isFile) return@mapNotNull "$path: missing"
            val actual = CanonicalJson.sha256Hex(file.readBytes())
            if (actual == entry["sha256"].str) null else "$path: sha256 $actual != manifest ${entry["sha256"].str}"
        }
        assertTrue(mismatches.joinToString("\n"), mismatches.isEmpty())
        val reducerFiles = files.count { it["path"].str!!.startsWith("reducer/") }
        assertEquals(75, reducerFiles) // AND-122 OCB-A: + queued-message-deferred-then-delivered, -not-run
    }

    /** Parse every corpus file and write it back canonically: byte-for-byte identical. */
    @Test
    fun canonicalWriterReproducesEveryCorpusFileByteForByte() {
        val mismatches = files.mapNotNull { entry ->
            val path = entry["path"].str!!
            val bytes = File(CanonicalJson.corpusDir, path).readBytes()
            val text = String(bytes, Charsets.UTF_8)
            val rewritten = CanonicalJson.fileText(CanonicalJson.parse(text))
            if (rewritten.toByteArray(Charsets.UTF_8).contentEquals(bytes)) {
                null
            } else {
                val at = rewritten.zip(text).indexOfFirst { (a, b) -> a != b }.let { if (it < 0) minOf(rewritten.length, text.length) else it }
                "$path: first difference at char $at: file «${text.substring(maxOf(0, at - 40), minOf(text.length, at + 40))}» " +
                    "vs written «${rewritten.substring(maxOf(0, at - 40), minOf(rewritten.length, at + 40))}»"
            }
        }
        assertTrue(mismatches.joinToString("\n"), mismatches.isEmpty())
    }

    /**
     * The byte test above can't see key sorting: parsing preserves the already-sorted order.
     * Rebuild every object with its keys in REVERSED insertion order and require the same bytes,
     * so a writer that emits insertion order instead of sorting fails here (H0 harness check).
     */
    @Test
    fun canonicalWriterSortsKeysRegardlessOfInsertionOrder() {
        fun reversed(v: com.tether.app.protocol.tree.JsValue): com.tether.app.protocol.tree.JsValue = when (v) {
            is JsObj -> JsObj.of(*v.entries.reversed().map { (k, x) -> k to reversed(x) }.toTypedArray())
            is JsArr -> JsArr.of(v.map { reversed(it) })
            else -> v
        }
        val mismatches = files.mapNotNull { entry ->
            val path = entry["path"].str!!
            val bytes = File(CanonicalJson.corpusDir, path).readBytes()
            val tree = CanonicalJson.parse(String(bytes, Charsets.UTF_8))
            val rewritten = CanonicalJson.fileText(reversed(tree)).toByteArray(Charsets.UTF_8)
            if (rewritten.contentEquals(bytes)) null else "$path: writer output depends on key insertion order"
        }
        assertTrue(mismatches.joinToString("\n"), mismatches.isEmpty())
    }

    @Test
    fun referenceEventsTsMatchesItsRecordedSha() {
        val dir = File(CanonicalJson.corpusDir, "reference")
        val recorded = File(dir, "SHA256").readText().trim().substringBefore(' ')
        assertEquals(recorded, CanonicalJson.sha256Hex(File(dir, "events.ts").readBytes()))
        assertTrue(recorded.startsWith("2dd72bbe969d4ee6")) // engines/events.ts @ c06d0904 (unchanged since 134f24ae, AND-122 OCB-A)
    }
}
