package com.tether.app.protocol.i18n

import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DatePatternsTest {
    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int = 0): ZonedDateTime =
        ZonedDateTime.of(year, month, day, hour, minute, second, 0, ZoneId.of("UTC"))

    private val afternoon = at(2026, 12, 27, 15, 4, 9)
    private val midnight = at(2026, 12, 27, 0, 0)
    private val noon = at(2026, 12, 27, 12, 0)
    private val lastYear = at(2025, 1, 5, 9, 5)

    /** [english] is the call site's literal; its output is today's. */
    private fun pin(kind: DateKind, english: String, en: String, pt: String, date: ZonedDateTime = afternoon) {
        I18n.use(I18n.ENGLISH) { assertEquals(en, dateFormatter(kind, english, Locale.US).format(date)) }
        I18n.use(I18n.PT_BR) { assertEquals(pt, dateFormatter(kind, english, Locale.US).format(date)) }
    }

    @Test fun time() {
        pin(DateKind.Time, "hh:mm a", "03:04 PM", "15:04")
        pin(DateKind.Time, "hh:mm a", "12:00 AM", "00:00", midnight)
        pin(DateKind.Time, "hh:mm a", "12:00 PM", "12:00", noon)
    }

    @Test fun timeSeconds() {
        pin(DateKind.TimeSeconds, "hh:mm:ss a", "03:04:09 PM", "15:04:09")
        pin(DateKind.TimeSeconds, "h:mm:ss a", "12:00:00 AM", "00:00:00", midnight)
    }

    @Test fun timeWithZone() {
        pin(DateKind.TimeZoneName, "hh:mm a z", "03:04 PM UTC", "15:04 UTC")
        pin(DateKind.WeekdayTimeZoneName, "EEE hh:mm a z", "Sun 03:04 PM UTC", "dom., 15:04 UTC")
    }

    @Test fun dayMonth() {
        pin(DateKind.DayMonth, "MMM d", "Dec 27", "27 de dez.")
        pin(DateKind.DayMonth, "MMM d", "Jan 5", "5 de jan.", lastYear)
    }

    @Test fun dayMonthYear() {
        pin(DateKind.DayMonthYear, "MMM d, yyyy", "Jan 5, 2025", "5 de jan. de 2025", lastYear)
    }

    @Test fun dayMonthTime() {
        pin(DateKind.DayMonthTime, "MMM d, hh:mm a", "Dec 27, 03:04 PM", "27 de dez., 15:04")
        pin(DateKind.DayMonthTime, "MMM d, hh:mm a", "Dec 27, 12:00 AM", "27 de dez., 00:00", midnight)
    }

    @Test fun dayMonthYearTime() {
        pin(DateKind.DayMonthYearTime, "MMM d, yyyy, hh:mm a", "Jan 5, 2025, 09:05 AM", "5 de jan. de 2025, 09:05", lastYear)
        pin(DateKind.DayMonthYearTimeSeconds, "MMM d, yyyy, hh:mm:ss a", "Dec 27, 2026, 03:04:09 PM", "27 de dez. de 2026, 15:04:09")
    }

    @Test fun weekday() {
        pin(DateKind.WeekdayDayMonthTime, "EEE, MMM d, h:mm a", "Sun, Dec 27, 3:04 PM", "dom., 27 de dez., 15:04")
        pin(DateKind.WeekdayDayMonthTimeZoneName, "EEE, MMM d, h:mm a z", "Sun, Dec 27, 12:00 PM UTC", "dom., 27 de dez., 12:00 UTC", noon)
    }

    @Test fun numeric() {
        pin(DateKind.NumericDateTime, "MM/dd/yyyy, hh:mm a", "01/05/2025, 09:05 AM", "05/01/2025, 09:05", lastYear)
        pin(DateKind.NumericDateTimeSeconds, "M/d/yyyy, h:mm:ss a", "12/27/2026, 3:04:09 PM", "27/12/2026, 15:04:09")
    }

    @Test fun everyKindKeepsTheEnglishLiteralAndTheNextCallFollowsTheLanguage() {
        for (kind in DateKind.entries) {
            I18n.use(I18n.ENGLISH) {
                assertNull(portugueseDatePattern(kind))
                assertEquals("MMM d", datePattern(kind, "MMM d"))
            }
            I18n.use(I18n.PT_BR) { assertEquals(kind.pt, datePattern(kind, "MMM d")) }
        }
    }

    @Test fun chartAxisDay() {
        I18n.use(I18n.ENGLISH) { assertEquals("12-27", axisDay("2026-12-27")) }
        I18n.use(I18n.PT_BR) { assertEquals("27/12", axisDay("2026-12-27")) }
    }
}
