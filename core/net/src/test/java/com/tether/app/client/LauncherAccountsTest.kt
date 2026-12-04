package com.tether.app.client

import com.tether.app.client.LauncherAccounts.TagKind
import com.tether.app.client.LauncherAccounts.WindowKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** W10d-A P1: ports tether tests/launcher-accounts.test.mjs and launcher-parts-model.test.mjs, plus the D3 / D7 cases. */
class LauncherAccountsTest {
    private val now = 10_000_000L

    private fun entry(key: String, provider: String = key, status: String = "ready", profile: String? = null, label: String? = null) =
        ProviderCatalogEntry(key = key, provider = provider, status = status, models = emptyList(), label = label, profileId = profile)

    private fun profile(id: String, provider: String = "claude", status: String = "ready") =
        entry(id, provider, status, profile = id, label = "Label $id")

    private fun win(p: Double?) = AccountWindow(p, 300.0, null)

    private fun row(id: String, five: Double? = null, weekly: Double? = null, at: Double? = (now - 1000).toDouble(),
                    rate: Boolean = false, expired: Boolean = false, noWindows: Boolean = false) =
        AccountUsage(
            id = id, label = id, isDefault = id == "default", managed = false,
            windows = if (noWindows) null else AccountWindows(five?.let(::win), weekly?.let(::win), null, emptyList()),
            at = at, rateLimited = rate, source = null, tokenExpired = expired, throttledByGuard = false,
            retryAfter = null, resetGrants = null, resetCredits = null,
        )

    private fun usage(claude: List<AccountUsage> = emptyList(), codex: List<AccountUsage> = emptyList()) =
        AccountsUsage(now.toDouble(), claude, codex, null)

    private fun view(entries: List<ProviderCatalogEntry>, u: AccountsUsage? = null, at: Long = now, failed: Boolean = false) =
        LauncherAccounts.build(entries, u, at, usageFailed = failed)

    private fun List<LauncherHarness>.claude() = first { it.id == "claude" }

    @Test fun reportedWindowsOnSeveralAccounts() {
        val u = usage(
            listOf(row("default", 12.0, 25.0), row("work", 80.0, 10.0), row("team", 5.0, 94.0)),
            listOf(row("default", 50.0, 51.0)),
        )
        val v = view(listOf(entry("claude"), profile("work"), profile("team"), entry("codex")), u)
        val (d, w, t) = v.claude().accounts
        assertEquals(UsageBarUi(12, UsageTone.Normal), d.fiveHour)
        assertEquals(25, d.weekly?.percent)
        assertEquals(listOf(UsageTone.Warn, UsageTone.Normal, UsageTone.Warn), listOf(w.fiveHour?.tone, w.weekly?.tone, w.tone))
        assertEquals(listOf(UsageTone.Normal, UsageTone.Critical, UsageTone.Critical), listOf(t.fiveHour?.tone, t.weekly?.tone, t.tone))
        val cx = v.first { it.id == "codex" }.accounts[0]
        assertEquals(listOf(50, 51), listOf(cx.fiveHour?.percent, cx.weekly?.percent))
    }

    @Test fun zeroOneAndManyAccounts() {
        assertTrue(view(emptyList()).isEmpty())
        val one = view(listOf(entry("opencode"))).first()
        assertEquals(1, one.accountCount)
        assertFalse(one.showAccountCards)
        assertEquals("opencode", one.defaultAccountKey)
        val h = view(listOf(profile("work"), entry("claude"), profile("team"))).claude()
        assertEquals(listOf("claude", "work", "team"), h.accounts.map { it.key })
        assertEquals(3, h.accountCount)
        assertTrue(h.showAccountCards)
        assertEquals("claude", h.defaultAccountKey)
        assertEquals(listOf("Default", "default", true), h.accounts[0].let { listOf(it.label, it.identity, it.isDefault) })
        assertEquals(listOf("Label work", "work", false), h.accounts[1].let { listOf(it.label, it.identity, it.isDefault) })
        assertEquals("cx", view(listOf(profile("cx", "codex"))).first().defaultAccountKey)
    }

    @Test fun defaultFallsBackToFirstSelectableAndUnavailableEntries() {
        val h = view(listOf(entry("claude", status = "unavailable"), profile("work"), profile("team", status = "unavailable"))).claude()
        assertEquals(listOf(false, true, false), h.accounts.map { it.selectable })
        assertEquals("work", h.defaultAccountKey)
        assertTrue(h.available)
        val none = view(listOf(entry("claude", status = "unavailable"))).claude()
        assertNull(none.defaultAccountKey)
        assertFalse(none.available)
        assertEquals("Unavailable", none.accounts[0].tag)
        // loading is still selectable
        assertTrue(view(listOf(entry("claude", status = "loading"))).claude().accounts[0].selectable)
    }

    /** D7: status "unavailable" alone means unavailable + unselectable (no `available` field on Android). */
    @Test fun d7StatusUnavailableIsUnselectable() {
        val a = view(listOf(entry("codex", status = "unavailable"))).first().accounts[0]
        assertFalse(a.selectable)
        assertFalse(view(listOf(entry("codex", status = "unavailable"))).first().available)
        assertTrue(view(listOf(entry("codex", status = "error"))).first().accounts[0].selectable)
    }

    @Test fun unmatchedEntriesAndNonUsageProvidersAreUnreported() {
        val u = usage(listOf(row("default", 40.0)), listOf(row("default", 60.0)))
        val v = view(listOf(entry("claude"), profile("ghost"), profile("cx", "codex"), entry("opencode")), u)
        val (def, ghost) = v.claude().accounts
        assertTrue(def.matched)
        assertFalse(ghost.matched)
        assertEquals(listOf(null, null, null), listOf(ghost.fiveHour, ghost.weekly, ghost.tone))
        val cx = v.first { it.id == "codex" }.accounts[0]
        assertEquals(listOf(false, null), listOf(cx.matched, cx.fiveHour))
        assertFalse(v.first { it.id == "opencode" }.accounts[0].matched)
        // an orphan usage row (no entry) is ignored
        assertEquals(1, view(listOf(entry("claude")), usage(listOf(row("default", noWindows = true), row("orphan", 99.0)))).claude().accountCount)
    }

    @Test fun toneBoundariesOnTheRoundedPercent() {
        fun bar(p: Double?) = view(listOf(entry("claude")), usage(listOf(row("default", p)))).claude().accounts[0].fiveHour
        assertEquals(UsageTone.Normal, bar(74.0)?.tone)
        assertEquals(UsageTone.Normal, bar(74.4)?.tone)
        assertEquals(UsageBarUi(75, UsageTone.Warn), bar(74.9)) // 74.9 displays as 75
        assertEquals(UsageTone.Warn, bar(75.0)?.tone)
        assertEquals(UsageTone.Warn, bar(89.0)?.tone)
        assertEquals(UsageTone.Warn, bar(89.4)?.tone)
        assertEquals(UsageBarUi(90, UsageTone.Critical), bar(89.9))
        assertEquals(UsageTone.Critical, bar(90.0)?.tone)
        assertEquals(100, bar(150.0)?.percent)
        assertEquals(0, bar(-5.0)?.percent)
        assertNull(bar(Double.NaN))
        assertNull(bar(Double.POSITIVE_INFINITY))
        assertNull(bar(null))
    }

    @Test fun staleBoundaryAndFlags() {
        fun acc(age: Long, at: Double? = (now - age).toDouble(), rate: Boolean = false, expired: Boolean = false) =
            view(listOf(entry("claude")), usage(listOf(row("default", 1.0, at = at, rate = rate, expired = expired)))).claude().accounts[0]
        assertFalse(acc(600_000).stale)
        assertTrue(acc(600_001).stale)
        assertEquals(now - 600_001, acc(600_001).usageAtMs)
        assertNull(acc(0, at = 0.0).usageAtMs)
        assertFalse(acc(0, at = 0.0).stale)
        assertTrue(acc(0, rate = true).rateLimited)
        assertTrue(acc(0, expired = true).tokenExpired)
        assertFalse(acc(0).rateLimited)
    }

    @Test fun usageNullLeavesEverythingUnreported() {
        val a = view(listOf(entry("claude"))).claude().accounts[0]
        assertEquals(listOf(null, null, null, false, false), listOf(a.fiveHour, a.weekly, a.tone, a.matched, a.stale))
        assertFalse(a.reported)
    }

    @Test fun groupingOrderLabels() {
        val v = view(listOf(
            entry("zzz", label = "Zed"), entry("acp-b", "acp", profile = "acp-b", label = "Beta Agent"), entry("opencode"),
            entry("codex"), entry("acp-a", "acp", profile = "acp-a", label = "Alpha Agent"), entry("claude"),
        ))
        assertEquals(listOf("claude", "codex", "opencode", "acp:acp-b", "acp:acp-a", "zzz"), v.map { it.id })
        val by = v.associateBy { it.id }
        assertEquals("Claude Code", by.getValue("claude").label)
        assertEquals("OpenCode", by.getValue("opencode").label)
        assertEquals(listOf("Beta Agent", 1, false), by.getValue("acp:acp-b").let { listOf(it.label, it.accountCount, it.showAccountCards) })
        assertEquals("Zed", by.getValue("zzz").label)
        assertEquals("acp", by.getValue("acp:acp-b").provider)
    }

    @Test fun showAccountCardsForANonReportingHarness() {
        val stale = usage(codex = emptyList(), claude = emptyList())
        assertFalse(view(listOf(entry("gemini")), stale).first().showAccountCards)
        assertTrue(view(listOf(entry("gemini"), profile("g2", "gemini"))).first().showAccountCards)
    }

    /** D3: a one-account usage-reporting harness shows its card and reserves the slot while usage is unread. */
    @Test fun d3OneAccountReportingHarnessShowsCardAndLoads() {
        val loading = view(listOf(entry("claude"))).claude()
        assertTrue(loading.showAccountCards)
        assertTrue(loading.usageLoading)
        val loaded = view(listOf(entry("claude")), usage(listOf(row("default", 10.0, 20.0)))).claude()
        assertTrue(loaded.showAccountCards)
        assertFalse(loaded.usageLoading)
        // loaded with no reading: still a card ("—"), not loading
        val unread = view(listOf(entry("codex")), usage(codex = listOf(row("default", noWindows = true)))).first()
        assertTrue(unread.showAccountCards)
        assertFalse(unread.usageLoading)
        // a failed fetch is unreported, never a spinner forever (plan D8)
        val failed = view(listOf(entry("claude")), failed = true).claude()
        assertTrue(failed.showAccountCards)
        assertFalse(failed.usageLoading)
        // a non-reporting harness never "loads"
        assertFalse(view(listOf(entry("opencode"))).first().usageLoading)
    }

    @Test fun resolveSelectedKey() {
        val h = view(listOf(entry("claude", status = "unavailable"), profile("work"), profile("off", status = "unavailable"))).claude()
        assertEquals("work", resolveSelectedAccountKey(h, "work"))
        assertEquals("work", resolveSelectedAccountKey(h, "off")) // unselectable -> default
        assertEquals("work", resolveSelectedAccountKey(h, "nope"))
        assertEquals("work", resolveSelectedAccountKey(h, null))
        val none = view(listOf(entry("claude", status = "unavailable"))).claude()
        assertNull(resolveSelectedAccountKey(none, "claude"))
    }

    @Test fun tagPrecedence() {
        fun acc(five: Double? = null, expired: Boolean = false, status: String = "ready") =
            view(listOf(entry("claude", status = status)), usage(listOf(row("default", five, expired = expired)))).claude().accounts[0]
        assertEquals(TagKind.Unavailable, LauncherAccounts.accountTag(acc(status = "unavailable"), true)?.kind)
        assertEquals("Almost out", LauncherAccounts.accountTag(acc(95.0), true)?.text)
        assertEquals("Near limit", LauncherAccounts.accountTag(acc(80.0), true)?.text)
        assertEquals("Sign-in expired", LauncherAccounts.accountTag(acc(10.0, expired = true), true)?.text)
        assertEquals("Selected", LauncherAccounts.accountTag(acc(10.0), true)?.text)
        assertNull(LauncherAccounts.accountTag(acc(10.0), false))
        assertEquals("Near limit", acc(80.0).tag)
        assertNull(acc(10.0).tag)
    }

    @Test fun identityHiddenWhenItRepeatsTheLabel() {
        val h = view(listOf(entry("claude"), profile("work"))).claude()
        assertFalse(LauncherAccounts.showIdentity(h.accounts[0].copy(label = "Default")))
        assertTrue(LauncherAccounts.showIdentity(h.accounts[1]))
    }

    @Test fun readoutTextAndCaption() {
        val r = LauncherAccounts.readoutText(WindowKind.FiveHour, UsageBarUi(12, UsageTone.Normal), false, now, null)
        assertEquals(listOf("5h", "12%", "5-hour window 12 percent used"), listOf(r.word, r.value, r.spoken))
        assertEquals("Weekly window 80 percent used, near limit", LauncherAccounts.readoutText(WindowKind.Weekly, UsageBarUi(80, UsageTone.Warn), false, now, null).spoken)
        assertEquals(", almost out", LauncherAccounts.readoutText(WindowKind.Weekly, UsageBarUi(95, UsageTone.Critical), false, now, null).spoken.substringAfter("used"))
        val un = LauncherAccounts.readoutText(WindowKind.Weekly, null, true, now, now - 2 * 3_600_000L)
        assertEquals(listOf("Weekly", "—", "Weekly window not reported, reading from 2 hours ago"), listOf(un.word, un.value, un.spoken))
        assertEquals("1 minute ago", LauncherAccounts.agoText(now, now - 60_000))
        assertEquals("5 minutes ago", LauncherAccounts.agoText(now, now - 300_000))
        assertEquals("1 hour ago", LauncherAccounts.agoText(now, now - 3_600_000))
        assertEquals("3 days ago", LauncherAccounts.agoText(now, now - 72 * 3_600_000L))
        assertEquals("Reading usage…", LauncherAccounts.usageCaption(LauncherAccounts.UsageStatus.Loading))
        assertEquals("Usage not available", LauncherAccounts.usageCaption(LauncherAccounts.UsageStatus.Error))
        assertEquals("Used · 5h / Weekly", LauncherAccounts.usageCaption(LauncherAccounts.UsageStatus.Ready))
    }

    @Test fun cardReadoutSentence() {
        val a = view(listOf(entry("claude")), usage(listOf(row("default", 12.0, 80.0, at = (now - 7_200_000).toDouble())))).claude().accounts[0]
        assertEquals(
            "5-hour window 12 percent used, reading from 2 hours ago. Weekly window 80 percent used, near limit, reading from 2 hours ago",
            a.readout,
        )
    }

    @Test fun frozenEntryPoint() {
        assertEquals(listOf("claude"), buildLauncherHarnesses(listOf(entry("claude")), null, now).map { it.id })
    }
}
