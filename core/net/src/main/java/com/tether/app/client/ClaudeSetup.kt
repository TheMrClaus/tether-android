package com.tether.app.client

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import com.tether.app.protocol.TetherJson

// Shared setup for Claude accounts (tth-7k0g): the routes under /api/claude-setup, as the web's
// lib/claude-setup-types.ts shapes them (fixtures: src/test/resources/claude-setup). Every route is
// owner-grade and JSON, on [FixedRouteHttp]. A GET of the prefix answering 404 is an older server.

/** `{all:true, except}` or `{accounts}`; `accounts: []` is "not in use". Build with [everyone] or [only]. */
@Serializable
data class SetupWho(val all: Boolean = false, val except: List<String>? = null, val accounts: List<String>? = null) {
    fun includes(id: String): Boolean = if (all) id !in except.orEmpty() else id in accounts.orEmpty()

    companion object {
        fun everyone(except: List<String> = emptyList()) = SetupWho(all = true, except = except)
        fun only(accounts: List<String>) = SetupWho(accounts = accounts)
    }
}

/** [skipped]: null, "linked" or "external". */
@Serializable
data class SetupAccount(val id: String, val label: String = "", val enabled: Boolean = true, val isDefault: Boolean = false, val skipped: String? = null)

/**
 * [state]: written, pending, missing, own, changed, kept or error. [sha256] is what a choice sends back.
 * [file]: on `own` with reason `same_name`, the account's other file that holds the agent's name.
 */
@Serializable
data class SetupTarget(val accountId: String, val state: String, val sha256: String? = null, val reason: String? = null, val file: String? = null)

/** A shared rule, or a shared agent: same shape, and only an agent has the last three. */
@Serializable
data class SetupRule(
    val id: String,
    val name: String,
    val file: String = "",
    val firstLine: String = "",
    val lines: Int = 0,
    /** null = all files. */
    val paths: List<String>? = null,
    val who: SetupWho,
    val rev: Int = 0,
    val targets: List<SetupTarget> = emptyList(),
    val adopted: Boolean = false,
    val origin: String? = null,
    /** The name in an agent's header, which is how Claude knows it. */
    val agentName: String? = null,
    val description: String? = null,
    /** Why an agent's header does not let it be given to an account. */
    val reason: String? = null,
)

/** A file in an account's rules or agents folder that Tether did not write. */
@Serializable
data class SetupHand(
    val accountId: String,
    val file: String,
    val firstLine: String = "",
    val lines: Int = 0,
    val sha256: String = "",
    val adoptable: Boolean = false,
    val reason: String? = null,
    val agentName: String? = null,
    val description: String? = null,
)

@Serializable
data class SetupOffer(val file: String, val sha256: String, val accountIds: List<String>)

/** [line]: always, yes, no, inline or unreadable. */
@Serializable
data class SetupLine(val accountId: String, val line: String)

@Serializable
data class SetupInstructions(
    val path: String = "",
    val exists: Boolean = false,
    val lines: Int = 0,
    val sha256: String? = null,
    val who: SetupWho,
    val accounts: List<SetupLine> = emptyList(),
    val editable: Boolean = true,
    val reason: String? = null,
)

@Serializable
data class SetupOwn(
    val accountId: String,
    val exists: Boolean = false,
    val lines: Int = 0,
    val sha256: String? = null,
    val editable: Boolean = true,
    val reason: String? = null,
)

@Serializable
data class SetupView(
    val version: Int,
    val maxTextBytes: Int,
    val accounts: List<SetupAccount>,
    val rules: List<SetupRule>,
    val hand: List<SetupHand> = emptyList(),
    val offers: List<SetupOffer> = emptyList(),
    val instructions: SetupInstructions,
    val own: List<SetupOwn> = emptyList(),
)

/** [skipped] is about the account's agents folder; [SetupAccount.skipped] about its rules folder. */
@Serializable
data class SetupAgentAccount(val id: String, val skipped: String? = null)

/** GET /agents. The agents never travel in [SetupView], so they cannot be shown or sent as rules. */
@Serializable
data class SetupAgentList(
    val accounts: List<SetupAgentAccount>,
    val agents: List<SetupRule>,
    val hand: List<SetupHand> = emptyList(),
    val offers: List<SetupOffer> = emptyList(),
)

@Serializable data class SetupRuleReply(val rule: SetupRule, val text: String)
@Serializable data class SetupRuleSaved(val rule: SetupRule)
@Serializable data class SetupRuleDeleted(val removed: List<String> = emptyList(), val left: List<String> = emptyList())
@Serializable data class SetupRuleChosen(val rule: SetupRule, val saved: SetupRule? = null)
@Serializable data class SetupFile(val text: String? = null, val sha256: String? = null, val reason: String? = null)
@Serializable data class SetupInstructionsReply(val instructions: SetupInstructions, val text: String? = null)
@Serializable data class SetupFailedAccount(val accountId: String, val reason: String = "")
@Serializable data class SetupInstructionsSaved(val instructions: SetupInstructions, val failed: List<SetupFailedAccount> = emptyList())
@Serializable data class SetupOwnReply(val own: SetupOwn, val text: String? = null)
@Serializable data class SetupDone(val ok: Boolean)
@Serializable data class SetupAdoptFile(val accountId: String, val file: String, val sha256: String)

// Skills: named folders, not numbered. Every skill route answers [SetupSkills].

@Serializable data class SetupSkill(val name: String, val who: SetupWho, val rev: Int = 0)

/** [kind]: blocked, failed, taken or same-name. [kept] is relative to the account's config folder. */
@Serializable
data class SetupSkillProblem(val kind: String, val name: String? = null, val kept: String? = null, val error: String? = null, val code: String? = null, val undone: Boolean? = null)

/** An entry of an account's own folder that is not Tether's link. [kind]: ours, folder, file or foreign-link. */
@Serializable data class SetupSkillHand(val name: String, val kind: String)

/** [state]: whole, converted, own, foreign, none or external. [skills]: what the ticks give it. [has]: the shared skills its folder really leads to now. [dangling]: those whose link there leads nowhere. */
@Serializable
data class SetupSkillAccount(
    val id: String,
    val state: String,
    val skills: List<String> = emptyList(),
    val has: List<String> = emptyList(),
    val hand: List<SetupSkillHand> = emptyList(),
    val problems: List<SetupSkillProblem> = emptyList(),
    val dangling: List<String> = emptyList(),
)

/** [primary]: the account-sync primary. [primaryKeeps]: it holds one link per skill. Older servers send neither. */
@Serializable
data class SetupSkills(
    val readable: Boolean,
    val skills: List<SetupSkill>,
    val accounts: List<SetupSkillAccount>,
    val primary: String? = null,
    val primaryKeeps: Boolean = false,
)

sealed interface SetupAnswer<out T> {
    data class Ok<T>(val body: T) : SetupAnswer<T>

    /**
     * [status] 0: no answer from Tether (nothing sent, unreachable, a sign-in page). [code] and [error] as the
     * server said them; [rev], [sha256], [text] on `stale` / `file_changed`, [ruleId] on `name_taken`, [file]
     * on `name_in_account`.
     */
    data class Failed(
        val status: Int,
        val code: String = "",
        val error: String = "",
        val rev: Int? = null,
        val sha256: String? = null,
        val text: String? = null,
        val ruleId: String? = null,
        val file: String? = null,
    ) : SetupAnswer<Nothing> {
        /** The text is the operator's: never in a log. */
        override fun toString(): String = "SetupAnswer.Failed($status, $code)"
    }
}

/** One method per route, each for the server [origin] the screen drew from. */
interface ClaudeSetupApi {
    suspend fun view(origin: String): SetupAnswer<SetupView>
    suspend fun rule(origin: String, id: String): SetupAnswer<SetupRuleReply>
    suspend fun create(origin: String, name: String, text: String, paths: List<String>?, who: SetupWho): SetupAnswer<SetupRuleSaved>

    /** Only what is given is changed; [setPaths] true sends [paths], null included (all files). */
    suspend fun save(origin: String, id: String, rev: Int, text: String? = null, setPaths: Boolean = false, paths: List<String>? = null, who: SetupWho? = null): SetupAnswer<SetupRuleSaved>
    suspend fun delete(origin: String, id: String, rev: Int): SetupAnswer<SetupRuleDeleted>
    suspend fun choose(origin: String, id: String, rev: Int, accountId: String, choice: String, sha256: String): SetupAnswer<SetupRuleChosen>
    suspend fun adopt(origin: String, files: List<SetupAdoptFile>, who: SetupWho): SetupAnswer<SetupRuleSaved>
    suspend fun dismiss(origin: String, file: String, sha256: String): SetupAnswer<SetupDone>
    suspend fun file(origin: String, accountId: String, file: String): SetupAnswer<SetupFile>
    suspend fun instructions(origin: String): SetupAnswer<SetupInstructionsReply>

    /** [base] is sent even when null (no file yet); [text] null leaves the file's text. */
    suspend fun saveInstructions(origin: String, base: String?, text: String?, who: SetupWho?): SetupAnswer<SetupInstructionsSaved>
    suspend fun own(origin: String, accountId: String): SetupAnswer<SetupOwnReply>
    suspend fun saveOwn(origin: String, accountId: String, base: String?, text: String): SetupAnswer<SetupOwnReply>

    /** The shared agents. 404: a server without them; the rules still work. */
    suspend fun agents(origin: String): SetupAnswer<SetupAgentList> = SetupAnswer.Failed(404)

    /**
     * The same calls for agents: [rule], [create], [save], [delete], [choose], [adopt], [dismiss] and [file] go
     * to the /agents routes and answer in the rules' shapes, texts with plain line ends. `paths` is never sent.
     */
    val agentRoutes: ClaudeSetupApi get() = Unavailable

    /** The shared skills. 404: a server without them; the rest still works. */
    suspend fun skills(origin: String): SetupAnswer<SetupSkills> = SetupAnswer.Failed(404)
    suspend fun saveSkill(origin: String, name: String, rev: Int, who: SetupWho): SetupAnswer<SetupSkills> = SetupAnswer.Failed(404)

    /** The account's own skill [name] becomes a shared one. [rev] is that of the name. */
    suspend fun shareSkill(origin: String, name: String, accountId: String, rev: Int): SetupAnswer<SetupSkills> = SetupAnswer.Failed(404)

    /** [choice]: "keep-mine" or "use-shared", the answer to a taken name. */
    suspend fun chooseSkill(origin: String, name: String, accountId: String, choice: String, rev: Int): SetupAnswer<SetupSkills> = SetupAnswer.Failed(404)

    /** No client (previews, fakes): nothing is ever sent. */
    object Unavailable : ClaudeSetupApi {
        private val none = SetupAnswer.Failed(0)
        override suspend fun view(origin: String) = none
        override suspend fun rule(origin: String, id: String) = none
        override suspend fun create(origin: String, name: String, text: String, paths: List<String>?, who: SetupWho) = none
        override suspend fun save(origin: String, id: String, rev: Int, text: String?, setPaths: Boolean, paths: List<String>?, who: SetupWho?) = none
        override suspend fun delete(origin: String, id: String, rev: Int) = none
        override suspend fun choose(origin: String, id: String, rev: Int, accountId: String, choice: String, sha256: String) = none
        override suspend fun adopt(origin: String, files: List<SetupAdoptFile>, who: SetupWho) = none
        override suspend fun dismiss(origin: String, file: String, sha256: String) = none
        override suspend fun file(origin: String, accountId: String, file: String) = none
        override suspend fun instructions(origin: String) = none
        override suspend fun saveInstructions(origin: String, base: String?, text: String?, who: SetupWho?) = none
        override suspend fun own(origin: String, accountId: String) = none
        override suspend fun saveOwn(origin: String, accountId: String, base: String?, text: String) = none
    }
}
