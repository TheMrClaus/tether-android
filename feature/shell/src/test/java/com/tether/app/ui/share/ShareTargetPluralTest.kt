package com.tether.app.ui.share

import org.junit.Assert.assertEquals
import org.junit.Test

/** W127: the English of what the share dialog says came in. */
class ShareTargetPluralTest {

    @Test
    fun fileCount() {
        val expected = mapOf(0 to "0 files", 1 to "1 file", 2 to "2 files", 1500 to "1500 files")
        for ((n, files) in expected) {
            // With no file the summary is the text alone.
            assertEquals(if (n == 0) "Text" else "Text and $files", ShareTargetCopy.summary(hasText = true, files = n))
            assertEquals(if (n == 0) "Text" else files, ShareTargetCopy.summary(hasText = false, files = n))
        }
    }
}
