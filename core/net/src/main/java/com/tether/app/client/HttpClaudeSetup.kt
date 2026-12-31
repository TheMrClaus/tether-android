package com.tether.app.client

import com.tether.app.protocol.TetherJson
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient

private const val ROOT = "/api/claude-setup"

/** A whole listing, or a text shown up to 1 MB with its JSON escaping. */
private const val MAX_ANSWER_BYTES = 4L * 1024 * 1024
private const val TIMEOUT_MS = 30_000L

/** A rule or account id as it may stand in a path: it can never name another route. */
private val ID = Regex("^[A-Za-z0-9_-]{1,128}$")

private const val AGENTS = "$ROOT/agents"

@Serializable private data class AgentText(val agent: SetupRule, val text: String)
@Serializable private data class AgentSaved(val agent: SetupRule)
@Serializable private data class AgentChosen(val agent: SetupRule, val saved: SetupRule? = null)

/** The server keeps an agent file's own line ends; the editor works with plain ones. */
private fun plain(text: String): String = text.replace("\r\n", "\n")

private inline fun <A, B> SetupAnswer<A>.shaped(shape: (A) -> B): SetupAnswer<B> = when (this) {
    is SetupAnswer.Ok -> SetupAnswer.Ok(shape(body))
    is SetupAnswer.Failed -> copy(text = text?.let(::plain))
}

/** [ClaudeSetupApi] over [FixedRouteHttp], with the client's per-call (server, credential) read. Nothing is logged or stored. */
class HttpClaudeSetup(http: OkHttpClient, private val authority: () -> FilesAuthority) : ClaudeSetupApi {
    private val route = FixedRouteHttp(http, MAX_ANSWER_BYTES, TIMEOUT_MS)

    override suspend fun view(origin: String) = get(origin, ROOT, SetupView.serializer())

    override suspend fun rule(origin: String, id: String) = withId(id) { get(origin, "$ROOT/rules/$id", SetupRuleReply.serializer()) }

    override suspend fun create(origin: String, name: String, text: String, paths: List<String>?, who: SetupWho) =
        send(origin, FixedRouteHttp.Method.POST, "$ROOT/rules", SetupRuleSaved.serializer()) {
            put("name", name)
            put("text", text)
            put("paths", strings(paths))
            put("who", who(who))
        }

    override suspend fun save(origin: String, id: String, rev: Int, text: String?, setPaths: Boolean, paths: List<String>?, who: SetupWho?) = withId(id) {
        send(origin, FixedRouteHttp.Method.PUT, "$ROOT/rules/$id", SetupRuleSaved.serializer()) {
            put("rev", rev)
            if (text != null) put("text", text)
            if (setPaths) put("paths", strings(paths))
            if (who != null) put("who", who(who))
        }
    }

    override suspend fun delete(origin: String, id: String, rev: Int) = withId(id) {
        send(origin, FixedRouteHttp.Method.DELETE, "$ROOT/rules/$id", SetupRuleDeleted.serializer()) { put("rev", rev) }
    }

    override suspend fun choose(origin: String, id: String, rev: Int, accountId: String, choice: String, sha256: String) = withId(id) {
        send(origin, FixedRouteHttp.Method.POST, "$ROOT/rules/$id/choice", SetupRuleChosen.serializer()) {
            put("rev", rev)
            put("accountId", accountId)
            put("choice", choice)
            put("sha256", sha256)
        }
    }

    override suspend fun adopt(origin: String, files: List<SetupAdoptFile>, who: SetupWho) =
        send(origin, FixedRouteHttp.Method.POST, "$ROOT/adopt", SetupRuleSaved.serializer()) {
            put("files", JsonArray(files.map { TetherJson.encodeToJsonElement(SetupAdoptFile.serializer(), it) }))
            put("who", who(who))
        }

    override suspend fun dismiss(origin: String, file: String, sha256: String) =
        send(origin, FixedRouteHttp.Method.POST, "$ROOT/offers/dismiss", SetupDone.serializer()) {
            put("file", file)
            put("sha256", sha256)
        }

    override suspend fun file(origin: String, accountId: String, file: String) =
        get(origin, "$ROOT/file", SetupFile.serializer(), query = "account" to accountId, second = "file" to file)

    override suspend fun instructions(origin: String) = get(origin, "$ROOT/instructions", SetupInstructionsReply.serializer())

    override suspend fun saveInstructions(origin: String, base: String?, text: String?, who: SetupWho?) =
        send(origin, FixedRouteHttp.Method.PUT, "$ROOT/instructions", SetupInstructionsSaved.serializer()) {
            put("base", base?.let(::JsonPrimitive) ?: JsonNull)
            if (text != null) put("text", text)
            if (who != null) put("who", who(who))
        }

    override suspend fun own(origin: String, accountId: String) = withId(accountId) { get(origin, "$ROOT/own/$accountId", SetupOwnReply.serializer()) }

    override suspend fun saveOwn(origin: String, accountId: String, base: String?, text: String) = withId(accountId) {
        send(origin, FixedRouteHttp.Method.PUT, "$ROOT/own/$accountId", SetupOwnReply.serializer()) {
            put("base", base?.let(::JsonPrimitive) ?: JsonNull)
            put("text", text)
        }
    }

    override suspend fun skills(origin: String) = get(origin, FixedRouteHttp.SKILLS_PATH, SetupSkills.serializer())

    override suspend fun saveSkill(origin: String, name: String, rev: Int, who: SetupWho) =
        skill(origin, FixedRouteHttp.Method.PUT, name, null) {
            put("who", who(who))
            put("rev", rev)
        }

    override suspend fun shareSkill(origin: String, name: String, accountId: String, rev: Int) =
        skill(origin, FixedRouteHttp.Method.POST, name, "share") {
            put("accountId", accountId)
            put("rev", rev)
        }

    override suspend fun chooseSkill(origin: String, name: String, accountId: String, choice: String, rev: Int) =
        skill(origin, FixedRouteHttp.Method.POST, name, "choice") {
            put("accountId", accountId)
            put("choice", choice)
            put("rev", rev)
        }

    /** A skill's name is a folder's: it travels as one encoded path segment. */
    private suspend fun skill(origin: String, method: FixedRouteHttp.Method, name: String, tail: String?, fields: JsonObjectBuilder.() -> Unit) =
        answer(
            route.call(authority(), origin, method, FixedRouteHttp.SKILLS_PATH, buildJsonObject(fields), once = true, skill = name to tail),
            SetupSkills.serializer(),
        )

    override suspend fun agents(origin: String) = get(origin, AGENTS, SetupAgentList.serializer())

    override val agentRoutes: ClaudeSetupApi by lazy { Agents(this) }

    private inner class Agents(rules: ClaudeSetupApi) : ClaudeSetupApi by rules {
        override suspend fun rule(origin: String, id: String) = withId(id) {
            get(origin, "$AGENTS/$id", AgentText.serializer()).shaped { SetupRuleReply(it.agent, plain(it.text)) }
        }

        override suspend fun create(origin: String, name: String, text: String, paths: List<String>?, who: SetupWho) =
            send(origin, FixedRouteHttp.Method.POST, AGENTS, AgentSaved.serializer()) {
                put("name", name)
                put("text", text)
                put("who", who(who))
            }.shaped { SetupRuleSaved(it.agent) }

        override suspend fun save(origin: String, id: String, rev: Int, text: String?, setPaths: Boolean, paths: List<String>?, who: SetupWho?) = withId(id) {
            send(origin, FixedRouteHttp.Method.PUT, "$AGENTS/$id", AgentSaved.serializer()) {
                put("rev", rev)
                if (text != null) put("text", text)
                if (who != null) put("who", who(who))
            }.shaped { SetupRuleSaved(it.agent) }
        }

        override suspend fun delete(origin: String, id: String, rev: Int) = withId(id) {
            send(origin, FixedRouteHttp.Method.DELETE, "$AGENTS/$id", SetupRuleDeleted.serializer()) { put("rev", rev) }
        }

        override suspend fun choose(origin: String, id: String, rev: Int, accountId: String, choice: String, sha256: String) = withId(id) {
            send(origin, FixedRouteHttp.Method.POST, "$AGENTS/$id/choice", AgentChosen.serializer()) {
                put("rev", rev)
                put("accountId", accountId)
                put("choice", choice)
                put("sha256", sha256)
            }.shaped { SetupRuleChosen(it.agent, it.saved) }
        }

        override suspend fun adopt(origin: String, files: List<SetupAdoptFile>, who: SetupWho) =
            send(origin, FixedRouteHttp.Method.POST, "$AGENTS/adopt", AgentSaved.serializer()) {
                put("files", JsonArray(files.map { TetherJson.encodeToJsonElement(SetupAdoptFile.serializer(), it) }))
                put("who", who(who))
            }.shaped { SetupRuleSaved(it.agent) }

        override suspend fun dismiss(origin: String, file: String, sha256: String) =
            send(origin, FixedRouteHttp.Method.POST, "$AGENTS/offers/dismiss", SetupDone.serializer()) {
                put("file", file)
                put("sha256", sha256)
            }

        override suspend fun file(origin: String, accountId: String, file: String) =
            get(origin, "$AGENTS/file", SetupFile.serializer(), query = "account" to accountId, second = "file" to file)
                .shaped { it.copy(text = it.text?.let(::plain)) }
    }

    private fun who(who: SetupWho) = TetherJson.encodeToJsonElement(SetupWho.serializer(), who)

    private fun strings(list: List<String>?) = list?.let { JsonArray(it.map(::JsonPrimitive)) } ?: JsonNull

    private inline fun <T> withId(id: String, call: () -> SetupAnswer<T>): SetupAnswer<T> = if (ID.matches(id)) call() else SetupAnswer.Failed(0)

    private suspend fun <T> get(
        origin: String,
        path: String,
        shape: KSerializer<T>,
        query: Pair<String, String>? = null,
        second: Pair<String, String>? = null,
    ) = answer(route.call(authority(), origin, FixedRouteHttp.Method.GET, path, query = query, second = second), shape)

    private suspend fun <T> send(origin: String, method: FixedRouteHttp.Method, path: String, shape: KSerializer<T>, fields: JsonObjectBuilder.() -> Unit) =
        answer(route.call(authority(), origin, method, path, buildJsonObject(fields), once = true), shape)

    private fun <T> answer(out: FixedRouteHttp.Outcome, shape: KSerializer<T>): SetupAnswer<T> {
        if (out !is FixedRouteHttp.Outcome.Answered) {
            return SetupAnswer.Failed(
                when (out) {
                    // The page says "sign in again" for both.
                    FixedRouteHttp.Outcome.SignedOut -> 403
                    else -> 0
                },
            )
        }
        val json = out.json
        if (out.code == 200 || out.code == 201) {
            val body = json?.let { runCatching { TetherJson.decodeFromJsonElement(shape, it) }.getOrNull() }
            return if (body != null) SetupAnswer.Ok(body) else SetupAnswer.Failed(out.code)
        }
        fun word(key: String) = (json?.get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
        return SetupAnswer.Failed(
            status = if (out.code == 401) 403 else out.code,
            code = word("code").orEmpty(),
            error = word("error").orEmpty(),
            rev = (json?.get("rev") as? JsonPrimitive)?.content?.toIntOrNull(),
            sha256 = word("sha256"),
            text = word("text"),
            ruleId = word("ruleId"),
            file = word("file"),
        )
    }
}
