package com.tether.app.ui.files

import java.time.Instant
import java.time.ZoneOffset
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A2: the list date reads like the web, "Dec 18, 09:52 AM" (two-digit hour), the year only when it is not the current one. */
@RunWith(RobolectricTestRunner::class)
class FileListModifiedTest {
    private val env = FileFormatEnv(Locale.US, ZoneOffset.UTC)
    private val now = Instant.parse("2026-12-18T12:00:00Z")
    private val ms = Instant.parse("2026-12-18T09:52:00Z").toEpochMilli().toDouble()

    @Test fun twoDigitHourNoYearInTheCurrentYear() = assertEquals("Dec 18, 09:52 AM", FileFormat.listModified(ms, env, now))

    @Test fun yearShownForAnotherYear() {
        val last = Instant.parse("2025-03-04T13:05:00Z").toEpochMilli().toDouble()
        assertEquals("Mar 4, 2025, 01:05 PM", FileFormat.listModified(last, env, now))
    }

    @Test fun nonFiniteIsADash() = assertEquals("—", FileFormat.listModified(Double.NaN, env, now))

    @Test fun widenHourPadsOnlyOneLetterHourFields() {
        assertEquals("MMM d, hh:mm a", FileFormat.widenHour("MMM d, h:mm a"))
        assertEquals("HH:mm 'h'", FileFormat.widenHour("H:mm 'h'"))
    }
}
