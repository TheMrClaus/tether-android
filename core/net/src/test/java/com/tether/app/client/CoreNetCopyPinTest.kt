package com.tether.app.client

import org.junit.Assert.assertEquals
import org.junit.Test

/** English pins for the counted and merged sentences of core/net (W127 A4n2), at counts 0, 1, 2 and 1500. */
class CoreNetCopyPinTest {
    private val now = 2_000_000_000_000L
    private val minute = 60_000L
    private val hour = 60 * minute
    private val day = 24 * hour

    @Test fun perVisitorStatusLine() {
        assertEquals("per visitor", ClientIpCopy.formatSignInLimits(true, null))
        assertEquals("per visitor", ClientIpCopy.formatSignInLimits(true, ""))
        assertEquals("per visitor (nginx)", ClientIpCopy.formatSignInLimits(true, "nginx"))
    }

    /** Hours and days cannot read 0 or 1 here: minutes run to 59 and hours to 47. */
    @Test fun agoCounts() {
        fun ago(ms: Long) = LauncherAccounts.agoText(now, now - ms)
        assertEquals("0 minutes ago", ago(0))
        assertEquals("1 minute ago", ago(minute))
        assertEquals("2 minutes ago", ago(2 * minute))
        assertEquals("1 hour ago", ago(hour))
        assertEquals("2 hours ago", ago(2 * hour))
        assertEquals("2 days ago", ago(2 * day))
        assertEquals("1500 days ago", ago(1500 * day))
    }

    @Test fun usageReadoutSentences() {
        fun spoken(bar: UsageBarUi?, stale: Boolean = false) =
            LauncherAccounts.readoutText(LauncherAccounts.WindowKind.Weekly, bar, stale, now, now - 2 * minute).spoken
        assertEquals("Weekly window 0 percent used", spoken(UsageBarUi(0, UsageTone.Normal)))
        assertEquals("Weekly window 1 percent used", spoken(UsageBarUi(1, UsageTone.Normal)))
        assertEquals("Weekly window 2 percent used, near limit", spoken(UsageBarUi(2, UsageTone.Warn)))
        assertEquals("Weekly window 1500 percent used, almost out", spoken(UsageBarUi(1500, UsageTone.Critical)))
        assertEquals("Weekly window not reported", spoken(null))
        assertEquals("Weekly window not reported, reading from 2 minutes ago", spoken(null, stale = true))
        assertEquals("Weekly window 2 percent used, reading from 2 minutes ago", spoken(UsageBarUi(2, UsageTone.Normal), stale = true))
    }

    @Test fun teardownStopsOtherSessions() {
        fun notice(n: Int) = TeardownSteps.stopsSessionsNotice(List(n) { StoppedSession("s$it", "a") })
        fun names(n: Int) = List(n) { "a" }.joinToString(", ")
        assertEquals(null, notice(0))
        assertEquals("Ending this session also stops another session that can write its checkout: a.", notice(1))
        assertEquals("Ending this session also stops 2 other sessions that can write its checkout: a, a.", notice(2))
        assertEquals("Ending this session also stops 1500 other sessions that can write its checkout: ${names(1500)}.", notice(1500))
    }

    @Test fun storageCounts() {
        assertEquals(listOf("0 files", "1 file", "2 files", "1500 files"), listOf(0L, 1L, 2L, 1500L).map(StorageText::files))
        assertEquals(listOf("0 folders", "1 folder", "2 folders", "1500 folders"), listOf(0L, 1L, 2L, 1500L).map(StorageText::folders))
    }

    @Test fun storageRetention() {
        fun line(days: Long, source: String = "own-setting", detail: String? = null) =
            StorageText.retention(StorageRetention("a", "A", days, source, detail))
        assertEquals("0 days · own setting", line(0))
        assertEquals("1 days · own setting", line(1))
        assertEquals("2 days · own setting", line(2))
        assertEquals("1500 days · own setting", line(1500))
        assertEquals("Unknown", line(1, "unknown"))
        assertEquals("Unknown (why)", line(1, "unknown", "why"))
    }

    /** 0 days cannot be drawn: a token whose end is not ahead reads "ended". */
    @Test fun yearTokenLine() {
        val end = 1_800_000_000_000.0 // Jan 15, 2027 (UTC)
        fun line(days: Int, known: Boolean = true) = ClaudeYearTokenText.ends(
            ClaudeYearToken(end, known, ended = false), end - days * day, java.time.ZoneId.of("UTC"),
        ).text
        assertEquals("One-year token ended Jan 15, 2027.", line(0))
        assertEquals("One-year token ended about Jan 15, 2027.", line(0, known = false))
        assertEquals("One-year token ends Jan 15, 2027, in 1 day.", line(1))
        assertEquals("One-year token ends Jan 15, 2027, in 2 days.", line(2))
        assertEquals("One-year token ends Jan 15, 2027, in 1500 days.", line(1500))
        assertEquals("One-year token ends about Jan 15, 2027, in 1 day.", line(1, known = false))
        assertEquals("One-year token ends about Jan 15, 2027, in 2 days.", line(2, known = false))
    }
}
