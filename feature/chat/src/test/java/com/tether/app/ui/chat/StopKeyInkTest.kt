package com.tether.app.ui.chat

import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.tokensFor
import org.junit.Assert.assertEquals
import org.junit.Test

/** ta-yw2k: the chat Stop key's ink is `--danger` (globals.css:7580), not `--brick`; the plain interrupt key stays `--muted`. */
class StopKeyInkTest {
    @Test fun theStopKeyUsesTheDangerInkNotBrick() {
        TetherSkin.entries.forEach { skin ->
            val t = tokensFor(skin)
            assertEquals("$skin", t.danger, queueInterruptInk(t, danger = true))
            assertEquals("$skin", t.muted, queueInterruptInk(t, danger = false))
        }
        // studio.css:136/213 `--brick: var(--danger)`: the two resolve to one colour, so this pins the token the web names, not a pixel change.
    }
}
