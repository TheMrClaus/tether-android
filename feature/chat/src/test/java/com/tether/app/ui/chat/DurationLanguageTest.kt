package com.tether.app.ui.chat

import com.tether.app.protocol.i18n.I18n
import org.junit.Assert.assertEquals
import org.junit.Test

/** W127-A11: numbers follow the language; English as before. */
class DurationLanguageTest {
    @Test fun commandDurationsInEnglish() {
        assertEquals("4.2 s", formatDuration(4_200.0))
        assertEquals("420 ms", formatDuration(420.0))
    }

    @Test fun commandDurationsInPortuguese() {
        I18n.use("pt-BR") {
            assertEquals("4,2 s", formatDuration(4_200.0))
            assertEquals("420 ms", formatDuration(420.0))
        }
    }
}
