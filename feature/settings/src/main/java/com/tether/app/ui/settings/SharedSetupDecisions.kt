package com.tether.app.ui.settings

import com.tether.app.client.SetupAccount
import com.tether.app.client.SetupAgentList
import com.tether.app.client.SetupAnswer
import com.tether.app.client.SetupHand
import com.tether.app.client.SetupOwn
import com.tether.app.client.SetupRule
import com.tether.app.client.SetupTarget
import com.tether.app.client.SetupView
import com.tether.app.client.SetupWho
import java.text.Normalizer
import java.util.Locale

// What the Shared setup screens decide, as the web's lib/shared-setup-ui.ts does. No words here: the
// views say them in the current language.

// Agents: the second kind. Its pages are the rules' pages, so its list is given the rules' shape.

/** The list as the agents pages read it: the agents as `rules`, and each account skipped as its agents folder is. */
internal fun agentShelf(view: SetupView, list: SetupAgentList): SetupView = view.copy(
    accounts = view.accounts.map { account -> account.copy(skipped = list.accounts.firstOrNull { it.id == account.id }?.skipped) },
    rules = list.agents, hand = list.hand, offers = list.offers,
)

/** What one read of GET /agents means for the page. The rules are shown whatever it is. */
internal sealed interface SetupAgentsRead {
    data class Listed(val shelf: SetupView) : SetupAgentsRead

    /** A server without shared agents: no agents are shown and nothing is said. */
    data object Absent : SetupAgentsRead

    /** Not read: the screen keeps what it had. */
    data class Failed(val answer: SetupAnswer.Failed) : SetupAgentsRead
}

internal fun agentsRead(view: SetupView, answer: SetupAnswer<SetupAgentList>): SetupAgentsRead = when (answer) {
    is SetupAnswer.Ok -> SetupAgentsRead.Listed(agentShelf(view, answer.body))
    is SetupAnswer.Failed -> if (answer.status == 404) SetupAgentsRead.Absent else SetupAgentsRead.Failed(answer)
}

/** The `name:` line of an agent's header, as far as he has typed it. */
internal fun headerName(text: String): String = AGENT_NAME.find(text)?.groupValues?.get(1).orEmpty()

private val AGENT_NAME = Regex("""^---[ \t]*\n(?:(?!---).*\n)*?name:[ \t]*(.*)""")

/** The file name a new rule or agent gets until he types one. */
internal fun draftName(agent: Boolean, text: String): String = nameFrom(if (agent) headerName(text) else text)

/** The line under a row: an agent's description, else the first line of the text. */
internal fun about(rule: SetupRule): String = rule.description?.ifEmpty { null } ?: rule.firstLine
internal fun about(hand: SetupHand): String = hand.description?.ifEmpty { null } ?: hand.firstLine

/** Another file of that account holds the agent's name: nothing to choose, only that file or the tick. */
internal fun sameName(target: SetupTarget): Boolean = target.state == "own" && target.reason == "same_name"

/** He picks between the account's file and the shared one. */
internal fun needsChoice(target: SetupTarget): Boolean = (target.state == "own" || target.state == "changed") && !sameName(target)

internal fun writable(accounts: List<SetupAccount>): List<SetupAccount> = accounts.filter { it.skipped == null }
internal fun reach(who: SetupWho, accounts: List<SetupAccount>): List<SetupAccount> = writable(accounts).filter { who.includes(it.id) }
internal fun everyone(who: SetupWho, accounts: List<SetupAccount>): Boolean = who.all && reach(who, accounts).size == writable(accounts).size

/** Tick or untick one account. A skipped account is never put in `except`. */
internal fun tick(who: SetupWho, id: String, on: Boolean): SetupWho {
    val rest = (if (who.all) who.except else who.accounts).orEmpty().filter { it != id }
    return if (who.all) SetupWho.everyone(if (on) rest else rest + id) else SetupWho.only(if (on) rest + id else rest)
}

/** The "Accounts you add later" row: the same ticks today, with or without new accounts. */
internal fun tickLater(who: SetupWho, on: Boolean, accounts: List<SetupAccount>): SetupWho {
    if (on == who.all) return who
    if (who.all) {
        val kept = accounts.filter { it.skipped != null && who.includes(it.id) }.map { it.id }
        return SetupWho.only(reach(who, accounts).map { it.id } + kept)
    }
    return SetupWho.everyone(writable(accounts).filter { !who.includes(it.id) }.map { it.id })
}

internal fun sameWho(a: SetupWho, b: SetupWho): Boolean =
    a.all == b.all && (if (a.all) a.except else a.accounts).orEmpty().sorted() == (if (b.all) b.except else b.accounts).orEmpty().sorted()

/** The accounts that have it now and will not after Save. */
internal fun losing(before: SetupWho, after: SetupWho, accounts: List<SetupAccount>): List<SetupAccount> =
    reach(before, accounts).filter { !after.includes(it.id) }

/** Who the Save button names. */
internal sealed interface SetupSaveLabel {
    data object All : SetupSaveLabel
    data object None : SetupSaveLabel
    data object Later : SetupSaveLabel
    data class Only(val account: SetupAccount) : SetupSaveLabel
    data class Some(val count: Int) : SetupSaveLabel
}

internal fun saveLabel(who: SetupWho, accounts: List<SetupAccount>): SetupSaveLabel {
    val got = reach(who, accounts)
    return when {
        everyone(who, accounts) -> SetupSaveLabel.All
        got.isEmpty() -> if (who.all) SetupSaveLabel.Later else SetupSaveLabel.None
        got.size == 1 -> SetupSaveLabel.Only(got[0])
        else -> SetupSaveLabel.Some(got.size)
    }
}

/** The end of a list row. */
internal sealed interface SetupWhoEnd {
    data object All : SetupWhoEnd
    data object Nobody : SetupWhoEnd
    data class Some(val count: Int, val total: Int, val andNew: Boolean) : SetupWhoEnd
    data class Only(val account: SetupAccount) : SetupWhoEnd
    data class Choose(val count: Int) : SetupWhoEnd
    data class Problem(val count: Int) : SetupWhoEnd
    data class Own(val count: Int) : SetupWhoEnd
    /** Skills only: unticked accounts that have it. */
    data class Differs(val count: Int) : SetupWhoEnd

    /** Waits for him: listed first, in amber. */
    val asks: Boolean get() = this is Choose || this is Problem || this is Differs
}

internal fun whoEnd(who: SetupWho, accounts: List<SetupAccount>, targets: List<SetupTarget> = emptyList()): SetupWhoEnd {
    fun count(vararg states: String) = targets.count { it.state in states }
    count("own", "changed").let { if (it > 0) return SetupWhoEnd.Choose(it) }
    count("error", "pending", "missing").let { if (it > 0) return SetupWhoEnd.Problem(it) }
    count("kept").let { if (it > 0) return SetupWhoEnd.Own(it) }
    val got = reach(who, accounts)
    val total = writable(accounts).size
    return when {
        everyone(who, accounts) -> SetupWhoEnd.All
        who.all -> SetupWhoEnd.Some(got.size, total, andNew = true)
        got.isEmpty() -> SetupWhoEnd.Nobody
        got.size == 1 -> SetupWhoEnd.Only(got[0])
        else -> SetupWhoEnd.Some(got.size, total, andNew = false)
    }
}

internal enum class SetupGroup { Shared, NotShared, Unused }

internal fun groupOf(who: SetupWho, accounts: List<SetupAccount>): SetupGroup {
    if (who.all) return SetupGroup.Shared
    return when (reach(who, accounts).size) {
        0 -> SetupGroup.Unused
        1 -> SetupGroup.NotShared
        else -> SetupGroup.Shared
    }
}

/** The rows of one group: those that wait for him first, then by name. */
internal fun rulesIn(view: SetupView, group: SetupGroup): List<SetupRule> =
    view.rules.filter { groupOf(it.who, view.accounts) == group }
        .sortedWith(compareBy<SetupRule> { if (whoEnd(it.who, view.accounts, it.targets).asks) 0 else 1 }.thenBy { it.name })

internal data class SetupHandGroup(val file: String, val sha256: String, val accountIds: List<String>, val firstLine: String, val reason: String?)

/** Hand-made files as rows: identical copies are one row. Copies an offer already asks about are not repeated. */
internal fun handGroups(view: SetupView): List<SetupHandGroup> {
    val offered = view.offers.map { it.sha256 to it.file }.toSet()
    return view.hand.filterNot { it.adoptable && (it.sha256 to it.file) in offered }
        .groupBy { if (it.adoptable) "${it.sha256} ${it.file}" else "${it.accountId}/${it.file}" }
        .values.map { copies: List<SetupHand> ->
            val first = copies.first()
            SetupHandGroup(first.file, first.sha256, copies.map { it.accountId }, about(first), first.reason)
        }.sortedBy { it.file }
}

/** A name from the first words: at most 5 words or 40 characters, lower case, no accents, hyphens. */
internal fun nameFrom(text: String): String {
    val plain = Normalizer.normalize(text.take(400), Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").lowercase(Locale.ROOT)
    val words = Regex("[a-z0-9]+").findAll(plain).map { it.value }.take(5).toList()
    var name = ""
    for (word in words) {
        val next = if (name.isEmpty()) word else "$name-$word"
        if (next.length > 40) break
        name = next
    }
    return name.ifEmpty { words.firstOrNull().orEmpty().take(40) }
}

internal val PLAIN_TYPE = Regex("""^\*\*/\*\.([A-Za-z0-9_+-]+)$""")

/** What the file-types field says: `ts, tsx` for the plain patterns, anything else as it stands. */
internal fun typesField(paths: List<String>?): String = paths.orEmpty().joinToString(", ") { PLAIN_TYPE.find(it)?.groupValues?.get(1) ?: it }

/** The field as patterns. Commas inside braces belong to their pattern. */
internal fun typesPaths(field: String): List<String> {
    val parts = mutableListOf<String>()
    var depth = 0
    val part = StringBuilder()
    for (char in field) {
        if (char == '{') depth++ else if (char == '}') depth--
        if (depth <= 0 && (char == ',' || char.isWhitespace())) {
            parts += part.toString()
            part.clear()
        } else {
            part.append(char)
        }
    }
    parts += part.toString()
    return parts.map { it.trim() }.filter { it.isNotEmpty() }
        .map { if (it.contains('/') || it.contains('*')) it else "**/*.${it.removePrefix(".")}" }
}

internal enum class SetupKey {
    NameInvalid, NameTaken, TypesInvalid, TooLong, NotText,
    HeaderInvalid, AgentNameMissing, AgentNameInvalid, DescriptionMissing, NameInAccount,
    BadRequest, AccountGone, AccountSkipped, SignIn, Gone, FileChanged, LineInline,
    SaveFailed, Write, Library, Accounts,
}

/** Where a refused request is shown: under a field, as the stale band, or in the bar. */
internal sealed interface SetupRefusal {
    data object Stale : SetupRefusal
    data class Name(val key: SetupKey, val ruleId: String? = null) : SetupRefusal
    data object Types : SetupRefusal
    data class Text(val key: SetupKey) : SetupRefusal
    /** [file] only with [SetupKey.NameInAccount]. */
    data class Bar(val key: SetupKey, val file: String = "") : SetupRefusal

    /** "Not saved." with what we know ([more]) or the server's sentence ([said]); neither when nothing answered. */
    data class Failed(val more: SetupKey?, val said: String = "") : SetupRefusal
}

internal fun refusal(answer: SetupAnswer.Failed): SetupRefusal {
    if (answer.status == 403) return SetupRefusal.Bar(SetupKey.SignIn)
    return when (answer.code) {
        "stale" -> SetupRefusal.Stale
        "name_taken" -> SetupRefusal.Name(SetupKey.NameTaken, answer.ruleId)
        "name_invalid" -> SetupRefusal.Name(SetupKey.NameInvalid)
        "types_invalid" -> SetupRefusal.Types
        "too_large" -> SetupRefusal.Text(SetupKey.TooLong)
        "not_utf8" -> SetupRefusal.Text(SetupKey.NotText)
        "header_invalid" -> SetupRefusal.Text(SetupKey.HeaderInvalid)
        "agent_name_missing" -> SetupRefusal.Text(SetupKey.AgentNameMissing)
        "agent_name_invalid" -> SetupRefusal.Text(SetupKey.AgentNameInvalid)
        "description_missing" -> SetupRefusal.Text(SetupKey.DescriptionMissing)
        "name_in_account" -> SetupRefusal.Bar(SetupKey.NameInAccount, answer.file.orEmpty())
        "bad_request" -> SetupRefusal.Bar(SetupKey.BadRequest)
        "unknown_account" -> SetupRefusal.Bar(SetupKey.AccountGone)
        "account_skipped" -> SetupRefusal.Bar(SetupKey.AccountSkipped)
        "not_found" -> SetupRefusal.Bar(SetupKey.Gone)
        "file_changed" -> SetupRefusal.Bar(SetupKey.FileChanged)
        "line_inline" -> SetupRefusal.Bar(SetupKey.LineInline)
        "write_failed" -> SetupRefusal.Failed(SetupKey.Write)
        "library_unreadable" -> SetupRefusal.Failed(SetupKey.Library)
        "accounts_unreadable" -> SetupRefusal.Failed(SetupKey.Accounts)
        else -> SetupRefusal.Failed(null, answer.error)
    }
}

/** What the delete question says: how many accounts lose the file, and which keep a copy changed by hand. */
internal data class SetupDeletion(val count: Int, val kept: List<String>)

internal fun deletion(rule: SetupRule): SetupDeletion {
    val kept = rule.targets.filter { it.state == "changed" || it.state == "own" }.map { it.accountId }
    return SetupDeletion(rule.targets.count { rule.who.includes(it.accountId) && it.accountId !in kept }, kept)
}

/** The line under one account's tick row. */
internal sealed interface SetupTickNote {
    data class Skipped(val why: String) : SetupTickNote
    data class Failed(val reason: String) : SetupTickNote
    data object Pending : SetupTickNote
    data object Missing : SetupTickNote
    data object Kept : SetupTickNote
    data object Hidden : SetupTickNote
    data object Always : SetupTickNote
    data object Inline : SetupTickNote
    data object Unreadable : SetupTickNote
}

internal data class SetupTick(val checked: Boolean, val locked: Boolean, val notes: List<SetupTickNote>)

/** [line] is the account's shared line (instructions only), [failed] why the last save did not reach it. */
internal fun tickRow(who: SetupWho, account: SetupAccount, rule: SetupRule?, line: String? = null, failed: String? = null): SetupTick {
    val skipped = account.skipped
    val target = rule?.targets?.firstOrNull { it.accountId == account.id }
    val why = failed ?: target?.takeIf { it.state == "error" }?.let { it.reason ?: "unreadable" }
    val always = line == "always" || line == "inline"
    val notes = listOfNotNull(
        skipped?.let { SetupTickNote.Skipped(it) },
        when (line) {
            "always" -> SetupTickNote.Always
            "inline" -> SetupTickNote.Inline
            "unreadable" -> SetupTickNote.Unreadable
            else -> null
        },
        when {
            why != null -> SetupTickNote.Failed(why)
            target?.state == "pending" -> SetupTickNote.Pending
            target?.state == "missing" -> SetupTickNote.Missing
            target?.state == "kept" -> SetupTickNote.Kept
            else -> null
        },
        SetupTickNote.Hidden.takeIf { !account.enabled && skipped == null },
    )
    return SetupTick(always || (skipped == null && who.includes(account.id)), always || skipped != null || line == "unreadable", notes)
}

// One account's page (spec section 6).

/** What is wrong with one account's copy of a rule. [asks]: it waits for him: amber, a triangle, listed first. */
internal sealed interface SetupAccountState {
    data object Choose : SetupAccountState

    /** Agents: [file] of this account holds the agent's name, so nothing was written. */
    data class SameName(val file: String) : SetupAccountState
    data object Kept : SetupAccountState
    data object Pending : SetupAccountState
    data object Missing : SetupAccountState
    data class Failed(val reason: String) : SetupAccountState

    val asks: Boolean get() = this != Kept
}

internal data class SetupAccountRule(val rule: SetupRule, val state: SetupAccountState?, val changed: Boolean)

internal data class SetupAccountSetup(
    val account: SetupAccount,
    /** Does it read the shared instructions? */
    val instructions: Boolean,
    val unreadable: Boolean,
    val shared: List<SetupAccountRule>,
    val only: List<SetupAccountRule>,
    val hand: List<SetupHand>,
    val own: SetupOwn?,
)

internal fun accountState(rule: SetupRule, accountId: String): SetupAccountState? {
    val target = rule.targets.firstOrNull { it.accountId == accountId } ?: return null
    return when (target.state) {
        "own", "changed" -> if (sameName(target)) SetupAccountState.SameName(target.file.orEmpty()) else SetupAccountState.Choose
        "kept" -> SetupAccountState.Kept
        "pending" -> SetupAccountState.Pending
        "missing" -> SetupAccountState.Missing
        "error" -> SetupAccountState.Failed(target.reason ?: "unreadable")
        else -> null
    }
}

/** This account's rules of one group: those that wait for him first, then by name. */
private fun accountRules(view: SetupView, id: String, group: SetupGroup): List<SetupAccountRule> =
    view.rules.filter { it.who.includes(id) && groupOf(it.who, view.accounts) == group }
        .map { rule -> SetupAccountRule(rule, accountState(rule, id), rule.targets.any { it.accountId == id && it.state == "changed" }) }
        .sortedWith(compareBy<SetupAccountRule> { if (it.state?.asks == true) 0 else 1 }.thenBy { it.rule.name })

/** What one account gets and what only it has. Null: the server does not list this account. */
internal fun accountSetup(view: SetupView, id: String): SetupAccountSetup? {
    val account = view.accounts.firstOrNull { it.id == id } ?: return null
    val line = view.instructions.accounts.firstOrNull { it.accountId == id }?.line
    return SetupAccountSetup(
        account = account,
        instructions = line == "always" || line == "inline" || line == "yes" || (line == "unreadable" && view.instructions.who.includes(id)),
        unreadable = line == "unreadable",
        shared = accountRules(view, id, SetupGroup.Shared),
        only = accountRules(view, id, SetupGroup.NotShared),
        hand = view.hand.filter { it.accountId == id }.sortedBy { it.file },
        own = view.own.firstOrNull { it.accountId == id },
    )
}

/** The rules Remove account leaves behind, not in use. */
internal fun onlyHereCount(view: SetupView, id: String): Int = accountRules(view, id, SetupGroup.NotShared).size

/** A hand-made file with its identical copies, this account's first. */
internal fun handCopies(view: SetupView, hand: SetupHand): SetupHandGroup {
    val others = view.hand.filter { hand.adoptable && it.adoptable && it.accountId != hand.accountId && it.file == hand.file && it.sha256 == hand.sha256 }
    return SetupHandGroup(hand.file, hand.sha256, listOf(hand.accountId) + others.map { it.accountId }, about(hand), hand.reason)
}
