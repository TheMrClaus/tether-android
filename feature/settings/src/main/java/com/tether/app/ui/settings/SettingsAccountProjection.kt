package com.tether.app.ui.settings

import com.tether.app.client.ClaudeAccount
import com.tether.app.client.LabelText
import com.tether.app.client.ProviderCliEntry
import com.tether.app.client.Profile
import com.tether.app.client.ProvidersList
import com.tether.app.protocol.i18n.tr

/** The unchanged usage API projected into the provider-qualified Settings identity. */
internal data class SettingsUsageAccount(
    val provider: String,
    val id: String,
    val label: String,
)

internal data class SettingsAccountProjection(
    val credentialAccounts: List<ClaudeAccount>,
    val accountBackedProfiles: List<Profile>,
    val customProfiles: List<Profile>,
    val hostDefaultAccountId: String,
    val usageAccounts: List<SettingsUsageAccount>,
    val usageIdByAccountId: Map<String, String>,
    val entities: List<RuntimeDeskNavItem>,
    val visibleClaudeUsageIds: Set<String>,
) {
    fun canonicalEntity(entity: String?): String? {
        val parts = accountEntityParts(entity) ?: return entity
        // A program's account under the name its reading has: `profile:<id>`, or "default" for the host's own.
        val cli = accountEntityCli(parts.provider)
        if (cli != null && entities.none { it.id == entity }) {
            val reading = if (parts.accountId == "$cli-host-default") "default" else "profile:${parts.accountId}"
            val id = RuntimeDeskEntities.account(parts.provider, reading)
            if (entities.any { it.id == id }) return id
        }
        // "default" names the program: its first account when the readings name another.
        if (parts.provider != "claude" && parts.accountId == "default" &&
            entities.none { it.id == RuntimeDeskEntities.account(parts.provider, "default") }
        ) {
            entities.firstOrNull { accountEntityParts(it.id)?.provider == parts.provider }?.let { return it.id }
        }
        val accountId = if (parts.provider == "claude") {
            when {
                parts.accountId == "default" -> hostDefaultAccountId
                usageIdByAccountId.containsKey(parts.accountId) -> parts.accountId
                else -> usageIdByAccountId.entries.firstOrNull { it.value == parts.accountId }?.key ?: parts.accountId
            }
        } else {
            parts.accountId
        }
        return RuntimeDeskEntities.account(parts.provider, accountId)
    }

    fun credential(accountId: String): ClaudeAccount? = credentialAccounts.firstOrNull { it.id == accountId }

    fun accountProfile(accountId: String): Profile? = accountBackedProfiles.firstOrNull { it.id == accountId }

    fun usageEntity(accountEntity: String?): String? {
        val canonical = canonicalEntity(accountEntity)
        val parts = accountEntityParts(canonical) ?: return null
        val usageId = if (parts.provider == "claude") usageIdByAccountId[parts.accountId] ?: parts.accountId else parts.accountId
        return RuntimeDeskEntities.usage(parts.provider, usageId)
    }
}

internal data class AccountEntityParts(val provider: String, val accountId: String)

/** The `/api/providers` account an entity names: usage calls a profile's reading `profile:<id>` and the host's "default". */
internal fun programAccountId(program: String, accountId: String): String =
    if (accountId == "default") "$program-host-default" else accountId.removePrefix("profile:")

/** web settings-profile-projection.ts `accountEntityProvider`: DeepSeek's program is `dsh`. */
internal fun accountEntityProvider(program: String): String = if (program == "dsh") "deepseek" else program

/** The program whose `/api/providers` accounts an entity's provider shows; null for Claude (its routes are its own). */
internal fun accountEntityCli(provider: String): String? = when (provider) {
    "deepseek" -> "dsh"
    "codex", "antigravity", "opencode", "pi", "gemini" -> provider
    else -> null
}

/** Only these programs ever have a usage reading. */
internal fun accountEntityReadsUsage(provider: String): Boolean =
    provider == "claude" || provider == "codex" || provider == "antigravity" || provider == "deepseek"

internal fun accountEntityParts(entity: String?): AccountEntityParts? {
    if (entity == null) return null
    val qualified = Regex("^(?:account|usage):(claude|codex|deepseek|antigravity|opencode|pi|gemini):(.+)$").matchEntire(entity)
    if (qualified != null) return AccountEntityParts(qualified.groupValues[1], qualified.groupValues[2])
    val credential = Regex("^credential:(.+)$").matchEntire(entity)
    return credential?.let { AccountEntityParts("claude", it.groupValues[1]) }
}

/**
 * Mirrors the final web Settings projection without changing either backend contract. Credential
 * rows, provider-registry rows and usage readings remain separate sources; only their navigation
 * identity is combined here.
 */
internal object SettingsAccountProjector {
    const val SyntheticHostDefault = "claude-default"

    fun isProviderAccount(account: ClaudeAccount): Boolean = account.managed || account.imported || account.hasConfigDir

    fun isAccountBacked(profile: Profile): Boolean =
        profile.extends == "claude" && profile.envValue("CLAUDE_CONFIG_DIR")?.isEmpty == false

    fun project(
        credentials: List<ClaudeAccount>,
        usageItems: List<RuntimeDeskNavItem>,
        providers: ProvidersList?,
        programs: List<ProviderCliEntry> = emptyList(),
    ): SettingsAccountProjection {
        val credentialAccounts = credentials.filter(::isProviderAccount).distinctBy { it.id }
        val credentialIds = credentialAccounts.mapTo(linkedSetOf()) { it.id }
        val profiles = providers?.profiles.orEmpty()
        val accountBackedProfiles = profiles.filter(::isAccountBacked)
        val customProfiles = profiles.filterNot(::isAccountBacked)

        val ordinaryProfileIds = linkedSetOf<String>()
        credentials.filterNot(::isProviderAccount).forEach { ordinaryProfileIds += it.id }
        profiles.filter { profile ->
            profile.extends == "claude" && profile.id !in credentialIds && !isAccountBacked(profile)
        }.forEach { ordinaryProfileIds += it.id }

        val persistedHostDefault = credentialAccounts.firstOrNull {
            it.id != SyntheticHostDefault && it.imported && it.syncEligible && !it.managed
        }
        val hostDefault = persistedHostDefault
            ?: credentialAccounts.firstOrNull { it.id == SyntheticHostDefault }
        val hostDefaultId = hostDefault?.id ?: SyntheticHostDefault

        val parsedUsage = usageItems.mapNotNull { item ->
            val parts = accountEntityParts(item.id) ?: return@mapNotNull null
            SettingsUsageAccount(parts.provider, parts.accountId, item.label)
        }
        val rawClaude = parsedUsage.filter { it.provider == "claude" }
        val hasDefaultUsage = rawClaude.any { it.id == "default" }
        val usageAccounts = buildList {
            val seen = linkedSetOf<Pair<String, String>>()
            parsedUsage.forEach { usage ->
                if (usage.provider == "claude") {
                    if (usage.id != "default" && usage.id in ordinaryProfileIds) return@forEach
                    if (hasDefaultUsage && persistedHostDefault != null && usage.id == persistedHostDefault.id) return@forEach
                }
                if (seen.add(usage.provider to usage.id)) {
                    add(
                        if (usage.provider == "claude" && usage.id == "default") {
                            usage.copy(label = tr("Claude Code (default)"))
                        } else {
                            usage
                        },
                    )
                }
            }
        }

        val usageByAccount = linkedMapOf<String, String>()
        usageAccounts.filter { it.provider == "claude" }.forEach { usage ->
            usageByAccount.putIfAbsent(if (usage.id == "default") hostDefaultId else usage.id, usage.id)
        }

        val records = linkedMapOf<String, RuntimeDeskNavItem>()
        credentialAccounts.forEach { account ->
            val id = RuntimeDeskEntities.account("claude", account.id)
            records[id] = RuntimeDeskNavItem(
                id = id,
                label = safeLabel(account.label, account.id),
                supporting = if (account.imported) tr("Imported from this host") else account.plan?.label ?: tr("Claude account"),
                group = tr("Provider accounts"),
            )
        }
        accountBackedProfiles.forEach { profile ->
            val id = RuntimeDeskEntities.account("claude", profile.id)
            records.putIfAbsent(
                id,
                RuntimeDeskNavItem(id, safeLabel(profile.label, profile.id), tr("Credentials unavailable"), group = tr("Provider accounts")),
            )
        }
        usageAccounts.forEachIndexed { index, usage ->
            val accountId = if (usage.provider == "claude" && usage.id == "default") hostDefaultId else usage.id
            val id = RuntimeDeskEntities.account(usage.provider, accountId)
            val label = when (usage.provider) {
                "claude" -> safeLabel(usage.label, if (usage.id == "default") tr("Claude Code (default)") else tr("Claude account"))
                "codex" -> safeLabel(usage.label, "Codex")
                "antigravity" -> "Antigravity"
                else -> "DeepSeek ${usageAccounts.take(index + 1).count { it.provider == "deepseek" }}"
            }
            records.putIfAbsent(id, RuntimeDeskNavItem(id, label, tr("Usage only"), group = tr("Provider accounts")))
        }

        // Every installed program is listed, also one without a usage reading; its state is the sign-in's, not the reading's.
        programs.filter { it.id != "claude" && it.installed }.forEach { program ->
            val provider = accountEntityProvider(program.id)
            val signedIn = providerSignedIn(program)
            val state = when {
                signedIn == true -> tr("Connected")
                signedIn == false -> tr("Signed out")
                program.supportsOAuth -> tr("Sign-in and accounts")
                else -> tr("API key")
            }
            val listed = records.keys.filter { accountEntityParts(it)?.provider == provider }
            listed.forEach { id ->
                val accountId = accountEntityParts(id)?.accountId
                val wanted = accountId?.let { programAccountId(program.id, it) }
                val own = program.accounts.firstOrNull { it.id == wanted }?.loggedIn
                records[id] = records.getValue(id).copy(supporting = own?.let { if (it) tr("Connected") else tr("Signed out") } ?: state)
            }
            if (listed.isEmpty()) {
                val id = RuntimeDeskEntities.account(provider, "default")
                records[id] = RuntimeDeskNavItem(id, safeLabel(program.label, program.id), state, group = tr("Provider accounts"))
            }
        }

        val labelCounts = records.values.groupingBy { it.label }.eachCount()
        val qualified = records.values.map { item ->
            if (labelCounts[item.label] == 1) item else {
                val parts = accountEntityParts(item.id)
                val provider = when (parts?.provider) {
                    "claude" -> "Claude"
                    "codex" -> "Codex"
                    "antigravity" -> "Antigravity"
                    else -> programs.firstOrNull { accountEntityProvider(it.id) == parts?.provider }?.label ?: "DeepSeek"
                }
                item.copy(supporting = "$provider · ${parts?.accountId ?: item.id} · ${item.supporting ?: tr("Provider account")}")
            }
        }

        return SettingsAccountProjection(
            credentialAccounts = credentialAccounts,
            accountBackedProfiles = accountBackedProfiles,
            customProfiles = customProfiles,
            hostDefaultAccountId = hostDefaultId,
            usageAccounts = usageAccounts,
            usageIdByAccountId = usageByAccount,
            entities = qualified,
            visibleClaudeUsageIds = usageAccounts.filter { it.provider == "claude" }.mapTo(linkedSetOf()) { it.id },
        )
    }

    private fun safeLabel(label: String, fallback: String): String =
        LabelText.label(label).ifEmpty { LabelText.visibleValue(fallback) }
}
