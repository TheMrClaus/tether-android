package com.tether.app.client

import com.tether.app.protocol.i18n.I18n
import org.junit.Assert.assertEquals
import org.junit.Test

/** W127-A12: the launcher's reading age under a minute reads as "agora mesmo" in Portuguese; English as before. */
class LauncherReadingNowLanguageTest {
    @Test fun inEnglishAsBefore() {
        assertEquals("0 minutes ago", LauncherAccounts.agoText(30_000, 0))
    }

    @Test fun inPortuguese() {
        I18n.use("pt-BR") {
            assertEquals("agora mesmo", LauncherAccounts.agoText(30_000, 0))
            assertEquals("há 5 minutos", LauncherAccounts.agoText(300_000, 0))
        }
    }
}
