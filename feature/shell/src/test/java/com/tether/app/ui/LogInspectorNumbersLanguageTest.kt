package com.tether.app.ui

import com.tether.app.protocol.i18n.I18n
import com.tether.app.protocol.tree.JsNum
import com.tether.app.ui.inspector.usageNumber
import com.tether.app.ui.log.LogFixtures
import com.tether.app.ui.log.LogReadings
import org.junit.Assert.assertEquals
import org.junit.Test

/** W127-A11: numbers follow the language; English as before. */
class LogInspectorNumbersLanguageTest {
    @Test fun logDurationsAndUsageCountsInEnglish() {
        assertEquals("42.3s", LogReadings.detail(LogFixtures.entry("""{"seq":1,"event":"turn.end","durationMs":42300}""")))
        assertEquals("1,234,567.5", usageNumber(JsNum(1234567.5)))
    }

    @Test fun logDurationsAndUsageCountsInPortuguese() {
        I18n.use("pt-BR") {
            assertEquals("42,3s", LogReadings.detail(LogFixtures.entry("""{"seq":1,"event":"turn.end","durationMs":42300}""")))
            assertEquals("1.234.567,5", usageNumber(JsNum(1234567.5)))
        }
    }
}
