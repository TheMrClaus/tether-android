package com.tether.app.protocol.reduce

import com.tether.app.protocol.SessionCommandOption
import com.tether.app.protocol.i18n.tr

/**
 * W129 (tth-7yrb): the composer's side of slash commands, a pure port of tether lib/slash-menu.ts `composerSlash` with
 * the parts of lib/slash.ts (`parseSlash`, `resolveSlash`) it uses. Which name is a command and which can run is the
 * server's own rule, over the rows this app has.
 */

/** Commands Tether services itself with a control instead of prompt text (only mutations belong here). */
val TETHER_NATIVE_COMMANDS: Set<String> = setOf("model")

/** The blank characters of JavaScript's `\s` (the JVM's own `\s` is ASCII only). */
private const val JS_BLANK = "\\s\u00a0\u1680\u2000-\u200a\u2028\u2029\u202f\u205f\u3000\ufeff"
private val SLASH = Regex("/([^$JS_BLANK/][^$JS_BLANK]*)(?:[$JS_BLANK]+([\\s\\S]*))?")
private val BLANK_EDGES = Regex("^[$JS_BLANK]+|[$JS_BLANK]+$")

data class SlashText(val name: String, val args: String)

/** "/name rest". A leading space or a bare "/" is not a command. A path ("/home/x") parses too: it is a message unless a list names it. */
fun parseSlash(text: String): SlashText? {
    val match = SLASH.matchEntire(text) ?: return null
    return SlashText(match.groupValues[1], match.groupValues[2].replace(BLANK_EDGES, ""))
}

/** A Codex catalog row, as `/model <words>` matches it. */
data class SlashModel(val id: String, val name: String)

/** What a composer text that starts with "/" does. */
sealed interface ComposerSlash {
    /** Goes to the server as typed; a refusal of its own gives the text back. [name]: the command it names, an alias resolved. */
    data class Send(val name: String? = null) : ComposerSlash

    /** Refused here: the text stays in the composer. */
    data class Unavailable(val reason: String) : ComposerSlash

    data class Blocked(val name: String) : ComposerSlash

    /** Tether's own model control ([id] is set for a Codex catalog pick). */
    data class Model(val arg: String, val id: String? = null) : ComposerSlash

    data object Compact : ComposerSlash
}

/**
 * [attachments] / [picks]: as on the server, such a message is text. [localCompact]: Tether runs Codex's compaction itself
 * (the server lists no `compact`). [codex] / [codexModels]: a Codex session and its model catalog (null = not read).
 */
fun composerSlash(
    commands: List<SessionCommandOption>,
    text: String,
    attachments: Boolean = false,
    picks: Boolean = false,
    localCompact: Boolean = false,
    codex: Boolean = false,
    codexModels: List<SlashModel>? = null,
): ComposerSlash {
    val command = (if (attachments || picks) null else parseSlash(text)) ?: return ComposerSlash.Send()
    val (name, args) = command
    val info = commands.firstOrNull { it.name == name } ?: commands.firstOrNull { name in it.aliases.orEmpty() }
    // A row that cannot run is refused only bare: with words after it the server decides whether it is text.
    info?.unavailableReason?.takeIf { it.isNotEmpty() }?.let { return if (args.isEmpty()) ComposerSlash.Unavailable(it) else ComposerSlash.Send() }
    val canonical = info?.name ?: name
    val named = ComposerSlash.Send(canonical)
    if ((canonical in TETHER_NATIVE_COMMANDS || name in TETHER_NATIVE_COMMANDS) && args.isNotEmpty()) {
        if (!codex) return ComposerSlash.Model(args)
        // Codex: only a catalog id or name is the control; anything else is a message.
        val wanted = args.lowercase()
        val picked = codexModels?.firstOrNull { it.id.lowercase() == wanted || it.name.lowercase() == wanted }
        return if (picked != null) ComposerSlash.Model(args, picked.id) else named
    }
    if (canonical == "compact" && args.isEmpty() && localCompact) return ComposerSlash.Compact
    if (canonical in TETHER_BLOCKED_COMMANDS || info?.supported == false) return ComposerSlash.Blocked(canonical)
    return named
}

/** The text after the "/" while it is still a bare command name being typed, else null: what the menu filters by. */
fun slashQueryOf(draft: String): String? =
    if (draft.startsWith("/") && !draft.drop(1).contains(" ")) draft.drop(1) else null

/** The menu's filter: the start of a command's name or of one of its aliases. */
fun slashMatches(commands: List<SessionCommandOption>, query: String?): List<SessionCommandOption> {
    if (query == null) return emptyList()
    val q = query.lowercase()
    return commands.filter { command ->
        command.name.lowercase().startsWith(q) || command.aliases.orEmpty().any { it.lowercase().startsWith(q) }
    }
}

/** The words for the server's reason codes (lib/i18n `server.<code>` and `server.<code>_queued`). */
object SlashReasons {
    /** Why a command cannot run here. An unknown code reads as the general sentence. */
    fun reason(code: String): String = known(code) ?: tr("This command is not available here.")

    /** As [reason], null for a code this app has no words for. */
    fun known(code: String): String? = when (code) {
        "slash_terminal_only" -> tr("This command only works in the harness's own terminal screen.")
        else -> null
    }

    /**
     * The new-chat screen's words (the web draws `server.<code>` there): [control] "model" names the launcher's own Model
     * and Effort controls, anything else is Tether's control for [name]. Null for a code this app has no words for.
     */
    fun newChat(code: String, name: String, control: String?): String? = when (code) {
        "slash_use_control" -> if (control == "model") {
            tr("Change the model and effort with the Model and Effort controls by the message box.")
        } else {
            tr("Use Tether's own control for /{name}.", "name" to name)
        }
        "slash_not_yet" -> tr("Tether cannot run this command yet.")
        "slash_unavailable" -> tr("This command is not available here.")
        else -> known(code)
    }

    /** A message that was not sent, naming the command. [code] with or without its `_queued` ending. */
    fun queued(code: String, name: String): String? = when (code.removeSuffix("_queued")) {
        "slash_terminal_only" -> tr("/{name} was not sent: it only works in the harness's own terminal screen.", "name" to name)
        else -> null
    }
}
