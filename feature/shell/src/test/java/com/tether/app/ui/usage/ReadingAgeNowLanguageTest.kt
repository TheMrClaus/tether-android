package com.tether.app.ui.usage

import com.tether.app.protocol.i18n.I18n
import org.junit.Assert.assertEquals
import org.junit.Test

/** W127-A12: a reading under a minute old reads as the web's "just now" in Portuguese; English as before. */
class ReadingAgeNowLanguageTest {
    private fun age(minutes: Int) = UsageAccountsModel.lastReadingAge(0.0, minutes * 60_000.0, UsageFixtures.env)

    @Test fun inEnglishAsBefore() {
        assertEquals("0m ago", age(0))
        assertEquals("5m ago", age(5))
    }

    @Test fun inPortuguese() {
        I18n.use("pt-BR") {
            assertEquals("agora mesmo", age(0))
            assertEquals("há 5 min", age(5))
        }
    }
}
