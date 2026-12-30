package com.tether.app.client

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient

// ─────────────────────────────────────────────────────────────────────────────
// Settings → Providers (`/api/providers/*`, owner grade):
//   GET    /api/providers/overview
//   POST   /api/providers/check
//   POST   /api/providers/update-all
//   POST   /api/providers/refresh-models
//   POST   /api/providers/:provider/install
//   GET    /api/providers/:provider/install
//   POST   /api/providers/:provider/remove
//   POST   /api/providers/:provider/accounts
//   PATCH  /api/providers/:provider/accounts/:id
//   DELETE /api/providers/:provider/accounts/:id
//   GET    /api/providers/:provider/accounts/:id/status
//   POST   /api/providers/:provider/accounts/:id/login
//   GET    /api/providers/:provider/accounts/:id/login
//   POST   /api/providers/:provider/accounts/:id/login/code
//   DELETE /api/providers/:provider/accounts/:id/login
//   POST   /api/providers/:provider/accounts/:id/logout
// ─────────────────────────────────────────────────────────────────────────────

data class ProviderCliDetected(
    val found: Boolean,
    val version: String?,
    val source: String,
    val binPath: String?,
    val configDir: String?,
    val configPresent: Boolean,
)

data class ProviderCliInstallJob(
    val provider: String,
    val action: String,
    val phase: String,
    val startedAt: Long?,
    val finishedAt: Long?,
    val exitCode: Int?,
    val reason: String?,
    val output: List<String>,
    /** A finished removal: a usable copy that detection found afterwards. Null says nothing about other copies. */
    val remaining: ProviderCliRemaining? = null,
    /** A failed removal whose command did run: the result is unknown. */
    val unverified: Boolean = false,
) {
    val running: Boolean get() = phase == "running"
}

data class ProviderCliRemaining(val path: String?, val source: String)

/**
 * What Remove would do for one row (web `ProviderRemoveInfo`). [kind], [location], [version] and [identity] go
 * back to the server exactly as they came, so they are never cut.
 */
data class ProviderCliRemove(
    val kind: String,
    val location: String?,
    val files: List<String>,
    val blocker: String?,
    val command: String?,
    val version: String?,
    val identity: String?,
    val runningChats: Int,
) {
    /** Only these two kinds are removed by Tether; the others are words only. */
    val removable: Boolean get() = kind == NPM || kind == FILES

    companion object {
        const val NPM = "npm"
        const val FILES = "files"
        const val MANUAL = "manual"
        const val BUNDLED = "bundled"
    }
}

/** The answer to POST …/remove: 200 [ok], or 409 with a [code] (`remove_changed`, …). */
data class ProviderCliRemoveAck(val ok: Boolean, val code: String?, val message: String?, val job: ProviderCliInstallJob?) {
    companion object {
        const val CHANGED = "remove_changed"
    }
}

/**
 * One service OpenCode or Pi connects to. The overview's rows carry [link] and [key] (an older server: neither);
 * an account's status also says what is [connected] and [saved] (a sign-out can remove it).
 */
data class ProviderCliSubProvider(
    val id: String,
    val label: String,
    val apiKeyVar: String?,
    val link: Boolean = false,
    val key: Boolean = false,
    val connected: Boolean = false,
    val saved: Boolean = false,
    /** An environment variable that keeps the service working after a sign-out. */
    val envVar: String? = null,
    val linkCommand: String? = null,
    val keyCommand: String? = null,
)

data class ProviderCliAccount(
    val id: String,
    val provider: String,
    val label: String,
    val authKind: String,
    val enabled: Boolean,
    val managed: Boolean,
    val imported: Boolean,
    val configDir: String,
    val hasConfigDir: Boolean,
    val hasApiKey: Boolean,
    val apiKeyHint: String?,
    val apiKeyEnvVar: String?,
    val subProvider: String?,
    val loggedIn: Boolean?,
    val email: String?,
    val planLabel: String?,
)

data class ProviderCliEntry(
    val id: String,
    val label: String,
    val binaryName: String,
    val installHint: String,
    val supportsAutoInstall: Boolean,
    val enabled: Boolean,
    val detected: ProviderCliDetected,
    val latestVersion: String?,
    val updateStatus: String,
    val updatable: Boolean,
    val statusLabel: String,
    val lastUpdatedAt: Long?,
    val lastCheckedAt: Long?,
    val checkError: String?,
    val installJob: ProviderCliInstallJob,
    val supportsOAuth: Boolean,
    val oauthMode: String,
    val supportsApiKey: Boolean,
    val defaultApiKeyVar: String?,
    val apiKeyVars: List<String>,
    val subProviders: List<ProviderCliSubProvider>,
    val accounts: List<ProviderCliAccount>,
    val modelCount: Int,
    val modelsStatus: String?,
    /** Null: an older server, or nothing to remove. No Remove key then. */
    val remove: ProviderCliRemove? = null,
) {
    val installed: Boolean get() = detected.found && detected.source != "not found"
}

data class ProviderCliOverview(
    val providers: List<ProviderCliEntry>,
    val lastVersionCheckAt: Long?,
    val lastModelRefreshAt: Long?,
    val nextModelRefreshAt: Long?,
    val modelRefreshCadenceMs: Long,
)

data class ProviderCliAccountStatus(
    val ok: Boolean,
    val loggedIn: Boolean,
    val authMethod: String?,
    val email: String?,
    val detail: String?,
    val error: String?,
    /** OpenCode and Pi: each service and whether this account has it. Null: the server does not say. */
    val services: List<ProviderCliSubProvider>? = null,
    /** The check itself failed: [loggedIn] then means nothing. */
    val unverified: Boolean = false,
)

data class ProviderCliLoginState(
    val ok: Boolean,
    val status: String,
    val url: String?,
    val userCode: String?,
    val detail: String?,
    val error: String?,
    /** The terminal command [error] ended with, taken off the sentence. */
    val command: String? = null,
)

data class ProviderCliActionAck(
    val ok: Boolean,
    val message: String?,
    val accountId: String? = null,
    /** The terminal command [message] ended with (the server's `command`), taken off the sentence; shown on its own line with Copy. */
    val command: String? = null,
)

interface ProviderCliSource {
    suspend fun overview(origin: String, forceRefresh: Boolean = false): SecurityResult<ProviderCliOverview>
    suspend fun check(origin: String, provider: String? = null): SecurityResult<ProviderCliOverview>
    suspend fun installOrUpdate(origin: String, provider: String, action: String): SecurityResult<ProviderCliActionAck>
    suspend fun updateAll(origin: String): SecurityResult<ProviderCliOverview>
    /** Sent once, never replayed: after a doubt the caller reads [installJob] or [overview] instead. */
    suspend fun remove(origin: String, provider: String, info: ProviderCliRemove): SecurityResult<ProviderCliRemoveAck>
    /** The provider's job; also read for a row that left the overview with its removal. */
    suspend fun installJob(origin: String, provider: String): SecurityResult<ProviderCliInstallJob>
    suspend fun refreshModels(origin: String, provider: String? = null): SecurityResult<ProviderCliOverview>
    suspend fun addAccount(
        origin: String,
        provider: String,
        label: String,
        authKind: String,
        apiKey: String? = null,
        apiKeyEnvVar: String? = null,
        subProvider: String? = null,
    ): SecurityResult<ProviderCliActionAck>
    suspend fun updateAccountApiKey(origin: String, provider: String, accountId: String, apiKey: String): SecurityResult<ProviderCliActionAck>
    suspend fun removeAccount(origin: String, provider: String, accountId: String): SecurityResult<ProviderCliActionAck>
    suspend fun accountStatus(origin: String, provider: String, accountId: String): SecurityResult<ProviderCliAccountStatus>
    suspend fun startLogin(origin: String, provider: String, accountId: String, subProvider: String? = null): SecurityResult<ProviderCliLoginState>
    suspend fun pollLogin(origin: String, provider: String, accountId: String): SecurityResult<ProviderCliLoginState>
    suspend fun submitLoginCode(origin: String, provider: String, accountId: String, code: String): SecurityResult<ProviderCliActionAck>
    suspend fun cancelLogin(origin: String, provider: String, accountId: String): SecurityResult<ProviderCliActionAck>
    /** [subProvider]: which Pi or OpenCode sign-in to remove (web `signOutTarget`); the server refuses those two without it. */
    suspend fun logoutAccount(origin: String, provider: String, accountId: String, subProvider: String? = null): SecurityResult<ProviderCliActionAck>

    object Unavailable : ProviderCliSource {
        override suspend fun overview(origin: String, forceRefresh: Boolean): SecurityResult<ProviderCliOverview> = SecurityResult.SignedOut()
        override suspend fun check(origin: String, provider: String?): SecurityResult<ProviderCliOverview> = SecurityResult.SignedOut()
        override suspend fun installOrUpdate(origin: String, provider: String, action: String): SecurityResult<ProviderCliActionAck> = SecurityResult.SignedOut()
        override suspend fun updateAll(origin: String): SecurityResult<ProviderCliOverview> = SecurityResult.SignedOut()
        override suspend fun refreshModels(origin: String, provider: String?): SecurityResult<ProviderCliOverview> = SecurityResult.SignedOut()
        override suspend fun remove(origin: String, provider: String, info: ProviderCliRemove): SecurityResult<ProviderCliRemoveAck> = SecurityResult.SignedOut()
        override suspend fun installJob(origin: String, provider: String): SecurityResult<ProviderCliInstallJob> = SecurityResult.SignedOut()
        override suspend fun addAccount(origin: String, provider: String, label: String, authKind: String, apiKey: String?, apiKeyEnvVar: String?, subProvider: String?): SecurityResult<ProviderCliActionAck> = SecurityResult.SignedOut()
        override suspend fun updateAccountApiKey(origin: String, provider: String, accountId: String, apiKey: String): SecurityResult<ProviderCliActionAck> = SecurityResult.SignedOut()
        override suspend fun removeAccount(origin: String, provider: String, accountId: String): SecurityResult<ProviderCliActionAck> = SecurityResult.SignedOut()
        override suspend fun accountStatus(origin: String, provider: String, accountId: String): SecurityResult<ProviderCliAccountStatus> = SecurityResult.SignedOut()
        override suspend fun startLogin(origin: String, provider: String, accountId: String, subProvider: String?): SecurityResult<ProviderCliLoginState> = SecurityResult.SignedOut()
        override suspend fun pollLogin(origin: String, provider: String, accountId: String): SecurityResult<ProviderCliLoginState> = SecurityResult.SignedOut()
        override suspend fun submitLoginCode(origin: String, provider: String, accountId: String, code: String): SecurityResult<ProviderCliActionAck> = SecurityResult.SignedOut()
        override suspend fun cancelLogin(origin: String, provider: String, accountId: String): SecurityResult<ProviderCliActionAck> = SecurityResult.SignedOut()
        override suspend fun logoutAccount(origin: String, provider: String, accountId: String, subProvider: String?): SecurityResult<ProviderCliActionAck> = SecurityResult.SignedOut()
    }

    companion object {
        const val MAX_BODY_BYTES: Long = 256L * 1024L
        const val CALL_TIMEOUT_MS: Long = 45_000L
        /** check / update-all / refresh-models answer only when the work is done; a model probe may take 120 s per entry. */
        const val SLOW_CALL_TIMEOUT_MS: Long = 600_000L
    }
}

class HttpProviderCli(
    http: OkHttpClient,
    private val authority: () -> FilesAuthority,
    maxBytes: Long = ProviderCliSource.MAX_BODY_BYTES,
    callTimeoutMs: Long = ProviderCliSource.CALL_TIMEOUT_MS,
) : ProviderCliSource {
    // The server sends no byte until it is done: OkHttp's 10 s read timeout must not apply, the call timeout bounds it.
    private val patient = http.newBuilder().readTimeout(0, java.util.concurrent.TimeUnit.MILLISECONDS).build()
    private val route = FixedRouteHttp(patient, maxBytes, callTimeoutMs)
    private val slowRoute = FixedRouteHttp(patient, maxBytes, maxOf(callTimeoutMs, ProviderCliSource.SLOW_CALL_TIMEOUT_MS))
    private val safeSegment = Regex("^[a-zA-Z0-9._-]+$")

    private fun valid(segment: String): Boolean = safeSegment.matches(segment)

    override suspend fun overview(origin: String, forceRefresh: Boolean): SecurityResult<ProviderCliOverview> =
        call(
            origin = origin,
            method = FixedRouteHttp.Method.GET,
            path = "/api/providers/overview",
            body = null,
            query = if (forceRefresh) "refresh" to "1" else null,
            parse = ProviderCliJson::overview,
        )

    override suspend fun check(origin: String, provider: String?): SecurityResult<ProviderCliOverview> {
        val body = buildJsonObject { if (provider != null) put("provider", provider) }
        return call(origin, FixedRouteHttp.Method.POST, "/api/providers/check", body, null, ProviderCliJson::overview, via = slowRoute)
    }

    override suspend fun installOrUpdate(origin: String, provider: String, action: String): SecurityResult<ProviderCliActionAck> {
        if (!valid(provider)) return SecurityResult.NotSent(origin)
        val body = buildJsonObject { put("action", action) }
        return call(origin, FixedRouteHttp.Method.POST, "/api/providers/$provider/install", body, null, ProviderCliJson::ack, also = setOf(409))
    }

    override suspend fun remove(origin: String, provider: String, info: ProviderCliRemove): SecurityResult<ProviderCliRemoveAck> {
        if (!valid(provider)) return SecurityResult.NotSent(origin)
        val body = buildJsonObject {
            put("kind", info.kind)
            put("location", info.location)
            put("version", info.version)
            put("identity", info.identity)
        }
        return call(origin, FixedRouteHttp.Method.POST, "/api/providers/$provider/remove", body, null, { ProviderCliJson.removeAck(it, provider) }, also = setOf(409), once = true)
    }

    override suspend fun installJob(origin: String, provider: String): SecurityResult<ProviderCliInstallJob> {
        if (!valid(provider)) return SecurityResult.NotSent(origin)
        return call(origin, FixedRouteHttp.Method.GET, "/api/providers/$provider/install", null, null, { o -> if ("phase" in o) ProviderCliJson.job(o, provider) else null })
    }

    override suspend fun updateAll(origin: String): SecurityResult<ProviderCliOverview> =
        call(
            origin = origin,
            method = FixedRouteHttp.Method.POST,
            path = "/api/providers/update-all",
            body = buildJsonObject {},
            query = null,
            parse = { o -> (o["overview"] as? JsonObject)?.let(ProviderCliJson::overview) },
            via = slowRoute,
        )

    override suspend fun refreshModels(origin: String, provider: String?): SecurityResult<ProviderCliOverview> {
        val body = buildJsonObject { if (provider != null) put("provider", provider) }
        return call(origin, FixedRouteHttp.Method.POST, "/api/providers/refresh-models", body, null, ProviderCliJson::overview, via = slowRoute)
    }

    override suspend fun addAccount(
        origin: String,
        provider: String,
        label: String,
        authKind: String,
        apiKey: String?,
        apiKeyEnvVar: String?,
        subProvider: String?,
    ): SecurityResult<ProviderCliActionAck> {
        if (!valid(provider)) return SecurityResult.NotSent(origin)
        val body = buildJsonObject {
            put("label", label)
            put("authKind", authKind)
            if (!apiKey.isNullOrBlank()) put("apiKey", apiKey)
            if (!apiKeyEnvVar.isNullOrBlank()) put("apiKeyEnvVar", apiKeyEnvVar)
            if (!subProvider.isNullOrBlank()) put("subProvider", subProvider)
        }
        return call(origin, FixedRouteHttp.Method.POST, "/api/providers/$provider/accounts", body, null, ProviderCliJson::ack, also = setOf(400))
    }

    override suspend fun updateAccountApiKey(origin: String, provider: String, accountId: String, apiKey: String): SecurityResult<ProviderCliActionAck> {
        if (!valid(provider) || !valid(accountId)) return SecurityResult.NotSent(origin)
        val body = buildJsonObject { put("apiKey", apiKey) }
        return call(origin, FixedRouteHttp.Method.PATCH, "/api/providers/$provider/accounts/$accountId", body, null, ProviderCliJson::ack, also = setOf(400))
    }

    override suspend fun removeAccount(origin: String, provider: String, accountId: String): SecurityResult<ProviderCliActionAck> {
        if (!valid(provider) || !valid(accountId)) return SecurityResult.NotSent(origin)
        val body = buildJsonObject { put("deleteCredentials", true) }
        return call(origin, FixedRouteHttp.Method.DELETE, "/api/providers/$provider/accounts/$accountId", body, null, ProviderCliJson::ack, also = setOf(400, 409))
    }

    override suspend fun accountStatus(origin: String, provider: String, accountId: String): SecurityResult<ProviderCliAccountStatus> {
        if (!valid(provider) || !valid(accountId)) return SecurityResult.NotSent(origin)
        return call(origin, FixedRouteHttp.Method.GET, "/api/providers/$provider/accounts/$accountId/status", null, null, ProviderCliJson::accountStatus)
    }

    override suspend fun startLogin(origin: String, provider: String, accountId: String, subProvider: String?): SecurityResult<ProviderCliLoginState> {
        if (!valid(provider) || !valid(accountId)) return SecurityResult.NotSent(origin)
        val body = buildJsonObject { if (!subProvider.isNullOrBlank()) put("subProvider", subProvider) }
        return call(origin, FixedRouteHttp.Method.POST, "/api/providers/$provider/accounts/$accountId/login", body, null, ProviderCliJson::loginState, also = setOf(400))
    }

    override suspend fun pollLogin(origin: String, provider: String, accountId: String): SecurityResult<ProviderCliLoginState> {
        if (!valid(provider) || !valid(accountId)) return SecurityResult.NotSent(origin)
        return call(origin, FixedRouteHttp.Method.GET, "/api/providers/$provider/accounts/$accountId/login", null, null, ProviderCliJson::loginState)
    }

    override suspend fun submitLoginCode(origin: String, provider: String, accountId: String, code: String): SecurityResult<ProviderCliActionAck> {
        if (!valid(provider) || !valid(accountId)) return SecurityResult.NotSent(origin)
        val body = buildJsonObject { put("code", code) }
        return call(origin, FixedRouteHttp.Method.POST, "/api/providers/$provider/accounts/$accountId/login/code", body, null, ProviderCliJson::ack, also = setOf(409))
    }

    override suspend fun cancelLogin(origin: String, provider: String, accountId: String): SecurityResult<ProviderCliActionAck> {
        if (!valid(provider) || !valid(accountId)) return SecurityResult.NotSent(origin)
        return call(origin, FixedRouteHttp.Method.DELETE, "/api/providers/$provider/accounts/$accountId/login", null, null, ProviderCliJson::ack)
    }

    override suspend fun logoutAccount(origin: String, provider: String, accountId: String, subProvider: String?): SecurityResult<ProviderCliActionAck> {
        if (!valid(provider) || !valid(accountId)) return SecurityResult.NotSent(origin)
        val body = buildJsonObject { if (!subProvider.isNullOrBlank()) put("subProvider", subProvider) }
        // A refusal is a 400 with the ack's own body (its sentence and `command`), as the web reads it.
        return call(origin, FixedRouteHttp.Method.POST, "/api/providers/$provider/accounts/$accountId/logout", body, null, ProviderCliJson::ack, also = setOf(400))
    }

    private suspend fun <T> call(
        origin: String,
        method: FixedRouteHttp.Method,
        path: String,
        body: JsonObject?,
        query: Pair<String, String>?,
        parse: (JsonObject) -> T?,
        also: Set<Int> = emptySet(),
        via: FixedRouteHttp = route,
        once: Boolean = false,
    ): SecurityResult<T> =
        when (val out = via.call(authority(), origin, method, path, body, query, once)) {
            FixedRouteHttp.Outcome.SignedOut -> SecurityResult.SignedOut()
            FixedRouteHttp.Outcome.LocalNetworkBlocked -> SecurityResult.LocalNetworkBlocked
            is FixedRouteHttp.Outcome.OtherOrigin -> SecurityResult.NotSent(out.origin)
            is FixedRouteHttp.Outcome.NotBuilt -> SecurityResult.NotSent(out.origin)
            is FixedRouteHttp.Outcome.Blocked -> SecurityResult.Blocked(out.code, out.origin)
            is FixedRouteHttp.Outcome.Unreachable -> SecurityResult.Unavailable(null, out.origin)
            is FixedRouteHttp.Outcome.Answered -> {
                val json = out.json
                val error = json?.let(DeviceSecurityJson::errorSentence)
                when {
                    out.code in 200..299 || out.code in also ->
                        json?.let(parse)?.let { SecurityResult.Ok(it, out.origin, null) } ?: SecurityResult.Unavailable(out.code, out.origin)
                    out.code == 401 && out.jsonType -> SecurityResult.SignedOut(out.origin)
                    out.code == 403 && error != null && error.startsWith(DeviceSecuritySource.OWNER_REFUSAL_OPENING) ->
                        SecurityResult.OwnerSignInNeeded(out.origin).also { it.message = error }
                    json != null -> SecurityResult.Refused(out.code, error.orEmpty(), out.origin)
                    else -> SecurityResult.Unavailable(out.code, out.origin)
                }
            }
        }
}

object ProviderCliJson {
    private const val MAX_CODE = 96
    private const val MAX_TEXT = 400
    private const val MAX_PATH = 1024
    private const val MAX_URL = 2048
    private const val MAX_COMMAND = 4096
    private const val MAX_COMMAND_TEXT = MAX_TEXT + MAX_COMMAND
    private val REMOVE_KINDS = setOf(ProviderCliRemove.NPM, ProviderCliRemove.FILES, ProviderCliRemove.MANUAL, ProviderCliRemove.BUNDLED)

    fun overview(o: JsonObject): ProviderCliOverview? {
        val list = (o["providers"] as? JsonArray)?.mapNotNull { (it as? JsonObject)?.let(::entry) } ?: return null
        return ProviderCliOverview(
            providers = list,
            lastVersionCheckAt = long(o["lastVersionCheckAt"]),
            lastModelRefreshAt = long(o["lastModelRefreshAt"]),
            nextModelRefreshAt = long(o["nextModelRefreshAt"]),
            modelRefreshCadenceMs = long(o["modelRefreshCadenceMs"]) ?: (6L * 60L * 60L * 1000L),
        )
    }

    private fun entry(o: JsonObject): ProviderCliEntry? {
        val id = str(o["id"], MAX_CODE) ?: return null
        val label = str(o["label"], MAX_CODE) ?: id
        val detObj = o["detected"] as? JsonObject
        val detected = ProviderCliDetected(
            found = bool(detObj?.get("found")) == true,
            version = str(detObj?.get("version"), MAX_CODE),
            source = str(detObj?.get("source"), MAX_CODE) ?: "not found",
            binPath = str(detObj?.get("binPath"), MAX_PATH),
            configDir = str(detObj?.get("configDir"), MAX_PATH),
            configPresent = bool(detObj?.get("configPresent")) == true,
        )
        val job = job(o["installJob"] as? JsonObject, id)
        val subProviders = (o["subProviders"] as? JsonArray)?.let(::services).orEmpty()
        val accounts = (o["accounts"] as? JsonArray)?.mapNotNull { (it as? JsonObject)?.let(::account) }.orEmpty()
        return ProviderCliEntry(
            id = id,
            label = label,
            binaryName = str(o["binaryName"], MAX_CODE) ?: id,
            installHint = str(o["installHint"], MAX_TEXT).orEmpty(),
            supportsAutoInstall = bool(o["supportsAutoInstall"]) != false,
            enabled = bool(o["enabled"]) == true,
            detected = detected,
            latestVersion = str(o["latestVersion"], MAX_CODE),
            updateStatus = str(o["updateStatus"], MAX_CODE) ?: "unknown",
            updatable = bool(o["updatable"]) == true,
            statusLabel = str(o["statusLabel"], MAX_CODE).orEmpty(),
            lastUpdatedAt = long(o["lastUpdatedAt"]),
            lastCheckedAt = long(o["lastCheckedAt"]),
            checkError = str(o["checkError"], MAX_TEXT),
            installJob = job,
            supportsOAuth = bool(o["supportsOAuth"]) == true,
            oauthMode = str(o["oauthMode"], MAX_CODE) ?: "none",
            supportsApiKey = bool(o["supportsApiKey"]) == true,
            defaultApiKeyVar = str(o["defaultApiKeyVar"], MAX_CODE),
            apiKeyVars = (o["apiKeyVars"] as? JsonArray)?.mapNotNull { str(it, MAX_CODE) }.orEmpty(),
            subProviders = subProviders,
            accounts = accounts,
            modelCount = long(o["modelCount"])?.toInt() ?: 0,
            modelsStatus = str(o["modelsStatus"], MAX_CODE),
            remove = (o["remove"] as? JsonObject)?.let(::remove),
        )
    }

    private fun services(list: JsonArray): List<ProviderCliSubProvider> = list.mapNotNull { el ->
        val sp = el as? JsonObject ?: return@mapNotNull null
        val id = str(sp["id"], MAX_CODE) ?: return@mapNotNull null
        ProviderCliSubProvider(
            id = id,
            label = str(sp["label"], MAX_CODE) ?: id,
            apiKeyVar = str(sp["apiKeyVar"], MAX_CODE),
            link = bool(sp["link"]) == true,
            key = bool(sp["key"]) == true,
            connected = bool(sp["connected"]) == true,
            saved = bool(sp["saved"]) == true,
            envVar = str(sp["envVar"], MAX_CODE),
            // A command is copied and run: one too long is left out, never cut.
            linkCommand = verbatim(sp["linkCommand"])?.takeIf { it.isNotBlank() && it.length <= MAX_COMMAND },
            keyCommand = verbatim(sp["keyCommand"])?.takeIf { it.isNotBlank() && it.length <= MAX_COMMAND },
        )
    }

    fun job(o: JsonObject?, provider: String): ProviderCliInstallJob = ProviderCliInstallJob(
        provider = str(o?.get("provider"), MAX_CODE) ?: provider,
        action = str(o?.get("action"), MAX_CODE) ?: "install",
        phase = str(o?.get("phase"), MAX_CODE) ?: "idle",
        startedAt = long(o?.get("startedAt")),
        finishedAt = long(o?.get("finishedAt")),
        exitCode = long(o?.get("exitCode"))?.toInt(),
        reason = str(o?.get("reason"), MAX_TEXT),
        output = (o?.get("output") as? JsonArray)?.mapNotNull { str(it, MAX_TEXT) }.orEmpty().takeLast(30),
        remaining = (o?.get("remaining") as? JsonObject)?.let { left ->
            ProviderCliRemaining(path = str(left["path"], MAX_PATH), source = str(left["source"], MAX_CODE).orEmpty())
        },
        unverified = bool(o?.get("unverified")) == true,
    )

    /** `absent`, and a kind this app does not know, are no [ProviderCliRemove] at all. */
    private fun remove(o: JsonObject): ProviderCliRemove? {
        val kind = str(o["kind"], MAX_CODE)
        if (kind !in REMOVE_KINDS) return null
        return ProviderCliRemove(
            kind = kind.orEmpty(),
            location = verbatim(o["location"]),
            files = (o["files"] as? JsonArray)?.mapNotNull { str(it, MAX_PATH) }.orEmpty(),
            blocker = str(o["blocker"], MAX_PATH),
            command = str(o["command"], MAX_COMMAND),
            version = verbatim(o["version"]),
            identity = verbatim(o["identity"]),
            runningChats = long(o["runningChats"])?.toInt() ?: 0,
        )
    }

    fun removeAck(o: JsonObject, provider: String): ProviderCliRemoveAck = ProviderCliRemoveAck(
        ok = bool(o["ok"]) == true,
        code = str(o["code"], MAX_CODE),
        message = str(o["message"], MAX_TEXT) ?: str(o["error"], MAX_TEXT),
        job = (o["status"] as? JsonObject)?.let { job(it, provider) },
    )

    private fun verbatim(element: JsonElement?): String? = (element as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun account(o: JsonObject): ProviderCliAccount? {
        val id = str(o["id"], MAX_CODE) ?: return null
        return ProviderCliAccount(
            id = id,
            provider = str(o["provider"], MAX_CODE).orEmpty(),
            label = str(o["label"], MAX_CODE) ?: id,
            authKind = str(o["authKind"], MAX_CODE) ?: "oauth",
            enabled = bool(o["enabled"]) != false,
            managed = bool(o["managed"]) == true,
            imported = bool(o["imported"]) == true,
            configDir = str(o["configDir"], MAX_PATH).orEmpty(),
            hasConfigDir = bool(o["hasConfigDir"]) == true,
            hasApiKey = bool(o["hasApiKey"]) == true,
            apiKeyHint = str(o["apiKeyHint"], MAX_CODE),
            apiKeyEnvVar = str(o["apiKeyEnvVar"], MAX_CODE),
            subProvider = str(o["subProvider"], MAX_CODE),
            loggedIn = bool(o["loggedIn"]),
            email = str(o["email"], MAX_TEXT),
            planLabel = str(o["planLabel"], MAX_CODE),
        )
    }

    fun ack(o: JsonObject): ProviderCliActionAck {
        val accountObj = o["account"] as? JsonObject
        // W125 PROV r4 (web renderAccountError): a sentence that ends with the server's `command` is split, so the command
        // is never lost to the sentence's cut; a command the sentence does not end with is not shown.
        val full = str(o["message"], MAX_COMMAND_TEXT) ?: str(o["error"], MAX_COMMAND_TEXT)
        val command = str(o["command"], MAX_COMMAND)?.takeIf { it.isNotBlank() && full != null && full.endsWith(it) }
        return ProviderCliActionAck(
            ok = bool(o["ok"]) == true,
            message = if (command != null && full != null) TextCut.cut(full.dropLast(command.length).trimEnd(), MAX_TEXT)
            else str(o["message"], MAX_TEXT) ?: str(o["error"], MAX_TEXT),
            accountId = str(accountObj?.get("id"), MAX_CODE),
            command = command,
        )
    }

    fun accountStatus(o: JsonObject): ProviderCliAccountStatus = ProviderCliAccountStatus(
        ok = bool(o["ok"]) != false,
        loggedIn = bool(o["loggedIn"]) == true,
        authMethod = str(o["authMethod"], MAX_CODE),
        email = str(o["email"], MAX_TEXT),
        detail = str(o["detail"], MAX_TEXT),
        error = str(o["error"], MAX_TEXT),
        services = (o["services"] as? JsonArray)?.let(::services),
        unverified = bool(o["unverified"]) == true,
    )

    fun loginState(o: JsonObject): ProviderCliLoginState {
        // As [ack]: the command an error ends with is shown on its own line, so the sentence's cut never loses it.
        val full = str(o["error"], MAX_COMMAND_TEXT)
        val command = str(o["command"], MAX_COMMAND)?.takeIf { it.isNotBlank() && full != null && full.endsWith(it) }
        return ProviderCliLoginState(
            ok = bool(o["ok"]) != false,
            status = str(o["status"], MAX_CODE) ?: "idle",
            url = str(o["url"], MAX_URL),
            userCode = str(o["userCode"], MAX_CODE),
            detail = str(o["detail"], MAX_TEXT),
            error = if (command != null && full != null) TextCut.cut(full.dropLast(command.length).trimEnd(), MAX_TEXT) else str(o["error"], MAX_TEXT),
            command = command,
        )
    }

    private fun str(element: JsonElement?, max: Int): String? {
        val p = element as? JsonPrimitive ?: return null
        if (!p.isString) return null
        return TextCut.cut(p.content, max).takeIf { it.isNotEmpty() }
    }

    private fun long(element: JsonElement?): Long? {
        val p = element as? JsonPrimitive ?: return null
        if (p.isString || p is JsonNull) return null
        return p.content.toLongOrNull()
    }

    private fun bool(element: JsonElement?): Boolean? {
        val p = element as? JsonPrimitive ?: return null
        if (p.isString || p is JsonNull) return null
        return when (p.content) {
            "true" -> true
            "false" -> false
            else -> null
        }
    }
}
