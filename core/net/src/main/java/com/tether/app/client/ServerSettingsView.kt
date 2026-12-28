package com.tether.app.client

import com.tether.app.protocol.ClientMessage
import com.tether.app.protocol.ServerMessage
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.tree.JsCodec
import com.tether.app.protocol.tree.JsNum
import com.tether.app.protocol.tree.JsNumberFormat
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

/**
 * ta-t7l: a value the server sends in PLAINTEXT that is a secret (`password`, `proxyToken`). It
 * prints as `SecretText(***)` whatever it holds, so no log line, assertion message or data-class
 * `toString` can carry it; [reveal] is the one way to read it, called only by the revealed row.
 * It is never put in saved state or the preference store. In memory it lives in the client's last
 * `server-settings` frame, which the client drops on a server switch, a sign-out and an
 * auth-required state (r2), and in the settings UI only while a row is revealed.
 */
class SecretText(private val value: String) {
    fun reveal(): String = value
    val isEmpty: Boolean get() = value.isEmpty()
    override fun toString(): String = "SecretText(***)"
    override fun equals(other: Any?): Boolean = other is SecretText && other.value == value
    override fun hashCode(): Int = value.hashCode()
}

/**
 * How a [ServerSetting] is read and written (settings-dialog.tsx's Server*Row helpers). ta-dh1:
 * [Runs] is an engine card's home, command or launch command: read like [Text], written by
 * [ServerSettingsPatch.engineValue] the way the engine card's own blur writes it (settings-dialog.tsx
 * 90fbb9f :2174, :2209, :2226: trimmed, a command never null). ta-coik.5: no confirmation, as on the
 * web (owner rule 2026-10-03).
 */
enum class SettingKind { Text, Secret, Number, Toggle, Choice, Paths, Runs }

/**
 * The ServerSettings keys (lib/protocol.ts 887c222 :1194) the Settings tabs show, by their wire
 * key. [maxBytes]: the server's size limit for a string key (protocol-validate.mjs 887c222
 * :1846-1866, UTF-8 bytes); a longer value is never sent, since the server would refuse it.
 */
enum class ServerSetting(val key: String, val kind: SettingKind, val maxBytes: Int = 0) {
    Host("host", SettingKind.Text),
    Port("port", SettingKind.Number),
    Password("password", SettingKind.Secret),
    ProxyToken("proxyToken", SettingKind.Secret),
    StateDir("stateDir", SettingKind.Text),
    WorkspaceRoot("workspaceRoot", SettingKind.Text),
    ClaudePersistent("claudePersistent", SettingKind.Toggle),
    ClaudeTaskTelemetry("claudeTaskTelemetry", SettingKind.Toggle),
    WarmMaxSessions("warmMaxSessions", SettingKind.Number),
    MaxConcurrentTurns("maxConcurrentTurns", SettingKind.Number),
    WarmIdleEvictionMs("warmIdleEvictionMs", SettingKind.Number),
    WarmBgHardCapMs("warmBgHardCapMs", SettingKind.Number),
    WarmSweepMs("warmSweepMs", SettingKind.Number),
    ShutdownDrainMs("shutdownDrainMs", SettingKind.Number),
    /** v199: minutes, 0 = no limit. An older server sends no key, and the row is not drawn. */
    SilentToolLimitMinutes("silentToolLimitMinutes", SettingKind.Number),
    MessageInterruptMode("messageInterruptMode", SettingKind.Choice),
    ClaudeModelFallback("claudeModelFallback", SettingKind.Choice),
    /** v165: "auto" (default; a message queued during a turn goes in on its own) or "hold" (it waits for Steer or the turn end). */
    QueueSteerMode("queueSteerMode", SettingKind.Choice),
    /** v142 (tether #244 part D): archive sessions idle longer than this many days, unattended; 0 = off (the default). */
    AutoArchiveIdleDays("autoArchiveIdleDays", SettingKind.Number),
    ArchiveOnMerge("archiveOnMerge", SettingKind.Toggle),
    DefaultPermissionMode("defaultPermissionMode", SettingKind.Choice),
    DefaultSandboxPolicy("defaultSandboxPolicy", SettingKind.Choice),
    DefaultUseWorktree("defaultUseWorktree", SettingKind.Toggle),
    AllowedRoots("allowedRoots", SettingKind.Paths),
    SpawnExtraWritableRoots("spawnExtraWritableRoots", SettingKind.Paths),
    PreferSpawnAgent("preferSpawnAgent", SettingKind.Choice),
    /** v163: whether an agent handing a session over may name another model or effort; the server echoes an explicit boolean (absent = on). */
    AgentHandoverChoice("agentHandoverChoice", SettingKind.Toggle),
    /** v167: whether a restart-cut turn gets one automated message once Tether is back (default on); the server sends it only from 167. */
    RestartResumeMessage("restartResumeMessage", SettingKind.Toggle),
    /** v168: whether agent sessions are offered the browser_* tools (default on); the server sends the key only from 168. */
    BrowserAgentTools("browserAgentTools", SettingKind.Toggle),
    /** v188 (W118 SUGGEST-1): whether Claude sessions may show a suggested next message (default on); the server sends the key only from 188. */
    PromptSuggestions("promptSuggestions", SettingKind.Toggle),
    /** v186 (W118 ACCT-ROT): whether Tether runs the Claude CLI's token refresh for each login (default on); the server sends the key only from 186 (web settings-dialog.tsx:3075). */
    ClaudeTokenRotation("claudeTokenRotation", SettingKind.Toggle),
    MetadataGenerationEnabled("metadataGenerationEnabled", SettingKind.Toggle),
    MetadataGenerationMode("metadataGenerationMode", SettingKind.Choice),
    MetadataGenerationProvider("metadataGenerationProvider", SettingKind.Text),
    MetadataGenerationProviders("metadataGenerationProviders", SettingKind.Text),

    // ta-dh1: the Engines tab (settings-dialog.tsx 887c222 :2107-2249).
    HeadlessModes("headlessModes", SettingKind.Text, maxBytes = 256),
    ClaudeHome("claudeHome", SettingKind.Runs, maxBytes = 4096),
    CodexHome("codexHome", SettingKind.Runs, maxBytes = 4096),
    OpencodeHome("opencodeHome", SettingKind.Runs, maxBytes = 4096),
    ReasonixHome("reasonixHome", SettingKind.Runs, maxBytes = 4096),
    PiHome("piHome", SettingKind.Runs, maxBytes = 4096),
    DshHome("dshHome", SettingKind.Runs, maxBytes = 4096),
    ClaudeCommand("claudeCommand", SettingKind.Runs, maxBytes = 256),
    CodexCommand("codexCommand", SettingKind.Runs, maxBytes = 256),
    OpencodeCommand("opencodeCommand", SettingKind.Runs, maxBytes = 256),
    ReasonixCommand("reasonixCommand", SettingKind.Runs, maxBytes = 256),
    PiCommand("piCommand", SettingKind.Runs, maxBytes = 256),
    DshCommand("dshCommand", SettingKind.Runs, maxBytes = 256),
    AntigravityCommand("antigravityCommand", SettingKind.Runs, maxBytes = 256),
    ClaudeLaunchCommand("claudeLaunchCommand", SettingKind.Runs, maxBytes = 256),
    /** v153 (#277 part 2): the launch command's log file; its last lines are appended to a Claude startup-failure error. "" / null clears (web settings-dialog.tsx:2872). */
    ClaudeWrapperLogPath("claudeWrapperLogPath", SettingKind.Runs, maxBytes = 4096),
    ShareHostConfig("shareHostConfig", SettingKind.Toggle),

    /** v145 (#258, web settings-dialog.tsx:336-382): where the server reads each visitor's address for sign-in limits; owner-grade server-side. */
    ClientIpSource("clientIpSource", SettingKind.Choice),
    /** The header the source "custom" reads; stored trimmed and lowercased by the server (never JSON null: the validator refuses a non-string). */
    ClientIpHeader("clientIpHeader", SettingKind.Text),
}

/**
 * ta-t7l: one `server-settings` frame as the settings tabs read it, by the web's own coercions
 * (settings-dialog.tsx 887c222 :114-357). Tolerant: a missing key, or one of another type, reads
 * as the web's fallback (`""`, null, false, `[]`), never an error. Every key the frame carries is
 * kept as it came ([raw]), so the sidebar's `pinnedWorkspaces` and the keys of later slices read on.
 *
 * [toString] prints the keys and the env locks only: the frame holds `password` and `proxyToken`
 * in plaintext, and those are read only through [secret].
 */
class ServerSettingsView private constructor(
    private val raw: JsonObject,
    /** The keys an environment variable forces (`envForced[key] === true`): shown locked, never written. */
    val envForced: Set<String>,
    /** `restartRequired`: the server booted with values that differ from what is now persisted. */
    val restartRequired: Boolean,
    /** `detected`: Record<string, EngineDetection>, raw; read only for the [EngineCard] ids. */
    private val detected: JsonObject = JsonObject(emptyMap()),
    /** v139 `secretsSet`: whether the server holds each console credential (the values themselves are never sent, v144). */
    private val secretsSet: Map<String, Boolean> = emptyMap(),
) {
    /** v144: whether the server holds a [SettingKind.Secret] (`secretsSet[key] === true`; absent reads as not set, as the web's row). */
    fun secretSet(setting: ServerSetting): Boolean = secretsSet[setting.key] == true

    fun forced(setting: ServerSetting): Boolean = setting.key in envForced

    /**
     * ta-dh1: `detected[engine.id]` (settings-dialog.tsx:2127), decoded tolerantly; null when the
     * server sent none for it (the card then says "scanning…"). Only the six [EngineCard] ids are
     * ever read, so a frame with any number of entries costs six lookups; each is decoded once.
     */
    fun detection(engine: EngineCard): EngineDetection? = detections[engine]

    private val detections: Map<EngineCard, EngineDetection?> by lazy {
        EngineCard.entries.associateWith { EngineDetection.of(detected[it.id]) }
    }

    /**
     * ta-dh1: settings-dialog.tsx:47 `headlessModesList`: the comma list, each entry trimmed, the
     * empty ones dropped (decoded once).
     */
    val headlessModes: List<String> by lazy { headlessModesList(text(ServerSetting.HeadlessModes)) }

    /**
     * ta-dh1 (issue #86, settings-dialog.tsx:2136): the engine has no home and needs one (Claude's
     * is optional: an empty home is the operator's real HOME), so its switch is blocked.
     */
    fun needsHome(engine: EngineCard): Boolean = engine.home?.let { text(it).isEmpty() } == true && !engine.homeOptional

    /**
     * ServerTextRow: `String(settings[field] ?? "")`. r2: a [SettingKind.Secret] reads "" here: since v144 the server never sends a credential's value.
     */
    fun text(setting: ServerSetting): String = if (setting.kind == SettingKind.Secret) "" else stringOf(raw[setting.key])

    /** ServerNumberRow (settings-dialog.tsx:177-178): the value when it is a number (`typeof === "number"`), else null. */
    fun number(setting: ServerSetting): Double? {
        val p = raw[setting.key] as? JsonPrimitive ?: return null
        if (p is JsonNull || p.isString) return null
        return p.doubleOrNull
    }

    /** ServerNumberRow's `displayValue` (:179): `String(numericValue)`, or "" when there is none. */
    fun numberText(setting: ServerSetting): String = number(setting)?.let(JsNumberFormat::toJsString).orEmpty()

    /** lib/whole-unit-input.ts shownWholeUnits: whole units, never 0 (env or an older client can store a fraction of one). */
    fun wholeUnitsText(setting: ServerSetting, unit: Long): String = number(setting)?.let { maxOf(1L, Math.round(it / unit)).toString() }.orEmpty()

    /** ServerToggleRow: `Boolean(settings[field])` (JavaScript truthiness). */
    fun toggle(setting: ServerSetting): Boolean = when (val v = raw[setting.key]) {
        null, is JsonNull -> false
        is JsonPrimitive -> if (v.isString) v.content.isNotEmpty() else v.booleanOrNull ?: (v.doubleOrNull?.let { it != 0.0 && !it.isNaN() } ?: false)
        else -> true
    }

    /** `settings.clientIpStatus` (read-only, never written back), decoded tolerantly: null when absent or malformed. */
    val clientIpStatus: ClientIpStatus? by lazy { ClientIpStatus.decode(raw["clientIpStatus"]) }

    /**
     * settings-dialog.tsx:345: the Client IP rows are read-only when the environment pins the key OR TETHER_TRUSTED_PROXY
     * overrides the saved choice (`clientIpStatus.override`): the server would accept the write, the web disables it, so does the app.
     */
    fun clientIpLocked(setting: ServerSetting): Boolean = forced(setting) || clientIpStatus?.override == true

    /** Whether the server sent [setting] at all (web: `"key" in settings`); a key absent from an older server draws no row. */
    fun has(setting: ServerSetting): Boolean = raw.containsKey(setting.key)

    /** ServerSelectRow: null / absent is the empty option (`""`), anything else its string (a secret reads ""). */
    fun choice(setting: ServerSetting): String = if (setting.kind == SettingKind.Secret) "" else stringOf(raw[setting.key])

    /** ServerRootsRow: `Array.isArray(raw) ? raw : []` (a non-string entry is dropped). */
    fun paths(setting: ServerSetting): List<String> =
        (raw[setting.key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }.orEmpty()

    /**
     * v142 (tether #244 part D): `autoArchiveIdleDays` — sessions idle longer than this many days are archived,
     * unattended; 0 = off (the default). The Advanced tab's row ([ServerSetting.AutoArchiveIdleDays]) shows
     * the number as the server holds it; this reading is for callers that want the days: a missing or
     * wrongly typed value, a fraction, or one outside 0..3650 reads as off.
     */
    val autoArchiveIdleDays: Int
        get() {
            val days = (raw["autoArchiveIdleDays"] as? JsonPrimitive)?.takeIf { it !is JsonNull && !it.isString }?.doubleOrNull ?: return 0
            return if (days >= 1.0 && days <= 3650.0 && days == Math.floor(days)) days.toInt() else 0
        }

    override fun toString(): String =
        "ServerSettingsView(keys=${raw.keys.sorted()}, envForced=${envForced.sorted()}, restartRequired=$restartRequired)"

    companion object {
        fun of(frame: ServerMessage.ServerSettings): ServerSettingsView =
            ServerSettingsView(frame.settings, frame.envForced.filterValues { it }.keys, frame.restartRequired, frame.detected, frame.secretsSet)

        /** settings-dialog.tsx:47: `String(raw ?? "").split(",").map(trim).filter(Boolean)`. */
        fun headlessModesList(raw: String): List<String> = raw.split(',').map(::jsTrim).filter { it.isNotEmpty() }

        /** `String(x ?? "")` for the shapes a setting can hold: a primitive's text, else "". */
        private fun stringOf(value: JsonElement?): String = when (value) {
            null, is JsonNull -> ""
            is JsonPrimitive -> value.content
            else -> ""
        }
    }
}

/**
 * ta-t7l: the `set-server-settings` patches the tabs send, each a Partial<ServerSettings> holding
 * ONLY the key that changed, valued as the web's row sends it (settings-dialog.tsx 887c222). A
 * write that would change nothing, or names a key the environment forces, is null: nothing is sent.
 */
object ServerSettingsPatch {
    private fun patch(setting: ServerSetting, value: JsonElement) = JsonObject(mapOf(setting.key to value))

    /**
     * The builders of the ServerXRow helpers never take an engine card's value ([SettingKind.Runs]: its own blur rule,
     * [engineValue]), and since v144 never a [SettingKind.Secret]: a console credential is written only by [secret]
     * (with the current password and a requestId), the one path the server accepts.
     */
    private fun plain(setting: ServerSetting) = setting.kind != SettingKind.Runs && setting.kind != SettingKind.Secret

    /**
     * v144: the ONE `settings` patch a credential write carries (`{password: next}` or `{proxyToken: next}`; a proxy
     * token cleared is `{proxyToken: ""}`, server-secret-row.tsx:105). Null for a key that is not a secret, or one
     * the environment forces (the server would refuse it).
     */
    fun secret(view: ServerSettingsView, setting: ServerSetting, value: String): JsonObject? {
        if (setting.kind != SettingKind.Secret || view.forced(setting)) return null
        return patch(setting, JsonPrimitive(value))
    }

    /**
     * ServerTextRow's commit (:129-132): `{ [field]: current || null }` when the field differs from
     * what it showed ([shown]: the server value as the field was filled with it). ta-dh1: never a
     * [SettingKind.Runs] key (those are written by [engineValue], the engine card's own rule).
     */
    fun text(view: ServerSettingsView, setting: ServerSetting, edited: String, shown: String): JsonObject? {
        if (!plain(setting) || view.forced(setting) || edited == shown) return null
        return patch(setting, if (edited.isEmpty()) JsonNull else JsonPrimitive(edited))
    }

    /**
     * ServerNumberRow's commit (settings-dialog.tsx:181-187), on the value an `<input type="number">`
     * yields for [text] (trimmed: the row's field never holds a space, see ServerNumberRow): the text
     * when it is an HTML valid floating-point number ([NUMBER_INPUT]: "6e4", "-5", ".5", "1.5"), else
     * "" (the browser's value sanitization). Then `""` → null, else `Number(text)`; sent when it is
     * not `===` the server's number, as `JSON.stringify` writes it (a non-finite number is `null`).
     * The server validates the value.
     */
    fun number(view: ServerSettingsView, setting: ServerSetting, text: String): JsonObject? {
        if (!plain(setting) || view.forced(setting)) return null
        val value = jsTrim(text).takeIf { NUMBER_INPUT.matches(it) }.orEmpty()
        val parsed: Double? = if (value.isEmpty()) null else value.toDouble()
        val shown = view.number(setting)
        val same = if (parsed == null || shown == null) parsed == null && shown == null else parsed.toDouble() == shown.toDouble()
        if (same) return null
        return patch(setting, if (parsed == null || !parsed.isFinite()) JsonNull else JsCodec.toJson(JsNum(parsed)))
    }

    /** A number row with bounds: empty (the wire's null), or a whole number inside [range]. */
    fun isWholeInRange(text: String, range: LongRange): Boolean {
        val value = jsTrim(text)
        if (value.isEmpty()) return true
        val n = value.takeIf { NUMBER_INPUT.matches(it) }?.toDouble() ?: return false
        return n == kotlin.math.floor(n) && n >= range.first && n <= range.last
    }

    /** lib/whole-unit-input.ts readWholeUnits: false = neither empty nor a whole number of units, 1 or more. */
    fun isWholeUnits(text: String, unit: Long): Boolean {
        val value = jsTrim(text)
        return value.isEmpty() || storedUnits(value, unit) != null
    }

    private fun storedUnits(value: String, unit: Long): Long? {
        val units = value.takeIf { NUMBER_INPUT.matches(it) }?.toDouble() ?: return null
        val whole = units.isFinite() && units >= 1 && units == kotlin.math.floor(units)
        return if (whole && units * unit <= MAX_SAFE_INTEGER) units.toLong() * unit else null
    }

    private const val MAX_SAFE_INTEGER = 9_007_199_254_740_991.0

    /** [number] for a row shown in units: empty clears (null on the wire), an invalid text sends nothing. */
    fun wholeUnits(view: ServerSettingsView, setting: ServerSetting, text: String, unit: Long): JsonObject? {
        if (!isWholeUnits(text, unit)) return null
        return number(view, setting, storedUnits(jsTrim(text), unit)?.toString().orEmpty())
    }

    /** HTML "valid floating-point number" (the only text an `<input type="number">` keeps as its value). */
    val NUMBER_INPUT: Regex = Regex("^-?(?:[0-9]+(?:\\.[0-9]+)?|\\.[0-9]+)(?:[eE][+-]?[0-9]+)?$")

    /** ServerToggleRow (:230): `{ [field]: !value }`. */
    fun toggle(view: ServerSettingsView, setting: ServerSetting): JsonObject? {
        if (!plain(setting) || view.forced(setting)) return null
        return patch(setting, JsonPrimitive(!view.toggle(setting)))
    }

    /**
     * settings-dialog.tsx:347-352 `answer` for the Client IP source select: `{clientIpSource: v}` plus `clientIpSourceConfirmed: true`
     * unless [value] is "custom" and the stored header is blank (still a question, so `{clientIpSource:"custom"}` alone). Null when locked or unchanged.
     */
    fun clientIpSource(view: ServerSettingsView, value: String): JsonObject? {
        val current = view.choice(ServerSetting.ClientIpSource).ifEmpty { "auto" }
        if (view.clientIpLocked(ServerSetting.ClientIpSource) || value == current) return null
        val complete = value != "custom" || view.text(ServerSetting.ClientIpHeader).trim().isNotEmpty()
        return JsonObject(buildMap {
            put(ServerSetting.ClientIpSource.key, JsonPrimitive(value))
            if (complete) put("clientIpSourceConfirmed", JsonPrimitive(true))
        })
    }

    /**
     * settings-dialog.tsx:366-373: the "Header name" commit, sent as typed (the server trims and lowercases; no client regex). A blank-free value
     * also confirms; the empty field is `{clientIpHeader: ""}`, NEVER null (lw.ts:274-276 refuses a non-string). Null when locked or unchanged.
     */
    fun clientIpHeader(view: ServerSettingsView, typed: String, shown: String): JsonObject? {
        if (view.clientIpLocked(ServerSetting.ClientIpHeader) || typed == shown) return null
        return JsonObject(buildMap {
            put(ServerSetting.ClientIpHeader.key, JsonPrimitive(typed))
            if (typed.trim().isNotEmpty()) put("clientIpSourceConfirmed", JsonPrimitive(true))
        })
    }

    /** ServerSelectRow (:274): `{ [field]: next === "" ? null : next }`, when it is another option. */
    fun choice(view: ServerSettingsView, setting: ServerSetting, next: String): JsonObject? {
        if (!plain(setting) || view.forced(setting) || next == view.choice(setting)) return null
        return patch(setting, if (next.isEmpty()) JsonNull else JsonPrimitive(next))
    }

    /** ServerRootsRow's Add (:298-304): the trimmed path appended, the WHOLE list sent; empty or a duplicate sends nothing. */
    fun addPath(view: ServerSettingsView, setting: ServerSetting, typed: String): JsonObject? {
        if (!plain(setting) || view.forced(setting)) return null
        val value = typed.trim()
        val roots = view.paths(setting)
        if (value.isEmpty() || value in roots) return null
        return patch(setting, JsonArray((roots + value).map(::JsonPrimitive)))
    }

    /** ServerRootsRow's remove (:305): the list without [path]. */
    fun removePath(view: ServerSettingsView, setting: ServerSetting, path: String): JsonObject? {
        if (!plain(setting) || view.forced(setting)) return null
        val roots = view.paths(setting)
        if (path !in roots) return null
        return patch(setting, JsonArray(roots.filter { it != path }.map(::JsonPrimitive)))
    }

    /**
     * The Claude CLI picker (settings-dialog.tsx:2437, use-tether.ts:1838): `set-advanced-settings
     * { claudeCliVersion: next || null }`. Null when the environment forces the CLI (the server
     * ignores the write then; the web shows no picker) or the pick is the current one.
     */
    fun cliVersion(advanced: ServerMessage.AdvancedSettings, next: String): ClientMessage.SetAdvancedSettings? {
        if (advanced.envForced || next == advanced.claudeCliVersion.orEmpty()) return null
        return ClientMessage.SetAdvancedSettings(next.ifEmpty { null })
    }

    /**
     * ta-dh1: an engine card's switch (settings-dialog.tsx:2114-2117 `toggleEngine`): the list with
     * [engine] added or removed, written as `{ headlessModes: next.join(",") }`. Null when the
     * environment forces the list, when the switch is blocked (the engine [needs a home][ServerSettingsView.needsHome]
     * and the environment does not force one: :2154, issue #86), or when the list would pass the
     * server's size limit.
     */
    fun headlessMode(view: ServerSettingsView, engine: EngineCard): JsonObject? {
        if (view.forced(ServerSetting.HeadlessModes)) return null
        if (view.needsHome(engine) && !engine.home.let { h -> h != null && view.forced(h) }) return null
        val modes = view.headlessModes
        val next = if (engine.id in modes) modes.filter { it != engine.id } else modes + engine.id
        val joined = next.joinToString(",")
        if (!fits(ServerSetting.HeadlessModes, joined)) return null
        return patch(ServerSetting.HeadlessModes, JsonPrimitive(joined))
    }

    /**
     * ta-dh1: an engine card's home, command or launch command ([SettingKind.Runs]), as its blur
     * writes it (settings-dialog.tsx 90fbb9f :2174, :2209, :2226): `value = typed.trim()`, sent when
     * it differs from the server's value, a home or the launch command as `value || null`, a command
     * as `value` (an empty command runs the engine's own name, server.mjs `providerCommands`). [shown]
     * is what the field was filled with: an untouched field sends nothing. Null when the key is
     * env-forced (the web's field is disabled then) or the value passes the server's size limit.
     * ta-coik.5: sent at once, as on the web: no confirmation (owner rule 2026-10-03).
     */
    fun engineValue(view: ServerSettingsView, setting: ServerSetting, typed: String, shown: String): JsonObject? {
        if (setting.kind != SettingKind.Runs || view.forced(setting) || typed == shown) return null
        val value = jsTrim(typed)
        if (value == view.text(setting) || !fits(setting, value)) return null
        val nullable = setting !in EngineCard.commandSettings
        return patch(setting, if (nullable && value.isEmpty()) JsonNull else JsonPrimitive(value))
    }

    /**
     * "Use detected" (settings-dialog.tsx 90fbb9f :2191-2194): the detected home as it came, offered
     * while the engine needs a home ([ServerSettingsView.needsHome]) and a home was detected, written
     * at once. ta-coik.5: as on the web, whether or not the environment forces the key (the web's
     * button has no such check; the server decides).
     */
    fun useDetected(view: ServerSettingsView, engine: EngineCard): JsonObject? {
        val dir = detectedHome(view, engine) ?: return null
        return patch(engine.home ?: return null, JsonPrimitive(dir))
    }

    /**
     * T8.2: a home chosen with "Browse folders" (settings-dialog.tsx 90fbb9f :2473-2475:
     * `onUpdateServerSettings({ [homeBrowseTarget]: path })`), written at once as it came.
     */
    fun pickedHome(engine: EngineCard, path: String): JsonObject? = patch(engine.home ?: return null, JsonPrimitive(path))

    /** The home "Use detected" offers, or null when the web draws no such row (:2191: `noHome && det?.configDir`). */
    fun detectedHome(view: ServerSettingsView, engine: EngineCard): String? {
        val dir = view.detection(engine)?.configDir?.takeIf { it.isNotEmpty() } ?: return null
        return dir.takeIf { view.needsHome(engine) }
    }

    /**
     * D3-48 (settings-dialog.tsx:2807-2826): the OpenCode Binary select writes only `opencodeCommand`, "" (Auto, a string) or
     * "bundled"; "custom" is the display value of a typed command and writes nothing; the env-forced key writes nothing.
     */
    fun opencodeBinary(view: ServerSettingsView, next: String): JsonObject? {
        if (view.forced(ServerSetting.OpencodeCommand)) return null
        if (next != "" && next != OPENCODE_BUNDLED) return null
        return patch(ServerSetting.OpencodeCommand, JsonPrimitive(next))
    }

    /** The select's value (:2809): "bundled", "custom" for any other non-empty command, "" for Auto. */
    fun opencodeBinaryValue(command: String): String = if (command == OPENCODE_BUNDLED) OPENCODE_BUNDLED else if (command.isNotEmpty()) "custom" else ""

    /** Within [setting]'s server limit (UTF-8 bytes; protocol-validate.mjs `isBoundedString`). */
    fun fits(setting: ServerSetting, value: String): Boolean =
        setting.maxBytes <= 0 || value.toByteArray(Charsets.UTF_8).size <= setting.maxBytes
}

/** v147: the first protocol whose server accepts the OpenCode command "bundled" (an older one would run a binary literally named "bundled"). */
const val OPENCODE_BUNDLED_MIN_PROTOCOL = 147
const val OPENCODE_BUNDLED = "bundled"

fun opencodeBinarySupported(serverProtocol: Int?): Boolean = serverProtocol != null && serverProtocol >= OPENCODE_BUNDLED_MIN_PROTOCOL

/** v178: the first protocol whose server answers `GET /api/storage` (6036a9ea). */
const val STORAGE_REPORT_MIN_PROTOCOL = 178

fun storageReportSupported(serverProtocol: Int?): Boolean = serverProtocol != null && serverProtocol >= STORAGE_REPORT_MIN_PROTOCOL

/** v165: whether the connected server speaks Steer and the `queueSteerMode` setting (one gate with the Steer frame, [com.tether.app.protocol.helpers.QueueWait.steerSupported]). */
fun queueSteerSupported(serverProtocol: Int?): Boolean = com.tether.app.protocol.helpers.QueueWait.steerSupported(serverProtocol)

/** v167: the first protocol whose server knows `restartResumeMessage` (the one place the number lives). */
const val RESTART_RESUME_MIN_PROTOCOL = 167

/** v167: the "Message agents after a restart" row is drawn only when the server speaks it AND sent the key (an older server would show a switch stuck OFF). */
fun restartResumeSupported(serverProtocol: Int?, view: ServerSettingsView): Boolean =
    serverProtocol != null && serverProtocol >= RESTART_RESUME_MIN_PROTOCOL && view.has(ServerSetting.RestartResumeMessage)

/** v168: the first protocol whose server knows `browserAgentTools` (the one place the number lives). */
const val BROWSER_TOOLS_MIN_PROTOCOL = 168

/** v168: the "Browser tools for agents" row is drawn only when the server speaks it AND sent the key (an older server would show a switch stuck OFF). */
fun browserToolsSupported(serverProtocol: Int?, view: ServerSettingsView): Boolean =
    serverProtocol != null && serverProtocol >= BROWSER_TOOLS_MIN_PROTOCOL && view.has(ServerSetting.BrowserAgentTools)

/** v188: the first protocol whose server knows the suggested next message (`promptSuggestions` setting, the row field and `set-prompt-suggestions`); the one place the number lives. */
const val PROMPT_SUGGESTIONS_MIN_PROTOCOL = 188

/** v188: the server speaks the suggested next message (the per-session switch is never sent below it). */
fun promptSuggestionsSupported(serverProtocol: Int?): Boolean = serverProtocol != null && serverProtocol >= PROMPT_SUGGESTIONS_MIN_PROTOCOL

/** v188: the "Suggested next message" Settings row is drawn only when the server speaks it AND sent the key (an older server would show a switch stuck OFF). */
fun promptSuggestionsRowSupported(serverProtocol: Int?, view: ServerSettingsView): Boolean =
    promptSuggestionsSupported(serverProtocol) && view.has(ServerSetting.PromptSuggestions)

/** The web's strings (lib/prompt-suggestions.ts, chat-view.tsx, session-settings-sheet.tsx), byte for byte. */
object PromptSuggestionCopy {
    val LABEL: String get() = tr("Suggested next message")
    val CAPTION: String get() = tr("Applies to each session\u2019s next start; running sessions keep their setting.")
    val TIP: String get() = tr("When on (default), Claude sessions can show a suggested next message in the empty message box after a reply; press Tab (or tap Use suggestion) to put it in the box. Nothing is sent for you. This applies to each session\u2019s next start; a session that is already running keeps what it has. You can also turn it off for one session in that session\u2019s settings.")
    val CHIP_LABEL: String get() = tr("Use suggestion")
    val SESSION_ROW: String get() = tr("Suggested message")
    val SESSION_PILL: String get() = tr("Suggestions")
    val SESSION_HINT: String get() = tr("When on, after a reply this session can show a suggested next message in the empty message box. It applies from the session\u2019s next start. Nothing is sent for you.")
}

/** v165: what an absent `queueSteerMode` means: a message queued during a turn goes in on its own. */
const val QUEUE_STEER_MODE_DEFAULT = "auto"
