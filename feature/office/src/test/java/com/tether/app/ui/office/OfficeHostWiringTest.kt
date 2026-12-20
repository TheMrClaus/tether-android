package com.tether.app.ui.office

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** L8c: the host's wiring of motion (OfficeHost.kt): still from reduced motion and the lifecycle, the one drop timer (office-view.tsx:362-368). Time is the Compose test clock. */
@RunWith(RobolectricTestRunner::class)
class OfficeHostWiringTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    // Plant: started is not negated (officeStill(reduced, started)) -> a started app is still -> red.
    // Plant: officeRebuildNow returns serverNow -> a rebuild a fraction of a ms before the drop keeps the lead -> red (office-view.tsx:366 Math.max(drop, serverNow)).
    @Test fun theDropRebuildIsNeverBeforeTheDrop() {
        assertEquals(5000.0, officeRebuildNow(4999.6, 5000.0), 0.0)
        assertEquals(5200.0, officeRebuildNow(5200.0, 5000.0), 0.0)
        assertEquals(1000.0, officeRebuildNow(1000.0, 0.0), 0.0)
    }

    @Test fun theOfficeIsStillUnderReducedMotionOrWhileTheAppIsNotStarted() {
        assertFalse(officeHostStill(reducedMotion = false, started = true))
        assertTrue(officeHostStill(reducedMotion = true, started = true))
        assertTrue(officeHostStill(reducedMotion = false, started = false))
    }

    // Plant: the still check is dropped -> a still office gets a delay -> red.
    @Test fun theDropDelayIsNoneUnderStillOrWithoutADropTimeAndNeverNegative() {
        assertNull(officeDropDelayMs(null, false, 1000.0))
        assertNull(officeDropDelayMs(5000.0, true, 1000.0))
        assertEquals(4000L, officeDropDelayMs(5000.0, false, 1000.0))
        assertEquals(0L, officeDropDelayMs(5000.0, false, 9000.0))
    }

    private var drop by mutableStateOf<Double?>(2000.0)
    private var still by mutableStateOf(false)
    private var fired = 0

    // Plant: the timer fires at once (no delay) or never -> the count is not 0 before / 1 after -> red.
    @Test fun theDropTimerFiresOnceAtTheDropTimeAndNotBefore() {
        rule.mainClock.autoAdvance = false
        rule.setContent { OfficeDropTimer(drop, still, { 1000.0 }) { fired++ } }
        rule.mainClock.advanceTimeBy(900)
        assertEquals(0, fired)
        rule.mainClock.advanceTimeBy(300)
        assertEquals(1, fired)
        rule.mainClock.advanceTimeBy(5000)
        assertEquals("once", 1, fired)
    }

    // Plant: LaunchedEffect keyed on drop only -> a still office keeps its timer -> red.
    @Test fun goingStillCancelsAPendingDropTimer() {
        rule.mainClock.autoAdvance = false
        rule.setContent { OfficeDropTimer(drop, still, { 1000.0 }) { fired++ } }
        rule.mainClock.advanceTimeBy(500)
        rule.runOnUiThread { still = true }
        rule.waitForIdle()
        repeat(3) { rule.mainClock.advanceTimeByFrame() }
        rule.mainClock.advanceTimeBy(5000)
        assertEquals(0, fired)
    }
}
