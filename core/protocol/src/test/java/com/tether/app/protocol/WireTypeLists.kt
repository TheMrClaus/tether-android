package com.tether.app.protocol

/**
 * The v143 TS unions' discriminator sets, checked in so CI (no tether checkout)
 * can verify type coverage. They are derived from docs/parity/matrix.json (kind
 * `server-msg` / `client-msg`, 43 + 69 rows), which tools/parity/build-matrix.py
 * generates from tether lib/protocol.ts at PARITY_BASE (T15.8: 887c222, v137; the
 * v131 Overview frames joined the matrix then). v132-v140 added no message types; v141 (#244) added
 * `archive-stale` / `archive-stale-result`, v143 (#241) `archive-inspect` / `archive-preview` and v144 `server-settings-result`
 * ([SINCE_PARITY_BASE_SERVER], [SINCE_PARITY_BASE_CLIENT], both empty since the wire corpus moved to 19c56e25 / v152).
 * v146 added the client frame `set-tool-approval` (W48; a hand row in matrix.json).
 * WireConformanceTest re-checks these against matrix.json, and against
 * lib/protocol.ts itself when TETHER_PROTOCOL_TS points at one.
 */
object WireTypeLists {
    val SERVER_TYPES: Set<String> = setOf(
        "acp-agents", "advanced-settings", "approval", "approval_resolved", "change-request",
        "codex-control-result", "codex-controls", "created", "directories", "error", "event",
        "git-diff-file", "global-search-results", "handoff-brief", "histories", "interrupt_result",
        "log", "metadata-draft-error", "metadata-draft-result", "node-result", "nodes",
        "opencode-control-result", "opencode-controls", "pong", "providers", "providers-snapshot",
        "ready", "scheduled-actions", "search-results", "seen", "server-settings", "session",
        "session-controls", "session-order", "snapshot", "turns-detail", "version_mismatch",
        "worktree-diff", "worktree-logs", "worktree-scripts", "worktree-source",
        // v141 / v143 / v144 (after PARITY_BASE)
        "archive-preview", "archive-stale-result", "server-settings-result",
        // v131 (opt-in Overview feed)
        "overview-delta", "overview-snapshot",
        // v154 (tether-android#6): the agent supervisor's down/up; not in the 19c56e25 corpus or the matrix
        "supervisor_status",
        // v165 (steer a queued message)
        "queue_steer_result",
        // v157 / v158 (stop one background row, restart the engine)
        "stop_background_result", "restart_engine_result",
        // v193 (W122 DMN-4: stop the programs a session started)
        "stop_session_programs_result",
        // v171 (named browser profiles)
        "browser_profiles",
        // v177 (the git panel)
        "git-status", "git-branches", "git-hunks", "git-result",
        // v191 (GH #346: an account's stored usage reading changed)
        "account-usage",
    )

    val CLIENT_TYPES: Set<String> = setOf(
        "acp-agents", "advanced-settings", "approval", "archive", "archive-inspect", "archive-stale", "attach", "background-command",
        "browse", "change-request", "codex-control-action", "codex-controls", "create",
        "create-folder", "detect-engines", "discover", "dismiss-notice", "fetch-turns",
        "git-diff-file", "global-search", "handoff", "handoff-brief", "handover-cancel", "handover-request", "hello", "interrupt", "kill",
        "mark-seen", "metadata-draft-request", "node-add", "node-probe", "node-remove",
        "opencode-control-action", "opencode-controls", "pin", "ping", "providers",
        "providers-snapshot", "question", "queue-add", "queue-edit", "queue-remove",
        "rate-limit-resume", "refresh-providers", "rename", "resume", "run-command",
        "schedule-control", "schedule-create", "schedule-update", "scheduled-actions", "search",
        "send", "server-settings", "session-controls", "set-acp-agents", "set-advanced-settings",
        "set-auto-continue-on-limit", "set-fast-mode", "set-mode", "set-model", "set-providers",
        "set-reasoning-effort", "set-server-settings", "set-session-order", "set-tool-approval", "stop-command",
        "worktree-diff", "worktree-inspect", "worktree-logs", "worktree-script", "worktree-scripts",
        // v131 (opt-in Overview feed)
        "overview-subscribe", "overview-unsubscribe",
        // v165 (steer a queued message)
        "queue-steer",
        // v171 (named browser profiles)
        "browser-profiles",
        // v175 (new-session proposal card)
        "proposal-start", "proposal-here", "proposal-dismiss",
        // v177 (the git panel)
        "git-status", "git-branches", "git-hunks", "git-write", "git-stop",
        // v183 (Fork from here)
        "session-fork", "session-fork-again", "side-chat-open", "side-chat-keep", "side-chat-close",
        // v188 (suggested next message)
        "set-prompt-suggestions",
        // v190 (Ask first, per session)
        "set-approval-rules",
        // v157 / v158 (stop one background row, restart the engine)
        "stop-background", "restart-engine",
        // v193 (W122 DMN-4: stop the programs a session started)
        "stop-session-programs",
    )

    /**
     * Types added after the reducer/helpers base (887c222): none now. The wire corpus is re-vendored at 19c56e25 (v152), which
     * carries them all (W48), so both SINCE_PARITY_BASE_* sets are empty and stay as the hook for the next re-vendor.
     */
    val SINCE_PARITY_BASE_SERVER: Set<String> = setOf("supervisor_status", "queue_steer_result", "stop_background_result", "restart_engine_result", "browser_profiles", "git-status", "git-branches", "git-hunks", "git-result", "account-usage", "stop_session_programs_result")
    /**
     * Server types newer than docs/parity/matrix.json: none since the matrix was re-baselined at PROTOCOL 191 (PR #38); the hook
     * stays for the next lag.
     */
    val SINCE_MATRIX_SERVER: Set<String> = emptySet()

    val SINCE_PARITY_BASE_CLIENT: Set<String> = setOf("queue-steer", "stop-background", "restart-engine", "browser-profiles", "proposal-start", "proposal-here", "proposal-dismiss", "git-status", "git-branches", "git-hunks", "git-write", "git-stop", "session-fork", "session-fork-again", "side-chat-open", "side-chat-keep", "side-chat-close", "set-prompt-suggestions", "set-approval-rules", "stop-session-programs")

    /** Client types newer than docs/parity/matrix.json: none at PROTOCOL 191; the hook stays. */
    val SINCE_MATRIX_CLIENT: Set<String> = emptySet()
}
