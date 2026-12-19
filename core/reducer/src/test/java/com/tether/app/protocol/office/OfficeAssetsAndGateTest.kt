package com.tether.app.protocol.office

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import java.io.File
import java.security.MessageDigest
import org.junit.Test

class OfficeAssetsAndGateTest {
    private val dir = File(System.getProperty("office.assets")!!)

    private fun sha(f: File) = MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString("") { "%02x".format(it) }

    /** The manifest's (file, sha256) pairs. */
    private fun manifestEntries(root: File): List<Pair<String, String>> {
        val manifest = Json.parseToJsonElement(File(root, "manifest.json").readText()).jsonObject
        val entries = ArrayList<Pair<String, String>>()
        fun walk(o: JsonObject) {
            val file = o["file"]?.jsonPrimitive?.content
            val sha = o["sha256"]?.jsonPrimitive?.content
            if (file != null && sha != null) entries.add(file to sha)
            for (v in o.values) if (v is JsonObject) walk(v)
        }
        walk(manifest)
        return entries
    }

    /** The files of [root] whose sha256 is not the manifest's (a missing file counts). */
    private fun mismatches(root: File): List<String> = manifestEntries(root).filter { (file, want) -> !File(root, file).isFile || sha(File(root, file)) != want }.map { it.first }

    /** R9: every sheet and sidecar is the web's byte-identical file (manifest sha256), 14 sheets + 14 sidecars + the manifest. */
    @Test fun everyAssetMatchesTheWebManifest() {
        assertEquals(28, manifestEntries(dir).size)
        assertEquals(emptyList<String>(), mismatches(dir))
        assertEquals(29, dir.listFiles()!!.size)
    }

    /** Negative control for the manifest check: one flipped byte in a scratch copy of the assets is reported, and only that file. */
    @Test fun aSingleCorruptedByteInAScratchCopyIsCaught() {
        val scratch = java.nio.file.Files.createTempDirectory("office-assets").toFile()
        try {
            dir.listFiles()!!.forEach { it.copyTo(File(scratch, it.name)) }
            assertEquals(emptyList<String>(), mismatches(scratch))
            val victim = manifestEntries(scratch).first().first
            val f = File(scratch, victim)
            val bytes = f.readBytes()
            bytes[bytes.size / 2] = (bytes[bytes.size / 2].toInt() xor 1).toByte()
            f.writeBytes(bytes)
            assertEquals(listOf(victim), mismatches(scratch))
        } finally {
            scratch.deleteRecursively()
        }
    }

    /** R2 / judge #4: the Office version gate (hidden below protocol 174 and before hello). */
    @Test fun gateIsHiddenBelow174AndBeforeHello() {
        assertFalse(officeSupported(null))
        assertFalse(officeSupported(173))
        assertTrue(officeSupported(174))
        assertTrue(officeSupported(191))
    }

    /** Judge #4: a remembered "office" falls through like an unknown view on 173 or before hello, is restored on 174. */
    @Test fun rememberedOfficeFallsBackLikeAnUnknownView() {
        assertEquals("sessions", rememberedViewKey("office", 173, "sessions"))
        assertEquals("overview", rememberedViewKey("office", null, "overview"))
        assertEquals("office", rememberedViewKey("office", 174, "sessions"))
        assertEquals("usage", rememberedViewKey("usage", 173, "sessions"))
    }
}
