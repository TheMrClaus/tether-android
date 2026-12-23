package com.tether.app.protocol.conformance

import com.tether.app.protocol.tree.JsArr
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.num
import com.tether.app.protocol.tree.str
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T2.2: integrity of the vendored helper corpus (the CorpusIntegrityTest checks, scoped to
 * helpers/) plus the harness's no-silent-skip guarantees: every recorded fn has a Kotlin adapter,
 * every adapter is exercised, and each table's exporter-side `skipped` list is exactly the set this
 * port knows about (host-locale branches → HelperLocaleBranchesTest; browser/localStorage I/O →
 * no pure counterpart).
 */
class HelperCorpusIntegrityTest {

    private val manifest = CanonicalJson.manifest
    private val helperFiles = (manifest["files"] as JsArr).map { it as JsObj }.filter { it["kind"].str == "helper" }

    @Test
    fun manifestPinsProtocolAndTetherSha() {
        // AND-122 OCB-A: re-vendored at 134f24ae (v192); ta-2g74 moved helpers/sidebar-order.json alone (web c06d0904, GH #347), the manifest stays at 134f24ae.
        // AND-124: the whole export re-vendored at 5c8cd6b8 (v194).
        assertEquals(194.0, manifest["protocolVersion"].num)
        assertEquals("5c8cd6b861d7636377b3a6e0bebd82f4ebcaf6d4", manifest["tetherSha"].str)
        val environment = (manifest["helpers"] as JsObj)["environment"] as JsObj
        assertEquals("UTC", environment["timeZone"].str)
        assertEquals(1790078400000.0, environment["referenceNowMs"].num)
    }

    @Test
    fun helperFilesMatchTheirSha256AndCaseCounts() {
        assertEquals(25, helperFiles.size)
        assertEquals(HelperTable.names().map { "helpers/$it.json" }, helperFiles.map { it["path"].str!! }.sorted())
        val mismatches = helperFiles.mapNotNull { entry ->
            val path = entry["path"].str!!
            val file = File(CanonicalJson.corpusDir, path)
            val sha = CanonicalJson.sha256Hex(file.readBytes())
            val cases = HelperTable.load(file.name.removeSuffix(".json")).cases.size
            when {
                sha != entry["sha256"].str -> "$path: sha256 $sha != manifest ${entry["sha256"].str}"
                cases.toDouble() != entry["cases"].num -> "$path: $cases cases != manifest ${entry["cases"].num}"
                else -> null
            }
        }
        assertTrue(mismatches.joinToString("\n"), mismatches.isEmpty())
        assertEquals(932, HelperTable.names().sumOf { HelperTable.load(it).cases.size })
    }

    @Test
    fun everyRecordedFnHasAnAdapterAndEveryAdapterIsExercised() {
        val recorded = HelperTable.names().flatMap { name -> HelperTable.load(name).cases.map { "$name.${it.fn}" } }.toSet()
        assertEquals("fns with no Kotlin adapter", emptySet<String>(), recorded - HelperAdapters.keys)
        assertEquals("adapters no case exercises", emptySet<String>(), HelperAdapters.keys - recorded)
    }

    /** ta-d3tj.10 (R1): the 134 sidebar-order cases (10 + the 120 of the retired side file + 4 GH #347 newest-leads) all run through the shared adapters. */
    @Test
    fun theSidebarOrderTableHolds134CasesAndEveryFnHasAnAdapter() {
        val table = HelperTable.load("sidebar-order")
        assertEquals(134, table.cases.size)
        assertEquals(14, table.cases.map { it.fn }.toSet().size)
        assertEquals(emptySet<String>(), table.cases.map { "sidebar-order.${it.fn}" }.toSet() - HelperAdapters.keys)
    }

    /** The exporter's own skip notes, each accounted for (never a silent gap). */
    @Test
    fun exporterSkipsAreExactlyTheKnownOnes() {
        val expected = mapOf(
            "attachment-draft" to setOf("readFileAsBase64", "prepareAttachmentData"), // browser FileReader/canvas I/O
            "claude-reset-grants-view" to setOf("claimOutcomeCopy"), // weekly-reset sentence: host locale → HelperLocaleBranchesTest
            "draft-preferences" to setOf("readDraftPreferences", "writeDraftPreferences"), // localStorage I/O → T2.3
            "format" to setOf("absoluteTime", "clockTime", "relativeTime"), // host-locale branches → HelperLocaleBranchesTest
        )
        val actual = HelperTable.names().associateWith { name -> HelperTable.load(name).skipped.map { it.first }.toSet() }.filterValues { it.isNotEmpty() }
        assertEquals(expected, actual)
        val skippedModules = ((manifest["helpers"] as JsObj)["skippedModules"] as JsArr).map { (it as JsObj)["module"].str }
        assertEquals(
            listOf("lib/session-order.ts", "lib/session-seen.ts", "components/session-sidebar.tsx (hasUnseenWork, hasWorkInProgress, grouping)"),
            skippedModules,
        )
    }
}
