package com.tether.app.ui.draft.launcher

import com.tether.app.client.AccountUsage
import com.tether.app.client.AccountWindow
import com.tether.app.client.AccountWindows
import com.tether.app.client.AccountsUsage
import com.tether.app.client.LauncherAccounts
import com.tether.app.client.LauncherHarness
import com.tether.app.client.ProviderCatalogEntry

/** W10d-A P3: catalog + usage fixtures built through P1's real `LauncherAccounts.build`. */
object AccountCardsFixtures {
    const val NOW = 10_000_000L

    private fun entry(profile: String?, label: String? = null, status: String = "ready", provider: String = "claude") =
        ProviderCatalogEntry(key = profile ?: provider, provider = provider, status = status, models = emptyList(), label = label, profileId = profile)

    private fun win(p: Double?) = AccountWindow(p, 300.0, null)

    fun row(id: String, five: Double?, weekly: Double?, atMs: Long = NOW - 1000, expired: Boolean = false) = AccountUsage(
        id = id, label = id, isDefault = id == "default", managed = false,
        windows = AccountWindows(five?.let(::win), weekly?.let(::win), null, emptyList()),
        at = atMs.toDouble(), rateLimited = false, source = null, tokenExpired = expired, throttledByGuard = false,
        retryAfter = null, resetGrants = null, resetCredits = null,
    )

    fun usage(vararg rows: AccountUsage) = AccountsUsage(NOW.toDouble(), rows.toList(), emptyList(), null)

    private fun harness(catalog: List<ProviderCatalogEntry>, usage: AccountsUsage?, failed: Boolean = false): LauncherHarness =
        LauncherAccounts.build(catalog, usage, NOW, usageFailed = failed).first()

    /** Two accounts, both normal. */
    fun two() = harness(
        listOf(entry(null), entry("work", "Work")),
        usage(row("default", 12.0, 25.0), row("work", 40.0, 61.0)),
    )

    /** Three accounts: warn (80), critical (94) and a normal one; the last one wraps to a second row. */
    fun three() = harness(
        listOf(entry(null), entry("team4", "Team 4 bigstars"), entry("bigstars", "Big Stars")),
        usage(row("default", 12.0, 25.0), row("team4", 80.0, 10.0), row("bigstars", 5.0, 94.0)),
    )

    /** One claude account with its reading. */
    fun oneLoaded() = harness(listOf(entry(null)), usage(row("default", 12.0, 25.0)))

    /** The same account while usage is still being read (D3 placeholder). */
    fun oneLoading() = harness(listOf(entry(null)), null)

    /** The same account after a failed read, or with a row that has no windows: unreported. */
    fun oneUnreported() = harness(listOf(entry(null)), null, failed = true)

    /** Two accounts, the readings 2 hours old (stale > 600 s). */
    fun stale() = harness(
        listOf(entry(null), entry("work", "Work")),
        usage(row("default", 12.0, 25.0, atMs = NOW - 7_200_000), row("work", 40.0, 61.0, atMs = NOW - 7_200_000)),
    )

    /** Three accounts: one unavailable, one with an expired sign-in, one unreported. */
    fun unavailable() = harness(
        listOf(entry(null), entry("old", "Old", status = "unavailable"), entry("exp", "Expired")),
        usage(row("default", 12.0, 25.0), row("exp", 3.0, 4.0, expired = true)),
    )
}
