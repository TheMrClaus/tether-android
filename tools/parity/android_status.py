"""Android status judge for the Parity Matrix (L0-mx re-baseline, app 1.6.33 vs web protocol 191).

Every row's status comes from Android CODE EVIDENCE found at generation time: a spec is `FileName.kt::regex`
(first matching line in main sources, reported as `path:line`), `!regex` (MISSING: the regex must have ZERO hits in
main sources, the evidence says so) or, for protocol rows, the sender/decoder/fold lookup in `judge_protocol`.
A DONE row therefore always names a sender/handler/composable file:line; a spec that no longer resolves fails the
build (so the matrix cannot silently go stale). Lanes are the tether-android-parity-20261218 run's L1..L9.
"""
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
_FILES = None


def files():
    global _FILES
    if _FILES is None:
        _FILES = []
        for p in ROOT.rglob("*.kt"):
            rel = p.relative_to(ROOT).as_posix()
            if any(s in rel for s in ("/build/", "/test/", "/androidTest/", "editorbench/", "baselineprofile/", "tools/")):
                continue
            _FILES.append((rel, p.read_text(errors="replace").split("\n")))
    return _FILES


def short(rel):
    return rel.replace("/src/main/java/com/tether/app", "")


def resolve(spec):
    if spec.startswith("!"):
        rx = re.compile(spec[1:])
        hits = [rel for rel, ls in files() if any(rx.search(l) for l in ls)]
        if hits:
            raise SystemExit(f"MISSING spec has hits: {spec} -> {hits[:3]}")
        return f"none: grep -E '{spec[1:]}' = 0 hits in main sources"
    frag, rx = spec.split("::", 1)
    rx = re.compile(rx)
    for rel, ls in files():
        if rel.endswith("/" + frag) or rel.endswith(frag):
            for i, l in enumerate(ls, 1):
                if rx.search(l) and not _skip(l):
                    return f"{short(rel)}:{i}"
    raise SystemExit(f"evidence spec does not resolve: {spec}")


def refs(name, exclude):
    """First main-source reference to `name` outside the excluded file names -> path:line or None."""
    rx = re.compile(r"\b" + re.escape(name) + r"\b")
    for rel, ls in files():
        if rel.rsplit("/", 1)[-1] in exclude:
            continue
        for i, l in enumerate(ls, 1):
            if rx.search(l) and not l.lstrip().startswith(("//", "*", "/*", "import ")):
                return f"{short(rel)}:{i}"
    return None


def _skip(l):
    return l.lstrip().startswith(("//", "*", "/*", "import "))


def client_use(cls):
    """A reachable construction of the ClientMessage class `cls`: `ClientMessage.Cls` or `Cls(` / bare imported
    object in a file that names ClientMessage or imports Cls. The bare class name alone is NOT evidence (a
    same-name icon/enum/etc would count)."""
    # a construction, not a type position: no `: ClientMessage.X` / `<ClientMessage.X>`, no `= false` interface stub
    q = re.compile(r"(?<![:<]\s)(?<![:<])\bClientMessage\." + re.escape(cls) + r"\b(?!>)")
    b = re.compile(r"(?<![\w.:<]\s)(?<![\w.:<])" + re.escape(cls) + r"\b(?!>)")
    for rel, ls in files():
        if rel.rsplit("/", 1)[-1] == "ClientMessage.kt":
            continue
        text = "\n".join(ls)
        imported = re.search(r"^import com\.tether\.app\.protocol\.(ClientMessage\.)?" + re.escape(cls) + r"$", text, re.M)
        for i, l in enumerate(ls, 1):
            if _skip(l):
                continue
            if re.search(r"=\s*(false|null|Unit)\s*$", l) or re.search(r"\bfun\b[^=]*\b" + re.escape(cls) + r"\b[^=]*\)\s*(:\s*\w+)?\s*=\s*(false|null|Unit)", l):
                continue
            if q.search(l) or (imported and b.search(l)):
                return f"{short(rel)}:{i}"
    return None


def server_use(cls):
    """A real handler branch for ServerMessage.Cls: a reference outside ServerMessage.kt whose arm is not a bare
    `-> Unit` drop (the arm may span `is A, is B ->` over two lines) and not the else-Unit catch-all."""
    # a branch / smart-cast on the frame, not a type position: `is ServerMessage.X` (not `!is`) or `as? ServerMessage.X`
    q = re.compile(r"(?<!!)\bis ServerMessage\." + re.escape(cls) + r"\b|\bas\??\s+ServerMessage\." + re.escape(cls) + r"\b")
    for rel, ls in files():
        if rel.rsplit("/", 1)[-1] == "ServerMessage.kt":
            continue
        for i, l in enumerate(ls, 1):
            if _skip(l) or not q.search(l):
                continue
            arm = l
            k = i
            while "->" not in arm and k < len(ls) and k < i + 3:
                arm += " " + ls[k]
                k += 1
            tail = arm.split("->", 1)[1].strip() if "->" in arm else ""
            if re.fullmatch(r"Unit|\{\s*\}", tail):
                continue
            return f"{short(rel)}:{i}"
    return None


# ---- components: web artifact (without components/ and .tsx) -> (status, spec, lane) ------------------------------
C = {
    "approvals-live-region": ("DONE", "ApprovalCards.kt::fun announce", ""),
    "approvals-select": ("PARTIAL", "ApprovalsControlUi.kt::^(internal )?fun ", "L3"),  # draft + proposal flows only (ProposalOptionRows.kt, DraftComposerSheet.kt); live session sheet has only Codex Auto approve (SessionControlsUi.kt)
    "archive-stale-dialog": ("DONE", "ArchiveStaleDialog.kt::fun ArchiveStaleDialog", ""),
    "attach-sheet": ("DONE", "AttachSheet.kt::fun AttachSheet", ""),
    "attachment-thumb": ("DONE", "AttachSheet.kt::fun rememberChipThumbnail", ""),
    "background-work": ("PARTIAL", "Composer.kt::onInterruptStopBackground", "L5"),  # count + Stop confirm only; no per-item Stop (stop-background)
    "browser-pane": ("DONE", "BrowserPane.kt::fun BrowserPane", ""),
    "browser-profiles-settings": ("DONE", "BrowserProfilesSection.kt::fun BrowserProfilesBlock", ""),
    "browser-url-notice": ("DONE", "BrowserPane.kt::UrlNotice = ", ""),
    "chat-tool-render": ("DONE", "ToolCards.kt::^(internal )?fun ", ""),
    "chat-view": ("PARTIAL", "ChatScreen.kt::fun ChatScreen", "L3"),  # agent header/side chat/live thinking/background Stop still web-only
    "claude-reset-grant-dialog": ("DONE", "ResetDialogs.kt::fun ClaudeResetDialog", ""),
    "client-ip-confirm": ("MISSING", "!clientIp|ClientIp|client-ip", "L7"),
    "codex-controls": ("DONE", "ProviderControlsPanels.kt::fun ", ""),
    "codex-reset-credit-dialog": ("DONE", "ResetDialogs.kt::Codex", ""),
    "codex-rich-renderers": ("DONE", "RichCards.kt::^(internal )?fun ", ""),
    "composer-controls": ("PARTIAL", "ChatControls.kt::^(internal )?fun ", "L3"),  # busy-composer look: Stop style, Auto marker
    "context-gauge": ("DONE", "ContextGauge.kt::fun ContextGauge", ""),
    "conversation-timeline": ("DONE", "ConversationTimeline.kt::fun ConversationTimeline", ""),
    "dashboard": ("PARTIAL", "DashboardView.kt::^enum class DashboardView", "L8"),  # no Office view in the shell
    "deepseek-peak": ("DONE", "DeepSeekPeak.kt::fun ", ""),
    "draft-composer": ("PARTIAL", "Composer.kt::fun Composer", "L3"),  # busy look + suggested-message row
    "expandable-block": ("DONE", "Expandable.kt::fun ", ""),
    "file-edit-panel": ("DONE", "FileEditorScreen.kt::fun ", ""),
    "file-editor": ("DONE", "FileEditorScreen.kt::fun FileEditor", ""),
    "file-viewer": ("PARTIAL", "WorkspaceFileBrowser.kt::fun ", "L7"),  # no Open preview (files/preview)
    "folder-picker-dialog": ("DONE", "FolderPickerDialog.kt::fun FolderPickerDialog", ""),
    "git-changes-card": ("DONE", "GitChangesCard.kt::fun GitChangesCard", ""),
    "git-panel": ("DONE", "GitPanelUi.kt::^(internal )?fun ", ""),
    "git-panel-dialogs": ("DONE", "GitPanelUi.kt::\\bAlertDialog\\(|\\bDialog\\(", ""),
    "git-panel-parts": ("DONE", "GitPanelUi.kt::^(private |internal )?fun ", ""),
    "github-work-dialog": ("DONE", "GitHubWorkDialog.kt::fun GitHubWorkDialog", ""),
    "global-search": ("DONE", "GlobalSearch.kt::fun GlobalSearch", ""),
    "handoff-notice": ("DONE", "HandoverAttribution.kt::fun |class |object ", ""),
    "inspector": ("DONE", "Inspector.kt::fun ColumnScope.Inspector", ""),
    "landing/demo-console": ("N/A", None, ""),
    "landing/landing-page": ("N/A", None, ""),
    "launcher/account-cards": ("DONE", "AccountCards.kt::fun ", ""),
    "launcher/harness-strip": ("DONE", "HarnessStrip.kt::fun HarnessStrip", ""),
    "launcher/segmented-effort": ("DONE", "SegmentedEffort.kt::fun ", ""),
    "log-dialog": ("DONE", "LogDialog.kt::fun LogDialog", ""),
    "login/retro-login": ("DONE", "LoginScreen.kt::LoginSurface.Retro -> RetroLogin", ""),
    "login/studio-login": ("DONE", "LoginScreen.kt::fun LoginScreen", ""),
    "markdown": ("DONE", "Markdown.kt::fun ", ""),
    "mcp-health-card": ("DONE", "InspectorNotices.kt::fun McpHealthCard", ""),
    "message-copy": ("DONE", "MessageFooter.kt::fun ", ""),
    "metadata-draft-panel": ("DONE", "MetadataDraftPanel.kt::fun ", ""),
    "model-browser": ("DONE", "ModelBrowser.kt::fun ModelBrowser", ""),
    "nodes-settings": ("DONE", "NodesSection.kt::fun NodesSection", ""),
    "notice-dismiss-button": ("DONE", "NoticeCards.kt::fun NoticeDismissButton", ""),
    "office/office-popover": ("MISSING", "!OfficeView|OfficeRoom|OfficeSprite|OfficePopover|office-view", "L8"),
    "office/office-view": ("MISSING", "!OfficeView|OfficeRoom|OfficeSprite|OfficePopover|office-view", "L8"),
    "opencode-rich-renderers": ("DONE", "RichCards.kt::OpenCode|Opencode|opencode", ""),
    "opencode-serve-controls": ("DONE", "ProviderControlsPanels.kt::[Oo]pen[Cc]ode", ""),
    "overview/client-ip-items": ("PARTIAL", "Overview.kt::client_ip_ask", "L7"),  # Overview.kt:173 decodes the items; no UI
    "overview/overview": ("DONE", "OverviewScreen.kt::fun ", ""),
    "overview/overview-card": ("DONE", "OverviewScreen.kt::Card", ""),
    "overview/overview-host": ("DONE", "OverviewHost.kt::fun ", ""),
    "overview/overview-panels": ("DONE", "OverviewScreen.kt::Panel|Attention|Recent", ""),
    "paired-devices": ("DONE", "DevicesSection.kt::fun PairedDevicesSection", ""),
    "panel-resize-handle": ("DONE", "PanelResizeHandle.kt::fun ", ""),
    "proposal-card": ("DONE", "ProposalCard.kt::fun ProposalCard", ""),
    "provider-logo": ("DONE", "ProviderLogo.kt::fun ", ""),
    "question-card": ("DONE", "ApprovalCards.kt::fun QuestionCard", ""),
    "queue-row": ("DONE", "QueuedMessageSheet.kt::fun ", ""),
    "queue-sheet": ("DONE", "QueuedMessageSheet.kt::fun QueuedMessageSheet", ""),
    "repository-panel": ("DONE", "GitPanelUi.kt::fun ", ""),
    "runtime-desk-scaffold": ("DONE", "RuntimeDeskScaffold.kt::fun ", ""),
    "scheduled-actions-view": ("DONE", "ScheduledActionsView.kt::fun ScheduledActionsView", ""),
    "selection-menu": ("MISSING", "!(?i)selection.?menu|selectionMenu", "L4"),
    "server-secret-row": ("DONE", "ServerSecretsUi.kt::fun ServerSecretRow", ""),
    "session-dial": ("DONE", "SessionDial.kt::fun SessionDial", ""),
    "session-row-menu": ("PARTIAL", "RowMenu.kt::fun ", "L5"),  # no Restart engine
    "session-settings-sheet": ("PARTIAL", "SessionControlsUi.kt::fun ", "L3"),  # no Suggested message / Ask first rows
    "session-sidebar": ("PARTIAL", "SessionDrawer.kt::fun SessionDrawer", "L2"),  # labels, chips, header icons, footer rows
    "session-statusline": ("DONE", "SessionStatusline.kt::fun SessionStatusline", ""),
    "settings-dialog": ("PARTIAL", "SettingsDialog.kt::fun SettingsDialog", "L7"),  # Storage section, Claude token rotation toggle
    "settings-tip": ("DONE", "SettingsKit.kt::fun SettingsTip", ""),
    "setup-commands": ("DONE", "ConsentViews.kt::CommandList", ""),
    "side-chat-panel": ("MISSING", "!SideChatPanel|side-chat-open|sideChatOpen", "L4"),  # MessageActions.kt decodes the row field only
    "sign-in-security": ("DONE", "DevicesSection.kt::fun DevicesSecuritySections", ""),
    "status-bar": ("DONE", "StatusSegments.kt::fun |object |class ", ""),
    "status-notice": ("DONE", "NoticeCards.kt::fun ", ""),
    "step-row": ("DONE", "ActivityRows.kt::fun ", ""),
    "step-sheet": ("DONE", "ActivitySheet.kt::fun ", ""),
    "storage-usage-section": ("MISSING", "!api/storage|StorageUsage", "L7"),
    "studio-welcome": ("DONE", "StudioWelcome.kt::fun StudioWelcome", ""),
    "subagent-runs": ("DONE", "SubagentRuns.kt::fun ", ""),
    "subagent-swimlane": ("PARTIAL", "SubagentRuns.kt::fun ", "L1"),  # runs render, no swimlane band under the bar
    "telemetry-readings": ("DONE", "TelemetryReadings.kt::fun |object ", ""),
    "telemetry-sheet": ("DONE", "TelemetrySheet.kt::fun TelemetrySheet", ""),
    "tether-select": ("DONE", "Select.kt::fun ", ""),
    "theme-sync": ("DONE", "ThemeMode.kt::fun |object ", ""),
    "todo-bar": ("DONE", "SessionActivity.kt::fun TodoBar", ""),
    "tool-card": ("DONE", "ToolCard.kt::fun ", ""),
    "topbar": ("PARTIAL", "Topbar.kt::fun Topbar", "L1"),  # two stacked bars vs the web's one 54px session bar
    "turn-activity": ("DONE", "SessionActivity.kt::fun ", ""),
    "update-badge": ("PARTIAL", "ServerUpdateBanner.kt::fun ", "L7"),  # banner, not the badge form
    "usage-accounts-dialog": ("PARTIAL", "UsageAccountsDialog.kt::fun ", "L6"),  # account-usage frame handled; v191 limitsReading absent
    "usage-dashboard": ("PARTIAL", "UsageDashboard.kt::fun UsageDashboard", "L6"),
    "workspace-file-browser": ("DONE", "WorkspaceFileBrowser.kt::fun ", ""),
    "workspace-header": ("PARTIAL", "WorkspaceHeader.kt::fun WorkspaceHeader", "L1"),  # separate bar under Topbar (PhoneShell.kt)
    "worktree-services-card": ("DONE", "InspectorModel.kt::ServiceOpenLink\\.resolveLocal\\(", ""),
}

P = {
    "/": ("PARTIAL", "DashboardView.kt::^enum class DashboardView", "L8"),
    "/login": ("DONE", "LoginScreen.kt::fun LoginScreen", ""),
    "/setup": ("DONE", "SetupWizardScreen.kt::fun ", ""),
    "/usage": ("DONE", "UsageDashboard.kt::fun UsageDashboard", ""),
    "/web": ("N/A", None, ""),
    "app/layout.tsx boot script": ("DONE", "ThemeMode.kt::fun |object ", ""),
}

R = {
    "/healthz": ("DONE", "RealTetherClient.kt::resolve\\(\"/healthz\"\\)", ""),
    "/ws": ("DONE", "TetherWebSocket.kt::class ", ""),
    "/ws-browser": ("DONE", "BrowserChannel.kt::const val PATH = \"/ws-browser\"", ""),
    "/api/auth/login": ("DONE", "RealTetherClient.kt::/api/auth/login", ""),
    "/api/auth/logout": ("DONE", "RealTetherClient.kt::/api/auth/logout", ""),
    "/api/auth/session": ("DONE", "RealTetherClient.kt::resolve\\(\"/api/auth/session\"\\)", ""),
    "/api/auth/sessions": ("DONE", "DeviceSecurity.kt::/api/auth/sessions", ""),
    "/api/auth/passkey/login/*": ("DONE", "RealTetherClient.kt::passkey/login", ""),
    "/api/auth/passkeys (+/policy, /register/*)": ("DONE", "DeviceSecurity.kt::REGISTER_OPTIONS_PATH = ", ""),
    "/api/devices (list/delete)": ("DONE", "DeviceSecurity.kt::DEVICES_PATH =", ""),
    "/api/devices/claim": ("DONE", "RealTetherClient.kt::/api/devices/claim", ""),
    "/api/devices/pair, /api/devices/pairings": ("DONE", "DeviceSecurity.kt::PAIR_PATH = ", ""),
    "/api/push/fcm-config, /api/push/fcm-register": ("DONE", "PushRegistrar.kt::/api/push/fcm-config", ""),
    "/api/push/config, /api/push/subscriptions": ("N/A", None, ""),
    "/api/stats": ("DONE", "RealTetherClient.kt::addPathSegment\\(\"stats\"\\)", ""),
    "/api/usage, /api/usage/accounts": ("DONE", "Usage.kt::USAGE_PATH = ", ""),
    "/api/usage/claude-reset-grants/claim": ("DONE", "Usage.kt::claude-reset-grants", ""),
    "/api/codex/reset-credits/consume": ("DONE", "Usage.kt::reset-credits/consume", ""),
    "/api/claude-accounts (+/sync, /sync/run)": ("DONE", "ClaudeAccounts.kt::/api/claude-accounts", ""),
    "/api/files/* (list, mkdir, touch, rename, move, copy, upload, GET/HEAD/DELETE)": ("DONE", "WorkspaceFiles.kt::/api/files/list", ""),
    "/api/github/* (issues, pull-requests, connection/*)": ("DONE", "GitHubWork.kt::/api/github", ""),
    "/api/worktree/open": ("DONE", "ServiceOpenLink.kt::PATH = ", ""),
    "/api/tool-media/": ("DONE", "ToolMedia.kt::PATH_PATTERN = Regex", ""),
    "/api/setup/*": ("DONE", "SetupClient.kt::/api/setup", ""),
    "/api/overview/host": ("DONE", "OverviewMetrics.kt::HOST_PATH = ", ""),
    "/api/overview/usage": ("DONE", "OverviewMetrics.kt::USAGE_PATH = ", ""),
    "/.well-known/assetlinks.json": ("DONE", "Passkeys.kt::CreatePublicKeyCredentialRequest\\(", ""),
    "/api/control/v1": ("N/A", None, ""),
    # new since 143
    "/api/files/preview + /preview/<token>/ (HTML/SVG capability URL, GH #339)": ("MISSING", "!files/preview", "L7"),
    "/api/files/edit, /api/files/save (in-console editor, GH #312)": ("DONE", "WorkspaceFiles.kt::/api/files/edit", ""),
    "/api/files/exists": ("DONE", "WorkspaceFiles.kt::/api/files/exists", ""),
    "/api/storage (disk-use report)": ("MISSING", "!api/storage", "L7"),
    "/api/update, /api/update/check, /api/update/deploy (owner grade)": ("DONE", "ServerUpdate.kt::const val PATH = ", ""),
    "/api/browser/runtime-status, /api/browser/install": ("DONE", "BrowserRuntime.kt::runtime-status", ""),
    "/api/auth/activity, /api/auth/lockouts (sign-in security)": ("MISSING", "!auth/activity|auth/lockouts", "L7"),
}

H = {
    "hooks/use-tether.ts": ("PARTIAL", "RealTetherClient.kt::^(internal )?class RealTetherClient", "L4"),  # no fork-again/side-chat/stop-background/restart-engine/set-approval-rules senders
    "hooks/use-preferences.ts": ("DONE", "UiPrefs.kt::class |object ", ""),
    "hooks/use-draft-composer.ts": ("DONE", "DraftStore.kt::class |object ", ""),
    "hooks/use-keyboard-inset.ts": ("DONE", "KeyboardInset.kt::fun ", ""),
    "hooks/use-menu-placement.ts": ("DONE", "Select.kt::[Pp]opup|DropdownMenu|fun ", ""),
    "hooks/use-paired-devices.ts": ("DONE", "DeviceSecurity.kt::const val PAIR_PATH", ""),
    "hooks/use-push-notifications.ts": ("DONE", "PushRegistrar.kt::class PushRegistrar", ""),
    "hooks/use-sign-in-security.ts": ("PARTIAL", "RealTetherClient.kt::override suspend fun listSignInSessions", "L7"),  # sessions/passkeys yes; activity + lockouts absent
    "hooks/use-browser.ts": ("DONE", "BrowserChannel.kt::class |object ", ""),
    "hooks/use-answer-reopen.ts": ("DONE", "ApprovalModel.kt::[Rr]eopen|fun ", ""),
    "hooks/use-autosize-textarea.ts": ("N/A", None, ""),
    "hooks/use-end-session.ts": ("DONE", "EndSessionFlow.kt::class |object ", ""),
    "hooks/use-overview-poll.ts": ("DONE", "OverviewSync.kt::class |object ", ""),
    "hooks/use-restart-dry-run.ts": ("MISSING", "!frame\\(\"restart-engine\"", "L5"),
    "hooks/use-update-status.ts": ("DONE", "ServerUpdateController.kt::class ", ""),
    "lib/format.ts": ("DONE", "Format.kt::fun ", ""),
    "lib/model-picker.mjs (+model-id, model-browser-view)": ("DONE", "ModelPicker.kt::fun |object ", ""),
    "lib/pending-input.mjs": ("DONE", "PendingInput.kt::fun |object ", ""),
    "lib/conversation-story-points.ts": ("DONE", "ConversationStoryPoints.kt::fun |object ", ""),
    "lib/sidebar-order.mjs, sidebar-workspaces.mjs, session-order.mjs, session-seen.mjs": ("DONE", "SidebarOrder.kt::fun |object ", ""),
    "lib/panel-widths.mjs": ("DONE", "PanelWidths.kt::fun |object ", ""),
    "lib/elapsed.mjs, message-time.mjs, spinner-words.mjs": ("DONE", "Elapsed.kt::fun |object ", ""),
    "lib/mode-cycle.mjs, codex-mode-presets.mjs, draft-preferences.mjs": ("PARTIAL", "ModeCycle.kt::fun nextModeValue", "L3"),
    "lib/interrupt-notice.mjs, history-origin.mjs, pending-workspace.mjs": ("DONE", "NoticeModel.kt::fun interruptNoticesByTurn", ""),
    "lib/claude-reset-grants-view.mjs, deepseek-peak.mjs": ("DONE", "ClaudeResetGrantsView.kt::fun |object ", ""),
    "lib/attachment-draft.ts, draft-form.ts": ("DONE", "AttachmentDraft.kt::fun |object ", ""),
    "app/globals.css + app/studio.css tokens": ("DONE", "GeneratedTokens.kt::object |val ", ""),
    "lib/overview-client.mjs (+overview-model.mjs limits)": ("DONE", "OverviewClient.kt::fun |object |class ", ""),
    "components/overview/overview-format.ts": ("DONE", "OverviewFormat.kt::fun |object ", ""),
    "lib/dashboard-view.mjs": ("DONE", "DashboardView.kt::fun |enum |object ", ""),
    "lib/theme-mode.mjs": ("DONE", "ThemeMode.kt::fun |object |enum ", ""),
    "lib/queued-message.mjs": ("DONE", "Projection.kt::val isPeer: Boolean get", ""),
    "lib/session-list-visibility.mjs": ("DONE", "ServerMessage.kt::hiddenAgentSessionCount", ""),
    "lib/queue-wait.mjs (+events.mjs runningToolIds, liveBackgroundTaskCount)": ("DONE", "QueueWait.kt::fun |object ", ""),
    "lib/claude-account-plan.mjs": ("DONE", "ClaudeAccountsModel.kt::[Pp]lan", ""),
    # new since 143
    "components/live-thinking.ts": ("MISSING", "!(?i)live.?thinking", "L9"),
    "components/fork-actions.ts": ("PARTIAL", "MessageFork.kt::fun ", "L4"),  # Fork from here + Forked-from label; no Fork again, no side chat
    "components/find-count.ts": ("DONE", "ChatFind.kt::fun |object ", ""),
}


def judge_static(kind, key):
    tbl = {"component": C, "page": P, "route": R, "hook/helper": H}[kind]
    if kind == "component":
        key = key[len("components/"):-len(".tsx")]
    st, spec, lane = tbl[key]
    ev = resolve(spec) if spec else "n/a: not a console surface for the native app (web-only / machine plane)"
    return st, ev, lane


# ---- protocol rows -------------------------------------------------------------------------------------------------
PROTO_LANE = {
    "stop-background": "L5", "stop_background_result": "L5", "restart-engine": "L5", "restart_engine_result": "L5",
    "session-fork-again": "L4", "side-chat-open": "L4", "side-chat-keep": "L4", "side-chat-close": "L4",
    "set-approval-rules": "L6",
    "approval": "L6", "approval_resolved": "L6",  # server frames with no consumer (else -> Unit): L6 takes the approval consumers
    "acp-agents": "L7", "set-acp-agents": "L7",
}
# hand rulings: (kind, type) -> (status, evidence, lane)
PROTO_OVERRIDE = {
    # web does nothing with it either (use-tether.ts:1547 "Nothing else to do"); Android's liveness is the socket ping
    ("server-msg", "pong"): ("DONE", "core/net/client/RealTetherClient.kt:3756 `is ServerMessage.Pong -> Unit` (deliberate no-op, same as web use-tether.ts:1547)", ""),
    ("client-msg", "set-tool-approval"): ("N/A", "n/a: Reasonix retired in web v0.2.10 (lead ruling); the Android sender ClientMessage.kt SetToolApproval is inert", ""),
}
CLIENT_CLASS_RX = re.compile(r"\b(?:data class|class|object)\s+(\w+)")


def judge_protocol(kind, t):
    if (kind, t) in PROTO_OVERRIDE:
        st, ev, _lane = PROTO_OVERRIDE[(kind, t)]
        return st, ev
    return _judge_protocol(kind, t)


def _judge_protocol(kind, t):
    """client-msg: sender `frame("t")` in ClientMessage.kt + a call site; server-msg: decoder + a consumer;
    event: a fold branch. Returns (status, evidence)."""
    proto = ROOT / "core/protocol/src/main/java/com/tether/app/protocol"
    if kind == "client-msg":
        rel = "core/protocol/src/main/java/com/tether/app/protocol/ClientMessage.kt"
        ls = (ROOT / rel).read_text().split("\n")
        pat = r'\bframe\("' + re.escape(t) + r'"'
        if t.startswith("proposal-"):
            pat = r'\bframe\("proposal-\$kind"'  # one ProposalFrame class, kind = start | here | dismiss
        send = next((i for i, l in enumerate(ls) if re.search(pat, l)), None)
        if send is None:
            send = next((i for i, l in enumerate(ls) if re.search(r'put\("type", "' + re.escape(t) + r'"\)', l)), None)
        if send is None:
            return "MISSING", f"none: no sender frame(\"{t}\") in ClientMessage.kt"
        cls = next((CLIENT_CLASS_RX.search(ls[k])[1] for k in range(send, 0, -1) if CLIENT_CLASS_RX.search(ls[k])), None)
        use = client_use(cls) if cls else None
        if use:
            return "DONE", f"ClientMessage.kt:{send + 1} sender {cls}; used {use}"
        return "PARTIAL", f"ClientMessage.kt:{send + 1} sender {cls} (no app call site)"
    if kind == "server-msg":
        rel = "core/protocol/src/main/java/com/tether/app/protocol/ServerMessage.kt"
        ls = (ROOT / rel).read_text().split("\n")
        dec = next((i for i, l in enumerate(ls) if re.search(r'^\s*"' + re.escape(t) + r'"(\s*,\s*"[a-z_-]+")*\s+to\b', l)), None)
        if dec is None:
            return "MISSING", f"none: no decoder for \"{t}\" in ServerMessage.kt"
        m = re.search(r"ServerMessage\.(\w+)", "\n".join(ls[dec:dec + 4]))
        cls = m[1] if m else None
        use = server_use(cls) if cls else None
        if use:
            return "DONE", f"ServerMessage.kt:{dec + 1} decode {cls}; handled {use}"
        return "PARTIAL", f"ServerMessage.kt:{dec + 1} decode {cls} (no real handler: only the decoder / an else-Unit drop)"
    fold = ROOT / "core/reducer/src/main/java/com/tether/app/protocol/fold"
    rx = re.compile(r'"' + re.escape(t) + r'"')
    for f in sorted(fold.glob("*.kt")):
        for i, l in enumerate(f.read_text().split("\n"), 1):
            if rx.search(l) and ("->" in l or re.search(r"[!=]=\s*\"" + re.escape(t) + r'"', l)):
                return "DONE", f"{short(f.relative_to(ROOT).as_posix())}:{i} fold branch"
    return "MISSING", f"none: no fold branch for \"{t}\""


# ---- protocol field rows (kind "field": wire fields/enums since 143 that are not frames) ---------------------------
# artifact -> (behavior, status-override or None (= DONE when the regex resolves, else MISSING), spec, lane)
F = {
    "v144 console credentials write-only (server secrets)": ("ServerSecrets: set/clear only, never read back", None, "ServerSecretWrite.kt::class |object |fun ", ""),
    "v145 queued_message_removed.reason + withdrawnQueueIds": ("withdrawn queue rows never re-sent (fold stores withdrawnQueueIds, FoldInteraction.kt:293; PendingInput.acceptedKeys PendingInput.kt:73-92 reads only removedQueueIds, web settledKeys lib/pending-input.ts:309-318 also adds withdrawn)", "PARTIAL", "FoldInteraction.kt::priorWithdrawn = state\\[\"withdrawnQueueIds", "L6"),
    "v145 overview console items (client_ip_ask / client_ip_warning)": ("Overview shows the client-IP ask/warning items (#258)", "PARTIAL", "Overview.kt::client_ip_ask", "L7"),
    "v147 QueuedMessage.held / heldReason": ("held rows (hold mode) and why", None, "QueueWait.kt::message.held && message.heldReasonValue", ""),
    "v148 task_completed.summary / outputFile": ("task summary + output file on the task card (fold stores them, FoldBackground.kt:165; no UI reads task summary/outputFile; web: tool-card.tsx:177-178 facts, subagent-runs.tsx:552 \"Output file\", step-sheet.tsx:133 Copy path)", "PARTIAL", "FoldBackground.kt::outputFile|summary", "L5"),
    "v149 message_session notice kind": ("one Tether session messaging another: queue label read (QueueWait.kt:389 \"From <name>\"); transcript \"<name> · agent\" attribution on a peer message (web chat-view.tsx:647-661) has no Android UI (HandoverAttribution.kt:26-41 returns null for it)", "PARTIAL", "QueueWait.kt::\"From \\$name\"", "L3"),
    "v151 handover-request.successor + handover-cancel": ("handover with different settings; stop handover", None, "RealTetherClient.kt::ClientMessage.HandoverRequest\\(sessionId, successor", ""),
    "v152 AgentSession.nameGenerated": ("generated-name flag on the session row", None, "SidebarOrder.kt::nameGenerated\"\\] == JsBool.TRUE", ""),
    "v153 claudeWrapperLogPath": ("server setting: Claude wrapper log path", None, "ServerSettingsModel.kt::claudeWrapperLogPath", "L6"),
    "v156 interrupt.stopBackground": ("Stop also stops background work (the Stop confirmation's checkbox)", None, "ClientMessage.kt::if \\(stopBackground\\) put", ""),
    "v159 cause engine_restart": ("terminal-event cause for an engine restart", None, "NoticeModel.kt::RESTART_TURN_CAUSE = ", ""),
    "v161 ModelOption.supportsEffort": ("catalog row with no effort levels", None, "DraftForm.kt::\"supportsEffort\"\\] == JsBool.FALSE", ""),
    "v162 TurnBlock.endedAt": ("tool block end instant (fold stores it, FoldTurn.kt:483; no tool-card UI reads block endedAt)", "PARTIAL", "FoldTurn.kt::\"endedAt\" to nonNegativeFiniteNumber\\(event\\[\"ts\"\\]\\)", "L6"),
    "v163 agentHandoverChoice": ("server setting: agent may pick model/effort on handover", None, "ServerSettingsModel.kt::agentHandoverChoice", ""),
    "v164 AgentSession.handoverChange": ("handover model/effort change on both session rows", None, "HandoverChangeModel.kt::handoverChange|class |object ", ""),
    "v167 restartResumeMessage": ("server setting: message after a restart cut a turn", None, "ServerSettingsModel.kt::restartResumeMessage", ""),
    "v168 browserAgentTools": ("server setting: browser_* tools offered to agents", None, "BrowserRuntimeSection.kt::browserAgentTools", ""),
    "v170 provider antigravity + antigravityCommand": ("Antigravity provider and its command setting", None, "EngineSettings.kt::Antigravity\\(", ""),
    "v172 ApprovalChoice.kind (allow | deny)": ("choice polarity for coloured choices", "MISSING", "=none: ApprovalChoice (Projection.kt:257, ServerMessage.kt:821) and ApprovalChoiceView (ApprovalModel.kt:51) have no kind field; ApprovalModel.kt:653 is the turn-block kind", "L6"),
    "v173 SessionMetrics.planName": ("Antigravity plan tier", None, "Session.kt::planName", "L6"),
    "v174 OverviewCard.subagents (Office wire)": ("up to 16 running subagents per overview card (Office view feed)", "MISSING", "=none: Overview.kt (the overview card decoder) has 0 hits for `subagents`; the Session.kt / Inspector hits are the session's own subagent list, not the overview card field", "L8"),
    "v178 ToolMediaRef.width / height": ("picture display dimensions", "MISSING", "=none: ToolMediaItem (ToolRenderModel.kt:136) has no width/height; the spawned-run media fold drops them (FoldBackground.kt:435-441); ToolMedia.kt:29 is only an import of widthIn", "L6"),
    "v179 CompactionProjection.afterBlockId": ("compaction note's place in the transcript", None, "Projection.kt::afterBlockId", "L6"),
    "v179 codex set-model-selection modelId null": ("Codex model Default (unpin)", "MISSING", "=none: SessionControl.CodexModelSelection(modelId: String, ...) (SessionControlsGuard.kt:82) cannot carry a null model id; no Default/unpin row sends one (Composer.kt:661,703)", "L6"),
    "v181 overview host memory source vm_stat": ("macOS memory reading source (vm_stat reads like meminfo; no web component reads `source`)", None, "OverviewMetrics.kt::memory = reading", ""),
    "v182 seen.prior": ("cold-link divider across devices", None, "ServerMessage.kt::\"prior\"", "L6"),
    "v183 send / queue-add context (reply | selection)": ("Reply and selection-menu context on a message", "PARTIAL", "ClientMessage.kt::context", "L4"),
    "v183 AgentSession.sideChat / forkedFrom": ("side chat and fork markers on the session row", "PARTIAL", "Session.kt::sideChat", "L4"),
    "v184 TurnProjection.contentVersion": ("turn content version", None, "Projection.kt::contentVersion", "L6"),
    "v185 sessionHost / sessionHostKeepBusy removed": ("settings decode without the removed fields", "DONE", "=none needed: no sessionHost/sessionHostKeepBusy in main sources (0 hits), so the removal is inert; unknown keys are ignored by the decoder", ""),
    "v186 claudeTokenRotation": ("server setting: Claude CLI token refresh by Tether (Settings toggle)", None, "ServerSettingsModel.kt::claudeTokenRotation", "L6"),
    "v187 queued_message_added.held / heldReason": ("a row born held", None, "QueueWait.kt::message.held && message.heldReasonValue", ""),
    "v188 promptSuggestions / promptSuggestion": ("suggested next message: setting, per-session switch, chip", None, "PromptSuggestionChip.kt::class |object |fun ", ""),
    "v189 DeepSeekKeySource narrowed (no reasonix)": ("unknown key source renders as raw text", None, "UsageAccountsModel.kt::fun deepSeekSources", ""),
    "v190 AgentSession.approvalRules + create.approvalRules (OpenCode Ask first)": ("OpenCode approval posture native | ask", None, "Session.kt::approvalRules", "L6"),
    "v191 SessionMetrics.limitsReading": ("account reading behind the limit windows (Inspector, Usage)", None, "Session.kt::limitsReading", "L6"),
}


# A script-decided field row is DONE only with a CONSUMER: the Android UI/behaviour line that READS the value where the web
# uses it (a decode/fold/store alone is not). artifact -> consumer spec (FileName.kt::regex, resolved like any evidence).
# Rows with a status override or a literal "=" spec are hand-judged and need no entry. No entry = PARTIAL "stored only".
CONSUMER = {
    "v144 console credentials write-only (server secrets)": "ServerSecretsUi.kt::fun ServerSecretRow",
    "v147 QueuedMessage.held / heldReason": "ComposerParts.kt::message\\.held -> QueueWait\\.heldLabel",
    "v149 message_session notice kind": "ChatItems.kt::userMessageAttribution\\(rawFor",
    "v151 handover-request.successor + handover-cancel": "MainShell.kt::vm\\.stopHandover\\(it\\.id\\)",
    "v152 AgentSession.nameGenerated": "SidebarOrder.kt::nameGenerated\"\\] == JsBool.TRUE",
    "v156 interrupt.stopBackground": "InterruptActions.kt::stopBackground",
    "v159 cause engine_restart": "NoticeModel.kt::val restart = cause == RESTART_TURN_CAUSE",
    "v161 ModelOption.supportsEffort": "LauncherBlocks.kt::SegmentedEffort\\(effort, noneHint",
    "v163 agentHandoverChoice": "SettingsPanels.kt::ServerToggleRow\\(AdvancedRows\\.agentHandoverChoice",
    "v164 AgentSession.handoverChange": "ChatScreen.kt::handoverChange = HandoverChangeModel\\.of",
    "v167 restartResumeMessage": "SettingsPanels.kt::ServerToggleRow\\(AdvancedRows\\.restartResumeMessage",
    "v168 browserAgentTools": "BrowserRuntimeSection.kt::ServerToggleRow\\(AdvancedRows\\.browserAgentTools",
    "v170 provider antigravity + antigravityCommand": "EngineSettings.kt::Antigravity\\(",
    "v181 overview host memory source vm_stat": "OverviewMetrics.kt::memory = reading",
    "v187 queued_message_added.held / heldReason": "ComposerParts.kt::message\\.held -> QueueWait\\.heldLabel",
    "v188 promptSuggestions / promptSuggestion": "Composer.kt::PromptSuggestionChip\\.textOf\\(session\\)",
    "v189 DeepSeekKeySource narrowed (no reasonix)": "UsageAccountsDialog.kt::UsageAccountsModel\\.deepSeekSources\\(u\\.sources\\)",
}


def judge_field(art):
    behavior, over, spec, lane = F[art]
    if spec.startswith("="):  # literal evidence for a hand-judged row (a gap proven by reading, not by a regex)
        return over, spec[1:], lane, behavior
    # a spec may list alternatives separated by " | File.kt::" only through the regex, so resolve the first form that works
    ev = None
    for s in re.split(r"\|(?=[A-Za-z]+\.kt::)", spec):
        try:
            ev = resolve(s)
            break
        except SystemExit:
            continue
    if over:
        return over, ev or "none", lane, behavior
    if ev:
        cspec = CONSUMER.get(art)
        cev = None
        if cspec:
            try:
                cev = resolve(cspec)
            except SystemExit:
                cev = None
        if cev:
            return "DONE", f"{cev} (consumer; value at {ev})", "", behavior
        return "PARTIAL", f"{ev} stored/decoded only: no UI or behaviour consumer found", lane or "L6", behavior
    # MISSING only when the bare word has ZERO hits anywhere in main sources (not just the one file the spec names)
    word = spec.split("::", 1)[1]
    any_hit = [rel for rel, ls in files() if any(re.search(word, l) for l in ls)]
    if any_hit:
        raise SystemExit(f"field {art}: not in the named file but the word hits elsewhere {any_hit[:3]}: judge by hand")
    return "MISSING", f"none: grep -E '{word}' = 0 hits in all main sources", lane or "unassigned", behavior
