package com.tether.app.client

import com.tether.app.protocol.i18n.perLanguage
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn
import java.time.Instant
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient

// ─────────────────────────────────────────────────────────────────────────────
// "Tether server update": the app's twin of the web console's Update button (tether
// components/update-badge.tsx, hooks/use-update-status.ts, lib/update-view.ts). Not the app's own
// APK update (ReleaseCheck / CompatCopy.UPDATE_*): this installs a new Tether release ON THE SERVER.
//   GET  /api/update          the check state, notes, `deployAvailable` and the deploy status
//   POST /api/update/check    an on-demand refresh, answers the same document
//   POST /api/update/deploy   {"expectSha": latest.sha} -> 202 {id} | 409 {code} | 400 | 403 | 500 | 502
// All three are owner grade (lib/server/update-http.ts `requireOwnerGrade`: password / passkey / SSO /
// the paired app's device token or app-passkey session). A refusal answers 403 with the server's own
// sentence and is shown as such, never swallowed. Every call goes through [FixedRouteHttp]: a JSON POST
// with no Origin / Sec-Fetch-Site, which the origin guard (lib/origin-guard.ts rule 3) accepts for a
// cookie sign-in, and which a bearer-only request never meets at all (server.mjs, not ambient).
// ─────────────────────────────────────────────────────────────────────────────

/** `status.json`'s `state`. */
enum class DeployState(val wire: String) {
    Running("running"), Ok("ok"), Failed("failed"), RolledBack("rolled-back"), Refused("refused");

    companion object {
        fun of(wire: String?): DeployState? = entries.firstOrNull { it.wire == wire }
    }
}

/** The deploy runner's status (the server's `projectStatus`); times are epoch milliseconds read from ISO strings. */
data class UpdateDeploy(
    val id: String,
    val state: DeployState,
    val phase: String,
    val phaseIndex: Int,
    val phaseCount: Int,
    val version: String?,
    val toSha: String?,
    val startedAt: Long?,
    val updatedAt: Long?,
    val endedAt: Long?,
    val drainInFlight: Int?,
    val drainDeadline: Long?,
    val message: String,
    val reason: String?,
    val productionTouched: Boolean,
)

enum class UpdatePending { Yes, No, Unknown }

/** One group of a version's release notes (web lib/update-view.ts `NoteGroup`): "What's new" or "Bug fixes". */
data class UpdateNoteGroup(val category: String, val title: String, val notes: List<String>)

/** One version the update would install, with its grouped notes (web lib/update-view.ts `UpdateVersion`). */
data class UpdateVersion(val version: String, val groups: List<UpdateNoteGroup>)

/** `GET /api/update`'s document, as much of it as the app draws. */
data class UpdateDoc(
    val enabled: Boolean,
    val currentVersion: String?,
    val currentSha: String?,
    val latestSha: String?,
    val latestVersion: String?,
    val pending: UpdatePending,
    val checkedAt: Long?,
    val installedAhead: Boolean,
    /** Absent from a server that predates the field: taken as true (the 409 `deploy_unavailable` still answers). */
    val deployAvailable: Boolean,
    /** The newest version's notes, flat, bounded. */
    val notes: List<String>,
    val deploy: UpdateDeploy?,
    /**
     * The running version's own release notes (web `currentNotes`), shown by the version window when no update is offered.
     * Null: the server predates the field. Empty: the server knows none (it sent `null` or no usable group).
     */
    val currentNotes: List<UpdateNoteGroup>? = null,
    /** The versions the update would install, newest first, each with its grouped notes (web `versions`); empty from an older server. */
    val versions: List<UpdateVersion> = emptyList(),
) {
    /** The app offers the Update key: the server can deploy, the install is a release, a newer one is waiting. */
    val actionable: Boolean get() = enabled && deployAvailable && !installedAhead && pending == UpdatePending.Yes && latestSha != null
}

/** The runner's six steps (tether lib/update-view.ts `UPDATE_PHASES`; what scripts/tether-deploy.mjs writes). */
object UpdatePhases {
    val LABELS by perLanguage { listOf(tr("Preparing"), tr("Building"), tr("Waiting for background work"), tr("Restarting"), tr("Verifying"), tr("Done")) }
    const val COUNT = 6
    const val RESTARTING = 3
    private val KEYS = listOf("preparing", "building", "draining", "restarting", "verifying", "done")
    fun indexOfKey(key: String): Int = KEYS.indexOf(key).coerceAtLeast(0)
    fun label(index: Int): String = LABELS[index.coerceIn(0, LABELS.lastIndex)]
}

/** What this install remembers about its own deploy: the run it started or saw running, the failure it already showed, and a launch not yet reported. */
data class UpdateMemory(val trackedId: String? = null, val dismissedId: String? = null, val launched: Launch? = null) {
    data class Launch(val id: String, val at: Long)
}

/** One of the web's five views (`UpdateView`). */
sealed interface UpdateView {
    data object Idle : UpdateView
    data class Pending(val refused: Boolean) : UpdateView
    data class Running(
        val index: Int,
        val count: Int,
        val phase: String,
        val startedAt: Long?,
        val drainInFlight: Int?,
        val drainDeadline: Long?,
        val version: String?,
        val runId: String,
    ) : UpdateView
    data class Done(val version: String?, val tookSec: Long?, val runId: String) : UpdateView
    data class Failed(val title: String, val line: String, val runId: String) : UpdateView
}

object ServerUpdateRules {
    /** A "running" status this old is a runner that died without a terminal write (web `RUNNING_STALE_MS`). */
    const val RUNNING_STALE_MS = 30 * 60_000L

    /** A launch the runner never reported on for this long is shown as not started (web `LAUNCH_SILENT_MS`). */
    const val LAUNCH_SILENT_MS = 90_000L

    private fun clean(s: String) = s.trim().replace(Regex("\\s+"), " ")
    private fun sentence(s: String) = if (s.isEmpty()) "" else if (s.last() in ".!?") s else "$s."

    /** tether lib/update-view.ts `deriveUpdateView` (no page-sha rule: the app has no page to reload). */
    fun derive(doc: UpdateDoc?, memory: UpdateMemory, now: Long): UpdateView {
        if (doc == null || !doc.enabled) return UpdateView.Idle
        val d = doc.deploy
        val pending = doc.pending == UpdatePending.Yes
        val old = doc.currentVersion
        if (d != null && d.state == DeployState.Running && (d.updatedAt == null || now - d.updatedAt < RUNNING_STALE_MS)) {
            return UpdateView.Running(d.phaseIndex, d.phaseCount, d.phase, d.startedAt, d.drainInFlight, d.drainDeadline, d.version ?: doc.latestVersion, d.id)
        }
        val launched = memory.launched
        if (launched != null && (d == null || d.id != launched.id)) {
            if (now - launched.at < LAUNCH_SILENT_MS) {
                return UpdateView.Running(0, UpdatePhases.COUNT, "preparing", launched.at, null, null, doc.latestVersion, launched.id)
            }
            val line = if (old != null) tr("The update did not report back. Nothing changed; still on {version}.", "version" to old) else tr("The update did not report back. Nothing changed.")
            return UpdateView.Failed(tr("Update failed"), line, launched.id)
        }
        if (d != null && d.state != DeployState.Running) {
            if (d.state == DeployState.Refused && d.reason == "not-ancestor" && doc.latestSha != null && d.toSha == doc.latestSha && pending) return UpdateView.Pending(true)
            if (memory.trackedId == d.id && memory.dismissedId != d.id) {
                if (d.state == DeployState.Ok) {
                    val took = if (d.startedAt != null && d.endedAt != null) maxOf(0L, Math.round((d.endedAt - d.startedAt) / 1000.0)) else null
                    return UpdateView.Done(d.version, took, d.id)
                }
                val message = sentence(clean(d.message))
                val nothing = when {
                    d.state == DeployState.RolledBack || d.productionTouched -> ""
                    old != null -> tr("Nothing changed; still on {version}.", "version" to old)
                    else -> tr("Nothing changed.")
                }
                val title = when {
                    d.state != DeployState.RolledBack -> tr("Update failed")
                    old != null -> tr("Update failed, rolled back to {version}", "version" to old)
                    else -> tr("Update failed, rolled back to the previous version")
                }
                return UpdateView.Failed(title, "$message $nothing".trim(), d.id)
            }
        }
        return if (pending) UpdateView.Pending(false) else UpdateView.Idle
    }
}

/** The words of the server-update surfaces (the web's own where it has them; named so they are never taken for the app's own update). */
object ServerUpdateCopy {
    val TITLE: String get() = tr("Tether server update")
    val CAPTION: String get() = tr("Installs the newest Tether release on the server from here, as the web console's Update button does. This is not an update of this app.")
    val RESTART_LINE: String get() = tr("Idle sessions keep running; busy ones restart and get a message. May wait up to 10 min for background work.")
    val CHECKING: String get() = tr("Checking for a server update…")
    val CHECK: String get() = tr("Check now")
    val CHECKING_KEY: String get() = tr("Checking…")
    /** Both Update keys, from the tap until the server answers. */
    val STARTING: String get() = tr("Starting…")
    val DONE_KEY: String get() = tr("Done")
    val TRY_AGAIN: String get() = tr("Try again")
    val AHEAD: String get() = tr("This install runs unreleased code, so it can't update from here.")
    val UNAVAILABLE: String get() = tr("This server can't update itself from the app: it is not running as a service.")
    val REFUSED_CHANGES: String get() = tr("Can't update from here: the server has changes that are not on main.")
    val SIGNED_OUT: String get() = tr("Signed out. Sign in again to see the server update.")
    /** A sign-in gateway answered instead of Tether (au-dx): names the path to exempt, like the GitHub, Overview and ToolMedia screens; the owner is signed in, so never "Sign in again". */
    val GATEWAY_BLOCKED: String get() = tr("A sign-in gateway answered instead of Tether; exempt /api/update for the app")
    val UNREACHABLE: String get() = tr("Could not read the server update status.")
    val RESTARTING: String get() = tr("Server restarting…")
    val RECONNECTING: String get() = tr("Reconnecting to the server…")
    val STAYS_OPEN: String get() = tr("You can leave this screen; the update keeps going on the server.")
    val STALE_NOTE: String get() = tr("A newer version came out; this is the latest. Review it, then update.")
    val BANNER_ACTION: String get() = tr("Review")
    val BANNER_ACTION_A11Y: String get() = tr("Open the Tether server update")
    val BANNER_VIEW: String get() = tr("View")
    val BANNER_VIEW_A11Y: String get() = tr("Open the Tether server update progress")
    val BANNER_DONE_A11Y: String get() = tr("Open the Tether server update result")

    fun available(latest: String?) = if (latest != null) tr("Update available: {latest}", "latest" to latest) else tr("Update available")
    /** The window's Update key (update-badge.tsx:285): "Update to v0.2.7", or "Update" with no version. The Settings section keeps [updateKey]. */
    fun windowKey(latest: String?) = if (latest != null) tr("Update to {latest}", "latest" to latest) else tr("Update")
    fun updateKey(latest: String?) = if (latest != null) tr("Update server to {latest}", "latest" to latest) else tr("Update server")
    fun upToDate(current: String?) = if (current != null) tr("Up to date: {current}.", "current" to current) else tr("Up to date.")
    fun youHave(current: String?) = if (current != null) tr("The server is on {current}.", "current" to current) else ""
    fun updated(version: String?) = if (version != null) tr("Updated to {version}", "version" to version) else tr("Updated to the new version")
    fun nowOn(version: String?) = if (version != null) tr("The server is now on {version}.", "version" to version) else tr("The server restarted on the new version.")
    val REFUSED_TITLE: String get() = tr("Needs an owner sign-in")
    val BANNER_DISMISS_A11Y: String get() = tr("Dismiss server update notice")

    /** The server's own sentence for a 403, as sent (the row's title says it needs an owner sign-in; the sentence is the caption). */
    fun refusedSentence(text: String) = LabelText.error(text).ifEmpty { tr("This sign-in cannot manage updates.") }

    /** The banner's own titles: never the app-update banner's "Update available" / "Update failed". */
    fun bannerAvailable(latest: String?) = if (latest != null) tr("Server update available: {latest}", "latest" to latest) else tr("Server update available")
    fun bannerFailed(rolledBack: Boolean, old: String? = null) = when {
        !rolledBack -> tr("Server update failed")
        old != null -> tr("Server update failed, rolled back to {version}", "version" to old)
        else -> tr("Server update failed, rolled back to the previous version")
    }

    /** lib/update-view.ts `formatChecked`. */
    fun checked(checkedAt: Long?, now: Long): String? {
        if (checkedAt == null) return null
        val min = maxOf(0L, now - checkedAt) / 60_000
        return when {
            min < 1 -> tr("Checked just now")
            min < 60 -> tr("Checked {min} min ago", "min" to min)
            else -> tr("Checked {min} h ago", "min" to (min / 60))
        }
    }

    /** lib/update-view.ts `formatElapsed`. */
    fun elapsed(totalSec: Long): String { val s = maxOf(0L, totalSec); return "${s / 60}:${(s % 60).toString().padStart(2, '0')}" }

    val RUNNING_META: String get() = tr("You can close this; the update keeps going.")

    /** The running view's one-line detail (`update-badge.tsx` UpdateWindow). */
    fun detail(v: UpdateView.Running): String = when (v.index) {
        0 -> tr("Checking this install and the new version.")
        1 -> if (v.version != null) tr("Building {version} next to the running version.", "version" to v.version) else tr("Building the new version next to the running one.")
        2 -> if (v.drainInFlight != null) {
            trn(v.drainInFlight, "{n} busy session is finishing background work.", "{n} busy sessions are finishing background work.") +
                (v.drainDeadline?.let { " " + tr("Waits until {clock} at most.", "clock" to clock(it)) } ?: "")
        } else {
            tr("Waiting for busy sessions to finish background work.")
        }
        3 -> tr("The server drops for a moment and reconnects by itself.")
        4 -> tr("Checking that the new version is serving.")
        else -> tr("Finishing up.")
    }

    private fun clock(at: Long): String {
        val t = java.time.LocalTime.ofInstant(Instant.ofEpochMilli(at), java.time.ZoneId.systemDefault())
        return "%02d:%02d".format(t.hour, t.minute)
    }
}

// ───────────────────────────── the wire ─────────────────────────────

/** The answer of one call. [Ok] carries the parsed value; the rest are the quiet outcomes the controller maps. */
sealed interface UpdateReply<out T> {
    data class Ok<T>(val value: T) : UpdateReply<T>

    /** 404: a server from before the route. */
    data object Unsupported : UpdateReply<Nothing>

    /** No credential, or Tether's own 401. */
    data object SignedOut : UpdateReply<Nothing>

    /** 403 (owner grade, origin guard) or a sign-in gateway: [text] is the server's own sentence, or ours for a gateway. */
    data class Refused(val code: Int, val text: String) : UpdateReply<Nothing>

    /** Not reachable, a 5xx / 502 with no JSON, a body without the shape, another server than the screen's. */
    data class Failed(val code: Int?) : UpdateReply<Nothing>
}

/** POST /api/update/deploy's answer: [status] with the server's [code] / [error], the new run's [id] (202), or the fresh target of a 409 `stale`. */
data class DeployAnswer(
    val status: Int,
    val code: String?,
    val error: String?,
    val id: String?,
    val latestSha: String?,
    val latestVersion: String?,
)

interface ServerUpdateSource {
    suspend fun document(origin: String): UpdateReply<UpdateDoc>
    suspend fun check(origin: String): UpdateReply<UpdateDoc>
    suspend fun deploy(origin: String, expectSha: String): UpdateReply<DeployAnswer>

    object Unavailable : ServerUpdateSource {
        override suspend fun document(origin: String): UpdateReply<UpdateDoc> = UpdateReply.SignedOut
        override suspend fun check(origin: String): UpdateReply<UpdateDoc> = UpdateReply.SignedOut
        override suspend fun deploy(origin: String, expectSha: String): UpdateReply<DeployAnswer> = UpdateReply.SignedOut
    }

    companion object {
        const val PATH = "/api/update"
        const val CHECK_PATH = "/api/update/check"
        const val DEPLOY_PATH = "/api/update/deploy"
        const val MAX_BODY_BYTES: Long = 256L * 1024L
        const val CALL_TIMEOUT_MS: Long = 20_000L

        /** The deploy POST re-reads the remote tip (git ls-remote) before it answers. */
        const val DEPLOY_TIMEOUT_MS: Long = 40_000L
    }
}

/** [ServerUpdateSource] over [FixedRouteHttp], with the client's per-call (server, credential) read. */
class HttpServerUpdate(
    http: OkHttpClient,
    private val authority: () -> FilesAuthority,
    maxBytes: Long = ServerUpdateSource.MAX_BODY_BYTES,
    callTimeoutMs: Long = ServerUpdateSource.CALL_TIMEOUT_MS,
    deployTimeoutMs: Long = ServerUpdateSource.DEPLOY_TIMEOUT_MS,
) : ServerUpdateSource {
    private val route = FixedRouteHttp(http, maxBytes, callTimeoutMs)
    private val deployRoute = FixedRouteHttp(http, maxBytes, deployTimeoutMs)

    override suspend fun document(origin: String): UpdateReply<UpdateDoc> =
        call(route, origin, FixedRouteHttp.Method.GET, ServerUpdateSource.PATH, null, ServerUpdateJson::document)

    override suspend fun check(origin: String): UpdateReply<UpdateDoc> =
        call(route, origin, FixedRouteHttp.Method.POST, ServerUpdateSource.CHECK_PATH, null, ServerUpdateJson::document)

    override suspend fun deploy(origin: String, expectSha: String): UpdateReply<DeployAnswer> =
        call(
            deployRoute, origin, FixedRouteHttp.Method.POST, ServerUpdateSource.DEPLOY_PATH,
            JsonObject(mapOf("expectSha" to JsonPrimitive(expectSha))), ServerUpdateJson::deployAnswer,
            answers = setOf(202, 400, 409, 413, 500, 502),
        )

    private suspend fun <T> call(
        route: FixedRouteHttp,
        origin: String,
        method: FixedRouteHttp.Method,
        path: String,
        body: JsonObject?,
        parse: (Int, JsonObject) -> T?,
        answers: Set<Int> = setOf(200),
    ): UpdateReply<T> =
        when (val out = route.call(authority(), origin, method, path, body)) {
            FixedRouteHttp.Outcome.SignedOut -> UpdateReply.SignedOut
            FixedRouteHttp.Outcome.LocalNetworkBlocked -> UpdateReply.Failed(null)
            is FixedRouteHttp.Outcome.OtherOrigin -> UpdateReply.Failed(null)
            is FixedRouteHttp.Outcome.NotBuilt -> UpdateReply.Failed(null)
            // A sign-in page answered instead of Tether: nothing was followed; the person is told so.
            is FixedRouteHttp.Outcome.Blocked -> UpdateReply.Refused(out.code, ServerUpdateCopy.GATEWAY_BLOCKED)
            is FixedRouteHttp.Outcome.Unreachable -> UpdateReply.Failed(null)
            is FixedRouteHttp.Outcome.Answered -> answered(out, parse, answers)
        }

    private fun <T> answered(out: FixedRouteHttp.Outcome.Answered, parse: (Int, JsonObject) -> T?, answers: Set<Int>): UpdateReply<T> {
        val json = out.json
        val error = json?.let(DeviceSecurityJson::errorSentence)
        return when {
            out.code in answers -> json?.let { parse(out.code, it) }?.let { UpdateReply.Ok(it) } ?: UpdateReply.Failed(out.code)
            out.code == 401 && out.jsonType -> UpdateReply.SignedOut
            out.code == 404 -> UpdateReply.Unsupported
            out.code == 403 -> UpdateReply.Refused(403, error.orEmpty())
            else -> UpdateReply.Failed(out.code)
        }
    }
}

/** The tolerant, bounded read of the three answers: a field of the wrong type is absent; every string is cut before it is kept. */
object ServerUpdateJson {
    const val MAX_TEXT = 300
    const val MAX_NOTES = 5
    const val MAX_NOTE = 200

    /** Null without a boolean `enabled`: not the route's answer (a gateway's `{"error": …}` at 200), so it never replaces a good document. */
    fun document(@Suppress("UNUSED_PARAMETER") code: Int, o: JsonObject): UpdateDoc? {
        val enabled = bool(o["enabled"]) ?: return null
        val current = o["current"] as? JsonObject
        val latest = o["latest"] as? JsonObject
        val pending = when (bool(o["pending"])) {
            true -> UpdatePending.Yes
            false -> UpdatePending.No
            null -> UpdatePending.Unknown
        }
        return UpdateDoc(
            enabled = enabled,
            currentVersion = string(current?.get("version"), 40)?.takeIf { it.isNotBlank() },
            currentSha = string(current?.get("sha"), 64),
            latestSha = string(latest?.get("sha"), 64)?.takeIf { it.isNotBlank() },
            latestVersion = string(latest?.get("version"), 40)?.takeIf { it.isNotBlank() },
            pending = pending,
            checkedAt = long(o["checkedAt"]),
            installedAhead = bool(o["installedAhead"]) == true,
            deployAvailable = bool(o["deployAvailable"]) ?: true,
            notes = (o["notes"] as? JsonArray).orEmpty().mapNotNull { string(it, MAX_NOTE)?.trim()?.takeIf { n -> n.isNotEmpty() } }.take(MAX_NOTES),
            deploy = (o["deploy"] as? JsonObject)?.let(::deploy),
            currentNotes = if (o.containsKey("currentNotes")) groups(o["currentNotes"]) else null,
            versions = versions(o["versions"]),
        )
    }

    /** web `parseVersions`: at most five, each with a non-blank version (trimmed, cut to 40) seen once, and its groups read by [groups]. */
    fun versions(element: JsonElement?): List<UpdateVersion> {
        val out = mutableListOf<UpdateVersion>()
        for (v in (element as? JsonArray).orEmpty()) {
            if (out.size >= MAX_VERSIONS) break
            val o = v as? JsonObject ?: continue
            val p = o["version"] as? JsonPrimitive ?: continue
            if (!p.isString || p.content.isBlank()) continue
            val version = p.content.trim().take(40)
            if (out.any { it.version == version }) continue
            out += UpdateVersion(version, groups(o["groups"]))
        }
        return out
    }

    /** web `parseGroups`: at most one "whats-new" and one "bug-fixes" group, each with at least one usable note; anything else is dropped. */
    fun groups(element: JsonElement?): List<UpdateNoteGroup> {
        val out = mutableListOf<UpdateNoteGroup>()
        for (g in (element as? JsonArray).orEmpty()) {
            if (out.size >= MAX_GROUPS) break
            val o = g as? JsonObject ?: continue
            val category = string(o["category"], 16) ?: continue
            val title = GROUP_TITLES[category] ?: continue
            if (out.any { it.category == category }) continue
            val notes = (o["notes"] as? JsonArray).orEmpty().mapNotNull { string(it, MAX_NOTE)?.trim()?.takeIf { n -> n.isNotEmpty() } }.take(MAX_GROUP_NOTES)
            if (notes.isEmpty()) continue
            out += UpdateNoteGroup(category, title, notes)
        }
        return out
    }

    private const val MAX_GROUPS = 2
    private const val MAX_VERSIONS = 5
    private const val MAX_GROUP_NOTES = 40
    private val GROUP_TITLES by perLanguage { mapOf("whats-new" to tr("What's new"), "bug-fixes" to tr("Bug fixes")) }

    fun deploy(o: JsonObject): UpdateDeploy? {
        val id = string(o["id"], 128) ?: return null
        val state = DeployState.of(string(o["state"], 16)) ?: return null
        val phase = string(o["phase"], 32).orEmpty()
        val count = long(o["phaseCount"])?.takeIf { it > 0 }?.toInt() ?: UpdatePhases.COUNT
        val index = (long(o["phaseIndex"])?.toInt() ?: UpdatePhases.indexOfKey(phase)).coerceIn(0, count - 1)
        val drain = o["drain"] as? JsonObject
        val inFlight = long(drain?.get("inFlight"))?.toInt()
        return UpdateDeploy(
            id = id,
            state = state,
            phase = phase,
            phaseIndex = index,
            phaseCount = count,
            version = string(o["version"], 40),
            toSha = string(o["toSha"], 64),
            startedAt = iso(o["startedAt"]),
            updatedAt = iso(o["updatedAt"]),
            endedAt = iso(o["endedAt"]),
            drainInFlight = inFlight,
            drainDeadline = if (inFlight != null) iso(drain?.get("deadline")) else null,
            message = string(o["message"], MAX_TEXT).orEmpty(),
            reason = string(o["reason"], 64),
            productionTouched = bool(o["productionTouched"]) == true,
        )
    }

    /** Any JSON object is an answer; [DeployAnswer.status] and `code` say which. */
    fun deployAnswer(status: Int, o: JsonObject): DeployAnswer {
        val latest = o["latest"] as? JsonObject
        return DeployAnswer(
            status = status,
            code = string(o["code"], 64),
            error = string(o["error"], MAX_TEXT)?.takeIf { it.isNotBlank() },
            id = string(o["id"], 128)?.takeIf { it.isNotBlank() },
            latestSha = string(latest?.get("sha"), 64)?.takeIf { it.isNotBlank() },
            latestVersion = string(latest?.get("version"), 40)?.takeIf { it.isNotBlank() },
        )
    }

    private fun iso(element: JsonElement?): Long? {
        val s = string(element, 40) ?: return null
        return try { Instant.parse(s).toEpochMilli() } catch (_: Exception) { null }
    }

    private fun long(element: JsonElement?): Long? {
        val p = element as? JsonPrimitive ?: return null
        if (p.isString || p is JsonNull) return null
        return p.content.toLongOrNull()
    }

    private fun string(element: JsonElement?, max: Int): String? {
        val p = element as? JsonPrimitive ?: return null
        if (!p.isString) return null
        return TextCut.cut(p.content, max)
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
