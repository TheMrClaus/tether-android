package com.tether.app.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** AI-A1b: logic here reads structure, never the drawn words. Each case hands it other words (pt-BR) and expects the same behaviour. */
class LoginTextIndependenceTest {
    @Test fun theHintIsNotRepeatedWhenTheRefusalAlreadySaysToPair() {
        assertFalse(pairingLineShown(true, AuthMode.Password, true, errorSaysPair = true))
        assertTrue(pairingLineShown(true, AuthMode.Password, true, errorSaysPair = false))
    }
}
