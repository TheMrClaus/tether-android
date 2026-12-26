package com.tether.app.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** AI-A1b: logic here reads structure, never the drawn words. Each case hands it other words (pt-BR) and expects the same behaviour. */
class LoginTextIndependenceTest {
    @Test fun theHintIsNotRepeatedWhenTheErrorAlreadySaysToPair() {
        val pair = "Em vez disso, emparelhe este aparelho com um código."
        assertFalse(pairingLineShown(true, AuthMode.Password, true, "Senha desativada. $pair", pairInstead = pair))
        assertTrue(pairingLineShown(true, AuthMode.Password, true, "Senha incorreta.", pairInstead = pair))
        assertFalse(pairingLineShown(true, AuthMode.Password, true, "Password sign-in is off. $PAIR_INSTEAD"))
    }
}
