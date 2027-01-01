package com.tether.app.protocol

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Client -> server frames: every member of tether lib/protocol.ts `ClientMessage`
 * at v132 (see [TYPES]). Serialized by hand via buildJsonObject so field names
 * are EXACTLY what lib/protocol-validate.mjs accepts:
 *  - optional fields are omitted entirely, never sent as null — except where the
 *    TS type itself allows null ([OrNull], or a required `T | null` field);
 *  - the discriminator is always `type`.
 *
 * Deep, server-validated payloads the app does not build field-by-field yet
 * (Codex/opencode control actions, the ACP/provider registries, the partial
 * server-settings patch) ride as raw [JsonObject]s: the feature task that builds
 * them owns their typed form, and protocol-validate.mjs re-validates them anyway.
 *
 * [decode] is the inverse (used by the conformance test and for replaying a
 * persisted outbound frame); it is strict on required fields and returns a
 * failed [Result] rather than throwing.
 */
sealed interface ClientMessage {
    fun toJsonObject(): JsonObject

    fun encode(): String = TetherJson.encodeToString(JsonObject.serializer(), toJsonObject())

    // ---- handshake / liveness -------------------------------------------------

    /** v129: [client] = "android" opts into the native window (absent = web strict equality). */
    data class Hello(val protocolVersion: Int = PROTOCOL_VERSION, val client: String? = null) : ClientMessage {
        override fun toJsonObject() = frame("hello") {
            put("protocolVersion", protocolVersion)
            opt("client", client)
        }
    }

    data class Ping(val nonce: String? = null) : ClientMessage {
        override fun toJsonObject() = frame("ping") { opt("nonce", nonce) }
    }

    // ---- v131 Overview feed (opt-in; the app does not subscribe yet) -----------------

    /**
     * Opt into the read-only Overview feed; re-sending replaces the subscription and yields a
     * fresh `overview-snapshot`. [page] is 0-based, [pageSize] 1..48 (server default 24).
     */
    data class OverviewSubscribe(
        val filters: com.tether.app.protocol.model.OverviewFilters? = null,
        val page: Int? = null,
        val pageSize: Int? = null,
    ) : ClientMessage {
        override fun toJsonObject() = frame("overview-subscribe") {
            filters?.let { put("filters", it.toJsonObject()) }
            opt("page", page?.toLong())
            opt("pageSize", pageSize?.toLong())
        }
    }

    data object OverviewUnsubscribe : ClientMessage {
        override fun toJsonObject() = frame("overview-unsubscribe") {}
    }

    // ---- multi-host nodes (v109) --------------------------------------------

    /**
     * T10.3 r2 (security F5): a plain class, not a data class, so the credential has no generated
     * `copy()` / `component1()` path out; equality is explicit. Only this module reads [credential].
     */
    class NodeAdd(
        credential: String,
        val label: String? = null,
        val baseUrl: String? = null,
        val requestId: String? = null,
    ) : ClientMessage {
        internal val credential: String = credential

        override fun toJsonObject() = frame("node-add") {
            put("credential", credential)
            opt("label", label)
            opt("baseUrl", baseUrl)
            opt("requestId", requestId)
        }

        /** Redacted: [credential] is a secret and must never reach a log. The wire form is [toJsonObject]. */
        override fun toString(): String = "NodeAdd(credential=***, label=$label, baseUrl=$baseUrl, requestId=$requestId)"

        override fun equals(other: Any?): Boolean = other is NodeAdd && other.credential == credential &&
            other.label == label && other.baseUrl == baseUrl && other.requestId == requestId

        override fun hashCode(): Int = listOf(credential, label, baseUrl, requestId).hashCode()
    }

    data class NodeRemove(val nodeId: String, val requestId: String? = null) : ClientMessage {
        override fun toJsonObject() = frame("node-remove") {
            put("nodeId", nodeId)
            opt("requestId", requestId)
        }
    }

    data class NodeProbe(val nodeId: String, val requestId: String? = null) : ClientMessage {
        override fun toJsonObject() = frame("node-probe") {
            put("nodeId", nodeId)
            opt("requestId", requestId)
        }
    }

    // ---- session creation / discovery ---------------------------------------

    data class Create(
        val provider: String,
        val cwd: String? = null,
        val name: String? = null,
        val permissionMode: String? = null,
        val sandboxPolicy: String? = null,
        val useWorktree: Boolean? = null,
        val worktree: WorktreeCreateRequest? = null,
        /**
         * v143 (ta-6t1): approves the worktree hooks this create resolves: "none" or the digest the
         * latest `worktree-source.info.setupPreview.consent` reported. Without a matching one the
         * checkout is made without its hooks.
         */
        val setupConsent: String? = null,
        val acpAgentId: String? = null,
        val profileId: String? = null,
        val model: String? = null,
        val reasoningEffort: String? = null,
        /** TS `"never" | null`, optional. */
        val approvalPolicy: OrNull<String>? = null,
        /** TS `"auto_review" | null`, optional. */
        val approvalsReviewer: OrNull<String>? = null,
        /**
         * v146 (lv:49): TS `"ask" | "auto" | "yolo" | null`, optional (Reasonix Approvals). Three states: null omitted, `OrNull(null)`
         * an explicit JSON null, `OrNull(v)` the value (raw: never defaulted to "ask"). The app sends none until the Approvals UI (ta-d3tj.3).
         */
        val toolApproval: OrNull<String>? = null,
        val requestId: String? = null,
        /**
         * v190 (tth-l9im, lib/protocol.ts:1272): OpenCode only, "native" | "ask". Absent = the server decides (owner: "native", anyone else:
         * "ask"). The web's create sends none (hooks/use-tether.ts), so the app's own create sends none either; the field is the wire.
         */
        val approvalRules: String? = null,
        /**
         * v201 (tth-7yrb): the first message is a command. The server judges it before it makes anything; a refusal is this
         * create's `error` (`slash_*`). An older server ignores the field.
         */
        val firstSlash: FirstSlash? = null,
    ) : ClientMessage {
        override fun toJsonObject() = frame("create") {
            put("provider", provider)
            opt("cwd", cwd)
            opt("name", name)
            opt("permissionMode", permissionMode)
            opt("sandboxPolicy", sandboxPolicy)
            opt("useWorktree", useWorktree)
            if (worktree != null) put("worktree", worktree.toJsonObject())
            opt("setupConsent", setupConsent)
            opt("acpAgentId", acpAgentId)
            opt("profileId", profileId)
            opt("model", model)
            opt("reasoningEffort", reasoningEffort)
            if (approvalPolicy != null) put("approvalPolicy", approvalPolicy.value)
            if (approvalsReviewer != null) put("approvalsReviewer", approvalsReviewer.value)
            if (toolApproval != null) put("toolApproval", toolApproval.value)
            opt("approvalRules", approvalRules)
            firstSlash?.let { first ->
                put(
                    "firstSlash",
                    buildJsonObject {
                        put("head", first.head)
                        put("key", first.key)
                    },
                )
            }
            opt("requestId", requestId)
        }

        /**
         * ta-8cv r2 (security F3): redacted, like [NodeAdd]: the profile (which account a session
         * runs on) and the folder, branch and name never reach a log. The wire form is [toJsonObject].
         */
        override fun toString(): String =
            "Create(provider=$provider, permissionMode=$permissionMode, sandboxPolicy=$sandboxPolicy, " +
                "profile=${if (profileId == null) "none" else "***"}, useWorktree=$useWorktree, requestId=$requestId)"
    }

    /** `create.firstSlash`: [head] = "/name", or "/name x" when words follow (never the words); [key] = the first send's idempotencyKey. */
    data class FirstSlash(val head: String, val key: String) {
        /** The command name stays out of logs, like the rest of a create. */
        override fun toString(): String = "FirstSlash(key=$key)"
    }

    /** [sandboxPolicy]: v140 (ta-cbk), the Bash sandbox tier of a resumed Claude conversation (optional). */
    data class Resume(val historyId: String, val cwd: String, val profileId: String? = null, val sandboxPolicy: String? = null) : ClientMessage {
        override fun toJsonObject() = frame("resume") {
            put("historyId", historyId)
            put("cwd", cwd)
            opt("profileId", profileId)
            opt("sandboxPolicy", sandboxPolicy)
        }
    }

    data class Discover(
        val cwd: String,
        val lastSeen: Map<String, Long>? = null,
        val watch: List<String>? = null,
        val requestId: String? = null,
    ) : ClientMessage {
        override fun toJsonObject() = frame("discover") {
            put("cwd", cwd)
            if (lastSeen != null) {
                put("lastSeen", buildJsonObject { for ((k, v) in lastSeen) put(k, JsonPrimitive(v)) })
            }
            if (watch != null) put("watch", strings(watch))
            opt("requestId", requestId)
        }
    }

    data class MarkSeen(val historyId: String, val seenAt: Long) : ClientMessage {
        override fun toJsonObject() = frame("mark-seen") {
            put("historyId", historyId)
            put("seenAt", seenAt)
        }
    }

    data class SetSessionOrder(val cwd: String, val order: List<String>) : ClientMessage {
        override fun toJsonObject() = frame("set-session-order") {
            put("cwd", cwd)
            put("order", strings(order))
        }
    }

    data class Search(val cwd: String, val query: String) : ClientMessage {
        override fun toJsonObject() = frame("search") {
            put("cwd", cwd)
            put("query", query)
        }
    }

    data class GlobalSearch(
        val requestId: Long,
        val query: String,
        val providers: List<String>? = null,
        val since: Long? = null,
        val until: Long? = null,
        val cwd: String? = null,
    ) : ClientMessage {
        override fun toJsonObject() = frame("global-search") {
            put("requestId", requestId)
            put("query", query)
            if (providers != null) put("providers", strings(providers))
            opt("since", since)
            opt("until", until)
            opt("cwd", cwd)
        }
    }

    data class Browse(val cwd: String? = null, val requestId: String? = null) : ClientMessage {
        override fun toJsonObject() = frame("browse") {
            opt("cwd", cwd)
            opt("requestId", requestId)
        }
    }

    data class CreateFolder(val name: String, val cwd: String? = null) : ClientMessage {
        override fun toJsonObject() = frame("create-folder") {
            opt("cwd", cwd)
            put("name", name)
        }
    }

    // ---- worktrees / git (v98, #159) ----------------------------------------

    /**
     * v143 (ta-6t1): [worktree] is the intended create's block, so the reply's `setupPreview` is for
     * the ref that create resolves (absent: the default create, branch-off from origin's default).
     */
    data class WorktreeInspect(val cwd: String, val requestId: String? = null, val worktree: WorktreeCreateRequest? = null) : ClientMessage {
        override fun toJsonObject() = frame("worktree-inspect") {
            put("cwd", cwd)
            opt("requestId", requestId)
            if (worktree != null) put("worktree", worktree.toJsonObject())
        }
    }

    data class WorktreeScriptsRequest(val sessionId: String) : ClientMessage {
        override fun toJsonObject() = frame("worktree-scripts") { put("sessionId", sessionId) }
    }

    /** [action]: "start" | "stop" | "restart". */
    data class WorktreeScript(val sessionId: String, val name: String, val action: String) : ClientMessage {
        override fun toJsonObject() = frame("worktree-script") {
            put("sessionId", sessionId)
            put("name", name)
            put("action", action)
        }
    }

    data class WorktreeLogsRequest(val sessionId: String, val name: String) : ClientMessage {
        override fun toJsonObject() = frame("worktree-logs") {
            put("sessionId", sessionId)
            put("name", name)
        }
    }

    data class WorktreeDiffRequest(val sessionId: String) : ClientMessage {
        override fun toJsonObject() = frame("worktree-diff") { put("sessionId", sessionId) }
    }

    data class GitDiffFileRequest(val sessionId: String, val path: String) : ClientMessage {
        override fun toJsonObject() = frame("git-diff-file") {
            put("sessionId", sessionId)
            put("path", path)
        }
    }

    data class ChangeRequestFetch(val sessionId: String, val refresh: Boolean? = null) : ClientMessage {
        override fun toJsonObject() = frame("change-request") {
            put("sessionId", sessionId)
            opt("refresh", refresh)
        }
    }

    // ---- attach / session row controls --------------------------------------

    data class Attach(val sessionId: String, val afterSeq: Long? = null) : ClientMessage {
        override fun toJsonObject() = frame("attach") {
            put("sessionId", sessionId)
            opt("afterSeq", afterSeq)
        }
    }

    /** v115: lazy-load trimmed turns; indices into turnOrder, [toIndex] exclusive. */
    data class FetchTurns(val sessionId: String, val fromIndex: Int, val toIndex: Int) : ClientMessage {
        override fun toJsonObject() = frame("fetch-turns") {
            put("sessionId", sessionId)
            put("fromIndex", fromIndex)
            put("toIndex", toIndex)
        }
    }

    data class Pin(val sessionId: String, val pinned: Boolean) : ClientMessage {
        override fun toJsonObject() = frame("pin") {
            put("sessionId", sessionId)
            put("pinned", pinned)
        }
    }

    data class Rename(val sessionId: String, val name: String) : ClientMessage {
        override fun toJsonObject() = frame("rename") {
            put("sessionId", sessionId)
            put("name", name)
        }
    }

    /** v143 r3: [teardownConsent] approves the worktree teardown ("none" or the `archive-preview` consent). */
    data class Archive(val sessionId: String, val teardownConsent: String? = null) : ClientMessage {
        override fun toJsonObject() = frame("archive") {
            put("sessionId", sessionId)
            opt("teardownConsent", teardownConsent)
        }
    }

    /** v143 r3 (ta-6t1): owner-only; answered by `archive-preview`. */
    data class ArchiveInspect(val sessionId: String, val requestId: String? = null) : ClientMessage {
        override fun toJsonObject() = frame("archive-inspect") {
            put("sessionId", sessionId)
            opt("requestId", requestId)
        }
    }

    /** v143 r3: a kill archives too, so it carries the same [teardownConsent] as [Archive]. */
    data class Kill(val sessionId: String, val teardownConsent: String? = null) : ClientMessage {
        override fun toJsonObject() = frame("kill") {
            put("sessionId", sessionId)
            opt("teardownConsent", teardownConsent)
        }
    }

    /**
     * v141 (issue #244): owner-grade bulk archive of long-idle sessions. [mode]: "preview" | "run";
     * [days]: 7 | 15 | 30. Typed and decoded only; its dialog is a later piece.
     */
    data class ArchiveStale(val mode: String, val days: Int, val exceptSessionId: String? = null) : ClientMessage {
        override fun toJsonObject() = frame("archive-stale") {
            put("mode", mode)
            put("days", days)
            opt("exceptSessionId", exceptSessionId)
        }
    }

    // ---- turns -----------------------------------------------------------------

    /**
     * Attachments ride an idle send only (v15, server-side: they are never
     * queued). [Attachment.data] is base64 without a data: URI prefix. Null or
     * empty = no attachments; the field is then omitted from the frame entirely.
     */
    data class Send(
        val sessionId: String,
        val text: String,
        val idempotencyKey: String,
        val attachments: List<Attachment>? = null,
        val mention: DelegateMention? = null,
        /**
         * v155 (delivery L1): ids of attachments already uploaded (`PUT /api/attachments`). Never sent together with
         * [attachments]: the server refuses a frame that carries both, so the builder of the frame picks one.
         */
        val attachmentIds: List<String>? = null,
        /** v183 (W110 Reply): the reply / selection context; omitted when null. Never sent to a server below 183 (the caller gates it). */
        val context: MessageContext? = null,
    ) : ClientMessage {
        override fun toJsonObject() = frame("send") {
            put("sessionId", sessionId)
            put("text", text)
            put("idempotencyKey", idempotencyKey)
            if (!attachments.isNullOrEmpty()) {
                put(
                    "attachments",
                    buildJsonArray {
                        for (att in attachments) {
                            add(buildJsonObject {
                                put("name", att.name)
                                put("mediaType", att.mediaType)
                                put("data", att.data)
                            })
                        }
                    },
                )
            }
            if (mention != null) put("mention", mention.toJsonObject())
            putIds(attachmentIds)
            if (context != null) put("context", context.toJsonObject())
        }
    }

    data class RunCommand(
        val sessionId: String,
        val command: String,
        val idempotencyKey: String,
        val background: Boolean? = null,
    ) : ClientMessage {
        override fun toJsonObject() = frame("run-command") {
            put("sessionId", sessionId)
            put("command", command)
            put("idempotencyKey", idempotencyKey)
            opt("background", background)
        }
    }

    data class BackgroundCommand(val sessionId: String) : ClientMessage {
        override fun toJsonObject() = frame("background-command") { put("sessionId", sessionId) }
    }

    data class StopCommand(val sessionId: String, val commandId: String) : ClientMessage {
        override fun toJsonObject() = frame("stop-command") {
            put("sessionId", sessionId)
            put("commandId", commandId)
        }
    }

    data class QueueAdd(
        val sessionId: String,
        val queueId: String,
        val text: String,
        /** v155 (delivery L1): ids of attachments already uploaded; omitted when null or empty. */
        val attachmentIds: List<String>? = null,
        /** v183 (W110 Reply): the reply / selection context; omitted when null. */
        val context: MessageContext? = null,
    ) : ClientMessage {
        override fun toJsonObject() = frame("queue-add") {
            put("sessionId", sessionId)
            put("queueId", queueId)
            put("text", text)
            putIds(attachmentIds)
            if (context != null) put("context", context.toJsonObject())
        }
    }

    /** Exactly one of [text] and [release] goes out. [release] (tth-w641): send a held row as it is stored. */
    data class QueueEdit(val sessionId: String, val queueId: String, val text: String? = null, val release: Boolean = false) : ClientMessage {
        override fun toJsonObject() = frame("queue-edit") {
            put("sessionId", sessionId)
            put("queueId", queueId)
            if (text != null) put("text", text)
            if (release) put("release", true)
        }
    }

    data class QueueRemove(val sessionId: String, val queueId: String) : ClientMessage {
        override fun toJsonObject() = frame("queue-remove") {
            put("sessionId", sessionId)
            put("queueId", queueId)
        }
    }

    /**
     * `interrupt`. [stopBackground] (v156, tether lib/protocol-schema-lu.ts:296): true = also stop the background work Tether can stop.
     * Written ONLY when true: an older server never sees the key (the caller also gates it on `serverProtocolVersion >= 156`).
     */
    data class Interrupt(val sessionId: String, val stopBackground: Boolean = false, val queueId: String? = null) : ClientMessage {
        override fun toJsonObject() = frame("interrupt") {
            put("sessionId", sessionId)
            if (stopBackground) put("stopBackground", true)
            // v165: the row-specific Interrupt and send names the row that is sent next; absent = a plain Stop.
            if (queueId != null) put("queueId", queueId)
        }
    }

    /** v165 `queue-steer`: put THAT waiting message into the running turn; answered by `queue_steer_result`. */
    data class QueueSteer(val sessionId: String, val queueId: String) : ClientMessage {
        override fun toJsonObject() = frame("queue-steer") {
            put("sessionId", sessionId)
            put("queueId", queueId)
        }
    }

    /** v157 `stop-background`: stop ONE background row (a task, every Codex terminal, a spawned run); answered by `stop_background_result`. */
    data class StopBackground(val sessionId: String, val target: BackgroundStopTarget) : ClientMessage {
        override fun toJsonObject() = frame("stop-background") {
            put("sessionId", sessionId)
            put("target", target.toJson())
        }
    }

    /** v158 `restart-engine`: each flag is written only when true (never `false` on the wire); answered by `restart_engine_result`. */
    data class RestartEngine(val sessionId: String, val force: Boolean = false, val dryRun: Boolean = false) : ClientMessage {
        override fun toJsonObject() = frame("restart-engine") {
            put("sessionId", sessionId)
            if (force) put("force", true)
            if (dryRun) put("dryRun", true)
        }
    }

    /**
     * v193 `stop-session-programs` (W122 DMN-4, owner-grade): [dryRun] lists, a commit stops exactly the [expect] identities (`force` only
     * when the confirm showed a turn line). Each flag is written only when true; [expect] only when given. Answered by
     * `stop_session_programs_result` echoing [requestId].
     */
    data class StopSessionPrograms(
        val sessionId: String,
        val requestId: String? = null,
        val dryRun: Boolean = false,
        val force: Boolean = false,
        val expect: List<StopProgramId>? = null,
    ) : ClientMessage {
        override fun toJsonObject() = frame("stop-session-programs") {
            put("sessionId", sessionId)
            if (requestId != null) put("requestId", requestId)
            if (dryRun) put("dryRun", true)
            if (force) put("force", true)
            if (expect != null) put("expect", JsonArray(expect.map { JsonObject(mapOf("pid" to JsonPrimitive(it.pid), "startTime" to JsonPrimitive(it.startTime))) }))
        }
    }

    /**
     * v171 `browser-profiles` (owner-grade): [action] is "list" | "create" | "rename" | "delete"; [requestId] pairs the
     * `browser_profiles` reply. Only the keys an action uses are written (lib/browser-profiles-ui.ts `profilesFrame`).
     */
    data class BrowserProfiles(
        val action: String,
        val requestId: String,
        val name: String? = null,
        val profileId: String? = null,
    ) : ClientMessage {
        override fun toJsonObject() = frame("browser-profiles") {
            put("action", action)
            put("requestId", requestId)
            if (name != null) put("name", name)
            if (profileId != null) put("profileId", profileId)
        }
    }

    // ---- Git panel (v177, GH #311) ----------------------------------------------------

    data class GitStatusRequest(val sessionId: String, val requestId: String? = null) : ClientMessage {
        override fun toJsonObject() = frame("git-status") {
            put("sessionId", sessionId)
            opt("requestId", requestId)
        }
    }

    data class GitBranchesRequest(val sessionId: String, val requestId: String? = null) : ClientMessage {
        override fun toJsonObject() = frame("git-branches") {
            put("sessionId", sessionId)
            opt("requestId", requestId)
        }
    }

    /** [side]: "staged" | "unstaged"; [limit]: 1..5000 hunks. */
    data class GitHunksRequest(val sessionId: String, val path: String, val side: String, val limit: Int? = null, val requestId: String? = null) : ClientMessage {
        override fun toJsonObject() = frame("git-hunks") {
            put("sessionId", sessionId)
            put("path", path)
            put("side", side)
            if (limit != null) put("limit", limit)
            opt("requestId", requestId)
        }
    }

    /** One hunk by position and hash; the client never sends patch text. */
    data class GitHunkRef(val path: String, val side: String, val index: Int, val hash: String)

    /**
     * One git write (owner-grade): [action] is stage | unstage | discard | commit | switch | create | fetch | pull | push. Only the keys an
     * action uses are written: [paths] or [all] ("unstaged" | "untracked" | "staged") or [hunk] for stage / unstage, [path] for discard,
     * [message] for commit, [name] (and [switchTo]) for switch / create, [remote] for a push that has none to pick.
     */
    data class GitWrite(
        val sessionId: String,
        val requestId: String,
        val action: String,
        val paths: List<String>? = null,
        val all: String? = null,
        val hunk: GitHunkRef? = null,
        val path: String? = null,
        val message: String? = null,
        val name: String? = null,
        val switchTo: Boolean? = null,
        val remote: String? = null,
    ) : ClientMessage {
        override fun toJsonObject() = frame("git-write") {
            put("sessionId", sessionId)
            put("requestId", requestId)
            put("action", action)
            if (paths != null) put("paths", buildJsonArray { paths.forEach { add(JsonPrimitive(it)) } })
            opt("all", all)
            if (hunk != null) {
                put(
                    "hunk",
                    buildJsonObject {
                        put("path", hunk.path)
                        put("side", hunk.side)
                        put("index", hunk.index)
                        put("hash", hunk.hash)
                    },
                )
            }
            opt("path", path)
            opt("message", message)
            opt("name", name)
            if (switchTo != null) put("switch", switchTo)
            opt("remote", remote)
        }
    }

    /** Interrupts the commit, fetch, pull or push that carries [requestId] (like Ctrl+C in a terminal). */
    data class GitStop(val sessionId: String, val requestId: String) : ClientMessage {
        override fun toJsonObject() = frame("git-stop") {
            put("sessionId", sessionId)
            put("requestId", requestId)
        }
    }

    data class DismissNotice(val sessionId: String, val dismissKey: String) : ClientMessage {
        override fun toJsonObject() = frame("dismiss-notice") {
            put("sessionId", sessionId)
            put("dismissKey", dismissKey)
        }
    }

    /** [action]: "dismiss" | "schedule" | "resume-now". */
    data class RateLimitResume(val sessionId: String, val resetsAt: Long, val action: String) : ClientMessage {
        override fun toJsonObject() = frame("rate-limit-resume") {
            put("sessionId", sessionId)
            put("resetsAt", resetsAt)
            put("action", action)
        }
    }

    // ---- scheduled actions -----------------------------------------------------

    data object ScheduledActionsRequest : ClientMessage {
        override fun toJsonObject() = frame("scheduled-actions") {}
    }

    data class ScheduleCreate(val schedule: ScheduledActionInput) : ClientMessage {
        override fun toJsonObject() = frame("schedule-create") { put("schedule", schedule.toJsonObject()) }
    }

    data class ScheduleUpdate(val scheduleId: String, val schedule: ScheduledActionInput) : ClientMessage {
        override fun toJsonObject() = frame("schedule-update") {
            put("scheduleId", scheduleId)
            put("schedule", schedule.toJsonObject())
        }
    }

    /** [action]: "pause" | "resume" | "run" | "delete". */
    data class ScheduleControl(val scheduleId: String, val action: String) : ClientMessage {
        override fun toJsonObject() = frame("schedule-control") {
            put("scheduleId", scheduleId)
            put("action", action)
        }
    }

    // ---- approvals / questions -------------------------------------------------

    /**
     * Both TS variants: exactly one of [choiceId] | [decision] ("allow"|"deny")
     * must be non-null (protocol-validate rejects both/neither), and
     * [grantedPermissions] is only legal with [choiceId].
     */
    data class Approval(
        val sessionId: String,
        val requestId: String,
        val choiceId: String? = null,
        val decision: String? = null,
        val grantedPermissions: GrantedPermissions? = null,
    ) : ClientMessage {
        init {
            require((choiceId != null) != (decision != null)) {
                "approval must carry exactly one of choiceId or decision"
            }
            require(grantedPermissions == null || choiceId != null) {
                "approval.grantedPermissions requires choiceId"
            }
        }

        override fun toJsonObject() = frame("approval") {
            put("sessionId", sessionId)
            put("requestId", requestId)
            opt("choiceId", choiceId)
            opt("decision", decision)
            if (grantedPermissions != null) put("grantedPermissions", grantedPermissions.toJsonObject())
        }
    }

    /**
     * Answer a parked AskUserQuestion (Claude/Reasonix keyed shape). Wire nesting
     * is `answers: { answers: { "<question text>": "<label(s)>" }, response? }`.
     */
    data class Question(
        val sessionId: String,
        val requestId: String,
        val answers: Map<String, String>,
        val response: String? = null,
    ) : ClientMessage {
        override fun toJsonObject() = frame("question") {
            put("sessionId", sessionId)
            put("requestId", requestId)
            put(
                "answers",
                buildJsonObject {
                    put("answers", buildJsonObject { for ((k, v) in answers) put(k, JsonPrimitive(v)) })
                    opt("response", response)
                },
            )
        }
    }

    /** v64 opencode shape of `question`: `answers: { answers: string[][] }` (one inner list per question). */
    data class QuestionPositional(
        val sessionId: String,
        val requestId: String,
        val answers: List<List<String>>,
    ) : ClientMessage {
        override fun toJsonObject() = frame("question") {
            put("sessionId", sessionId)
            put("requestId", requestId)
            put(
                "answers",
                buildJsonObject {
                    put("answers", buildJsonArray { for (inner in answers) add(strings(inner)) })
                },
            )
        }
    }

    // ---- per-session engine controls -------------------------------------------

    /** [requestId]: v146 (lu:345), optional: the reply correlation id; null is omitted. */
    data class SetMode(val sessionId: String, val permissionMode: String, val requestId: String? = null) : ClientMessage {
        override fun toJsonObject() = frame("set-mode") {
            put("sessionId", sessionId)
            put("permissionMode", permissionMode)
            opt("requestId", requestId)
        }
    }

    /**
     * v146 (tth-oi7, lu:352; protocol.ts:903): the operator's explicit Reasonix Approvals change, the only runtime tool_approval
     * write. [toolApproval] is "ask" | "auto" | "yolo" (required, sent verbatim: never normalised or defaulted).
     */
    data class SetToolApproval(val sessionId: String, val toolApproval: String, val requestId: String? = null) : ClientMessage {
        override fun toJsonObject() = frame("set-tool-approval") {
            put("sessionId", sessionId)
            put("toolApproval", toolApproval)
            opt("requestId", requestId)
        }
    }

    /**
     * Switch the session's model ("" or "default" clears to the CLI default).
     * No direct reply: the ack is the `session` broadcast carrying
     * session.model, and the frame is silently dropped for providers without a
     * model switch — never wait on feedback for them.
     */
    data class SetModel(val sessionId: String, val model: String) : ClientMessage {
        override fun toJsonObject() = frame("set-model") {
            put("sessionId", sessionId)
            put("model", model)
        }
    }

    data class SetReasoningEffort(val sessionId: String, val reasoningEffort: String) : ClientMessage {
        override fun toJsonObject() = frame("set-reasoning-effort") {
            put("sessionId", sessionId)
            put("reasoningEffort", reasoningEffort)
        }
    }

    data class SetFastMode(val sessionId: String, val enabled: Boolean) : ClientMessage {
        override fun toJsonObject() = frame("set-fast-mode") {
            put("sessionId", sessionId)
            put("enabled", enabled)
        }
    }

    data class SetAutoContinueOnLimit(val sessionId: String, val enabled: Boolean) : ClientMessage {
        override fun toJsonObject() = frame("set-auto-continue-on-limit") {
            put("sessionId", sessionId)
            put("enabled", enabled)
        }
    }

    /** v188 (W118 SUGGEST-1, Claude): this session's own suggested-next-message switch (answered by the row's `promptSuggestions`). */
    data class SetPromptSuggestions(val sessionId: String, val enabled: Boolean) : ClientMessage {
        override fun toJsonObject() = frame("set-prompt-suggestions") {
            put("sessionId", sessionId)
            put("enabled", enabled)
        }
    }

    /**
     * v190 (tth-l9im, web hooks/use-tether.ts:2658): OpenCode's per-session "Ask first" switch, [approvalRules] "native" | "ask"
     * (answered by the row's own `approvalRules`; "native" from a non-owner is elevated server-side).
     */
    data class SetApprovalRules(val sessionId: String, val approvalRules: String, val requestId: String? = null) : ClientMessage {
        override fun toJsonObject() = frame("set-approval-rules") {
            put("sessionId", sessionId)
            put("approvalRules", approvalRules)
            opt("requestId", requestId)
        }
    }

    /** Ask for the session's models + slash-command list (reply: session-controls). v96 [warm]. */
    data class SessionControlsRequest(val sessionId: String, val warm: Boolean? = null) : ClientMessage {
        override fun toJsonObject() = frame("session-controls") {
            put("sessionId", sessionId)
            opt("warm", warm)
        }
    }

    data class CodexControlsRequest(val sessionId: String) : ClientMessage {
        override fun toJsonObject() = frame("codex-controls") { put("sessionId", sessionId) }
    }

    /** [action]: a CodexControlAction (lib/protocol-validate.mjs validateCodexControlAction), raw. */
    data class CodexControlAction(val sessionId: String, val action: JsonObject, val requestId: String? = null) : ClientMessage {
        override fun toJsonObject() = frame("codex-control-action") {
            put("sessionId", sessionId)
            put("action", action)
            opt("requestId", requestId)
        }
    }

    data class OpencodeControlsRequest(val sessionId: String) : ClientMessage {
        override fun toJsonObject() = frame("opencode-controls") { put("sessionId", sessionId) }
    }

    /** [action]: an OpencodeServeControlAction, raw. */
    data class OpencodeControlAction(val sessionId: String, val action: JsonObject, val requestId: String? = null) : ClientMessage {
        override fun toJsonObject() = frame("opencode-control-action") {
            put("sessionId", sessionId)
            put("action", action)
            opt("requestId", requestId)
        }
    }

    // ---- operator settings / registries ---------------------------------------

    data object AdvancedSettingsRequest : ClientMessage {
        override fun toJsonObject() = frame("advanced-settings") {}
    }

    /** [claudeCliVersion] is REQUIRED `string | null` on the wire: null is sent as JSON null. */
    data class SetAdvancedSettings(val claudeCliVersion: String?) : ClientMessage {
        override fun toJsonObject() = frame("set-advanced-settings") { put("claudeCliVersion", claudeCliVersion) }
    }

    data object ServerSettingsRequest : ClientMessage {
        override fun toJsonObject() = frame("server-settings") {}
    }

    /**
     * [settings]: a Partial<ServerSettings> patch (only present keys change), raw. v144: a write of `password` or
     * `proxyToken` also carries [currentPassword] (the owner re-authenticates every change) and a [requestId] the
     * server echoes in `server-settings-result`; both are optional and additive on the wire. [toString] names the
     * keys and whether a requestId is present, never a value: [currentPassword] and the new secret never print.
     */
    class SetServerSettings(
        val settings: JsonObject,
        currentPassword: String? = null,
        val requestId: String? = null,
    ) : ClientMessage {
        internal val currentPassword: String? = currentPassword

        override fun toJsonObject() = frame("set-server-settings") {
            put("settings", settings)
            opt("currentPassword", currentPassword)
            opt("requestId", requestId)
        }

        override fun toString(): String =
            "SetServerSettings(settings=${settings.keys.sorted()}, currentPassword=${if (currentPassword != null) "***" else "none"}, requestId=$requestId)"

        override fun equals(other: Any?): Boolean = other is SetServerSettings && other.settings == settings &&
            other.currentPassword == currentPassword && other.requestId == requestId

        override fun hashCode(): Int = listOf(settings, currentPassword, requestId).hashCode()
    }

    data object DetectEngines : ClientMessage {
        override fun toJsonObject() = frame("detect-engines") {}
    }

    /** Retired server-side (answered with `error`), still in the TS union. */
    data object AcpAgentsRequest : ClientMessage {
        override fun toJsonObject() = frame("acp-agents") {}
    }

    data object ProvidersRequest : ClientMessage {
        override fun toJsonObject() = frame("providers") {}
    }

    /**
     * [agents]: AcpAgentEntry[], raw. Retired server-side (887c222: no handler; the app never sends
     * it). An entry carries `env` in plaintext: [toString] prints the count only.
     */
    data class SetAcpAgents(val agents: List<JsonObject>) : ClientMessage {
        override fun toJsonObject() = frame("set-acp-agents") { put("agents", JsonArray(agents)) }
        override fun toString(): String = "SetAcpAgents(agents=${agents.size})"
    }

    /**
     * [profiles]: ProfileEntry[], raw: the WHOLE registry (the server replaces it). ta-q6p: each
     * profile's `env` values are secrets, so [toString] prints the count only.
     */
    data class SetProviders(val profiles: List<JsonObject>) : ClientMessage {
        override fun toJsonObject() = frame("set-providers") { put("profiles", JsonArray(profiles)) }
        override fun toString(): String = "SetProviders(profiles=${profiles.size})"
    }

    data object ProvidersSnapshotRequest : ClientMessage {
        override fun toJsonObject() = frame("providers-snapshot") {}
    }

    /** [providers]: ProviderCatalogEntry KEYS; null = every provider. */
    data class RefreshProviders(val providers: List<String>? = null) : ClientMessage {
        override fun toJsonObject() = frame("refresh-providers") {
            if (providers != null) put("providers", strings(providers))
        }
    }

    /** [draftKind]: "commitMessage" | "pullRequest". */
    data class MetadataDraftRequest(val requestId: String, val draftKind: String, val sessionId: String) : ClientMessage {
        override fun toJsonObject() = frame("metadata-draft-request") {
            put("requestId", requestId)
            put("draftKind", draftKind)
            put("sessionId", sessionId)
        }
    }

    // ---- handoff (session collaboration P1) -----------------------------------

    data class HandoffBriefRequest(
        val sourceId: String,
        val targetId: String,
        val budgetChars: Long? = null,
        val requestId: String? = null,
    ) : ClientMessage {
        override fun toJsonObject() = frame("handoff-brief") {
            put("sourceId", sourceId)
            put("targetId", targetId)
            opt("budgetChars", budgetChars)
            opt("requestId", requestId)
        }
    }

    data class Handoff(
        val sourceId: String,
        val targetId: String,
        val engineText: String,
        val requestId: String? = null,
    ) : ClientMessage {
        override fun toJsonObject() = frame("handoff") {
            put("sourceId", sourceId)
            put("targetId", targetId)
            put("engineText", engineText)
            opt("requestId", requestId)
        }
    }

    /**
     * v150 (tether #273): the operator's "Hand over to a new lead". As it is: `{ type, sessionId }` ONLY, byte for byte
     * (the server owns the instruction text and strips extra keys). v151 (#273 part 2, "different settings"): the same
     * frame with a create-shaped [successor] (a JSON object, built key for key by the web's buildHandoverSuccessor: an
     * ABSENT key inherits the source's value, an explicit null is a choice) and a [requestId] the refusal echoes.
     * Owner-grade principals only; a refusal is an `error` frame "<code>: detail". A v150 server silently drops
     * `successor`, so the client sends it only to a server at protocol >= 151.
     */
    data class HandoverRequest(
        val sessionId: String,
        val successor: kotlinx.serialization.json.JsonObject? = null,
        val requestId: String? = null,
    ) : ClientMessage {
        override fun toJsonObject() = frame("handover-request") {
            put("sessionId", sessionId)
            opt("requestId", requestId)
            if (successor != null) put("successor", successor)
        }

        /** The successor carries the folder, profile and name: redacted like [Create]. */
        override fun toString(): String =
            "HandoverRequest(sessionId=$sessionId, successor=${if (successor == null) "none" else "***"}, requestId=$requestId)"
    }

    /**
     * v183 (W110 Fork from here, lib/protocol.ts :1226): fork [sessionId] through the end of turn [throughTurnId] into a NEW
     * top-level session. Answered by the existing `created` frame or an `error` frame, both echoing [requestId]. Sent only to a
     * server at protocol >= 183.
     */
    data class SessionFork(val sessionId: String, val throughTurnId: String, val requestId: String) : ClientMessage {
        override fun toJsonObject() = frame("session-fork") {
            put("sessionId", sessionId)
            put("throughTurnId", throughTurnId)
            put("requestId", requestId)
        }
    }

    /**
     * v183 (W110, lib/protocol-schema-lv.ts :488-491): retry the FAILED fork [sessionId] (the fork's own id, not its source's). No
     * requestId: success is its `session` row without `forkFailed`; a refusal is a plain `error`. Sent only at protocol >= 183.
     */
    data class SessionForkAgain(val sessionId: String) : ClientMessage {
        override fun toJsonObject() = frame("session-fork-again") { put("sessionId", sessionId) }
    }

    /**
     * v183 (W110, protocol-schema-lv.ts :511-515): open (or reuse) the unkept side chat of [sessionId] (the SOURCE id). Answered
     * on this socket by `created` or `error`, both echoing [requestId].
     */
    data class SideChatOpen(val sessionId: String, val requestId: String) : ClientMessage {
        override fun toJsonObject() = frame("side-chat-open") {
            put("sessionId", sessionId)
            put("requestId", requestId)
        }
    }

    /** v183 (protocol-schema-lv.ts :518-521): keep the side chat [sessionId] (its own id) as a normal session. No requestId. */
    data class SideChatKeep(val sessionId: String) : ClientMessage {
        override fun toJsonObject() = frame("side-chat-keep") { put("sessionId", sessionId) }
    }

    /** v183 (protocol-schema-lv.ts :522-525): close (archive) the side chat [sessionId] (its own id). No requestId. */
    data class SideChatClose(val sessionId: String) : ClientMessage {
        override fun toJsonObject() = frame("side-chat-close") { put("sessionId", sessionId) }
    }

    /**
     * v175 (tether #293): the operator's answer to a new-session proposal card, one frame per button. `proposal-start` carries
     * the final create-shaped [settings] (never prompt text: the server holds the prompt), `proposal-here` and
     * `proposal-dismiss` only the ids. [sessionId] is the PROPOSING session. A refusal is an `error` frame "<code>: text"
     * echoing [requestId]. Owner-grade only; sent only to a server at protocol >= 175.
     */
    data class ProposalFrame(
        val kind: String,
        val sessionId: String,
        val proposalId: String,
        val settings: kotlinx.serialization.json.JsonObject? = null,
        val requestId: String? = null,
    ) : ClientMessage {
        override fun toJsonObject() = frame("proposal-$kind") {
            put("sessionId", sessionId)
            put("proposalId", proposalId)
            if (settings != null) put("settings", settings)
            opt("requestId", requestId)
        }

        /** The settings carry the folder and account: redacted like [Create]. */
        override fun toString(): String = "ProposalFrame(kind=$kind, sessionId=$sessionId, proposalId=$proposalId, settings=${if (settings == null) "none" else "***"}, requestId=$requestId)"
    }

    /**
     * v151 (tether #273 part 2): the operator's explicit "Stop handover" press, the ONLY sender of this frame.
     * `{ type, sessionId, requestId? }`; success has no reply (the session row loses its handover stage), a refusal is
     * an `error` frame "<code>: detail" echoing [requestId]. Owner-grade only. Unknown to a v150 server.
     */
    data class HandoverCancel(val sessionId: String, val requestId: String? = null) : ClientMessage {
        override fun toJsonObject() = frame("handover-cancel") {
            put("sessionId", sessionId)
            opt("requestId", requestId)
        }
    }

    companion object {
        /** Every `type` discriminator of the v132 ClientMessage union this module models. */
        val TYPES: Set<String> get() = ClientDecoders.decoders.keys

        /** Decode an outbound frame back into its type. Never throws; failure carries the reason. */
        fun decode(obj: JsonObject): Result<ClientMessage> {
            val type = obj.str("type") ?: return Result.failure(IllegalArgumentException("missing `type`"))
            val decoder = ClientDecoders.decoders[type]
                ?: return Result.failure(IllegalArgumentException("unknown client message type: $type"))
            return try {
                Result.success(decoder(Req(obj)))
            } catch (e: MalformedFrame) {
                Result.failure(IllegalArgumentException("$type: ${e.reason}"))
            } catch (e: IllegalArgumentException) {
                Result.failure(IllegalArgumentException("$type: ${e.message}"))
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Nested client-side payload types
// ---------------------------------------------------------------------------

/**
 * A file/image carried by [ClientMessage.Send] (v15): [data] is base64 bytes,
 * no data: URI prefix. @Serializable only so PendingRecord can carry it; it is
 * never persisted (attachment records are excluded from the durable store).
 * protocol-validate normalizes an attachment to exactly these three fields.
 */
@Serializable
data class Attachment(val name: String, val mediaType: String, val data: String)

/** v98 `create.worktree`. [mode]: "branch-off" | "checkout-branch" | "checkout-pr". */
data class WorktreeCreateRequest(
    val mode: String,
    val baseRef: String? = null,
    val branch: String? = null,
    val slug: String? = null,
    val prNumber: Long? = null,
    val remote: String? = null,
) {
    fun toJsonObject(): JsonObject = buildJsonObject {
        put("mode", mode)
        opt("baseRef", baseRef)
        opt("branch", branch)
        opt("slug", slug)
        opt("prNumber", prNumber)
        opt("remote", remote)
    }

    internal companion object {
        fun from(r: Req) = WorktreeCreateRequest(
            mode = r.str("mode"),
            baseRef = r.o.str("baseRef"),
            branch = r.o.str("branch"),
            slug = r.o.str("slug"),
            prNumber = r.o.long("prNumber"),
            remote = r.o.str("remote"),
        )
    }
}

/** v103 `send.mention`: [kind] is always "delegate"; [mode]: "review" | "build". */
data class DelegateMention(
    val provider: String,
    val mode: String,
    val model: String? = null,
    val reasoningEffort: String? = null,
) {
    val kind: String get() = "delegate"

    fun toJsonObject(): JsonObject = buildJsonObject {
        put("kind", kind)
        put("provider", provider)
        opt("model", model)
        opt("reasoningEffort", reasoningEffort)
        put("mode", mode)
    }

    internal companion object {
        fun from(r: Req): DelegateMention {
            if (r.str("kind") != "delegate") throw MalformedFrame("mention.kind must be \"delegate\"")
            return DelegateMention(
                provider = r.str("provider"),
                mode = r.str("mode"),
                model = r.o.str("model"),
                reasoningEffort = r.o.str("reasoningEffort"),
            )
        }
    }
}

/**
 * v183 (W110 Reply, lib/protocol.ts `send.context`): what a message answers. [kind] is "reply" | "selection"; [text] is non-empty
 * and at most [TEXT_UNITS] UTF-16 units (the server frames the engine text from it at delivery); the source ids are optional.
 */
data class MessageContext(
    val kind: String,
    val text: String,
    val sourceSessionId: String? = null,
    val sourceTurnId: String? = null,
    val sourceBlockId: String? = null,
) {
    fun toJsonObject(): JsonObject = buildJsonObject {
        put("kind", kind)
        put("text", text)
        opt("sourceSessionId", sourceSessionId)
        opt("sourceTurnId", sourceTurnId)
        opt("sourceBlockId", sourceBlockId)
    }

    companion object {
        /** LIMITS.CONTEXT_TEXT_CHARS: the wire refuses a longer context.text. */
        const val TEXT_UNITS: Int = 16000

        internal fun from(r: Req): MessageContext {
            val kind = r.str("kind")
            if (kind != "reply" && kind != "selection") throw MalformedFrame("context.kind must be \"reply\" or \"selection\"")
            return MessageContext(kind, r.str("text"), r.o.str("sourceSessionId"), r.o.str("sourceTurnId"), r.o.str("sourceBlockId"))
        }
    }
}

/**
 * Provider-neutral permission subset (approval.grantedPermissions; also
 * ApprovalRequestMetadata.requestedPermissions). A null list = absent key.
 */
data class GrantedPermissions(
    val fileSystemRead: List<String>? = null,
    val fileSystemWrite: List<String>? = null,
    /** True when a `fileSystem` object is present (possibly with neither list). */
    val hasFileSystem: Boolean = fileSystemRead != null || fileSystemWrite != null,
    val networkEnabled: Boolean? = null,
) {
    fun toJsonObject(): JsonObject = buildJsonObject {
        if (hasFileSystem) {
            put(
                "fileSystem",
                buildJsonObject {
                    if (fileSystemRead != null) put("read", strings(fileSystemRead))
                    if (fileSystemWrite != null) put("write", strings(fileSystemWrite))
                },
            )
        }
        if (networkEnabled != null) put("network", buildJsonObject { put("enabled", networkEnabled) })
    }

    companion object {
        /** Tolerant: a wrongly-typed sub-field degrades to absent. */
        fun from(o: JsonObject): GrantedPermissions {
            val fs = o.obj("fileSystem")
            return GrantedPermissions(
                fileSystemRead = fs?.strList("read"),
                fileSystemWrite = fs?.strList("write"),
                hasFileSystem = fs != null,
                networkEnabled = o.obj("network")?.boolOrNull("enabled"),
            )
        }
    }
}

/**
 * `schedule-create` / `schedule-update` payload. Every field is REQUIRED on the
 * wire; the nullable ones are TS `T | null` and are sent as explicit JSON null.
 *
 * T9.3: [extra] carries fields this client does not model (a newer server's, e.g. tether #241's
 * `setupConsent`), so an edit of a schedule sends them back exactly as the server stored them
 * instead of silently dropping them. They are written after the modelled fields and can never
 * replace one (a modelled key in [extra] is ignored). Empty for a schedule made here.
 */
data class ScheduledActionInput(
    val name: String,
    val prompt: String,
    val cwd: String,
    val provider: String,
    val profileId: String?,
    val model: String?,
    val reasoningEffort: String?,
    val permissionMode: String?,
    val sandboxPolicy: String?,
    val useWorktree: Boolean,
    val cron: String,
    val timeZone: String,
    val maxRuns: Int?,
    /**
     * v143 r3 (ta-6t1): the setup approval saved with an isolated schedule (the `setupPreview.scheduleConsent`
     * its owner approved: "none" or "sha256:<64 hex>"). `OrNull(null)` is an explicit JSON null (the web's
     * non-isolated save and "Save without setup"); null is omitted. Honoured server-side only for an owner's save.
     */
    val setupConsent: OrNull<String>? = null,
    /**
     * v146 (lv:306): the Reasonix Approvals saved with the schedule, TS `"ask" | "auto" | "yolo" | null`, optional. Null is omitted,
     * `OrNull(null)` an explicit JSON null, `OrNull(v)` the value, raw. Written in the web's key order (after permissionMode). An
     * edit sends the stored value back exactly as stored (scheduled-actions-view.tsx:317).
     */
    val toolApproval: OrNull<String>? = null,
    val extra: JsonObject = EMPTY_EXTRA,
) {
    fun toJsonObject(): JsonObject = buildJsonObject {
        put("name", name)
        put("prompt", prompt)
        put("cwd", cwd)
        put("provider", provider)
        put("profileId", profileId)
        put("model", model)
        put("reasoningEffort", reasoningEffort)
        put("permissionMode", permissionMode)
        if (toolApproval != null) put("toolApproval", toolApproval.value)
        put("sandboxPolicy", sandboxPolicy)
        put("useWorktree", useWorktree)
        put("cron", cron)
        put("timeZone", timeZone)
        put("maxRuns", maxRuns)
        if (setupConsent != null) put("setupConsent", setupConsent.value)
        for ((key, value) in extra) if (key !in KEYS) put(key, value)
    }

    companion object {
        /** The fields this client models, in the web's order (scheduled-actions-view.tsx submit). */
        val KEYS: Set<String> = linkedSetOf(
            "name", "prompt", "cwd", "provider", "profileId", "model", "reasoningEffort",
            "permissionMode", "toolApproval", "sandboxPolicy", "useWorktree", "cron", "timeZone", "maxRuns", "setupConsent",
        )

        private val EMPTY_EXTRA = JsonObject(emptyMap())

        internal fun from(r: Req) = ScheduledActionInput(
            name = r.str("name"),
            prompt = r.str("prompt"),
            cwd = r.str("cwd"),
            provider = r.str("provider"),
            profileId = r.o.str("profileId"),
            model = r.o.str("model"),
            reasoningEffort = r.o.str("reasoningEffort"),
            permissionMode = r.o.str("permissionMode"),
            sandboxPolicy = r.o.str("sandboxPolicy"),
            useWorktree = r.bool("useWorktree"),
            cron = r.str("cron"),
            timeZone = r.str("timeZone"),
            maxRuns = r.o.long("maxRuns")?.toInt(),
            setupConsent = when {
                !r.o.containsKey("setupConsent") -> null
                r.o["setupConsent"] is JsonNull -> OrNull(null)
                else -> OrNull(r.str("setupConsent"))
            },
            toolApproval = when {
                !r.o.containsKey("toolApproval") -> null
                r.o["toolApproval"] is JsonNull -> OrNull(null)
                else -> OrNull(r.str("toolApproval"))
            },
            extra = JsonObject(r.o.filterKeys { it !in KEYS }),
        )
    }
}

// ---------------------------------------------------------------------------
// Encoding helpers: an absent optional is OMITTED, never written as null.
// ---------------------------------------------------------------------------

private inline fun frame(type: String, body: JsonObjectBuilder.() -> Unit): JsonObject = buildJsonObject {
    put("type", type)
    body()
}

private fun JsonObjectBuilder.putIds(ids: List<String>?) {
    if (ids.isNullOrEmpty()) return
    put("attachmentIds", buildJsonArray { for (id in ids) add(kotlinx.serialization.json.JsonPrimitive(id)) })
}

private fun JsonObjectBuilder.opt(key: String, value: String?) {
    if (value != null) put(key, value)
}

private fun JsonObjectBuilder.opt(key: String, value: Long?) {
    if (value != null) put(key, value)
}

private fun JsonObjectBuilder.opt(key: String, value: Boolean?) {
    if (value != null) put(key, value)
}

private fun strings(values: List<String>): JsonArray = JsonArray(values.map { JsonPrimitive(it) })

// ---------------------------------------------------------------------------
// Decoders (strict on required fields; see ClientMessage.decode)
// ---------------------------------------------------------------------------

private object ClientDecoders {
    private fun Req.orNull(key: String): OrNull<String>? = when {
        !o.containsKey(key) -> null
        o[key] is JsonNull -> OrNull(null)
        else -> OrNull(str(key))
    }

    private fun Req.lastSeen(): Map<String, Long>? = o.obj("lastSeen")?.let { m ->
        buildMap { for ((k, v) in m) v.asLong()?.let { put(k, it) } }
    }

    private fun Req.sub(key: String): Req = Req(obj(key))

    private fun Req.nested(key: String): Req? = o.obj(key)?.let(::Req)

    private fun positional(arr: JsonArray): List<List<String>> = arr.map { inner ->
        (inner as? JsonArray ?: throw MalformedFrame("answers.answers entries must be arrays")).map {
            (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content
                ?: throw MalformedFrame("answers.answers entries must contain only strings")
        }
    }

    val decoders: Map<String, (Req) -> ClientMessage> = linkedMapOf(
        "hello" to { r -> ClientMessage.Hello(r.int("protocolVersion"), r.o.str("client")) },
        "node-add" to { r ->
            ClientMessage.NodeAdd(r.str("credential"), r.o.str("label"), r.o.str("baseUrl"), r.o.str("requestId"))
        },
        "node-remove" to { r -> ClientMessage.NodeRemove(r.str("nodeId"), r.o.str("requestId")) },
        "node-probe" to { r -> ClientMessage.NodeProbe(r.str("nodeId"), r.o.str("requestId")) },
        "ping" to { r -> ClientMessage.Ping(r.o.str("nonce")) },
        "overview-subscribe" to { r ->
            ClientMessage.OverviewSubscribe(
                filters = r.nested("filters")?.let { f ->
                    com.tether.app.protocol.model.OverviewFilters(f.o.strList("workspaces"), f.o.strList("providers"), f.o.strList("statuses"), f.o.long("activeWithinMs"))
                },
                page = r.o.long("page")?.toInt(),
                pageSize = r.o.long("pageSize")?.toInt(),
            )
        },
        "overview-unsubscribe" to { _ -> ClientMessage.OverviewUnsubscribe },
        "create" to { r ->
            ClientMessage.Create(
                provider = r.str("provider"),
                cwd = r.o.str("cwd"),
                name = r.o.str("name"),
                permissionMode = r.o.str("permissionMode"),
                sandboxPolicy = r.o.str("sandboxPolicy"),
                useWorktree = r.o.boolOrNull("useWorktree"),
                worktree = r.nested("worktree")?.let(WorktreeCreateRequest::from),
                setupConsent = r.o.str("setupConsent"),
                acpAgentId = r.o.str("acpAgentId"),
                profileId = r.o.str("profileId"),
                model = r.o.str("model"),
                reasoningEffort = r.o.str("reasoningEffort"),
                approvalPolicy = r.orNull("approvalPolicy"),
                approvalsReviewer = r.orNull("approvalsReviewer"),
                toolApproval = r.orNull("toolApproval"),
                firstSlash = r.nested("firstSlash")?.let { ClientMessage.FirstSlash(it.str("head"), it.str("key")) },
                requestId = r.o.str("requestId"),
                approvalRules = r.o.str("approvalRules"),
            )
        },
        "resume" to { r -> ClientMessage.Resume(r.str("historyId"), r.str("cwd"), r.o.str("profileId"), r.o.str("sandboxPolicy")) },
        "worktree-inspect" to { r ->
            ClientMessage.WorktreeInspect(r.str("cwd"), r.o.str("requestId"), r.nested("worktree")?.let(WorktreeCreateRequest::from))
        },
        "worktree-scripts" to { r -> ClientMessage.WorktreeScriptsRequest(r.str("sessionId")) },
        "worktree-script" to { r -> ClientMessage.WorktreeScript(r.str("sessionId"), r.str("name"), r.str("action")) },
        "worktree-logs" to { r -> ClientMessage.WorktreeLogsRequest(r.str("sessionId"), r.str("name")) },
        "worktree-diff" to { r -> ClientMessage.WorktreeDiffRequest(r.str("sessionId")) },
        "git-diff-file" to { r -> ClientMessage.GitDiffFileRequest(r.str("sessionId"), r.str("path")) },
        "change-request" to { r -> ClientMessage.ChangeRequestFetch(r.str("sessionId"), r.o.boolOrNull("refresh")) },
        "discover" to { r ->
            ClientMessage.Discover(r.str("cwd"), r.lastSeen(), r.o.strList("watch"), r.o.str("requestId"))
        },
        "mark-seen" to { r -> ClientMessage.MarkSeen(r.str("historyId"), r.long("seenAt")) },
        "set-session-order" to { r -> ClientMessage.SetSessionOrder(r.str("cwd"), r.strList("order")) },
        "search" to { r -> ClientMessage.Search(r.str("cwd"), r.str("query")) },
        "global-search" to { r ->
            ClientMessage.GlobalSearch(
                requestId = r.long("requestId"),
                query = r.str("query"),
                providers = r.o.strList("providers"),
                since = r.o.long("since"),
                until = r.o.long("until"),
                cwd = r.o.str("cwd"),
            )
        },
        "browse" to { r -> ClientMessage.Browse(r.o.str("cwd"), r.o.str("requestId")) },
        "create-folder" to { r -> ClientMessage.CreateFolder(r.str("name"), r.o.str("cwd")) },
        "attach" to { r -> ClientMessage.Attach(r.str("sessionId"), r.o.long("afterSeq")) },
        "fetch-turns" to { r -> ClientMessage.FetchTurns(r.str("sessionId"), r.int("fromIndex"), r.int("toIndex")) },
        "pin" to { r -> ClientMessage.Pin(r.str("sessionId"), r.bool("pinned")) },
        "rename" to { r -> ClientMessage.Rename(r.str("sessionId"), r.str("name")) },
        "archive" to { r -> ClientMessage.Archive(r.str("sessionId"), r.o.str("teardownConsent")) },
        "archive-inspect" to { r -> ClientMessage.ArchiveInspect(r.str("sessionId"), r.o.str("requestId")) },
        "kill" to { r -> ClientMessage.Kill(r.str("sessionId"), r.o.str("teardownConsent")) },
        "archive-stale" to { r ->
            ClientMessage.ArchiveStale(r.str("mode"), r.int("days"), r.o.str("exceptSessionId"))
        },
        "send" to { r ->
            ClientMessage.Send(
                sessionId = r.str("sessionId"),
                text = r.str("text"),
                idempotencyKey = r.str("idempotencyKey"),
                attachments = r.o.objList("attachments")?.map { a ->
                    val ar = Req(a)
                    Attachment(ar.str("name"), ar.str("mediaType"), ar.str("data"))
                },
                mention = r.nested("mention")?.let(DelegateMention::from),
                attachmentIds = r.o.strList("attachmentIds"),
                context = r.nested("context")?.let(MessageContext::from),
            )
        },
        "run-command" to { r ->
            ClientMessage.RunCommand(r.str("sessionId"), r.str("command"), r.str("idempotencyKey"), r.o.boolOrNull("background"))
        },
        "background-command" to { r -> ClientMessage.BackgroundCommand(r.str("sessionId")) },
        "stop-command" to { r -> ClientMessage.StopCommand(r.str("sessionId"), r.str("commandId")) },
        "queue-add" to { r -> ClientMessage.QueueAdd(r.str("sessionId"), r.str("queueId"), r.str("text"), r.o.strList("attachmentIds"), r.nested("context")?.let(MessageContext::from)) },
        "queue-edit" to { r -> ClientMessage.QueueEdit(r.str("sessionId"), r.str("queueId"), r.o.str("text"), r.o.boolOrNull("release") == true) },
        "handover-request" to { r ->
            ClientMessage.HandoverRequest(r.str("sessionId"), r.o.obj("successor"), r.o.str("requestId"))
        },
        "handover-cancel" to { r -> ClientMessage.HandoverCancel(r.str("sessionId"), r.o.str("requestId")) },
        "proposal-start" to { r -> ClientMessage.ProposalFrame("start", r.str("sessionId"), r.str("proposalId"), r.o.obj("settings"), r.o.str("requestId")) },
        "proposal-here" to { r -> ClientMessage.ProposalFrame("here", r.str("sessionId"), r.str("proposalId"), null, r.o.str("requestId")) },
        "proposal-dismiss" to { r -> ClientMessage.ProposalFrame("dismiss", r.str("sessionId"), r.str("proposalId"), null, r.o.str("requestId")) },
        "queue-remove" to { r -> ClientMessage.QueueRemove(r.str("sessionId"), r.str("queueId")) },
        "interrupt" to { r -> ClientMessage.Interrupt(r.str("sessionId"), r.o.boolTrue("stopBackground"), r.o.str("queueId")) },
        "queue-steer" to { r -> ClientMessage.QueueSteer(r.str("sessionId"), r.str("queueId")) },
        "stop-background" to { r -> ClientMessage.StopBackground(r.str("sessionId"), BackgroundStopTarget.fromJson(r.obj("target")) ?: throw MalformedFrame("bad target")) },
        "restart-engine" to { r -> ClientMessage.RestartEngine(r.str("sessionId"), r.o.boolTrue("force"), r.o.boolTrue("dryRun")) },
        "stop-session-programs" to { r ->
            ClientMessage.StopSessionPrograms(
                r.str("sessionId"), r.o.str("requestId"), r.o.boolTrue("dryRun"), r.o.boolTrue("force"),
                r.o.objList("expect")?.map { StopProgramId(it.long("pid") ?: throw MalformedFrame("bad pid"), it.str("startTime") ?: throw MalformedFrame("bad startTime")) },
            )
        },
        "session-fork" to { r -> ClientMessage.SessionFork(r.str("sessionId"), r.str("throughTurnId"), r.str("requestId")) },
        "session-fork-again" to { r -> ClientMessage.SessionForkAgain(r.str("sessionId")) },
        "side-chat-open" to { r -> ClientMessage.SideChatOpen(r.str("sessionId"), r.str("requestId")) },
        "side-chat-keep" to { r -> ClientMessage.SideChatKeep(r.str("sessionId")) },
        "side-chat-close" to { r -> ClientMessage.SideChatClose(r.str("sessionId")) },
        "git-status" to { r -> ClientMessage.GitStatusRequest(r.str("sessionId"), r.o.str("requestId")) },
        "git-branches" to { r -> ClientMessage.GitBranchesRequest(r.str("sessionId"), r.o.str("requestId")) },
        "git-hunks" to { r ->
            ClientMessage.GitHunksRequest(r.str("sessionId"), r.str("path"), r.str("side"), r.o.long("limit")?.toInt(), r.o.str("requestId"))
        },
        "git-write" to { r ->
            ClientMessage.GitWrite(
                sessionId = r.str("sessionId"),
                requestId = r.str("requestId"),
                action = r.str("action"),
                paths = r.o.strList("paths"),
                all = r.o.str("all"),
                hunk = r.nested("hunk")?.let { h -> ClientMessage.GitHunkRef(h.str("path"), h.str("side"), h.int("index"), h.str("hash")) },
                path = r.o.str("path"),
                message = r.o.str("message"),
                name = r.o.str("name"),
                switchTo = r.o.boolOrNull("switch"),
                remote = r.o.str("remote"),
            )
        },
        "git-stop" to { r -> ClientMessage.GitStop(r.str("sessionId"), r.str("requestId")) },
        "browser-profiles" to { r -> ClientMessage.BrowserProfiles(r.str("action"), r.str("requestId"), r.o.str("name"), r.o.str("profileId")) },
        "dismiss-notice" to { r -> ClientMessage.DismissNotice(r.str("sessionId"), r.str("dismissKey")) },
        "rate-limit-resume" to { r -> ClientMessage.RateLimitResume(r.str("sessionId"), r.long("resetsAt"), r.str("action")) },
        "scheduled-actions" to { _ -> ClientMessage.ScheduledActionsRequest },
        "schedule-create" to { r -> ClientMessage.ScheduleCreate(ScheduledActionInput.from(r.sub("schedule"))) },
        "schedule-update" to { r ->
            ClientMessage.ScheduleUpdate(r.str("scheduleId"), ScheduledActionInput.from(r.sub("schedule")))
        },
        "schedule-control" to { r -> ClientMessage.ScheduleControl(r.str("scheduleId"), r.str("action")) },
        "approval" to { r ->
            ClientMessage.Approval(
                sessionId = r.str("sessionId"),
                requestId = r.str("requestId"),
                choiceId = r.o.str("choiceId"),
                decision = r.o.str("decision"),
                grantedPermissions = r.o.obj("grantedPermissions")?.let(GrantedPermissions::from),
            )
        },
        "question" to { r ->
            val payload = r.sub("answers")
            when (val inner = payload.o["answers"]) {
                is JsonArray -> ClientMessage.QuestionPositional(r.str("sessionId"), r.str("requestId"), positional(inner))
                is JsonObject -> ClientMessage.Question(
                    sessionId = r.str("sessionId"),
                    requestId = r.str("requestId"),
                    answers = buildMap { for (k in inner.keys) inner.str(k)?.let { put(k, it) } },
                    response = payload.o.str("response"),
                )
                else -> throw MalformedFrame("answers.answers must be an object or an array")
            }
        },
        "set-mode" to { r -> ClientMessage.SetMode(r.str("sessionId"), r.str("permissionMode"), r.o.str("requestId")) },
        "set-tool-approval" to { r -> ClientMessage.SetToolApproval(r.str("sessionId"), r.str("toolApproval"), r.o.str("requestId")) },
        "set-model" to { r -> ClientMessage.SetModel(r.str("sessionId"), r.str("model")) },
        "set-reasoning-effort" to { r -> ClientMessage.SetReasoningEffort(r.str("sessionId"), r.str("reasoningEffort")) },
        "set-fast-mode" to { r -> ClientMessage.SetFastMode(r.str("sessionId"), r.bool("enabled")) },
        "set-auto-continue-on-limit" to { r -> ClientMessage.SetAutoContinueOnLimit(r.str("sessionId"), r.bool("enabled")) },
        "set-approval-rules" to { r -> ClientMessage.SetApprovalRules(r.str("sessionId"), r.str("approvalRules"), r.o.str("requestId")) },
        "set-prompt-suggestions" to { r -> ClientMessage.SetPromptSuggestions(r.str("sessionId"), r.bool("enabled")) },
        "session-controls" to { r -> ClientMessage.SessionControlsRequest(r.str("sessionId"), r.o.boolOrNull("warm")) },
        "codex-controls" to { r -> ClientMessage.CodexControlsRequest(r.str("sessionId")) },
        "codex-control-action" to { r -> ClientMessage.CodexControlAction(r.str("sessionId"), r.obj("action"), r.o.str("requestId")) },
        "opencode-controls" to { r -> ClientMessage.OpencodeControlsRequest(r.str("sessionId")) },
        "opencode-control-action" to { r -> ClientMessage.OpencodeControlAction(r.str("sessionId"), r.obj("action"), r.o.str("requestId")) },
        "advanced-settings" to { _ -> ClientMessage.AdvancedSettingsRequest },
        "set-advanced-settings" to { r ->
            if (!r.o.containsKey("claudeCliVersion")) throw MalformedFrame("required field `claudeCliVersion` is missing")
            ClientMessage.SetAdvancedSettings(r.o.str("claudeCliVersion"))
        },
        "server-settings" to { _ -> ClientMessage.ServerSettingsRequest },
        "set-server-settings" to { r -> ClientMessage.SetServerSettings(r.obj("settings"), r.o.str("currentPassword"), r.o.str("requestId")) },
        "detect-engines" to { _ -> ClientMessage.DetectEngines },
        "acp-agents" to { _ -> ClientMessage.AcpAgentsRequest },
        "providers" to { _ -> ClientMessage.ProvidersRequest },
        "set-acp-agents" to { r -> ClientMessage.SetAcpAgents(r.objList("agents")) },
        "set-providers" to { r -> ClientMessage.SetProviders(r.objList("profiles")) },
        "providers-snapshot" to { _ -> ClientMessage.ProvidersSnapshotRequest },
        "refresh-providers" to { r -> ClientMessage.RefreshProviders(r.o.strList("providers")) },
        "metadata-draft-request" to { r ->
            ClientMessage.MetadataDraftRequest(r.str("requestId"), r.str("draftKind"), r.str("sessionId"))
        },
        "handoff-brief" to { r ->
            ClientMessage.HandoffBriefRequest(r.str("sourceId"), r.str("targetId"), r.o.long("budgetChars"), r.o.str("requestId"))
        },
        "handoff" to { r ->
            ClientMessage.Handoff(r.str("sourceId"), r.str("targetId"), r.str("engineText"), r.o.str("requestId"))
        },
    )
}

/** The target of one `stop-background` frame and of its `stop_background_result` (lv.ts:396-400; ids 1..128 chars server-side). */
sealed interface BackgroundStopTarget {
    data class Task(val taskId: String) : BackgroundStopTarget
    data object Terminals : BackgroundStopTarget
    data class Run(val runId: String) : BackgroundStopTarget

    fun toJson(): JsonObject = buildJsonObject {
        when (val t = this@BackgroundStopTarget) {
            is Task -> { put("kind", "task"); put("taskId", t.taskId) }
            Terminals -> put("kind", "terminals")
            is Run -> { put("kind", "run"); put("runId", t.runId) }
        }
    }

    companion object {
        internal fun fromJson(o: JsonObject): BackgroundStopTarget? = when (o.str("kind")) {
            "task" -> o.str("taskId")?.takeIf { it.isNotEmpty() }?.let(::Task)
            "terminals" -> Terminals
            "run" -> o.str("runId")?.takeIf { it.isNotEmpty() }?.let(::Run)
            else -> null
        }
    }
}
