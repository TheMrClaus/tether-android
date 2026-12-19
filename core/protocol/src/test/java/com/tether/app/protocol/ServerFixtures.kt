package com.tether.app.protocol

/**
 * Hand-authored frames for the server types the corpus cannot contain
 * (parity-corpus/wire/manifest.json `serverTypesMissing`), written from the
 * lib/protocol.ts shapes:
 *  - `approval` / `approval_resolved`: declared in ServerMessage but never sent by
 *    server.mjs at 7d65611 (approvals arrive as `event` frames);
 *  - `acp-agents`: retired server-side (the request is answered with `error`);
 *  - `overview-snapshot` / `overview-delta` (v131/v132): sent only to a subscribed socket;
 *  - `archive-preview` / `archive-stale-result` / `server-settings-result` (v143 / v141 / v144): added after the 887c222 capture.
 */
object ServerFixtures {
    const val APPROVAL = """
        {"type":"approval","sessionId":"sess-1","requestId":"req-1","toolId":"toolu_1","name":"Bash",
         "input":{"command":"rm -rf /tmp/x"},
         "choices":[{"choiceId":"allow","label":"Allow","description":"Run it once","permissionGrant":"exact"},
                    {"choiceId":"deny","label":"Deny"}],
         "metadata":{"provider":"codex","kind":"command","command":"rm -rf /tmp/x","cwd":"/w",
                     "requestedPermissions":{"fileSystem":{"write":["/tmp/x"]}}}}
    """

    const val APPROVAL_RESOLVED = """{"type":"approval_resolved","sessionId":"sess-1","requestId":"req-1","choiceId":"allow"}"""

    const val ACP_AGENTS = """
        {"type":"acp-agents","agents":[{"id":"gemini","label":"Gemini CLI","command":"gemini",
         "args":["--experimental-acp"],"enabled":true}]}
    """

    /**
     * v131 opt-in Overview feed (lib/protocol.ts @ 79c3d37 OverviewSnapshotBody): only a socket
     * that sent `overview-subscribe` receives it, and the capture's scenarios never subscribe.
     * Carries every card field, a v132 `workspace` on one activity row and a pre-v132 row without.
     */
    const val OVERVIEW_SNAPSHOT = """
        {"type":"overview-snapshot","feedId":"feed-1","cursor":7,"generatedAt":1790000009000,
         "activitySince":1790000000000,
         "filters":{"workspaces":["/workspace/project"],"providers":["claude"],"statuses":["running","waiting"]},
         "page":0,"pageSize":24,"pageCount":1,"totalCards":1,
         "counts":{"running":0,"waiting":1,"attention":0,"ready":2,"workspaces":1,"total":3},
         "facets":{"workspaces":[{"key":"/workspace/project","label":"project","count":3}],
                   "providers":[{"key":"claude","provider":"claude","label":"Claude","count":3}]},
         "cards":[{"sessionId":"sess-1","nodeId":"node-1","seq":42,"title":"Fix the build","provider":"claude",
                   "profileId":"work","providerLabel":"Claude · work",
                   "workspace":{"key":"/workspace/project","label":"project"},"cwd":"/workspace/project",
                   "branch":"main","status":"waiting","statusSince":1790000005000,"turnStartedAt":1790000001000,
                   "startedAt":1789990000000,"lastActivityAt":1790000005000,
                   "excerpt":{"kind":"request","text":"Bash: npm test"},
                   "progress":{"done":2,"total":5,"label":"Run tests"},
                   "attention":{"kind":"approval","label":"Needs approval","since":1790000005000},
                   "pending":[{"sessionId":"sess-1","requestId":"req-1","kind":"approval","createdAt":1790000005000,
                               "title":"Fix the build","provider":"claude","summary":"Bash","detail":"npm test"}],
                   "parentSessionId":"sess-0","spawnedRunsActive":1}],
         "pending":{"items":[{"sessionId":"sess-1","requestId":"req-1","kind":"approval","createdAt":1790000005000,
                              "title":"Fix the build","provider":"claude","summary":"Bash"}],
                    "total":1,"outsideFilters":0},
         "activity":[{"id":"node-1:sess-1:42:request","ts":1790000005000,"sessionId":"sess-1","nodeId":"node-1",
                      "seq":42,"title":"Fix the build","provider":"claude","workspace":"project",
                      "kind":"request","text":"Bash: npm test"},
                     {"id":"node-1:sess-1:40:tool_started","ts":1790000004000,"sessionId":"sess-1","nodeId":"node-1",
                      "seq":40,"title":"Fix the build","provider":"claude","kind":"tool_started","text":"Bash"}]}
    """

    /** v131 Overview delta: the next step after [OVERVIEW_SNAPSHOT] (prevCursor = its cursor). */
    const val OVERVIEW_DELTA = """
        {"type":"overview-delta","feedId":"feed-1","cursor":8,"prevCursor":7,
         "upserts":[{"sessionId":"sess-1","nodeId":"node-1","seq":43,"title":"Fix the build","provider":"claude",
                     "providerLabel":"Claude","workspace":{"key":"/workspace/project","label":"project"},
                     "cwd":"/workspace/project","status":"running","pending":[]}],
         "removals":["sess-9"],
         "counts":{"running":1,"waiting":0,"attention":0,"ready":2,"workspaces":1,"total":3},
         "pending":{"items":[],"total":0,"outsideFilters":0},
         "activity":[{"id":"node-1:sess-1:43:tool_result","ts":1790000006000,"sessionId":"sess-1","nodeId":"node-1",
                      "seq":43,"title":"Fix the build","provider":"claude","workspace":"project",
                      "kind":"tool_result","text":"Bash finished"}]}
    """

    /** v143 r3 (ta-6t1) `archive-preview`, as lib/protocol.ts TeardownPreview (with r7 `stopsSessions`). */
    const val ARCHIVE_PREVIEW = """
        {"type":"archive-preview","sessionId":"sess-1","requestId":"r1","preview":{"sessionId":"sess-1",
         "commands":["pnpm run teardown"],"commit":"0123456789abcdef0123456789abcdef01234567","worktreePath":"/w/.tether/wt/a",
         "checkoutIntact":true,"checkoutChanged":false,"hiddenCharacters":false,
         "fingerprint":"sha256:0000000000000000000000000000000000000000000000000000000000000001",
         "nonce":"00112233445566778899aabbccddeeff",
         "digest":"sha256:0000000000000000000000000000000000000000000000000000000000000002",
         "consent":"sha256:0000000000000000000000000000000000000000000000000000000000000002","error":null,
         "stopsSessions":[{"sessionId":"sess-2","name":"Home folder"}]}}
    """

    /** v141 (#244) `archive-stale-result`, as lib/protocol.ts. */
    const val ARCHIVE_STALE_RESULT = """
        {"type":"archive-stale-result","mode":"preview","days":15,"eligible":12,"archived":0,"failed":0,"remaining":12,
         "skipped":{"pinned":1,"inFlight":0,"pendingRequest":2,"background":0,"viewing":1},
         "retention":{"cap":500,"retiredNow":0,"willBePruned":3}}
    """

    /** v144 (protocol.ts:891-902) `server-settings-result`: the answer to a credential write. */
    const val SERVER_SETTINGS_RESULT = """
        {"type":"server-settings-result","requestId":"r1","ok":false,"reason":"bad_current_password",
         "message":"That isn't the current password. Nothing was changed."}
    """

    /** v154: the agent supervisor's status (hand-authored: newer than the corpus). */
    const val SUPERVISOR_STATUS = """{"type":"supervisor_status","state":"down"}"""

    /** v165: the answer to one `queue-steer` (hand-authored: newer than the corpus). */
    const val STOP_BACKGROUND_RESULT = """{"type":"stop_background_result","sessionId":"s1","target":{"kind":"task","taskId":"t1"},"status":"failed","error":"boom"}"""
    const val RESTART_ENGINE_RESULT = """{"type":"restart_engine_result","sessionId":"s1","restarted":false,"reason":"turn active","resumedNativeId":null,"turnActive":true,"killedSubagents":1,"killedBackgroundTasks":2,"killedBackgroundTerminals":0,"dryRun":true}"""
    const val QUEUE_STEER_RESULT = """{"type":"queue_steer_result","sessionId":"s1","queueId":"q1","status":"not_steerable","reason":"attachments"}"""

    /** v171: the answer to one `browser-profiles` (hand-authored: newer than the corpus). */
    const val BROWSER_PROFILES = """{"type":"browser_profiles","requestId":"r1","ok":true,"profiles":[{"id":"p1","name":"Work","created":1,"lastUsed":2,"heldBy":"Fix login"},{"id":"p2","name":"Personal","created":3,"lastUsed":4,"heldBy":null}]}"""

    /** v177: the git panel's answers (hand-authored: newer than the corpus). */
    const val GIT_STATUS = """{"type":"git-status","sessionId":"s1","requestId":"r1","ok":true,"status":{"branch":"feature/rate-limit","detached":false,"head":"3f2a9c1d","upstream":"origin/feature/rate-limit","ahead":1,"behind":0,"operation":null,"conflicted":0,"files":[{"path":"src/router.ts","x":"M","y":"M","conflicted":false},{"path":"docs/getting-started.md","orig":"setup.md","x":"R","y":" ","conflicted":false},{"path":"NOTES.md","x":"?","y":"?","conflicted":false}],"totalFiles":3}}"""
    const val GIT_BRANCHES = """{"type":"git-branches","sessionId":"s1","requestId":"r2","ok":true,"branches":{"current":"feature/rate-limit","detached":false,"head":"3f2a9c1d","local":[{"name":"feature/rate-limit","current":true,"sha":"3f2a9c1","date":5,"upstream":"origin/feature/rate-limit","ahead":1,"behind":0,"upstreamGone":false},{"name":"docs/readme","current":false,"sha":"aa","date":4,"upstream":null,"ahead":null,"behind":null,"upstreamGone":false,"checkedOutAt":"~/acme-docs"}],"remoteOnly":[{"name":"origin/release/1.2","remote":"origin","branch":"release/1.2","sha":"bb","date":3}]}}"""
    const val GIT_HUNKS = """{"type":"git-hunks","sessionId":"s1","requestId":"r3","ok":true,"path":"src/server.ts","side":"unstaged","hunks":[{"index":0,"header":"@@ -1,7 +1,7 @@","lines":[" import a","-old","+new"],"hash":"h0","added":1,"removed":1}],"total":1,"wholeFile":null}"""
    const val GIT_RESULT = """{"type":"git-result","sessionId":"s1","requestId":"r4","ok":true,"commit":{"sha":"9c41d07aa","subject":"Add rate limit config"},"output":"hook ran","status":{"branch":"main","detached":false,"head":"9c41d07","upstream":null,"ahead":null,"behind":null,"operation":null,"conflicted":0,"files":[],"totalFiles":0}}"""

    /** v191: one account's stored reading changed (tether tests/protocol-schema-w5.test.mjs's smoke sample; newer than the corpus). */
    const val ACCOUNT_USAGE = """{"type":"account-usage","provider":"claude","id":"default","readingId":"1-ab","at":1,"source":"http","rateLimited":true,"cooldownUntil":9,"windows":{"fiveHour":{"usedPercent":1,"windowMinutes":300}}}"""

    /** v193 (W122 DMN-4): a truncated dry run and a commit with one still running (hand-authored: newer than the corpus). */
    const val STOP_SESSION_PROGRAMS_RESULT = """{"type":"stop_session_programs_result","sessionId":"s1","requestId":"r1","dryRun":true,"turnActive":false,"engineWarm":true,"total":3,"programs":[{"pid":48213,"startTime":"123456","startedAt":1700000000000,"command":"npm run dev"},{"pid":48214,"startTime":"123457","command":"node server.mjs"}],"truncated":true,"moreIds":[{"pid":48215,"startTime":"123458"}]}"""
    const val STOP_SESSION_PROGRAMS_COMMIT = """{"type":"stop_session_programs_result","sessionId":"s1","requestId":"r2","dryRun":false,"turnActive":false,"engineWarm":false,"total":2,"programs":[],"truncated":false,"stopped":1,"stillRunning":[{"pid":48214,"startTime":"123457","command":"node server.mjs","failReason":"timeout"}],"newSince":1}"""

    val HAND_AUTHORED: Map<String, String> = mapOf(
        "stop_session_programs_result" to STOP_SESSION_PROGRAMS_RESULT,
        "account-usage" to ACCOUNT_USAGE,
        "git-status" to GIT_STATUS,
        "git-branches" to GIT_BRANCHES,
        "git-hunks" to GIT_HUNKS,
        "git-result" to GIT_RESULT,
        "browser_profiles" to BROWSER_PROFILES,
        "queue_steer_result" to QUEUE_STEER_RESULT,
        "stop_background_result" to STOP_BACKGROUND_RESULT,
        "restart_engine_result" to RESTART_ENGINE_RESULT,
        "supervisor_status" to SUPERVISOR_STATUS,
        "server-settings-result" to SERVER_SETTINGS_RESULT,
        "approval" to APPROVAL,
        "approval_resolved" to APPROVAL_RESOLVED,
        "acp-agents" to ACP_AGENTS,
        "overview-snapshot" to OVERVIEW_SNAPSHOT,
        "overview-delta" to OVERVIEW_DELTA,
    )
}
