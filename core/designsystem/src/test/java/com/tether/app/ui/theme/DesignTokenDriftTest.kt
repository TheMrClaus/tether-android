package com.tether.app.ui.theme

import com.tether.tools.designtokens.generate
import com.tether.tools.designtokens.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * D9 drift guard, the same check `./gradlew verifyDesignTokens` runs: the checked-in
 * GeneratedTokens.kt must equal a fresh generation of the vendored JSON, and any change to the
 * JSON (exercised on a temp copy) must make verification fail.
 */
class DesignTokenDriftTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun checkedInFileMatchesAFreshGeneration() {
        assertEquals(generate(TokenCorpus.jsonFile.readText(), TokenCorpus.classicFile.readText()), TokenCorpus.generatedFile.readText())
    }

    @Test
    fun generationIsDeterministic() {
        val json = TokenCorpus.jsonFile.readText()
        assertEquals(generate(json), generate(json))
    }

    @Test
    fun verifyPassesOnAnUnchangedCopy() {
        val copy = tmp.newFile("design-tokens.json").apply { writeText(TokenCorpus.jsonFile.readText()) }
        assertNull(verify(copy, TokenCorpus.generatedFile, tmp.root.resolve("out/GeneratedTokens.kt"), TokenCorpus.classicFile))
    }

    @Test
    fun verifyFailsWhenATokenValueChanges() {
        val original = TokenCorpus.jsonFile.readText()
        // studio-dark --graphite is #0e121b (resolved; raw is var(--bg-panel)); change the resolved value only.
        val needle = "\"resolved\": \"#0e121b\""
        assertTrue("fixture value present", original.contains(needle))
        val copy = tmp.newFile("design-tokens.json").apply { writeText(original.replaceFirst(needle, "\"resolved\": \"#0e121c\"")) }
        val drift = verify(copy, TokenCorpus.generatedFile, tmp.root.resolve("out/GeneratedTokens.kt"), TokenCorpus.classicFile)
        assertNotNull("changed JSON must fail verification", drift)
        assertTrue(drift!!, drift.contains("Design tokens drifted"))
        assertTrue(drift, drift.contains("0xFF0E121C"))
    }

    /** T15.5: an export that still carries the retired theme families is refused, not generated. */
    @Test
    fun anExportWithThemeFamiliesIsRefused() {
        val original = TokenCorpus.jsonFile.readText()
        val withFamilies = original.replaceFirst("{\n", "{\n  \"families\": [\"studio\"],\n")
        val error = runCatching { generate(withFamilies) }.exceptionOrNull()
        assertNotNull("a family-bearing export must not generate", error)
        assertTrue(error.toString(), error!!.message!!.contains("theme families are retired"))
    }

    @Test
    fun verifyFailsWhenTheCorpusShaChanges() {
        val original = TokenCorpus.jsonFile.readText()
        val sha = DesignTokenSource.TETHER_SHA
        val copy = tmp.newFile("design-tokens.json").apply {
            writeText(original.replace("\"tetherSha\": \"$sha\"", "\"tetherSha\": \"0000000\""))
        }
        assertNotNull(verify(copy, TokenCorpus.generatedFile, tmp.root.resolve("out/GeneratedTokens.kt"), TokenCorpus.classicFile))
    }

    /** ta-hcps: the classic export is part of the check too. */
    @Test
    fun verifyFailsWhenAClassicValueChanges() {
        val original = TokenCorpus.classicFile.readText()
        // classic dark --graphite is #11141b (its --bg-panel).
        val needle = "\"resolved\": \"#11141b\""
        assertTrue("fixture value present", original.contains(needle))
        val copy = tmp.newFile("design-tokens-classic.json").apply { writeText(original.replace(needle, "\"resolved\": \"#11141c\"")) }
        val error = verify(TokenCorpus.jsonFile, TokenCorpus.generatedFile, tmp.root.resolve("out/GeneratedTokens.kt"), copy)
        assertNotNull("changed classic JSON must fail verification", error)
        assertTrue(error!!, error.contains("0xFF11141C"))
    }
}
