package com.tether.app.ui.util

import com.tether.app.protocol.i18n.I18n
import org.junit.Assert.assertEquals
import org.junit.Test

/** W127-A11: numbers follow the language; English as before. */
class CompactNumberLanguageTest {
    @Test fun compactNumbersInEnglish() {
        assertEquals("950", compactNumber(950L))
        assertEquals("1.5K", compactNumber(1_500L))
        assertEquals("1.2K", compactNumber(1_250L))
        assertEquals("2.4M", compactNumber(2_400_000L))
        assertEquals("—", compactNumber(null))
    }

    @Test fun compactNumbersInPortuguese() {
        I18n.use("pt-BR") {
            assertEquals("950", compactNumber(950L))
            assertEquals("1,5\u00a0mil", compactNumber(1_500L))
            assertEquals("1,3\u00a0mil", compactNumber(1_250L))
            assertEquals("2,4\u00a0mi", compactNumber(2_400_000L))
            assertEquals("—", compactNumber(null))
        }
    }
}
