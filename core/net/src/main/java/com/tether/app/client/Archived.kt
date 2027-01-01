package com.tether.app.client

import com.tether.app.protocol.TetherJson
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.model.AgentSession
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient

// GH #350: archived chats. The web's lib/archived-view.ts over the console routes; the rules and the words are the web's.

/** What the server says about reopening one chat. */
data class ArchivedVerdict(val ok: Boolean, val openId: String? = null, val code: String = "", val successor: String? = null)

/** A row of GET /api/sessions/archived. */
data class ArchivedRow(val session: AgentSession, val reopen: ArchivedVerdict)

sealed interface ReopenOutcome {
    data class Opened(val id: String) : ReopenOutcome
    data class Refused(val code: String, val successor: String? = null) : ReopenOutcome

    /** 503 `restart_needed`, or a server without the route. */
    data object Restart : ReopenOutcome

    /** Nobody can tell whether it happened. */
    data object Lost : ReopenOutcome
    data object Failed : ReopenOutcome
}

sealed interface ArchivedPage {
    data class Ok(val rows: List<ArchivedRow>, val next: String?) : ArchivedPage

    /** [restart]: an older server (404) or `restart_needed`. [olderServer]: the 404 alone, a server without the route. */
    data class Failed(val restart: Boolean, val olderServer: Boolean = false) : ArchivedPage
}

object Archived {
    private val RETIRED = setOf("reasonix")

    fun isRetired(provider: String?): Boolean = provider in RETIRED

    /** A refusal that stays true if asked again, so the button gives way to the reason. */
    fun isFinalRefusal(code: String): Boolean =
        code == "folder_missing" || code == "handed_off" || code == "not_resumable" || code == "not_found"

    /** The text for a refusal code. `not_resumable` covers two causes, told apart by the row itself. */
    fun reason(code: String, provider: String): String = when (code) {
        "folder_missing" -> tr("Its folder is gone, so you can read this chat but not continue it.")
        "handed_off" -> tr("This chat was handed off; continue in the session that took it over.")
        "teardown_in_progress" -> tr("Its worktree is still being cleaned up. Try again when that has finished.")
        "not_found" -> tr("This chat is no longer in Tether. Look for it in the CLI history.")
        "not_resumable" -> if (isRetired(provider)) {
            tr("{provider} was removed from Tether, so you can read this chat but not continue it.", "provider" to provider)
        } else {
            tr("This chat was imported read only, so it cannot be continued.")
        }
        else -> tr("Could not reopen this chat. Try again.")
    }

    /**
     * The refusal the read-only bar shows, or null for the Reopen button. The server's [verdict] wins over what the row says
     * about itself; the row speaks only when there is no verdict.
     */
    fun barRefusal(provider: String, readOnly: Boolean, verdict: ArchivedVerdict?): ArchivedVerdict? = when {
        verdict == null -> if (isRetired(provider) || readOnly) ArchivedVerdict(ok = false, code = "not_resumable") else null
        verdict.ok || !isFinalRefusal(verdict.code) -> null
        else -> verdict
    }

    /** The meaning of POST /api/sessions/<id>/reopen. */
    fun outcome(status: Int, body: JsonObject?): ReopenOutcome {
        val code = body.text("code").orEmpty()
        return when {
            code == "outcome_unknown" -> ReopenOutcome.Lost
            status == 200 -> body.text("id")?.let { ReopenOutcome.Opened(it) } ?: ReopenOutcome.Lost
            status == 409 || (status == 404 && code == "not_found") -> ReopenOutcome.Refused(code, body.text("successor"))
            status == 404 || code == "restart_needed" -> ReopenOutcome.Restart
            status == 502 || status == 503 || status == 504 -> ReopenOutcome.Lost
            else -> ReopenOutcome.Failed
        }
    }

    /**
     * Whether this server has the archived list, after [page] answered: true shows the "Archived" row and its Reopen, false keeps
     * today's group. An answer that says nothing about the server (offline, an error) keeps [was].
     */
    fun listed(page: ArchivedPage, was: Boolean): Boolean = when {
        page is ArchivedPage.Ok -> true
        page is ArchivedPage.Failed && page.olderServer -> false
        page is ArchivedPage.Failed && page.restart -> true
        else -> was
    }

    /** Title, folder or id, case-insensitive (the web's archivedMatches). */
    fun matches(session: AgentSession, query: String): Boolean {
        val needle = query.trim().lowercase(java.util.Locale.ROOT)
        return needle.isNotEmpty() && listOfNotNull(session.id, session.name, session.cwd, session.listCwd)
            .any { it.lowercase(java.util.Locale.ROOT).contains(needle) }
    }

    /** A page from a 200 body, or null when it is not one. A row that cannot be read is left out. */
    fun page(body: JsonObject?): ArchivedPage.Ok? {
        val sessions = body?.get("sessions") as? JsonArray ?: return null
        val rows = sessions.mapNotNull { element ->
            val row = element as? JsonObject ?: return@mapNotNull null
            val session = try {
                TetherJson.decodeFromJsonElement(AgentSession.serializer(), row)
            } catch (_: IllegalArgumentException) {
                return@mapNotNull null
            }
            val verdict = row["reopen"] as? JsonObject
            ArchivedRow(
                session,
                ArchivedVerdict(
                    ok = (verdict?.get("ok") as? JsonPrimitive)?.content == "true",
                    openId = verdict.text("openId"),
                    code = verdict.text("code").orEmpty(),
                    successor = verdict.text("successor"),
                ),
            )
        }
        return ArchivedPage.Ok(rows, body.text("next"))
    }

    private fun JsonObject?.text(key: String): String? =
        (this?.get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotEmpty() }
}

/** The two console routes. */
interface ArchivedSource {
    /** Newest first; [query] matches title, folder or id; [before] is the previous page's `next`. */
    suspend fun page(query: String, before: String?): ArchivedPage

    /** One request; a lost answer is asked once more (an open chat answers `reopened:false`). */
    suspend fun reopen(sessionId: String): ReopenOutcome

    object Unavailable : ArchivedSource {
        override suspend fun page(query: String, before: String?): ArchivedPage = ArchivedPage.Failed(restart = false)
        override suspend fun reopen(sessionId: String): ReopenOutcome = ReopenOutcome.Failed
    }
}

/** [ArchivedSource] over [FixedRouteHttp]. */
class HttpArchived(
    http: OkHttpClient,
    private val authority: () -> FilesAuthority,
    maxBytes: Long = MAX_BODY_BYTES,
    callTimeoutMs: Long = CALL_TIMEOUT_MS,
) : ArchivedSource {
    private val route = FixedRouteHttp(http, maxBytes, callTimeoutMs)

    override suspend fun page(query: String, before: String?): ArchivedPage {
        val asked = listOfNotNull(query.takeIf { it.isNotEmpty() }?.let { "q" to it }, before?.let { "before" to it })
        val outcome = route.call(
            authority(), null, FixedRouteHttp.Method.GET, LIST_PATH,
            query = asked.getOrNull(0), second = asked.getOrNull(1),
        )
        if (outcome !is FixedRouteHttp.Outcome.Answered) return ArchivedPage.Failed(restart = false)
        val page = if (outcome.code == 200) Archived.page(outcome.json) else null
        if (page != null) return page
        val code = (outcome.json?.get("code") as? JsonPrimitive)?.content
        val older = outcome.code == 404 && code != "restart_needed"
        return ArchivedPage.Failed(restart = older || code == "restart_needed", olderServer = older)
    }

    override suspend fun reopen(sessionId: String): ReopenOutcome {
        val first = once(sessionId)
        return if (first == ReopenOutcome.Lost) once(sessionId) else first
    }

    private suspend fun once(sessionId: String): ReopenOutcome =
        when (val outcome = route.call(authority(), null, FixedRouteHttp.Method.POST, "$LIST_BASE/$sessionId/reopen", once = true)) {
            is FixedRouteHttp.Outcome.Answered -> Archived.outcome(outcome.code, outcome.json)
            is FixedRouteHttp.Outcome.Unreachable -> ReopenOutcome.Lost
            else -> ReopenOutcome.Failed
        }

    companion object {
        const val LIST_BASE = "/api/sessions"
        const val LIST_PATH = "/api/sessions/archived"
        const val MAX_BODY_BYTES = 4L * 1024 * 1024
        const val CALL_TIMEOUT_MS = 30_000L
    }
}
