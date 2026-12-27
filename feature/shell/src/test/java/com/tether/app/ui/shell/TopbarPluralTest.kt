package com.tether.app.ui.shell

import org.junit.Assert.assertEquals
import org.junit.Test

/** The English of the top bar's warning counts. */
class TopbarPluralTest {
    @Test fun warningCounts() {
        for (n in listOf(0, 1, 2, 1500)) {
            assertEquals("$n warnings", warningsState(n))
            assertEquals(", $n unseen warnings", unseenWarningsTail(n))
        }
    }
}
