package com.tether.app.ui.draft

import com.tether.app.ui.draft.launcher.HarnessTileUi
import com.tether.app.ui.draft.launcher.harnessTileDescription
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/** The English of the draft composer's counted and merged sentences. */
class DraftSentencesTest {
    @Test fun consentSentenceParts() {
        assertArrayEquals(
            arrayOf("New branch from ", "main", " at commit ", "abc", " declares commands in its committed ", "tether.json", "."),
            consentParts(
                "{what} from {ref} at commit {commit} declares commands in its committed {file}.",
                text = mapOf("what" to "New branch"),
                code = mapOf("ref" to "main", "commit" to "abc", "file" to "tether.json"),
            ),
        )
        assertArrayEquals(arrayOf("SHA: ", "f00"), consentParts("SHA: {sha}", code = mapOf("sha" to "f00")))
    }

    @Test fun harnessAccountCounts() {
        fun description(n: Int) = harnessTileDescription(HarnessTileUi("claude", "Claude", null, available = true, accountCount = n))
        assertEquals("Claude", description(0))
        assertEquals("Claude", description(1))
        assertEquals("Claude, 2 accounts", description(2))
        assertEquals("Claude, 1500 accounts", description(1500))
    }

    @Test fun configuredHarnesses() {
        for (n in listOf(0, 1, 2, 1500)) assertEquals("$n configured", configuredCaption(n))
    }
}
