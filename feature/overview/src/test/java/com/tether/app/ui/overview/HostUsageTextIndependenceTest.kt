package com.tether.app.ui.overview

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.ThemeMode
import androidx.compose.ui.Modifier
import com.tether.app.ui.components.FreshnessCopy
import com.tether.app.ui.overview.HostUsagePresentation.Meter
import com.tether.app.ui.overview.HostUsagePresentation.MeterKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** AI-A1b: logic here reads structure, never the drawn words. Each case hands it other words (pt-BR) and expects the same behaviour. */
@RunWith(RobolectricTestRunner::class)
class HostUsageTextIndependenceTest {
    @get:Rule val rule = createComposeRule()

    @Test fun theMemoryMeterIsKnownByKindAndItsTagsKeepTheirIds() {
        val meter = Meter(MeterKind.Memory, "Memória", 40.0, "4 / 8 GB", null)
        assertTrue(meter.memory)
        assertFalse(Meter(MeterKind.Disk, "Memory", 40.0, "40%", null).memory)
        rule.setContent { TetherTheme(ThemeMode.Dark) { MeterCell(meter, narrow = false, Modifier, fillHeight = false) } }
        rule.onNodeWithTag(HostUsageTags.meter("Memory")).assertExists()
    }

    @Test fun anAgeUnderAMinuteIsDroppedWhateverItsWords() {
        assertNull(HostUsagePresentation.staleAge("agora mesmo", justNow = "agora mesmo"))
        assertEquals("há 3 min", HostUsagePresentation.staleAge("há 3 min", justNow = "agora mesmo"))
        assertEquals(FreshnessCopy.JUST_NOW, FreshnessCopy.age(1_000L, 1_000L))
        assertNull(HostUsagePresentation.staleAge(FreshnessCopy.age(1_000L, 1_000L)))
    }
}
