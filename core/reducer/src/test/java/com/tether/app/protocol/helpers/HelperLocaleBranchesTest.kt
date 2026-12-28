package com.tether.app.protocol.helpers

import com.tether.app.protocol.i18n.I18n
import com.tether.app.protocol.tree.JsArr
import com.tether.app.protocol.tree.JsNum
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsStr
import com.tether.app.protocol.tree.js
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * T2.2: the host-locale branches the helper exporter deliberately skipped (corpus-UNCOVERED):
 * format.ts relativeTime ≥ 7 days, absoluteTime, clockTime's finite branch, and
 * claude-reset-grants-view claimOutcomeCopy's weekly-reset sentence. Pinned for en-US / UTC:
 * the literal expectations are what Node 22 (ICU) prints for the web's option bags with
 * `toLocale*String("en-US", { …, timeZone: "UTC" })` (ASCII space before AM/PM), and each is
 * cross-checked against java.time.
 */
class HelperLocaleBranchesTest {

    private val us = Locale.US
    private val utc = ZoneOffset.UTC
    private val now = 1790078400000.0 // Tue 2026-09-22 12:00:00Z, the corpus referenceNowMs

    private fun javaTime(pattern: String, ms: Long) = DateTimeFormatter.ofPattern(pattern, us).format(Instant.ofEpochMilli(ms).atZone(utc))

    @Test
    fun relativeTimeFallsBackToAShortDateFromSevenDays() {
        val eightDays = now - 8 * 86_400_000
        assertEquals("Sep 14", Format.relativeTime(eightDays, now, us, utc))
        assertEquals(javaTime("MMM d", eightDays.toLong()), Format.relativeTime(eightDays, now, us, utc))
        // exactly 7 days is already the date branch; 6d 23h 59m is still "6d"
        assertEquals("Sep 15", Format.relativeTime(now - 7 * 86_400_000, now, us, utc))
        assertEquals("6d", Format.relativeTime(now - 7 * 86_400_000 + 60_000, now, us, utc))
    }

    // ta-j0e8: tests/session-sidebar.test.mjs:496-532 (web relativeTimeAgo, GH #271)
    @Test
    fun relativeTimeAgoReadsJustNowUnderAMinuteAndNeverNowAgo() {
        for (ms in listOf(0L, 5_000L, 30_000L, 59_999L)) assertEquals("just now", Format.relativeTimeAgo(now - ms, now, us, utc))
        assertEquals("just now", Format.relativeTimeAgo(now + 5 * 60_000, now, us, utc)) // a future stamp
        assertEquals("now", Format.relativeTime(now, now, us, utc)) // relativeTime stays byte-identical
    }

    @Test
    fun relativeTimeAgoSuffixesMinutesHoursDays() {
        assertEquals("1m ago", Format.relativeTimeAgo(now - 60_000, now, us, utc))
        assertEquals("5m ago", Format.relativeTimeAgo(now - 5 * 60_000 - 1_000, now, us, utc))
        assertEquals("3h ago", Format.relativeTimeAgo(now - 3 * 3_600_000 - 60_000, now, us, utc))
        assertEquals("3d ago", Format.relativeTimeAgo(now - 3 * 86_400_000 - 5 * 60_000, now, us, utc))
        assertEquals("6d ago", Format.relativeTimeAgo(now - 7 * 86_400_000 + 60_000, now, us, utc))
    }

    @Test
    fun relativeTimeAgoIsTheBareDateFromSevenDays() {
        assertEquals("Sep 15", Format.relativeTimeAgo(now - 7 * 86_400_000, now, us, utc))
        for (d in listOf(7, 9, 24, 200)) {
            val ts = now - d * 86_400_000.0
            assertEquals(Format.relativeTime(ts, now, us, utc), Format.relativeTimeAgo(ts, now, us, utc))
            assertFalse(Format.relativeTimeAgo(ts, now, us, utc).contains("ago"))
        }
    }

    @Test
    fun absoluteTimeIsDateAndTwoDigitClock() {
        assertEquals("Jan 1, 2026, 09:05 AM", Format.absoluteTime(1767258307000.0, us, utc))
        assertEquals("Sep 22, 2026, 12:00 PM", Format.absoluteTime(now, us, utc))
        assertEquals(javaTime("MMM d, yyyy, hh:mm a", now.toLong()), Format.absoluteTime(now, us, utc))
    }

    @Test
    fun clockTimeFiniteBranchIsTwoDigitHourMinute() {
        assertEquals("09:05 AM", Format.clockTime(JsNum(1767258307000.0), us, utc))
        assertEquals("12:00 PM", Format.clockTime(JsNum(now), us, utc))
        assertEquals(javaTime("hh:mm a", now.toLong()), Format.clockTime(JsNum(now), us, utc))
        // the recorded non-finite branches stay ""
        assertEquals("", Format.clockTime(JsNum(Double.NaN), us, utc))
        assertEquals("", Format.clockTime(null, us, utc))
    }

    // W127-A8: what Node's Intl "pt-BR" prints, the web's form for a Portuguese console.
    @Test
    fun compactNumbersAndSizesTakeThePortugueseForm() {
        val numbers = listOf(999.0, 1260.0, 999_950.0, 28_400_000.0, 1_234_567_890.0, 1e15, 1e16, -1500.0)
        assertEquals(
            listOf("999", "1.3K", "1M", "28.4M", "1.2B", "1000T", "10,000T", "-1.5K"),
            numbers.map { Format.compactNumber(it) },
        )
        assertEquals("1.5 MB", AttachmentDraft.humanSize(1_572_864.0))
        I18n.use("pt-BR") {
            assertEquals(
                listOf("999", "1,3\u00a0mil", "1\u00a0mi", "28,4\u00a0mi", "1,2\u00a0bi", "1000\u00a0tri", "10.000\u00a0tri", "-1,5\u00a0mil"),
                numbers.map { Format.compactNumber(it) },
            )
            assertEquals("1,5 MB", AttachmentDraft.humanSize(1_572_864.0))
        }
    }

    @Test
    fun claimOutcomeCopyStatesTheWeeklyResetDay() {
        val response = JsObj.of(
            "outcome" to JsStr("reset"),
            "cleared" to JsArr.of(JsStr("five_hour")),
            "resetsLeft" to js(1),
            "weeklyResetsAt" to js(1790241900000L), // Thu 2026-09-24 09:25Z
        )
        val copy = ClaudeResetGrantsView.claimOutcomeCopy(response, now, us, utc)
        assertEquals(
            "Reset applied — refilled your 5-hour limit. Your weekly reset day stays Thu, Sep 24, 9:25 AM. 1 reset left.",
            (copy["text"] as JsStr).value,
        )
        assertEquals("Thu, Sep 24, 9:25 AM", javaTime("EEE, MMM d, h:mm a", 1790241900000L))
    }

    @Test
    fun relativeWordsAreTheSameEnglishPerUnit() {
        for ((unit, ms) in listOf("m" to 60_000L, "h" to 3_600_000L, "d" to 86_400_000L)) {
            for (n in listOf(0, 1, 2, 1500)) {
                val ts = now - n * ms
                val seconds = n * ms / 1000
                val word = when {
                    seconds < 60 -> null
                    seconds < 3_600 -> "${seconds / 60}m"
                    seconds < 86_400 -> "${seconds / 3_600}h"
                    seconds < 7 * 86_400 -> "${seconds / 86_400}d"
                    else -> javaTime("MMM d", ts.toLong())
                }
                val ago = when {
                    word == null -> "just now"
                    seconds < 7 * 86_400 -> "$word ago"
                    else -> word
                }
                assertEquals("$n$unit", word ?: "now", Format.relativeTime(ts, now, us, utc))
                assertEquals("$n$unit", ago, Format.relativeTimeAgo(ts, now, us, utc))
            }
        }
    }
}
