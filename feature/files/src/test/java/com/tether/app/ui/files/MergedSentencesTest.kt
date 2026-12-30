package com.tether.app.ui.files

import com.tether.app.protocol.i18n.tr
import org.junit.Assert.assertEquals
import org.junit.Test

/** The English of the sentences that are one template cut at the file name. */
class MergedSentencesTest {
    @Test fun theEnglishHalvesAreUnchanged() {
        assertEquals("Uploading “" to "”…", aroundName(tr("Uploading “{name}”…")))
        assertEquals("Rename " to "", aroundName(tr("Rename {name}")))
        assertEquals("Delete " to "?", aroundName(tr("Delete {name}?")))
        assertEquals("Saved to “" to "”.", aroundName(tr("Saved to “{name}”.")))
    }
}
