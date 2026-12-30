package com.tether.app.client

import com.tether.app.protocol.SessionCommandOption
import com.tether.app.protocol.reduce.SlashText
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient

// W129 (tth-7yrb): the "/" list of a chat that does not exist yet (tether hooks/use-new-chat-commands.ts):
//   POST /api/slash-commands {provider, cwd, profileId?, message?} -> {commands, refusal: {code, params, message} | null}
// 400: the choice is one a create would refuse too. 404: an older server. Nothing is created and no turn starts.

/** The list is kept per provider, account and folder: no session id. */
data class NewChatChoice(val provider: String, val profileId: String?, val cwd: String)

/** Why the message asked about cannot be the first one ([name]: the command; [control]: Tether's own control for it). */
data class NewChatRefusal(val code: String, val name: String, val control: String?, val message: String)

data class NewChatAnswer(val commands: List<SessionCommandOption>, val refusal: NewChatRefusal?)

interface NewChatSlashSource {
    /** Null = no answer (an older server, a refused choice, another server, the network): the caller goes on without one. */
    suspend fun ask(origin: String, choice: NewChatChoice, message: String?): NewChatAnswer?

    object Unavailable : NewChatSlashSource {
        override suspend fun ask(origin: String, choice: NewChatChoice, message: String?): NewChatAnswer? = null
    }

    companion object {
        const val PATH = "/api/slash-commands"

        /** The protocol of the slash packet: below it the app asks nothing and reads no first message as a command. */
        const val PROTOCOL = 200

        /** From this protocol the create itself carries the first command (`firstSlash`) and nothing is asked before it. */
        const val FIRST_SLASH_PROTOCOL = 201

        /** lib/slash.ts firstMessageHead: the name, and only whether words follow it. Never the words. */
        fun firstHead(command: SlashText): String = "/" + head(command.name) + if (command.args.isEmpty()) "" else " x"

        /**
         * The server reads at most 4096 characters of body and answers 400 past it. What it decides from is the name and
         * whether words follow it, so only the head of the message is sent.
         */
        const val MESSAGE_HEAD = 500

        fun head(message: String): String {
            val head = message.take(MESSAGE_HEAD)
            return if (head.lastOrNull()?.isHighSurrogate() == true) head.dropLast(1) else head
        }

        /** The server lists at most 500 rows of bounded text. */
        const val MAX_BODY_BYTES: Long = 2L * 1024L * 1024L

        /** A list read asks the harness for its commands, which can take seconds. */
        const val CALL_TIMEOUT_MS: Long = 15_000L
    }
}

/** [NewChatSlashSource] over [FixedRouteHttp], with the client's per-call (server, credential) read. */
class HttpNewChatSlash(
    http: OkHttpClient,
    private val authority: () -> FilesAuthority,
) : NewChatSlashSource {
    private val route = FixedRouteHttp(http, NewChatSlashSource.MAX_BODY_BYTES, NewChatSlashSource.CALL_TIMEOUT_MS)

    override suspend fun ask(origin: String, choice: NewChatChoice, message: String?): NewChatAnswer? {
        val body = buildJsonObject {
            put("provider", choice.provider)
            put("cwd", choice.cwd)
            choice.profileId?.let { put("profileId", it) }
            message?.let { put("message", NewChatSlashSource.head(it)) }
        }
        val out = route.call(authority(), origin, FixedRouteHttp.Method.POST, NewChatSlashSource.PATH, body = body)
        if (out !is FixedRouteHttp.Outcome.Answered || out.code !in 200..299) return null
        return out.json?.let(NewChatSlashJson::answer)
    }
}

object NewChatSlashJson {
    private val json = Json { ignoreUnknownKeys = true }

    /** Null when the body has no row list. A row that does not read is dropped. */
    fun answer(body: JsonObject): NewChatAnswer? {
        val rows = body["commands"] as? JsonArray ?: return null
        val commands = rows.mapNotNull { runCatching { json.decodeFromJsonElement(SessionCommandOption.serializer(), it) }.getOrNull() }
        return NewChatAnswer(commands, refusal(body["refusal"]))
    }

    private fun refusal(element: JsonElement?): NewChatRefusal? {
        val o = element as? JsonObject ?: return null
        val code = text(o["code"]) ?: return null
        val params = o["params"] as? JsonObject
        return NewChatRefusal(code, text(params?.get("name")).orEmpty(), text(params?.get("control")), text(o["message"]).orEmpty())
    }

    private fun text(element: JsonElement?): String? = (element as? JsonPrimitive)?.takeIf { it.isString }?.content
}
