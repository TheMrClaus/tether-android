package com.tether.app.ui.log

import org.junit.Assert.assertEquals
import org.junit.Test

/** W127: the English of the log's counted texts. */
class LogPluralTest {

    @Test
    fun outstandingCount() {
        for (n in listOf(0, 1, 2, 1500)) {
            assertEquals("$n outstanding", LogReadings.detail(LogFixtures.entry("""{"seq":1,"event":"x","outstanding":$n}""")))
        }
    }
}
