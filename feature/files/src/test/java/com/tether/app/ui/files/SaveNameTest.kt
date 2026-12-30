package com.tether.app.ui.files

import org.junit.Assert.assertEquals
import org.junit.Test

class SaveNameTest {
    @Test fun aLongNameGivesWayInItsMiddleAndKeepsTheExtension() {
        assertEquals("Gamepl…ded.mp4", shortenedName("Gameplay-Highlights-Light-Spear-Extended.mp4", 9))
        assertEquals("….mp4", shortenedName("Gameplay.mp4", 0))
    }

    @Test fun aNameThatIsShortEnoughStaysWhole() {
        assertEquals("clip.mp4", shortenedName("clip.mp4", 4))
    }

    @Test fun aNameWithoutAnExtensionAndACharacterOfTwoUnitsAreCutCleanly() {
        assertEquals("abcd…ij", shortenedName("abcdefghij", 6))
        assertEquals("a…", shortenedName("a\uD83C\uDFAE\uD83C\uDFAE", 2))
    }
}
