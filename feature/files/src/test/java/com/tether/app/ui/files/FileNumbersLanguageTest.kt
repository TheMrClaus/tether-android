package com.tether.app.ui.files

import com.tether.app.protocol.i18n.I18n
import com.tether.app.ui.files.edit.FindState
import com.tether.app.ui.files.edit.MatchList
import com.tether.app.ui.files.edit.grouped
import org.junit.Assert.assertEquals
import org.junit.Test

/** W127-A11: numbers follow the language; English as before. */
class FileNumbersLanguageTest {
    @Test fun fileSizesInEnglish() {
        assertEquals("1.5 MB", FileFormat.size(1_572_864L))
        assertEquals("10 KB", FileFormat.size(10_240L))
    }

    @Test fun fileSizesInPortuguese() {
        I18n.use("pt-BR") {
            assertEquals("1,5 MB", FileFormat.size(1_572_864L))
            assertEquals("10 KB", FileFormat.size(10_240L))
        }
    }

    @Test fun editorCountsInEnglish() {
        assertEquals("1,234", grouped(1234))
        assertEquals("1,234", FileListView.grouped(1234))
    }

    @Test fun editorCountsInPortuguese() {
        I18n.use("pt-BR") {
            assertEquals("1.234", grouped(1234))
            assertEquals("1.234", FileListView.grouped(1234))
        }
    }

    @Test fun findCountFollowsTheLanguage() {
        val matches = MatchList(IntArray(0), IntArray(0), 1234, true, false)
        assertEquals("1 of 1,234", FindState.countLabel(matches, 0))
        I18n.use("pt-BR") { assertEquals("1 de 1.234", FindState.countLabel(matches, 0)) }
    }
}
