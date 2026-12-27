package com.tether.app.client

import com.tether.app.protocol.i18n.dateFormatter
import com.tether.app.protocol.i18n.DateKind
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient

// The one-year Claude token: what the server says about it, its words, and the routes under
// `/api/claude-accounts/<id>/year-token`. `<id>` is the id of `GET /api/usage/accounts` ("default" = the
// host login). The token itself only ever travels TO the server; no answer carries it.

/** `claude[].yearToken` (epoch ms). [endsAtKnown] false: the end date is an estimate ("about"). */
data class ClaudeYearToken(val endsAt: Double, val endsAtKnown: Boolean, val ended: Boolean)

/** `claude[].credentialInUse`. */
enum class ClaudeCredential { Login, YearToken, None }

/** The words for a token, shared by Settings and the Accounts & limits card. */
object ClaudeYearTokenText {
    enum class Tone { Calm, Soon, Ended }

    data class Line(val text: String, val tone: Tone)

    const val SOON_DAYS = 7L
    private const val DAY_MS = 86_400_000.0
    private val DATE: DateTimeFormatter get() = dateFormatter(DateKind.DayMonthYear, "MMM d, yyyy", Locale.US)

    fun ends(token: ClaudeYearToken, now: Double, zone: ZoneId = ZoneId.systemDefault()): Line {
        val date = DATE.format(Instant.ofEpochMilli(token.endsAt.toLong()).atZone(zone))
        // Whole sentences: a known end date and an estimated one ("about") are separate templates.
        if (token.ended || now >= token.endsAt) {
            val ended = if (token.endsAtKnown) tr("One-year token ended {date}.", "date" to date) else tr("One-year token ended about {date}.", "date" to date)
            return Line(ended, Tone.Ended)
        }
        val days = ceil((token.endsAt - now) / DAY_MS).toLong()
        val count = days.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        val ends = if (token.endsAtKnown) {
            trn(count, "One-year token ends {date}, in {n} day.", "One-year token ends {date}, in {n} days.", "date" to date, "n" to days)
        } else {
            trn(count, "One-year token ends about {date}, in {n} day.", "One-year token ends about {date}, in {n} days.", "date" to date, "n" to days)
        }
        return Line(ends, if (days <= SOON_DAYS) Tone.Soon else Tone.Calm)
    }

    fun inUse(credential: ClaudeCredential?): String? = when (credential) {
        ClaudeCredential.YearToken -> tr("In use now: the one-year token. Sign in again to use the normal sign-in.")
        ClaudeCredential.Login -> tr("In use now: the normal sign-in.")
        ClaudeCredential.None -> tr("In use now: nothing. Sign in again.")
        null -> null
    }
}

/** A pasted token. It prints as `***`; only this module reads it, to build the one request body that carries it. */
class ClaudeYearTokenSecret(private val value: String) {
    internal fun reveal(): String = value.trim()

    val isBlank: Boolean get() = value.isBlank()

    override fun toString(): String = "ClaudeYearTokenSecret(***)"
    override fun equals(other: Any?): Boolean = other === this
    override fun hashCode(): Int = 0
}

/** The make/paste flow's states; [Unknown] covers no status, `idle` and a word this client does not know. */
enum class ClaudeYearTokenStatus { PendingUrl, AwaitingCode, Checking, ConfirmAccount, Success, Error, Unknown }

/**
 * `{status, url?, message?, flowId?, yearToken?}`. [message] is raw server text, bounded; drawn by the label
 * rule. [flowId] names the open flow and goes back with code and confirm (an older server sends none).
 */
data class ClaudeYearTokenState(
    val status: ClaudeYearTokenStatus,
    val link: ClaudeLoginLink? = null,
    val linkRefused: Boolean = false,
    val message: String? = null,
    val flowId: String? = null,
    val yearToken: ClaudeYearToken? = null,
)

interface ClaudeYearTokenActions {
    suspend fun poll(origin: String, accountId: String): SecurityResult<ClaudeYearTokenState>
    suspend fun start(origin: String, accountId: String): SecurityResult<ClaudeYearTokenState>
    suspend fun submitCode(origin: String, accountId: String, code: ClaudeLoginCode, flowId: String? = null): SecurityResult<ClaudeYearTokenState>

    /** [madeOn]: the day it was made, `yyyy-MM-dd`. */
    suspend fun paste(origin: String, accountId: String, token: ClaudeYearTokenSecret, madeOn: String?): SecurityResult<ClaudeYearTokenState>

    /** "Use it anyway" after `confirm-account`. */
    suspend fun confirm(origin: String, accountId: String, flowId: String? = null): SecurityResult<ClaudeYearTokenState>
    /** [flowId] names the flow to end, so a stale screen never ends a later one; null = the plain cancel. */
    suspend fun cancel(origin: String, accountId: String, flowId: String? = null): SecurityResult<ClaudeYearTokenState>
    suspend fun remove(origin: String, accountId: String): SecurityResult<ClaudeYearTokenState>

    object Unavailable : ClaudeYearTokenActions {
        private fun none(): SecurityResult<ClaudeYearTokenState> = SecurityResult.SignedOut()
        override suspend fun poll(origin: String, accountId: String) = none()
        override suspend fun start(origin: String, accountId: String) = none()
        override suspend fun submitCode(origin: String, accountId: String, code: ClaudeLoginCode, flowId: String?) = none()
        override suspend fun paste(origin: String, accountId: String, token: ClaudeYearTokenSecret, madeOn: String?) = none()
        override suspend fun confirm(origin: String, accountId: String, flowId: String?) = none()
        override suspend fun cancel(origin: String, accountId: String, flowId: String?) = none()
        override suspend fun remove(origin: String, accountId: String) = none()
    }

    companion object {
        fun tokenPath(id: String) = "${ClaudeAccountActions.accountPath(id)}/year-token"
        fun startPath(id: String) = "${tokenPath(id)}/start"
        fun pollPath(id: String) = "${tokenPath(id)}/poll"
        fun codePath(id: String) = "${tokenPath(id)}/code"
        fun pastePath(id: String) = "${tokenPath(id)}/paste"
        fun confirmPath(id: String) = "${tokenPath(id)}/confirm"

        const val MAX_MESSAGE = 500
    }
}

/** [ClaudeYearTokenActions] over [FixedRouteHttp], with the client's per-call (server, credential) read. */
class HttpClaudeYearTokenActions(
    http: OkHttpClient,
    private val authority: () -> FilesAuthority,
    maxBytes: Long = ClaudeAccountActions.MAX_BODY_BYTES,
    callTimeoutMs: Long = ClaudeAccountActions.CALL_TIMEOUT_MS,
) : ClaudeYearTokenActions {
    private val route = FixedRouteHttp(http, maxBytes, callTimeoutMs)

    override suspend fun poll(origin: String, accountId: String) =
        call(origin, accountId, FixedRouteHttp.Method.GET, ClaudeYearTokenActions.pollPath(accountId), null)

    override suspend fun start(origin: String, accountId: String) =
        call(origin, accountId, FixedRouteHttp.Method.POST, ClaudeYearTokenActions.startPath(accountId), JsonObject(emptyMap()))

    override suspend fun submitCode(origin: String, accountId: String, code: ClaudeLoginCode, flowId: String?): SecurityResult<ClaudeYearTokenState> {
        val value = code.reveal()
        if (value.isEmpty()) return SecurityResult.NotSent(origin)
        return call(origin, accountId, FixedRouteHttp.Method.POST, ClaudeYearTokenActions.codePath(accountId), buildJsonObject {
            put("code", value)
            if (flowId != null) put("flowId", flowId)
        })
    }

    override suspend fun paste(origin: String, accountId: String, token: ClaudeYearTokenSecret, madeOn: String?): SecurityResult<ClaudeYearTokenState> {
        val value = token.reveal()
        if (value.isEmpty()) return SecurityResult.NotSent(origin)
        val body = buildJsonObject {
            put("token", value)
            if (!madeOn.isNullOrEmpty()) put("madeOn", madeOn)
        }
        return call(origin, accountId, FixedRouteHttp.Method.POST, ClaudeYearTokenActions.pastePath(accountId), body)
    }

    override suspend fun confirm(origin: String, accountId: String, flowId: String?) =
        call(origin, accountId, FixedRouteHttp.Method.POST, ClaudeYearTokenActions.confirmPath(accountId), buildJsonObject {
            if (flowId != null) put("flowId", flowId)
        })

    override suspend fun cancel(origin: String, accountId: String, flowId: String?) =
        call(origin, accountId, FixedRouteHttp.Method.DELETE, ClaudeYearTokenActions.startPath(accountId), flowId?.let {
            buildJsonObject { put("flowId", it) }
        })

    override suspend fun remove(origin: String, accountId: String) =
        call(origin, accountId, FixedRouteHttp.Method.DELETE, ClaudeYearTokenActions.tokenPath(accountId), null)

    private suspend fun call(
        origin: String,
        accountId: String,
        method: FixedRouteHttp.Method,
        path: String,
        body: JsonObject?,
    ): SecurityResult<ClaudeYearTokenState> {
        if (!ClaudeAccountsJson.isAccountId(accountId)) return SecurityResult.NotSent(origin)
        return when (val out = route.call(authority(), origin, method, path, body)) {
            FixedRouteHttp.Outcome.SignedOut -> SecurityResult.SignedOut()
            FixedRouteHttp.Outcome.LocalNetworkBlocked -> SecurityResult.LocalNetworkBlocked
            is FixedRouteHttp.Outcome.OtherOrigin -> SecurityResult.NotSent(out.origin)
            is FixedRouteHttp.Outcome.NotBuilt -> SecurityResult.NotSent(out.origin)
            is FixedRouteHttp.Outcome.Blocked -> SecurityResult.Blocked(out.code, out.origin)
            is FixedRouteHttp.Outcome.Unreachable -> SecurityResult.Unavailable(null, out.origin)
            is FixedRouteHttp.Outcome.Answered -> answered(out)
        }
    }

    private fun answered(out: FixedRouteHttp.Outcome.Answered): SecurityResult<ClaudeYearTokenState> {
        val json = out.json
        val error = json?.let(DeviceSecurityJson::errorSentence)
        val success = out.code == 200 || out.code == 201 || out.code == 202
        return when {
            success && json != null && text(json["ok"], quoted = false) != "false" -> SecurityResult.Ok(state(json), out.origin, null)
            out.code == 401 && out.jsonType -> SecurityResult.SignedOut(out.origin)
            out.code == 403 && error != null && error.startsWith(DeviceSecuritySource.OWNER_REFUSAL_OPENING) -> SecurityResult.OwnerSignInNeeded(out.origin)
            json != null && (success || out.code in REFUSAL_CODES) -> {
                val sentence = text(json["message"]) ?: ClaudeAccountActionCopy.forCode(error) ?: error
                if (sentence != null) SecurityResult.Refused(out.code, sentence, out.origin) else SecurityResult.Unavailable(out.code, out.origin)
            }
            else -> SecurityResult.Unavailable(out.code, out.origin)
        }
    }

    private fun state(o: JsonObject): ClaudeYearTokenState {
        val status = when (text(o["status"])) {
            "pending-url" -> ClaudeYearTokenStatus.PendingUrl
            "awaiting-code" -> ClaudeYearTokenStatus.AwaitingCode
            "checking" -> ClaudeYearTokenStatus.Checking
            "confirm-account" -> ClaudeYearTokenStatus.ConfirmAccount
            "success" -> ClaudeYearTokenStatus.Success
            "error" -> ClaudeYearTokenStatus.Error
            else -> ClaudeYearTokenStatus.Unknown
        }
        val raw = text(o["url"])
        val link = ClaudeLoginLink.parse(raw)
        return ClaudeYearTokenState(
            status,
            link,
            linkRefused = raw != null && link == null,
            message = (text(o["message"]) ?: text(o["error"]))?.take(ClaudeYearTokenActions.MAX_MESSAGE),
            flowId = text(o["flowId"]),
            yearToken = UsageJson.yearToken(o["yearToken"]),
        )
    }

    /** A string field (or, with [quoted] false, a bare literal such as `false`). */
    private fun text(element: Any?, quoted: Boolean = true): String? {
        val p = element as? JsonPrimitive ?: return null
        if (p is JsonNull || p.isString != quoted) return null
        return p.content.takeIf { it.isNotEmpty() }
    }

    private companion object {
        val REFUSAL_CODES = setOf(400, 403, 404, 409, 413, 415, 429)
    }
}
