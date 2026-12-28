package com.tether.app.client

import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn

/**
 * W10d-A P1: the New Session launcher's account model, pure (no Compose, no clock: `nowMs` is injected).
 * Ports tether `lib/launcher-accounts.ts` (group, join, tones, stale, showAccountCards) and
 * `components/launcher/launcher-parts-model.ts` (resolveSelectedAccountKey, accountTag, readoutText, usageCaption)
 * at tether origin/main. Inputs are [ProviderCatalogEntry] rows and the [AccountsUsage] answer.
 */

/** Tone thresholds (launcher-accounts.ts `limitTone` :63): >= 90 critical, >= 75 warn, else normal. */
enum class UsageTone { Normal, Warn, Critical }

/** One window's bar: [percent] is the ROUNDED, clamped 0-100 value the card displays; the tone reads that value. */
data class UsageBarUi(val percent: Int, val tone: UsageTone)

/**
 * One account card. [fiveHour] / [weekly] null = unreported (an empty track, value "—").
 * [tag] is the static tag text (limit words, "Sign-in expired", "Unavailable"; null when none) - the
 * "Selected" tag depends on selection, see [accountTag]. [readout] is the card's spoken sentence (spec §8).
 */
data class LauncherAccount(
    val key: String,
    val provider: String,
    val label: String,
    val tag: String?,
    val selectable: Boolean,
    val fiveHour: UsageBarUi?,
    val weekly: UsageBarUi?,
    val stale: Boolean,
    val reported: Boolean,
    val readout: String,
    // Additions (receipt): the web LauncherAccount fields the card and the tag need.
    val identity: String = "default",
    val isDefault: Boolean = true,
    val tone: UsageTone? = null,
    val tokenExpired: Boolean = false,
    val rateLimited: Boolean = false,
    /** Epoch ms of the usage row's reading, null when absent or 0. */
    val usageAtMs: Long? = null,
    /** A usage row matched this entry (web `matched`). */
    val matched: Boolean = false,
)

data class LauncherHarness(
    val provider: String,
    val label: String,
    val available: Boolean,
    val accounts: List<LauncherAccount>,
    val showAccountCards: Boolean,
    val usageLoading: Boolean,
    val defaultAccountKey: String?,
    // Additions (receipt): `acp` entries share provider "acp", so the harness needs its own id.
    val id: String = provider,
) {
    val accountCount: Int get() = accounts.size
}

object LauncherAccounts {
    /** launcher-accounts.ts USAGE_STALE_MS :60. */
    const val STALE_MS: Long = 600_000L

    /** launcher-accounts.ts HARNESS_ORDER :61. */
    private val HARNESS_ORDER = listOf("claude", "codex", "antigravity", "opencode", "gemini", "pi", "reasonix", "dsh")

    /** Harnesses whose accounts have a usage reading (GET /api/usage/accounts has claude and codex rows only). */
    private val USAGE_REPORTING = setOf("claude", "codex")

    /** Fallback names (the web reads them from its providers list; Android has none). */
    private val DEFAULT_LABELS = mapOf(
        "claude" to "Claude Code", "codex" to "Codex", "antigravity" to "Antigravity", "opencode" to "OpenCode",
        "gemini" to "Gemini", "pi" to "Pi", "reasonix" to "Reasonix", "dsh" to "DeepSeek",
    )

    internal fun tone(percent: Int): UsageTone =
        if (percent >= 90) UsageTone.Critical else if (percent >= 75) UsageTone.Warn else UsageTone.Normal

    /**
     * launcher-accounts.ts `readout` :69-76: a finite number rounds (half up) and clamps 0-100; the tone reads the
     * rounded value. Anything else (null, NaN, infinite, no window) is unreported = null.
     */
    internal fun bar(window: AccountWindow?): UsageBarUi? {
        val raw = window?.usedPercent ?: return null
        if (!raw.isFinite()) return null
        val pct = Math.floor(raw + 0.5).coerceIn(0.0, 100.0).toInt()
        return UsageBarUi(pct, tone(pct))
    }

    /** launcher-accounts.ts `matchRow` :78-88. Codex profile entries have no usage row; only the implicit login does. */
    private fun matchRow(entry: ProviderCatalogEntry, usage: AccountsUsage?): AccountUsage? {
        if (usage == null) return null
        val id = entry.profileId ?: "default"
        if (entry.provider == "claude") return usage.claude.firstOrNull { it.id == id }
        if (entry.provider == "codex" && entry.profileId == null) return usage.codex.firstOrNull { it.id == "default" }
        return null
    }

    private fun worse(a: UsageTone?, b: UsageTone?): UsageTone? = when {
        a == null -> b
        b == null -> a
        else -> if (b.ordinal > a.ordinal) b else a
    }

    /**
     * launcher-accounts.ts `buildAccount` :90-117. D7 (plan rev 2, recon2 Q1): Android entries carry no `available`
     * flag; `selectable = status != "unavailable"` is equivalent to the web's
     * `entry.available && entry.status !== "unavailable"` for every server-sent entry (tether lib/provider-catalog.mjs
     * entryFor :164-193 gives available:false the status "unavailable" and writes that status nowhere else).
     */
    private fun buildAccount(entry: ProviderCatalogEntry, usage: AccountsUsage?, nowMs: Long): LauncherAccount {
        val row = matchRow(entry, usage)
        val five = bar(row?.windows?.fiveHour)
        val week = bar(row?.windows?.weekly)
        val tone = worse(five?.tone, week?.tone)
        val at = row?.at
        val usageAt = if (at != null && at.isFinite() && at > 0) at.toLong() else null
        val stale = usageAt != null && nowMs - usageAt > STALE_MS
        val selectable = entry.status != "unavailable"
        val tokenExpired = row?.tokenExpired == true
        val isDefault = entry.profileId == null
        val label = if (isDefault) tr("Default") else (entry.label ?: entry.key)
        val staticTag = staticTagOf(selectable, tone, tokenExpired)
        return LauncherAccount(
            key = entry.key, provider = entry.provider, label = label, tag = staticTag?.text, selectable = selectable,
            fiveHour = five, weekly = week, stale = stale, reported = five != null || week != null,
            readout = spoken(five, week, stale, nowMs, usageAt),
            identity = entry.profileId ?: "default", isDefault = isDefault, tone = tone, tokenExpired = tokenExpired,
            rateLimited = row?.rateLimited == true, usageAtMs = usageAt, matched = row != null,
        )
    }

    private fun buildHarness(
        id: String, group: List<ProviderCatalogEntry>, usage: AccountsUsage?, usageFailed: Boolean, nowMs: Long,
        providerLabels: Map<String, String>,
    ): LauncherHarness {
        val provider = group.first().provider
        // Implicit row first, then profiles in catalog order (launcher-accounts.ts :123).
        val ordered = group.filter { it.profileId == null } + group.filter { it.profileId != null }
        val accounts = ordered.map { buildAccount(it, usage, nowMs) }
        val label = if (provider == "acp") group.first().label ?: group.first().key
        else providerLabels[provider] ?: DEFAULT_LABELS[provider] ?: group.first().label ?: provider
        val implicit = accounts.firstOrNull { it.isDefault && it.selectable }
        val default = (implicit ?: accounts.firstOrNull { it.selectable })?.key
        val reporting = provider in USAGE_REPORTING
        // D3 (declared deviation from web showAccountCards :150, which hides a one-account harness until a reading
        // exists): a usage-reporting harness shows its card at once and holds the slot while usage is unread.
        val loading = reporting && usage == null && !usageFailed
        return LauncherHarness(
            provider = provider, label = label, available = accounts.any { it.selectable }, accounts = accounts,
            showAccountCards = accounts.size > 1 || reporting || accounts.any { it.reported || (it.matched && it.stale) },
            usageLoading = loading, defaultAccountKey = default, id = id,
        )
    }

    /**
     * launcher-accounts.ts `buildLauncherAccounts` :153-171: entries grouped into harnesses (fixed order, then each ACP
     * agent as its own harness, then the rest in first-seen order). [usageFailed] (an addition) = the usage fetch
     * ended in an error, so a null [usage] is "unreported", not "loading" (plan D8: never a spinner forever).
     */
    fun build(
        catalog: List<ProviderCatalogEntry>, usage: AccountsUsage?, nowMs: Long,
        usageFailed: Boolean = false, providerLabels: Map<String, String> = emptyMap(),
    ): List<LauncherHarness> {
        val groups = LinkedHashMap<String, MutableList<ProviderCatalogEntry>>()
        for (e in catalog) {
            // Each ACP entry is its own harness, never an "account" of another (:155).
            val id = if (e.provider == "acp") "acp:${e.key}" else e.provider
            groups.getOrPut(id) { mutableListOf() }.add(e)
        }
        val ids = groups.keys.toList()
        val fixed = HARNESS_ORDER.filter { it in groups }
        val acp = ids.filter { it.startsWith("acp:") }
        val rest = ids.filter { it !in HARNESS_ORDER && !it.startsWith("acp:") }
        return (fixed + acp + rest).map { buildHarness(it, groups.getValue(it), usage, usageFailed, nowMs, providerLabels) }
    }

    enum class WindowKind { FiveHour, Weekly }

    class ReadoutText(val word: String, val value: String, val spoken: String)

    /** launcher-parts-model.ts `agoText` :66-73. */
    fun agoText(nowMs: Long, atMs: Long): String {
        val minutes = maxOf(0L, (nowMs - atMs) / 60_000L)
        if (minutes < 60) return trn(minutes.toInt(), "{n} minute ago", "{n} minutes ago")
        val hours = minutes / 60
        if (hours < 48) return trn(hours.toInt(), "{n} hour ago", "{n} hours ago")
        return trn((hours / 24).toInt(), "{n} day ago", "{n} days ago")
    }

    /**
     * launcher-parts-model.ts `readoutText` :82-88: the visible word + value and the spoken sentence for one window.
     * The window word always stays (never a bare dash).
     */
    fun readoutText(kind: WindowKind, bar: UsageBarUi?, stale: Boolean, nowMs: Long, usageAtMs: Long?): ReadoutText {
        val short = if (kind == WindowKind.FiveHour) "5h" else tr("Weekly")
        val long = if (kind == WindowKind.FiveHour) tr("5-hour window") else tr("Weekly window")
        // Whole sentences per case; a stale reading adds its age around the sentence.
        fun aged(sentence: String) =
            if (stale && usageAtMs != null) tr("{sentence}, reading from {ago}", "sentence" to sentence, "ago" to agoText(nowMs, usageAtMs)) else sentence
        if (bar == null) return ReadoutText(short, "—", aged(tr("{window} not reported", "window" to long)))
        val used = when (bar.tone) {
            UsageTone.Normal -> tr("{window} {percent} percent used", "window" to long, "percent" to bar.percent)
            UsageTone.Warn -> tr("{window} {percent} percent used, near limit", "window" to long, "percent" to bar.percent)
            UsageTone.Critical -> tr("{window} {percent} percent used, almost out", "window" to long, "percent" to bar.percent)
        }
        return ReadoutText(short, "${bar.percent}%", aged(used))
    }

    private fun spoken(five: UsageBarUi?, week: UsageBarUi?, stale: Boolean, nowMs: Long, usageAt: Long?): String =
        readoutText(WindowKind.FiveHour, five, stale, nowMs, usageAt).spoken + ". " +
            readoutText(WindowKind.Weekly, week, stale, nowMs, usageAt).spoken

    enum class TagKind { Selected, Almost, Near, Expired, Unavailable }

    data class AccountTag(val kind: TagKind, val text: String)

    private fun staticTagOf(selectable: Boolean, tone: UsageTone?, tokenExpired: Boolean): AccountTag? = when {
        !selectable -> AccountTag(TagKind.Unavailable, tr("Unavailable"))
        tone == UsageTone.Critical -> AccountTag(TagKind.Almost, tr("Almost out"))
        tone == UsageTone.Warn -> AccountTag(TagKind.Near, tr("Near limit"))
        tokenExpired -> AccountTag(TagKind.Expired, tr("Sign-in expired"))
        else -> null
    }

    /**
     * launcher-parts-model.ts `accountTag` :47-54: the card's single tag. Limit words win over "Selected"; "Selected"
     * shows only when nothing stronger applies.
     */
    fun accountTag(account: LauncherAccount, selected: Boolean): AccountTag? =
        staticTagOf(account.selectable, account.tone, account.tokenExpired)
            ?: if (selected) AccountTag(TagKind.Selected, tr("Selected")) else null

    /** launcher-parts-model.ts `showIdentity` :57-59: the identity line is dropped when it only repeats the label. */
    fun showIdentity(account: LauncherAccount): Boolean =
        !account.identity.trim().equals(account.label.trim(), ignoreCase = true)

    enum class UsageStatus { Loading, Ready, Error }

    /** launcher-parts-model.ts `usageCaption` :93-95 (spec §4 block caption). */
    fun usageCaption(status: UsageStatus): String = when (status) {
        UsageStatus.Loading -> tr("Reading usage…")
        UsageStatus.Error -> tr("Usage not available")
        UsageStatus.Ready -> tr("Used · 5h / Weekly")
    }
}

/** The frozen entry point (plan FROZEN CONTRACTS): see [LauncherAccounts.build]. */
fun buildLauncherHarnesses(catalog: List<ProviderCatalogEntry>, usage: AccountsUsage?, nowMs: Long): List<LauncherHarness> =
    LauncherAccounts.build(catalog, usage, nowMs)

/**
 * launcher-parts-model.ts `resolveSelectedAccountKey` :33-37: keep [current] when it is a selectable account of this
 * harness, else the harness default (null when nothing is selectable).
 */
fun resolveSelectedAccountKey(harness: LauncherHarness, current: String?): String? {
    val hit = harness.accounts.firstOrNull { it.key == current }
    return if (hit != null && hit.selectable) hit.key else harness.defaultAccountKey
}
