package com.tether.app.ui.chat

import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.tokensFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** ta-yw2k: the chat Stop key's ink is `--danger` (globals.css:7580), not `--brick`; the plain interrupt key stays `--muted`. */
class StopKeyInkTest {
    @Test fun theStopKeyUsesTheDangerInkNotBrick() {
        TetherSkin.entries.forEach { skin ->
            val t = tokensFor(skin)
            assertEquals("$skin", t.danger, queueInterruptInk(t, danger = true))
            assertEquals("$skin", t.muted, queueInterruptInk(t, danger = false))
        }
        // The two tokens differ in at least one skin, so the assertion above separates them.
        assertTrue(TetherSkin.entries.any { tokensFor(it).danger != tokensFor(it).brick })
    }
}
