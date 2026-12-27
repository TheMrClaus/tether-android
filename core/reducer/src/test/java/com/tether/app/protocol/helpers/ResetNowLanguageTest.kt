package com.tether.app.protocol.helpers

import com.tether.app.protocol.tree.JsNum
import com.tether.app.protocol.i18n.I18n
import org.junit.Assert.assertEquals
import org.junit.Test

/** W127-A12: a reset due now reads as the web's "now" in Portuguese; English as before. */
class ResetNowLanguageTest {
    private fun reset(minutes: Int) = Format.resetTime(JsNum(minutes * 60_000.0), 0.0)

    @Test fun inEnglishAsBefore() {
        assertEquals("resets in 0m", reset(0))
        assertEquals("resets in 5m", reset(5))
    }

    @Test fun inPortuguese() {
        I18n.use("pt-BR") {
            assertEquals("renova agora", reset(0))
            assertEquals("renova agora", reset(-3))
            assertEquals("renova em 5 min", reset(5))
        }
    }
}
