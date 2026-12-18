package com.tether.app.protocol.fold

import com.tether.app.protocol.tree.js
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** v178 (engines/events.ts:1895-1897 isPictureSide): a picture side is a whole number from 1 to 100,000. */
class PictureSideBoundTest {
    @Test fun aSideOverOneHundredThousandPixelsIsDropped() {
        assertNotNull(pictureSide(js(1)))
        assertNotNull(pictureSide(js(100_000)))
        assertNull(pictureSide(js(100_001)))
        assertNull(pictureSide(js(200_000)))
        assertNull(pictureSide(js(0)))
        assertNull(pictureSide(js(8.5)))
    }
}
