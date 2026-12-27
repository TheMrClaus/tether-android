package com.tether.app.ui.overview

import com.tether.app.protocol.i18n.I18n
import org.junit.Assert.assertEquals
import org.junit.Test

/** W127-A11: numbers follow the language; English as before. */
class HostUsageLanguageTest {
    @Test fun hostAndUsageFiguresInEnglish() {
        assertEquals("12.6", HostUsagePresentation.gigabytes(12.6 * HostUsageFixtures.GIB))
        assertEquals("1.28M", HostUsagePresentation.tokens(1_280_000.0))
        assertEquals("48.2K", HostUsagePresentation.tokens(48_200.0))
        assertEquals("3.10B", HostUsagePresentation.tokens(3.1e9))
    }

    @Test fun hostAndUsageFiguresInPortuguese() {
        I18n.use("pt-BR") {
            assertEquals("12,6", HostUsagePresentation.gigabytes(12.6 * HostUsageFixtures.GIB))
            assertEquals("1,28M", HostUsagePresentation.tokens(1_280_000.0))
            assertEquals("48,2K", HostUsagePresentation.tokens(48_200.0))
            assertEquals("3,10B", HostUsagePresentation.tokens(3.1e9))
        }
    }
}
