package com.tether.app.ui.settings

import com.tether.app.client.EngineCard
import com.tether.app.client.EngineDetection
import com.tether.app.client.LabelText
import com.tether.app.client.ServerSecretOutcome
import com.tether.app.client.ServerSetting
import com.tether.app.client.ServerSettingsView
import com.tether.app.protocol.ClientMessage
import com.tether.app.protocol.ServerMessage
import com.tether.app.protocol.TetherJson
import com.tether.app.protocol.i18n.perLanguage
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Where the Advanced and Metadata tabs send their writes. The app's is the client
 * ([com.tether.app.client.TetherClient.setServerSettings] / `setAdvancedSettings`), which delivers
 * a write only on a socket opened for the [origin] it names.
 */
interface ServerSettingsWriter {
    fun patch(patch: JsonObject, origin: String): Boolean
    fun cliVersion(message: ClientMessage.SetAdvancedSettings, origin: String): Boolean

    /** ta-dh1: `detect-engines` ("Scan again"), bound to [origin] like the writes. */
    fun detectEngines(origin: String): Boolean

    /**
     * v144: one console-credential write (see [com.tether.app.client.TetherClient.changeServerSecret]), bound to
     * [origin]; the only path a `password` / `proxyToken` ever travels. No client: no reply.
     */
    suspend fun changeSecret(patch: JsonObject, currentPassword: String, origin: String): ServerSecretOutcome = ServerSecretOutcome.NoReply

    /** No client (previews, a signed-out frame): nothing is ever sent. */
    object None : ServerSettingsWriter {
        override fun patch(patch: JsonObject, origin: String) = false
        override fun cliVersion(message: ClientMessage.SetAdvancedSettings, origin: String) = false
        override fun detectEngines(origin: String) = false
    }
}

/**
 * ta-t7l: what the Advanced, Metadata and (ta-dh1) Engines tabs draw and where their writes go, for ONE server
 * ([origin]). [settings] is the last `server-settings` frame (null until the server replies, the
 * web's `serverSettings`), [advanced] the last `advanced-settings` frame (the Claude CLI picker).
 * Both arrive from the client's flows; a screenshot builds them by hand, so nothing is fetched in a
 * shot. Nothing here is persisted. A secret it holds lives in the client's last frame, which the
 * client drops on a server switch, a sign-out and an auth-required state (r2); the tabs draw no
 * settings at all without an [origin].
 */
data class ServerSettingsBinding(
    val settings: ServerSettingsView?,
    val advanced: ServerMessage.AdvancedSettings?,
    val origin: String?,
    val writer: ServerSettingsWriter = ServerSettingsWriter.None,
    /** ta-dh1: how many `server-settings` replies have arrived ("Scan again" is busy until the next). */
    val replies: Long = 0L,
    /** v144: the Authentication rows' open dialog and saved lines (above the tab level, wiped with Settings). */
    val secrets: ServerSecretsState = ServerSecretsState(),
    /** v144: where a credential write runs: the Settings-level scope, so a result after Back closed the dialog still lands. */
    val scope: kotlinx.coroutines.CoroutineScope? = null,
    /** v144: a password change signs the other sessions out: the Devices tab's Signed-in sessions are read again. */
    val onPasswordChanged: () -> Unit = {},
    /** v165: the CONNECTED SERVER's protocol; the "Messages sent during a turn" row is drawn only at 165 or above. */
    val serverProtocol: Int? = null,
    /** #258: raised by the Overview's "See how to fix it"; above 0 the Client IP row is brought into view and its fix line opens (reset to 0 on leaving Settings). */
    val clientIpFocus: Int = 0,
) {
    /** v144: send the open credential dialog's write to the server this binding was drawn from. */
    fun submitSecret() {
        val view = settings ?: return
        val server = origin ?: return
        val runIn = scope ?: return
        secrets.submit(runIn, view, { patch, current -> writer.changeSecret(patch, current, server) }, onPasswordChanged)
    }

    /** A write to the server this binding was drawn from; false (nothing sent) without one. */
    fun send(patch: JsonObject?): Boolean =
        patch != null && origin != null && writer.patch(patch, origin)

    fun sendCli(message: ClientMessage.SetAdvancedSettings?): Boolean = message != null && origin != null && writer.cliVersion(message, origin)

    /** ta-dh1: "Scan again", to the server this binding was drawn from. */
    fun scan(): Boolean = origin != null && writer.detectEngines(origin)

    companion object {
        val None = ServerSettingsBinding(null, null, null)
    }
}

/** One server-settings row's words (settings-dialog.tsx 887c222 :2257-2449), the web's verbatim. */
data class ServerRow(
    val setting: ServerSetting,
    val label: String,
    val description: String,
    val tip: String,
    val placeholder: String = "",
    /** Stored units per shown unit of a number row (60000 = the box shows minutes, the value stays ms). */
    val unit: Long = 1L,
    /** The whole numbers a number row takes; another value is refused with [AdvancedRows.SILENT_LIMIT_RANGE]. Null = no bounds. */
    val range: LongRange? = null,
)

/** One option of a server select row. */
data class ServerChoice(val value: String, val label: String, val danger: Boolean = false)

/** The Advanced tab (settings-dialog.tsx:2321-2449), section by section, in the web's order. */
object AdvancedRows {
    val NETWORK: String get() = tr("Network")
    val NETWORK_CAPTION: String get() = tr("Host and port the server listens on.")
    val host: ServerRow get() = ServerRow(ServerSetting.Host, tr("Host"), tr("Bind address"), tr("The network address the server binds to. 0.0.0.0 listens on all interfaces; 127.0.0.1 restricts to localhost only. Requires restart."), "0.0.0.0")
    val port: ServerRow get() = ServerRow(ServerSetting.Port, tr("Port"), tr("Listen port (1–65535)"), tr("TCP port for HTTP and WebSocket connections. Requires restart. Default: 4173."), "4173")

    val AUTH: String get() = tr("Authentication")
    val AUTH_CAPTION: String get() = ServerSecretCopy.SECTION_CAPTION

    /** v144: the two credentials are write-only status rows (ServerSecretsUi.kt): a label and a tip, no description or placeholder. */
    val password: ServerRow get() = ServerRow(ServerSetting.Password, ServerSecretCopy.label(ServerSetting.Password), "", ServerSecretCopy.PASSWORD_TIP)
    val proxyToken: ServerRow get() = ServerRow(ServerSetting.ProxyToken, ServerSecretCopy.label(ServerSetting.ProxyToken), "", ServerSecretCopy.PROXY_TOKEN_TIP)

    val STORAGE: String get() = tr("Storage")
    val STORAGE_CAPTION: String get() = tr("Directories for state files and workspaces.")
    val stateDir: ServerRow get() = ServerRow(ServerSetting.StateDir, tr("State directory"), tr("Journals, manifests, and settings (set via TETHER_STATE_DIR)"), tr("Root directory for all Tether state: session journals, manifests, and server-settings.json. Always set via the TETHER_STATE_DIR environment variable — cannot be changed from the UI."), "~/.local/state/tether")
    val workspaceRoot: ServerRow get() = ServerRow(ServerSetting.WorkspaceRoot, tr("Workspace root"), tr("Default folder for new sessions"), tr("The default starting folder shown in the session picker. Not a security boundary — any directory the process can read may host a session. Requires restart."), "~")

    /**
     * settings-dialog.tsx:968 `GitHubConnectionSection`, drawn between Storage and Session lifecycle
     * (ta-coik.21: GitHubConnectionSection.kt). The caption's `gh` is drawn as the web's `<code>`.
     */
    val GITHUB: String get() = tr("GitHub connection")
    val GITHUB_CAPTION: String get() = GITHUB_CAPTION_TEMPLATE.replace("{gh}", "gh")

    /** [GITHUB_CAPTION] with its command as a slot, so the section can draw it in the mono face. */
    val GITHUB_CAPTION_TEMPLATE: String get() = tr("Drives the issues and pull-requests features. Reuses a host {gh} login when present, or stores a personal access token (masked after entry).")

    val LIFECYCLE: String get() = tr("Session lifecycle")
    val LIFECYCLE_CAPTION: String get() = tr("Warm-session persistence, eviction, and background-task handling.")
    val claudePersistent: ServerRow get() = ServerRow(ServerSetting.ClaudePersistent, tr("Persistent mode"), tr("Keep Claude sessions warm between turns (enables background tasks)"), tr("Keeps Claude SDK processes alive between turns so background tasks can continue running. When off, each turn cold-starts a new process. Requires restart."))
    val claudeTaskTelemetry: ServerRow get() = ServerRow(ServerSetting.ClaudeTaskTelemetry, tr("Task telemetry"), tr("Count background tasks from Claude's own task signal"), tr("Uses Claude's background_tasks_changed signal as the count of running background tasks (what Stop reports and what a restart remembers). Idle sessions are never evicted while Claude reports work running, whether this is on or off. Requires restart."))
    val warmMaxSessions: ServerRow get() = ServerRow(ServerSetting.WarmMaxSessions, tr("Max warm sessions"), tr("Cap on concurrent warm sessions"), tr("How many Claude sessions can stay warm simultaneously. When the cap is reached, the oldest idle session is evicted. Applies immediately. Default: 8."), "8")
    val maxConcurrentTurns: ServerRow get() = ServerRow(ServerSetting.MaxConcurrentTurns, tr("Max concurrent turns"), tr("Cap on simultaneous turns across all sessions (0 = unlimited)"), tr("The maximum number of turns that can run at once across ALL sessions. 0 (the default) = unlimited — Tether never refuses or delays a turn because other sessions are mid-flight. Set a positive number to cap simultaneous turns; when the cap is reached new sends are rejected and queued continuations wait for a slot. Applies immediately. Default: 0 (unlimited)."), "0")
    // W126: empty = never (the server's default); the box is in minutes, the wire in ms.
    val warmIdleEvictionMs: ServerRow get() = ServerRow(ServerSetting.WarmIdleEvictionMs, tr("Close idle sessions after (minutes)"), tr("Empty means never"), tr("Empty: Tether never closes a session because it sat idle (the cap on warm sessions still applies). With a number, a session idle that many minutes is closed, never while its background work (shells, sub-agents, terminals) still runs; the next message opens it again. Applies immediately."), unit = 60_000L)
    /** W126: a server below 197 did not read an empty field as never, so neither the hint nor the text says so there. */
    val warmIdleEvictionMsBefore197: ServerRow get() = warmIdleEvictionMs.copy(description = tr("Minutes a session may sit idle before it is closed"), tip = tr("A session idle that many minutes is closed; the next message opens it again. Applies immediately."))
    val WHOLE_MINUTES: String get() = tr("Enter whole minutes (1 or more), or leave it empty")
    val SILENT_LIMIT_RANGE: String get() = tr("Enter whole minutes from 0 to 10080, or leave it empty")
    val warmSweepMs: ServerRow get() = ServerRow(ServerSetting.WarmSweepMs, tr("Sweep interval (ms)"), tr("How often the eviction sweeper runs"), tr("How frequently Tether checks for idle or expired warm sessions. Lower values detect idle sessions faster but use more CPU. Requires restart. Default: 60000 (1 min)."), "60000")
    val shutdownDrainMs: ServerRow get() = ServerRow(ServerSetting.ShutdownDrainMs, tr("Shutdown drain (ms)"), tr("Grace period for background work on shutdown"), tr("How long to wait for background tasks to finish during a graceful server shutdown. Set to 0 to shut down immediately. Requires restart. Default: 0."), "0")
    val restartResumeMessage: ServerRow get() = ServerRow(ServerSetting.RestartResumeMessage, tr("Message agents after a restart or a stall"), tr("Send one short message to each session a restart or a stall cut off so the agent carries on; off only shows a notice"), tr("When on (default), each session whose turn was cut off by a Tether restart, or by Tether because it stopped responding, gets one short automated message, so the agent checks what already happened and carries on. The cut-off message is never sent again, a cut turn gets at most one message, and a second stall in a row only shows the notice. Delegated child sessions, and sessions that are archived, read-only, in plan mode, handed over or that already have a message waiting, only get the notice. When off, no new turn starts: the turn shows a notice and you send the next message yourself. Applies from the next restart or stall."))
    /** A server without the v199 silent-turn setting only messages after a restart. */
    val restartResumeMessageBeforeStalls: ServerRow get() = ServerRow(ServerSetting.RestartResumeMessage, tr("Message agents after a restart"), tr("Send one short message to each session a restart cut off so the agent carries on; off only shows a notice"), tr("When on (default), each session whose turn was cut off by a Tether restart gets one short automated message once Tether is back, so the agent checks what already happened and carries on. The cut-off message is never sent again, and a cut turn gets at most one message. Delegated child sessions, and sessions that are archived, read-only, in plan mode, handed over or that already have a message waiting, only get the notice. When off, no new turn starts: the turn shows a notice and you send the next message yourself. Applies at the next restart."))
    val silentToolLimitMinutes: ServerRow get() = ServerRow(ServerSetting.SilentToolLimitMinutes, tr("Time limit for silent tool calls (minutes)"), tr("0 = no limit (default)"), tr("Stop a turn when a tool call has produced no output for this long. With no limit, a long command or wait runs until it ends or you press Stop. Applies to running sessions."), "0", range = 0L..10_080L)
    val claudeModelFallback: ServerRow get() = ServerRow(ServerSetting.ClaudeModelFallback, tr("Claude model fallback"), tr("Whether the Claude CLI may switch a turn to a fallback model"), tr("When the model you picked fails with a capacity or availability error, the Claude CLI can re-run the rest of that turn on the fallback model configured in your Claude settings (fallbackModel). 'Let the CLI decide' keeps that behaviour (the default); Tether shows a notice whenever it happens. 'Never — fail the turn' sets CLAUDE_CODE_NO_MODEL_FALLBACK so the turn fails visibly instead of being downgraded. Applies when a Claude engine next starts: a warm session keeps its current CLI until it is evicted or restarted. Issue #179."))
    val queueSteerMode: ServerRow get() = ServerRow(
        ServerSetting.QueueSteerMode,
        tr("Messages sent during a turn"),
        tr("Steer them in at the agent\u2019s next step, or hold each one until you press Steer"),
        tr("Steer automatically (the default) puts a message you queue during a turn into that turn at the agent\u2019s next step, on harnesses that can take it. Hold until I press Steer keeps it queued until you press Steer on its row, or until the turn ends. Either way every waiting message has its own Steer button. Messages with attachments, and harnesses that cannot steer, offer Interrupt and send instead."),
    )
    val autoArchiveIdleDays: ServerRow get() = ServerRow(ServerSetting.AutoArchiveIdleDays, tr("Auto-archive idle sessions (days)"), tr("Archive sessions idle longer than this (0 = off)"), tr("Unattended version of Archive idle sessions. Skips pinned sessions and any with a turn in progress, a pending approval or question, or background work. Each archived session gets a journal notice and stays restorable. Archived sessions beyond the newest 100 are still pruned by retention."), "0")
    val archiveOnMerge: ServerRow get() = ServerRow(ServerSetting.ArchiveOnMerge, tr("Archive on merge"), tr("Archive a session when its linked pull request is observed merged"), tr("When on, a session whose linked pull request is observed MERGED (on open or an explicit refresh in the inspector) is archived automatically, and its worktree is removed if it is clean and merged — the same rule a manual archive already applies. Off by default. Never fires on an ambiguous read: a failed PR lookup stays unknown, never merged. Applies immediately. Issue #159."))

    val DEFAULTS: String get() = tr("Session defaults")
    val DEFAULTS_CAPTION: String get() = tr("What a new session starts with when the create dialog omits a choice. A client-sent value always wins. Each row says whether it applies immediately or needs a restart.")
    val defaultPermissionMode: ServerRow get() = ServerRow(ServerSetting.DefaultPermissionMode, tr("Default permission mode"), tr("Used when a session is created without naming a mode, such as through the Control API."), tr("The permission mode used when nothing names one, such as a Control API create. New chats in the app start in Auto or in your last pick, and a schedule you save with no mode runs in Auto, whatever is set here. Claude and Antigravity use it as is. opencode: Plan runs the plan agent and anything else runs Build. Codex, Pi, dsh and ACP ignore it. Requires restart."))
    /** W131: a server below 201 starts a schedule with no mode in this setting, not in Auto. */
    val defaultPermissionModeBefore201: ServerRow get() = defaultPermissionMode.copy(tip = tr("The permission mode used when nothing names one, such as a Control API create or a schedule you save with no mode. New chats in the app start in Auto or in your last pick, whatever is set here. Claude and Antigravity use it as is. opencode: Plan runs the plan agent and anything else runs Build. Codex, Pi, dsh and ACP ignore it. Requires restart."))
    val defaultSandboxPolicy: ServerRow get() = ServerRow(ServerSetting.DefaultSandboxPolicy, tr("Default sandbox tier"), tr("Preselected sandbox for new sessions"), tr("The sandbox tier a fresh session starts under when the create dialog omits it, and the tier a resumed Claude conversation opens under ('Provider default' resumes it as workspace-write). 'Provider default' keeps each engine's own default for new sessions. In containers, 'Full access' is recommended — nested sandboxing fail-closes. Requires restart."))
    val defaultUseWorktree: ServerRow get() = ServerRow(ServerSetting.DefaultUseWorktree, tr("Default to isolated worktree"), tr("New sessions default to a separate Git worktree"), tr("Whether new sessions default to running in an isolated Git worktree instead of the selected folder directly. The create dialog can still override per session. Requires restart."))
    val preferSpawnAgent: ServerRow get() = ServerRow(ServerSetting.PreferSpawnAgent, tr("Detached agent launches"), tr("What a Claude session does with a hand-rolled background codex exec / claude -p"), tr("When a Claude session's Bash call starts an agent CLI in the background (nohup, setsid, disown, a trailing &, or run_in_background with codex exec / claude -p), Tether can refuse it and point the agent at the spawn_agent tool instead — a run linked to the session, with tracked status and a notice when it ends. Require spawn_agent refuses every such launch (the default). Steer once refuses only the first per session, for repos whose own recipe insists on the hand-rolled form. Off never refuses. Foreground runs are always allowed, and sessions without spawn_agent (delegate children, read-only sessions) are never refused. This is steering, not a sandbox. Applies immediately."))
    val agentHandoverChoice: ServerRow get() = ServerRow(ServerSetting.AgentHandoverChoice, tr("Agent model choice on handover"), tr("An agent handing over can name another model or effort for the new session; off keeps the same ones"), tr("When on (default), an agent that hands its session over may name a different model and/or effort for the new session, up or down, and a short reason; the choice is checked against the account's model list and an unlisted name is confirmed by the agent before it is used. When off, a handover that names a model or effort is refused with a note, and a handover without them works as before. A handover always keeps this session's model and effort unless one is named, and the settings you pick when you ask for the handover yourself always win. Applies immediately."))
    val promptSuggestions: ServerRow get() = ServerRow(ServerSetting.PromptSuggestions, com.tether.app.client.PromptSuggestionCopy.LABEL, com.tether.app.client.PromptSuggestionCopy.CAPTION, com.tether.app.client.PromptSuggestionCopy.TIP)
    // v186: lib/claude-token-rotation-pure.ts:288-290 (shown only when the frame carries the key: web settings-dialog.tsx:3075).
    val claudeTokenRotation: ServerRow get() = ServerRow(ServerSetting.ClaudeTokenRotation, tr("Keep Claude logins fresh"), tr("Refreshes each account's login shortly before it expires, using the Claude CLI."), tr("When on (default), Tether runs the Claude CLI's own token refresh for the default login and each managed account shortly before its access token expires, so idle accounts keep working and the usage readings stay live. The CLI does all credential writes under its own lock. When off, a login refreshes only when that account's CLI next runs, as with the plain CLI."))
    val browserAgentTools: ServerRow get() = ServerRow(ServerSetting.BrowserAgentTools, tr("Browser tools for agents"), tr("Applies to each session\u2019s next start; running sessions keep their tools."), tr("When on (default), agents can open pages and act in the in-console browser through the browser tools. When off, no agent session on any engine is offered them. This applies to each session\u2019s next start (a new session, or an existing one after its process ends); a session that is already running keeps the tools it has. Your own browser pane keeps working either way."))

    /** ServerRootsRow's two uses (settings-dialog.tsx:2358-2375). */
    data class RootsRow(val setting: ServerSetting, val title: String, val tip: String, val addLabel: String, val description: (Int) -> String)

    val allowedRoots: RootsRow get() = RootsRow(
        ServerSetting.AllowedRoots,
        tr("Allowed folders"),
        tr("Opt-in folder containment for the session picker and create path. When empty, sessions can open any folder the server process can read (the default). When set, sessions may only be created inside these folders. NOT a security sandbox — authentication is the boundary. Requires restart."),
        tr("Add allowed folder"),
    ) { count -> if (count == 0) tr("Unrestricted — the picker can open any readable folder") else trn(count, "{n} allowed folder", "{n} allowed folders") }
    val spawnExtraWritableRoots: RootsRow get() = RootsRow(
        ServerSetting.SpawnExtraWritableRoots,
        tr("Spawn extra writable roots"),
        tr("Extra directories an agent may name in a spawned CLI child's writableRoots (spawn_agent) — beyond the child's own session folder, the repo's other worktrees, a root the repo declares in its committed tether.json (spawn.writableRoots), and codex's generated_images cache. Use it for a project's out-of-repo deliverable directory (e.g. a game's art/output folder). Absolute paths only. This widens what YOU allow; the child still has to name the path explicitly, and a path outside every declared root is refused. Applies immediately — no restart."),
        tr("Add spawn writable root"),
    ) { count -> if (count == 0) tr("None — spawned children stay inside their session folder (and codex's image cache)") else trn(count, "{n} extra root a spawned child may name", "{n} extra roots a spawned child may name") }
    const val ROOT_PLACEHOLDER = "/absolute/path"

    // lib/protocol.ts option lists as the Settings rows map them (settings-dialog.tsx 90fbb9f :2354-2355
    // keep `value` and `label` only, so no option is drawn as danger here).
    val queueSteerModes by perLanguage {
        listOf(
            ServerChoice("auto", tr("Steer automatically")),
            ServerChoice("hold", tr("Hold until I press Steer")),
        )
    }
    val claudeModelFallbacks by perLanguage {
        listOf(
            ServerChoice("cli", tr("Let the CLI decide")),
            ServerChoice("never", tr("Never — fail the turn")),
        )
    }
    val permissionModes by perLanguage {
        listOf(
            ServerChoice("default", tr("Manual")),
            ServerChoice("acceptEdits", tr("Accept Edits")),
            ServerChoice("plan", tr("Plan")),
            ServerChoice("bypassPermissions", tr("Auto")),
        )
    }
    val sandboxPolicies by perLanguage {
        listOf(
            ServerChoice("", tr("Provider default")),
            ServerChoice("read-only", tr("Bash: workspace read-only")),
            ServerChoice("workspace-write", tr("Bash: workspace write")),
        )
    }
    val preferSpawnAgents by perLanguage {
        listOf(
            ServerChoice("deny", tr("Require spawn_agent")),
            ServerChoice("steer", tr("Steer once")),
            ServerChoice("off", tr("Off")),
        )
    }

    val LOADING: String get() = tr("Loading the server's settings…")
}

/**
 * The Claude CLI section (settings-dialog.tsx:2426-2449): the warning, then the env-forced row or
 * the version picker.
 */
object ClaudeCliCopy {
    val TITLE: String get() = tr("Claude CLI")
    val FORCED_TITLE: String get() = tr("Claude CLI")
    val FORCED_TIP: String get() = tr("The Claude CLI path is overridden by an environment variable (TETHER_CLAUDE_CLI_PATH or an absolute TETHER_CLAUDE_COMMAND). The in-app picker is disabled when an env override is set.")
    val FORCED_LEAD: String get() = tr("Forced by env — ")
    val PICKER_TITLE: String get() = tr("Claude CLI version")
    val PICKER_TIP: String get() = tr("Auto = the newest installed host version from ~/.local/share/claude/versions/ (Tether behaves like an extension of your own CLI); Bundled = the SDK-shipped CLI. A mismatched CLI can break turns or silently disable approval prompts.")
    const val AUTO_SOURCE = "host install (auto)"

    /** The picker row's caption (:2431). */
    fun caption(advanced: ServerMessage.AdvancedSettings?): String = when {
        advanced?.effectiveSource == AUTO_SOURCE && !advanced.effectiveVersion.isNullOrEmpty() ->
            tr("Auto resolves to {visibleValue} (newest installed)", "visibleValue" to LabelText.visibleValue(advanced.effectiveVersion))
        advanced?.effectiveSource == "bundled" -> tr("No host versions installed — using the bundled CLI")
        else -> tr("Applies to sessions started after the change")
    }

    /** The picker's options (:2439-2443): Auto, Bundled, then each discovered version (its own string, shown by the value rule). */
    fun options(advanced: ServerMessage.AdvancedSettings?): List<ServerChoice> = buildList {
        val auto = if (advanced?.effectiveSource == AUTO_SOURCE && !advanced.effectiveVersion.isNullOrEmpty()) {
            tr("Auto — newest installed ({visibleValue})", "visibleValue" to LabelText.visibleValue(advanced.effectiveVersion))
        } else {
            tr("Auto — newest installed")
        }
        add(ServerChoice("", auto))
        add(ServerChoice("bundled", tr("Bundled (SDK)")))
        advanced?.discovered?.forEach { add(ServerChoice(it.version, LabelText.visibleValue(it.version))) }
    }.distinctBy { it.value }
}

/** The Metadata tab (settings-dialog.tsx:2257-2320). */
object MetadataRows {
    val GENERATION: String get() = tr("Metadata generation")
    val GENERATION_CAPTION: String get() = tr("Atomic one-shot LLM calls that draft session titles, branch names, commit messages, and PR title+body. Runs alongside the agent without interrupting the turn.")
    val enabled: ServerRow get() = ServerRow(
        ServerSetting.MetadataGenerationEnabled,
        tr("Enable metadata generation"),
        tr("When on, session titles, branches, commits, and PR drafts are produced automatically (or with your chosen provider in manual mode). When off, no LLM metadata runs."),
        tr("Master switch for v84 metadata generation. When off, no metadata LLM calls are made — the agent's own artifacts stand on their own. Default: on. Applies immediately."),
    )

    val SELECTION: String get() = tr("Provider selection")
    val SELECTION_CAPTION: String get() = tr("Automatic uses the built-in default candidate order. Manual lets you pick a specific provider/model to try first; if it is unavailable, the fallback list still applies.")
    val mode: ServerRow get() = ServerRow(
        ServerSetting.MetadataGenerationMode,
        tr("Mode"),
        tr("Automatic (default candidate order) or manual (your provider first)"),
        tr("When automatic (the default), candidates are tried in the built-in order. When manual, the provider/model below is tried first; if it fails, the rest of the fallback list still runs."),
    )
    val modes by perLanguage { listOf(ServerChoice("automatic", tr("Automatic")), ServerChoice("manual", tr("Manual"))) }

    val PROVIDER: String get() = tr("Provider / model")
    val PROVIDER_SELECT_TIP: String get() = tr("Flat key format is <providerId>:<modelId> (or just <providerId>). The chosen entry replaces only the FIRST entry of metadataGenerationProviders when mode is Manual.")
    val PROVIDER_TEXT_TIP: String get() = tr("Flat key format is <providerId>:<modelId> (or just <providerId>). When mode is Manual, this value is tried first; the rest of the fallback list still runs.")
    const val PROVIDER_PLACEHOLDER = "anthropic:claude-3-5-haiku-latest"

    fun providerSelectDescription(manual: Boolean) = if (manual) tr("Tried first; the fallback list still runs if this one fails") else tr("Only used when mode is Manual")
    fun providerTextDescription(manual: Boolean) = if (manual) tr("Flat key, e.g. anthropic:claude-3-5-haiku-latest") else tr("Only used when mode is Manual")

    /** settings-dialog.tsx:56 `MetadataProviderEntry`. */
    data class ProviderEntry(val provider: String, val model: String)

    /**
     * settings-dialog.tsx:58-76 `parseMetadataProviders`: the JSON-encoded fallback list, or null on
     * any shape error (the tab then offers the free-text row).
     */
    fun parseProviders(raw: String): List<ProviderEntry>? {
        if (raw.isEmpty()) return null
        val parsed = runCatching { TetherJson.parseToJsonElement(raw) }.getOrNull() as? JsonArray ?: return null
        val out = ArrayList<ProviderEntry>(parsed.size)
        for (item in parsed) {
            val entry = item as? JsonObject ?: return null
            val provider = (entry["provider"] as? JsonPrimitive)?.takeIf { it.isString && it.content.isNotEmpty() }?.content ?: return null
            val model = (entry["model"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
            out += ProviderEntry(provider, model)
        }
        return out.ifEmpty { null }
    }

    /** settings-dialog.tsx:78 `metadataProviderValue`. */
    fun providerValue(entry: ProviderEntry) = if (entry.model.isNotEmpty()) "${entry.provider}:${entry.model}" else entry.provider

    /**
     * The provider select's options (:2290-2296): Default order, a "Custom: …" row when the current
     * value is not in the list, then each entry. Server text is drawn by the label rule.
     */
    fun providerOptions(view: ServerSettingsView, providers: List<ProviderEntry>): List<ServerChoice> {
        val current = view.text(ServerSetting.MetadataGenerationProvider)
        val matches = current.isEmpty() || providers.any { providerValue(it) == current }
        return buildList {
            add(ServerChoice("", tr("Default order")))
            if (!matches) add(ServerChoice(current, tr("Custom: {value}", "value" to LabelText.label(current))))
            providers.forEach { add(ServerChoice(providerValue(it), "${LabelText.label(it.provider)} / ${LabelText.label(it.model).ifEmpty { tr("(default)") }}")) }
        }.distinctBy { it.value }
    }
}

/** Server-settings rows' shared words (settings-dialog.tsx:144-146). */
object ServerRowCopy {
    val SET_BY_ENV: String get() = tr("Managed by environment.")
    fun reveal(label: String) = tr("Reveal {label}", "label" to label)
    fun hide(label: String) = tr("Hide {label}", "label" to label)
}

/** The Engines tab (settings-dialog.tsx 887c222 :2107-2249), the web's words verbatim. */
object EngineRows {
    val TITLE: String get() = tr("Engines")
    val CAPTION: String get() = tr("Enable or disable headless engines. Toggling takes effect immediately — no restart.")
    val SCAN: String get() = tr("Scan again")

    /** While a scan is in flight (the web's key has no busy state; see [SCAN_TIMEOUT_MS]). */
    val SCANNING: String get() = tr("Scanning…")

    /** A scan whose reply never comes stops being busy after this (the wire corpus waits 60 s for one). */
    const val SCAN_TIMEOUT_MS = 60_000L

    val HOME: String get() = tr("Home")
    val COMMAND: String get() = tr("Command")
    val LAUNCH: String get() = tr("Launch command")
    val WRAPPER_LOG: String get() = tr("Wrapper log")
    val WRAPPER_LOG_CAPTION: String get() = tr("Absolute path to the launch command's log file. If Claude dies before any output, the error shows its last 10 lines. Empty turns it off.")
    const val WRAPPER_LOG_PLACEHOLDER = "/path/to/wrapper.log"
    val COMMAND_CAPTION: String get() = tr("CLI binary name or path")

    /** D3-48 (settings-dialog.tsx:2807-2826): the OpenCode Binary row (ASCII apostrophe, no final period). */
    val BINARY: String get() = tr("Binary")
    val BINARY_CAPTION: String get() = tr("Auto runs your own OpenCode 2.x (host first); Bundled runs Tether's own copy only")
    val BINARY_LABEL: String get() = tr("OpenCode binary")

    /** Options of the Binary select; "Custom command" only while the command is a custom value. */
    fun binaryOptions(command: String): List<ServerChoice> = buildList {
        add(ServerChoice("", tr("Auto \u2014 host first")))
        add(ServerChoice("bundled", tr("Bundled (@opencode/cli)")))
        if (command.isNotEmpty() && command != "bundled") add(ServerChoice("custom", tr("Custom command")))
    }
    fun binaryCaption(view: ServerSettingsView): String = if (view.forced(ServerSetting.OpencodeCommand)) ServerRowCopy.SET_BY_ENV else BINARY_CAPTION
    const val HOME_PLACEHOLDER = "/path/to/home"
    val DETECTED_HOME: String get() = tr("Detected home")

    val USE_DETECTED: String get() = tr("Use detected")

    /** The card's subtitle (:2145): `version · source`, "not found", or "scanning…" before any detection. */
    fun status(det: EngineDetection?): String = when {
        det == null -> tr("scanning…")
        det.found -> "${det.version?.let(LabelText::visibleValue) ?: tr("installed")} · ${EngineDetection.sourceLabel(det.source)}"
        else -> tr("not found")
    }

    /** The Engines list row's supporting line (settings-dialog.tsx:2342-2346): `version · source`, "Installed" with no version, "Not found", "Scanning…". */
    fun entityStatus(det: EngineDetection?): String = when {
        det == null -> SCANNING
        det.found -> "${det.version?.let(LabelText::visibleValue) ?: tr("Installed")} · ${EngineDetection.sourceLabel(det.source)}"
        else -> tr("Not found")
    }

    /** The home row's caption (:2164). */
    fun homeCaption(view: ServerSettingsView, engine: EngineCard): String = when {
        engine.home?.let(view::forced) == true -> ServerRowCopy.SET_BY_ENV
        view.needsHome(engine) -> tr("Required — set a directory before enabling")
        engine.homeOptional -> tr("Optional — defaults to your real HOME")
        else -> tr("Dedicated credential home")
    }

    fun commandCaption(view: ServerSettingsView, engine: EngineCard): String =
        if (view.forced(engine.command)) ServerRowCopy.SET_BY_ENV else COMMAND_CAPTION

    /** The switch's name (`aria-label`) and, as its state, the web's `title` (:2155). */
    fun switchLabel(engine: EngineCard) = tr("{engine} enabled", "engine" to engine.label)

    fun switchHint(view: ServerSettingsView, engine: EngineCard, enabled: Boolean): String = when {
        view.forced(ServerSetting.HeadlessModes) -> ServerRowCopy.SET_BY_ENV
        view.needsHome(engine) -> tr("Set a home directory first")
        enabled -> tr("Disable this engine")
        else -> tr("Enable this engine")
    }

    /** A field's label (`aria-label`, :2178 / :2210 / :2227). */
    fun fieldLabel(engine: EngineCard, setting: ServerSetting): String = when {
        setting == ServerSetting.ClaudeWrapperLogPath -> tr("Claude wrapper log")
        setting == engine.home -> tr("{engine} home", "engine" to engine.label)
        setting == engine.launch -> tr("{engine} launch command", "engine" to engine.label)
        else -> tr("{engine} command", "engine" to engine.label)
    }
}

/** Host config (settings-dialog.tsx 887c222 :2245-2251). */
object HostConfigRows {
    val TITLE: String get() = tr("Host config")
    val NOTE_LEAD: String get() = tr("Not the same as Claude account sync above: this links your ONE real host CLI into an ISOLATED engine home (relevant only when a dedicated home is configured, e.g. ")
    const val NOTE_CODE = "TETHER_CLAUDE_HOME"
    val NOTE_TAIL: String get() = tr("). Claude account sync instead shares plugins/skills/hooks/MCP servers BETWEEN your several real Claude accounts.")
    val shareHostConfig: ServerRow get() = ServerRow(
        ServerSetting.ShareHostConfig,
        tr("Share host config"),
        tr("Link an isolated engine home to your ONE real host CLI's skills, MCP servers, commands & agents"),
        tr("When on (default), a Tether session running in an ISOLATED engine home inherits the skills, MCP servers, slash commands and sub-agents from your own host CLI config (~/.claude, ~/.codex, ~/.config/opencode, ~/.reasonix) so it behaves like one in your terminal. Claude runs with your real HOME by default (issue #86) — no isolated home, so this is a no-op for Claude unless TETHER_CLAUDE_HOME opts back into one; the other engines keep dedicated homes with transcripts isolated there. Turn off for full isolation (e.g. Docker/sandboxed hosts). Requires restart. This is UNRELATED to Claude account sync above, which propagates config between your several separate Claude account identities, not between a host and an isolated home."),
    )
}
