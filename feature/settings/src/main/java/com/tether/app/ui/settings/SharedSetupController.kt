package com.tether.app.ui.settings

import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.Flow
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.ViewModel
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tether.app.client.ClaudeSetupApi
import com.tether.app.client.SetupAccount
import com.tether.app.client.SetupAdoptFile
import com.tether.app.client.SetupAnswer
import com.tether.app.client.SetupFailedAccount
import com.tether.app.client.SetupHand
import com.tether.app.client.SetupInstructionsReply
import com.tether.app.client.SetupOffer
import com.tether.app.client.SetupRule
import com.tether.app.client.SetupSkills
import com.tether.app.client.SetupView
import com.tether.app.client.SetupWho
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** The draft as last read or saved: what it is compared with, and what a save says it was made from. */
data class SetupBase(val text: String, val who: SetupWho, val paths: List<String>?, val rev: Int, val sha256: String? = null)

/**
 * The newer version a stale write met. The draft already holds everything only one side changed; [text] and
 * [types] are what the server has for [clash], the fields both changed, where the draft keeps his. [unread]:
 * the newer version could not be read, so nothing is written until it is.
 */
data class SetupTheirs(
    val text: String?,
    val rev: Int?,
    val sha256: String? = null,
    val types: List<String>? = null,
    val clash: Set<SetupField> = emptySet(),
    val unread: Boolean = false,
)

/** The fields two versions can both have changed. A tick is a yes or a no, so it never clashes. */
enum class SetupField { Text, Types }

/** A rule, an agent, the shared instructions (the host's CLAUDE.md), or one account's own CLAUDE.md. */
internal enum class SetupKind {
    Rule, Agent, Instructions, Own, Skill;

    /** A named thing of a shared list: an agent works like a rule. */
    val isItem: Boolean get() = this == Rule || this == Agent
}

internal sealed interface SetupStatus {
    data class Saved(val done: Int, val total: Int, val extra: Int = 0) : SetupStatus
    data class UsedShared(val accountId: String, val name: String) : SetupStatus
    /** [agent] on this and [Refused]: the sentence and the section that says it are the agents'. */
    data class OfferDone(val name: String, val agent: Boolean = false) : SetupStatus
    data object Managed : SetupStatus
    data class Refused(val why: SetupRefusal, val agent: Boolean = false) : SetupStatus

    /** What a skill's row or page answered: said in the skills section. */
    sealed interface Skill : SetupStatus
    /** It is shared now; [word] says whether every account has it and the choice of all was saved. */
    data class SkillShared(val name: String, val word: SetupShareWord) : Skill
    data object SkillGone : Skill
    data object SkillsUnread : Skill
    data class SkillRefused(val why: SetupRefusal, val code: String, val error: String) : Skill
}

/**
 * One rule being edited. It lives in the controller only, never in saved instance state: the text is the
 * operator's and can be 64 KB.
 */
internal data class SetupDraft(
    /** Which opening this is: a late answer changes only the draft it was asked for. */
    val serial: Int,
    /** null on New rule. */
    val id: String?,
    val text: String,
    val name: String,
    val nameTouched: Boolean,
    val typesOn: Boolean,
    val types: String,
    val who: SetupWho,
    val listOpen: Boolean,
    val base: SetupBase,
    val saving: Boolean = false,
    val status: SetupStatus? = null,
    val refused: SetupRefusal? = null,
    val theirs: SetupTheirs? = null,
    /** The text of an account's own or changed file, while it is shown. */
    val shown: Map<String, String> = emptyMap(),
    /** Accounts the last save of the shared instructions did not reach. */
    val failed: List<SetupFailedAccount> = emptyList(),
    val kind: SetupKind = SetupKind.Rule,
    /** The confirmed delete is running: nothing can be typed. */
    val deleting: Boolean = false,
    /** Every account the rule was for has been removed: nothing is saved until he ticks again. */
    val gone: Boolean = false,
) {
    /** A rule or agent not saved yet. */
    val newRule: Boolean get() = kind.isItem && id == null

    val paths: List<String>? get() = if (typesOn) typesPaths(types) else null
    private val typesChanged: Boolean get() = typesOn != (base.paths != null) || (typesOn && typesPaths(types) != typesPaths(typesField(base.paths)))

    val dirty: Boolean
        get() = if (newRule) {
            text.isNotEmpty() || typesOn || (nameTouched && name.isNotEmpty()) || !sameWho(who, base.who)
        } else {
            text != base.text || !sameWho(who, base.who) || typesChanged
        }

    /** A save would name other paths than the base. */
    val sendsPaths: Boolean get() = typesChanged
}

/** What to do with a hand-made file: give it to all, choose who, or edit it for this account. */
internal enum class SetupTake { All, Choose, Here }

internal sealed interface SetupPage {
    data object Library : SetupPage
    data class Editor(val rule: SetupRule?, val draft: SetupDraft) : SetupPage
    /** A hand-made file: read only. [text] is null until it is read; [asking] is the Share question. */
    data class Hand(
        val group: SetupHandGroup,
        val text: String? = null,
        val asking: Boolean = false,
        val unread: Boolean = false,
        val kind: SetupKind = SetupKind.Rule,
    ) : SetupPage
}

/** One side of a three-way merge. */
private data class Fields(val text: String, val typesOn: Boolean, val types: String, val who: SetupWho) {
    val paths: List<String>? get() = if (typesOn) typesPaths(types) else null
}

private fun fieldsOf(base: SetupBase) = Fields(base.text, base.paths != null, typesField(base.paths), base.who)

private fun SetupDraft.fields() = Fields(text, typesOn, types, who)

/** Each account's tick and "accounts you add later" on their own: the side that changed wins. */
private fun mergeWho(anchor: SetupWho, live: SetupWho, fresh: SetupWho, accounts: List<SetupAccount>): SetupWho {
    fun pick(a: Boolean, l: Boolean, f: Boolean) = if (l == a) f else l
    val all = pick(anchor.all, live.all, fresh.all)
    val got = accounts.associate { account ->
        val id = account.id
        // A locked account follows the server.
        id to if (account.skipped != null) fresh.includes(id) else pick(anchor.includes(id), live.includes(id), fresh.includes(id))
    }
    // A locked account is named in `except` only when the server names it.
    val except = accounts.filter { got[it.id] == false && (it.skipped == null || it.id in fresh.except.orEmpty()) }.map { it.id }
    val merged = if (all) SetupWho.everyone(except) else SetupWho.only(got.filterValues { it }.keys.toList())
    return when {
        sameWho(merged, live) -> live
        sameWho(merged, fresh) -> fresh
        else -> merged
    }
}

/**
 * [live] on the newer version [fresh], field by field, against [anchor] (what he sent, or what the draft was
 * made from). Only what he changed stays his; where both changed he keeps his and the field is returned.
 */
private fun rebase(anchor: Fields, live: SetupDraft, fresh: SetupBase, accounts: List<SetupAccount>): Pair<SetupDraft, Set<SetupField>> {
    val now = live.fields()
    val new = fieldsOf(fresh)
    val clash = mutableSetOf<SetupField>()
    val text = when {
        new.text == anchor.text -> now.text
        now.text == anchor.text -> new.text
        else -> now.text.also { if (it != new.text) clash += SetupField.Text }
    }
    val types = when {
        new.paths == anchor.paths -> now
        now.paths == anchor.paths || now.paths == new.paths -> new
        else -> now.also { clash += SetupField.Types }
    }
    val who = mergeWho(anchor.who, now.who, new.who, accounts)
    return live.copy(text = text, typesOn = types.typesOn, types = types.types, who = who, base = fresh) to clash
}

/** `who` without accounts the list does not have. The same object when it names none. */
private fun known(who: SetupWho, accounts: List<SetupAccount>): SetupWho {
    fun listed(ids: List<String>) = ids.filter { id -> accounts.any { it.id == id } }
    val named = (if (who.all) who.except else who.accounts).orEmpty()
    val rest = listed(named)
    return when {
        rest.size == named.size -> who
        who.all -> SetupWho.everyone(rest)
        else -> SetupWho.only(rest)
    }
}

/** The draft without the ticks of accounts the list no longer has: they have no row to untick. The same draft when none. */
private fun present(draft: SetupDraft, accounts: List<SetupAccount>): SetupDraft {
    val who = known(draft.who, accounts)
    val base = known(draft.base.who, accounts)
    if (who === draft.who && base === draft.base.who) return draft
    // A rule whose every ticked account was removed: he chooses again before it is saved, never for nobody by itself.
    val gone = draft.gone || ((draft.kind.isItem || draft.kind == SetupKind.Skill) && !who.all && who !== draft.who && who.accounts.orEmpty().isEmpty())
    return draft.copy(
        who = who, gone = gone, listOpen = draft.listOpen || gone, base = draft.base.copy(who = base),
        failed = draft.failed.filter { each -> accounts.any { it.id == each.accountId } },
    )
}

/** Why this draft cannot be saved: the account it was for was removed. null when nothing of the kind. */
internal fun removedReason(draft: SetupDraft, view: SetupView, skills: List<String>? = null): String? = when {
    draft.kind == SetupKind.Skill && skills != null && draft.id !in skills -> SetupSkillText.gone
    draft.gone && draft.kind == SetupKind.Skill -> SetupSkillText.goneOnly
    draft.kind == SetupKind.Own -> SetupText.accGoneOwn.takeIf { view.accounts.none { it.id == draft.id } }
    draft.gone -> if (draft.kind == SetupKind.Agent) SetupAgentText.ruleGoneOnly else SetupText.ruleGoneOnly
    else -> null
}

/** The account page a page here was opened from: its Back returns there. */
internal data class SetupFrom(val entity: String, val accountId: String)

/** An agent's row on an account page: a rule may have the same id or file name. */
internal fun agentRow(key: String): String = "agent:$key"

/** A page change the desk has to make for the controller. */
internal sealed interface SetupRoute {
    data object Setup : SetupRoute
    data class Account(val entity: String) : SetupRoute
}

/**
 * The state of Settings > Accounts > Shared setup for the server [origin] (the web's components/shared-setup.tsx).
 * It outlives the screen: rotation and leaving the app keep the draft.
 */
internal class SharedSetupController(private val api: ClaudeSetupApi, val origin: String, parent: CoroutineScope) {
    private val scope = CoroutineScope(parent.coroutineContext + SupervisorJob(parent.coroutineContext[Job]))

    var view: SetupView? by mutableStateOf(null)
        private set

    /** Why the last read of the list failed. */
    var failure: SetupAnswer.Failed? by mutableStateOf(null)
        private set

    /**
     * The agents in the rules' shape ([agentShelf]). Null with no [agentFailure]: not read yet, or a server
     * without shared agents.
     */
    var agentView: SetupView? by mutableStateOf(null)
        private set

    /** Why the agents could not be read. The rules are shown whatever it is. */
    var agentFailure: SetupAnswer.Failed? by mutableStateOf(null)
        private set

    /** The shared skills. Null with no [skillsFailure]: not read yet, or a server without them. */
    var skills: SetupSkills? by mutableStateOf(null)
        private set
    var skillsFailure: SetupAnswer.Failed? by mutableStateOf(null)
        private set
    var allSkillsShown: String? by mutableStateOf(null)
        private set
    val skillNames: List<String>? get() = skills?.skills?.map { it.name }

    /** The list the pages of [kind] are drawn from. */
    fun shelf(kind: SetupKind): SetupView? = when (kind) {
        SetupKind.Agent -> agentView
        SetupKind.Skill -> view?.let { list -> skills?.let { skillShelf(list, it) } }
        else -> view
    }

    private fun apiOf(kind: SetupKind): ClaudeSetupApi = if (kind == SetupKind.Agent) api.agentRoutes else api

    /** The server has no shared setup: the row is not shown. */
    var hidden: Boolean by mutableStateOf(false)
        private set
    var page: SetupPage by mutableStateOf(SetupPage.Library)
        private set

    /** The list page's status line. */
    var notice: SetupStatus? by mutableStateOf(null)
        private set
    var busy: Boolean by mutableStateOf(false)
        private set

    /** Unsaved text and he asked to leave: the question is up. */
    var asking: Boolean by mutableStateOf(false)
        private set
    private var then: () -> Unit = {}

    var from: SetupFrom? by mutableStateOf(null)
        private set
    var route: SetupRoute? by mutableStateOf(null)
        private set

    /** The row of the account page he came back from. */
    var cameBack: String? by mutableStateOf(null)
        private set

    /** The account page row whose Share question is open. */
    var sharing: String? by mutableStateOf(null)
        private set

    /** The account whose "Show all" he pressed, for the rules and for the agents. */
    var allShown: String? by mutableStateOf(null)
        private set
    var allAgentsShown: String? by mutableStateOf(null)
        private set

    fun routed() {
        route = null
    }

    /**
     * Where he is: one more for every page he opens or leaves and every change he types or ticks. An answer
     * opens a page, goes back or shows a message only if this is as it was when he pressed.
     */
    private var nav = 0

    /** He left Settings or the pane: nothing late takes him anywhere. */
    fun left() {
        nav++
    }

    private var away = false

    /** The settings screen went away. The draft stays here, in memory only. */
    fun closed() {
        left()
        away = true
    }

    /** The settings screen is back: unsaved text held meanwhile is read against the server, once. */
    fun returned() {
        if (!away) return
        away = false
        // A new rule has no version to compare with.
        val held = draft?.takeIf { it.dirty && !it.newRule && !it.saving && it.theirs == null } ?: return
        start(held.serial)
        scope.launch {
            var gone: SetupAnswer.Failed? = null
            val read = writing(held.serial) { read(held) { gone = it } }
            reload(held.kind)
            if (read == null) {
                val why = gone ?: return@launch
                // Gone for good is said in the bar; anything else is read again before a write.
                if (why.status != 404 && why.code != "unknown_account") unread(held.serial)
                amend(held.serial) { it.copy(refused = refusal(why)) }
                return@launch
            }
            val (fresh, rule) = read
            settle(held, fresh, rule, stale = fresh.rev != held.base.rev || fresh.sha256 != held.base.sha256)
        }
    }

    private var listSeq = 0
    private var listApplied = 0

    /** The agents read on its way: a newer one cancels it, so an earlier answer is never applied. */
    private var agentsJob: Job? = null

    /** Read the agents on their own, applied once [rules] is done: they never hold the rules back. */
    private fun readAgents(rules: Job?) {
        agentsJob?.cancel()
        agentsJob = scope.launch {
            val answer = api.agents(origin)
            // The transport can answer a cancelled call as unreachable: that answer is nobody's.
            ensureActive()
            rules?.join()
            val body = view ?: return@launch
            when (val agents = agentsRead(body, answer)) {
                is SetupAgentsRead.Listed -> {
                    agentView = agents.shelf
                    agentFailure = null
                }
                // An agent page in view keeps the list it was drawn from: its text stays where he can copy it.
                SetupAgentsRead.Absent -> {
                    if (!onAgentPage()) agentView = null
                    agentFailure = null
                }
                is SetupAgentsRead.Failed -> agentFailure = agents.answer
            }
            fitDraft()
        }
    }

    /** The skills read on its way, as [agentsJob]. */
    private var skillsJob: Job? = null

    private fun readSkills(rules: Job?) {
        skillsJob?.cancel()
        skillsJob = scope.launch {
            val answer = api.skills(origin)
            ensureActive()
            rules?.join()
            if (view == null) return@launch
            when {
                answer is SetupAnswer.Ok -> {
                    skills = answer.body
                    skillsFailure = null
                }
                (answer as SetupAnswer.Failed).status == 404 -> {
                    // A skill page in view keeps the list it was drawn from.
                    if (draft?.kind != SetupKind.Skill) skills = null
                    skillsFailure = null
                }
                else -> skillsFailure = answer
            }
            fitDraft()
        }
    }

    /** A write's answer is the whole list: a read still on its way is older. */
    private fun wroteSkills(reply: SetupSkills) {
        skillsJob?.cancel()
        skills = reply
        skillsFailure = null
        fitDraft()
    }

    fun openSkill(name: String) {
        notice = null
        val at = ++nav
        scope.launch {
            val latest = reload(SetupKind.Skill)
            if (at != nav) return@launch
            val shelf = latest?.let { shelf(SetupKind.Skill) }
            val skill = skills?.skills?.firstOrNull { it.name == name }
            if (shelf == null || skill == null) {
                notice = if (shelf != null) SetupStatus.SkillGone else SetupStatus.SkillsUnread
                from = null
                page = SetupPage.Library
                return@launch
            }
            val base = SetupBase("", skill.who, null, skill.rev)
            page = SetupPage.Editor(
                null,
                SetupDraft(++opened, name, "", name, true, false, "", skill.who, !everyone(skill.who, shelf.accounts), base, kind = SetupKind.Skill),
            )
        }
    }

    fun shareSkill(accountId: String, name: String) = actSkill(accountId, name, null)

    fun chooseSkill(accountId: String, name: String, choice: String) = actSkill(accountId, name, choice)

    /** A press on the account page that moves or links one of its skills: Share, Keep mine, Use the shared one. */
    private fun actSkill(accountId: String, name: String, choice: String?) {
        val reply = skills ?: return
        if (busy) return
        busy = true
        notice = null
        val at = ++nav
        scope.launch {
            var unsaved = false
            val answer = try {
                suspend fun post(rev: Int) =
                    if (choice != null) api.chooseSkill(origin, name, accountId, choice, rev) else api.shareSkill(origin, name, accountId, rev)
                val first = post(skillRev(reply, name))
                // A name that is not shared any more may still hold ticks: there is nothing of them on screen to have missed.
                val rev = (first as? SetupAnswer.Failed)
                    ?.takeIf { choice == null && it.code == "stale" && reply.skills.none { skill -> skill.name == name } }?.rev
                if (rev == null) {
                    first
                } else {
                    val second = post(rev)
                    // Those ticks still hold after the share. He pressed "all accounts", so that is sent before it is said.
                    val skill = (second as? SetupAnswer.Ok)?.body?.skills?.firstOrNull { it.name == name }
                    if (skill == null || sameWho(skill.who, SetupWho.everyone())) {
                        second
                    } else {
                        val all = api.saveSkill(origin, name, skill.rev, SetupWho.everyone())
                        if (all is SetupAnswer.Ok) {
                            all
                        } else {
                            // It may only be the answer that was lost: what stands now is what is said.
                            val now = api.skills(origin)
                            val stands = (now as? SetupAnswer.Ok)?.body?.skills?.firstOrNull { it.name == name }
                            unsaved = stands == null || !sameWho(stands.who, SetupWho.everyone())
                            if (now is SetupAnswer.Ok) now else second
                        }
                    }
                }
            } finally {
                busy = false
            }
            var landed = (answer as? SetupAnswer.Ok)?.body
            if (answer is SetupAnswer.Ok) {
                wroteSkills(answer.body)
            } else {
                reload(SetupKind.Skill)
                // No answer to a Share does not say that nothing was shared: the list that was just read does.
                if (choice == null && (answer as SetupAnswer.Failed).status == 0) landed = skills?.takeIf { read -> read.skills.any { it.name == name } }
            }
            // Shared, and still not everywhere: an account with its own folder or none does not get it.
            val word = landed?.takeIf { choice == null }?.let { shareWord(name, it, unsaved) }
            if (at != nav) return@launch
            if (answer is SetupAnswer.Failed && landed == null) {
                notice = SetupStatus.SkillRefused(refusal(answer), answer.code, answer.error)
            } else {
                if (word != null) notice = SetupStatus.SkillShared(name, word)
                cameBack = skillRow(name)
            }
        }
    }

    private suspend fun sendSkill(sent: SetupDraft, again: Boolean): Boolean {
        val name = sent.id ?: return false
        val answer = api.saveSkill(origin, name, sent.base.rev, sent.who)
        if (answer !is SetupAnswer.Ok) return refused(sent, answer as SetupAnswer.Failed, again)
        wroteSkills(answer.body)
        val skill = answer.body.skills.firstOrNull { it.name == name } ?: return true
        amend(sent.serial) { now ->
            val accounts = accountsOf(SetupKind.Skill)
            val (next, _) = rebase(sent.fields(), now, SetupBase("", skill.who, null, skill.rev), accounts)
            val open = if (now.listOpen != sent.listOpen) now.listOpen else now.listOpen && !everyone(skill.who, accounts)
            next.copy(
                saving = false, theirs = null, listOpen = open,
                status = if (next.dirty) null else skillSaved(name, skill.who, answer.body).let { SetupStatus.Saved(it.done, it.total, it.extra) },
            )
        }
        return true
    }

    private fun fitDraft() {
        draft?.let { held -> shelf(held.kind)?.let { list -> amend(held.serial) { present(it, list.accounts) } } }
    }

    /** A write changed [view]: a list read still on its way is older. */
    private fun wrote(change: (SetupView) -> SetupView) {
        view = view?.let(change)
        listApplied = ++listSeq
        if (agentsJob?.isActive == true) readAgents(null)
        if (skillsJob?.isActive == true) readSkills(null)
    }

    /** He picked a page himself: Back no longer returns to an account. */
    fun moved() {
        nav++
        from = null
        route = null
        cameBack = null
        sharing = null
        // What was answered there is not said on the next page.
        notice = null
    }

    fun ask(key: String?) {
        sharing = key
    }

    fun showAll(accountId: String, kind: SetupKind = SetupKind.Rule) {
        when (kind) {
            SetupKind.Agent -> allAgentsShown = accountId
            SetupKind.Skill -> allSkillsShown = accountId
            else -> allShown = accountId
        }
    }

    /** Open a page from an account's page; unsaved text asks first. */
    fun fromAccount(from: SetupFrom, open: () -> Unit) {
        sharing = null
        route = SetupRoute.Setup
        guard {
            this.from = from
            open()
        }
    }

    /** One account's own CLAUDE.md. */
    fun openOwn(accountId: String) {
        notice = null
        val at = ++nav
        scope.launch {
            val answer = api.own(origin, accountId)
            val latest = reload()
            if (at != nav) return@launch
            if (answer !is SetupAnswer.Ok || latest == null) {
                if (answer is SetupAnswer.Failed) notice = SetupStatus.Refused(refusal(answer))
                from = null
                page = SetupPage.Library
                return@launch
            }
            val text = answer.body.text.orEmpty()
            val who = SetupWho.everyone()
            page = SetupPage.Editor(
                null,
                SetupDraft(++opened, accountId, text, "", false, false, "", who, false, SetupBase(text, who, null, 0, answer.body.own.sha256), kind = SetupKind.Own),
            )
        }
    }

    /**
     * A write asked on an account's page that opens the rule. Unsaved text asks first, as every other open from
     * there does; left behind, he stays on the account page while it runs.
     */
    private fun fromRow(from: SetupFrom, write: () -> Unit) {
        sharing = null
        if (busy) return
        if (draft?.dirty != true) return write()
        route = SetupRoute.Setup
        guard {
            page = SetupPage.Library
            route = SetupRoute.Account(from.entity)
            write()
        }
    }

    /** Share one of this account's rules with every account, from its row. */
    fun shareRule(from: SetupFrom, rule: SetupRule, kind: SetupKind = SetupKind.Rule) = fromRow(from) {
        busy = true
        notice = null
        val at = ++nav
        scope.launch {
            val answer = try {
                apiOf(kind).save(origin, rule.id, rule.rev, who = SetupWho.everyone())
            } finally {
                busy = false
            }
            if (answer !is SetupAnswer.Ok) {
                if (at == nav) notice = refusedStatus(answer as SetupAnswer.Failed, kind)
                reload()
                return@launch
            }
            if (at != nav) {
                reload()
                return@launch
            }
            this@SharedSetupController.from = from
            route = SetupRoute.Setup
            load(answer.body.rule.id, at, kind) { draft, saved, view -> draft.copy(status = savedStatus(saved, view)) }
        }
    }

    /** Take a hand-made file (and its identical copies) into Tether, from an account's row. */
    fun shareHand(from: SetupFrom, hand: SetupHand, mode: SetupTake, kind: SetupKind = SetupKind.Rule) = fromRow(from) {
        shelf(kind)?.let { take(handCopies(it, hand), mode, from, kind) }
    }

    private fun refusedStatus(answer: SetupAnswer.Failed, kind: SetupKind) =
        SetupStatus.Refused(refusal(answer), agent = kind == SetupKind.Agent)

    private var opened = 0

    private val editor: SetupPage.Editor? get() = page as? SetupPage.Editor
    private val draft: SetupDraft? get() = editor?.draft

    fun close() = scope.cancel()

    fun refresh() {
        scope.launch { reload() }
    }

    /** A new sign-in to the same server: the draft stays; nothing asked before it moves him. */
    fun signedInAgain() {
        nav++
        route = null
        asking = false
        notice = null
        draft?.let { amend(it.serial) { now -> now.copy(refused = null) } }
        refresh()
    }

    /**
     * Read the lists. One older than what is shown is dropped; a failed one never takes an open draft away.
     * The rules are shown as soon as they are there; only a caller whose [kind] is an agent waits for the agents.
     */
    private suspend fun reload(kind: SetupKind = SetupKind.Rule): SetupView? {
        val mine = ++listSeq
        val rules = Job()
        readAgents(rules)
        val agents = agentsJob
        readSkills(rules)
        val named = skillsJob
        val answer = api.view(origin)
        val read = if (mine < listApplied) view else {
            listApplied = mine
            when (answer) {
                is SetupAnswer.Ok -> answer.body.also { body ->
                    view = body
                    failure = null
                    hidden = false
                    fitDraft()
                }
                is SetupAnswer.Failed -> {
                    // With rules still shown, the agents on their way are still wanted.
                    if (view == null) {
                        agents?.cancel()
                        named?.cancel()
                    }
                    failure = answer
                    if (page !is SetupPage.Editor) {
                        hidden = answer.status == 404
                        if (answer.status == 404 || answer.status == 503) view = null
                    }
                    null
                }
            }
        }
        rules.complete()
        if (kind == SetupKind.Agent) {
            while (agentsJob?.isActive == true) agentsJob?.join()
        }
        if (kind == SetupKind.Skill) {
            while (skillsJob?.isActive == true) skillsJob?.join()
        }
        return read
    }

    private fun onAgentPage(): Boolean = draft?.kind == SetupKind.Agent || (page as? SetupPage.Hand)?.kind == SetupKind.Agent

    fun canSave(): Boolean {
        val draft = draft ?: return false
        val view = shelf(draft.kind) ?: return false
        // Without the shared folder there is nothing to tick: a draft he kept waits until it can be read again.
        if (draft.kind == SetupKind.Skill && skills?.readable == false) return false
        val paths = draft.paths
        if (draft.saving || draft.theirs != null || removedReason(draft, view, skillNames) != null || draft.text.toByteArray().size > view.maxTextBytes || paths?.isEmpty() == true) return false
        if (draft.kind == SetupKind.Own) return view.own.firstOrNull { it.accountId == draft.id }?.editable != false && draft.dirty
        if (draft.kind == SetupKind.Instructions) {
            return view.instructions.editable && (draft.dirty || draft.base.sha256 == null || draft.failed.isNotEmpty())
        }
        if (draft.kind == SetupKind.Skill) return draft.dirty
        if (draft.id == null) return draft.text.isNotBlank() && draft.name.isNotBlank()
        return draft.dirty || editor?.rule?.targets.orEmpty().any { it.state in setOf("missing", "pending", "error") }
    }

    /** A change by him. A new rule's name follows its text until he types a name; an answered refusal goes. */
    fun edit(change: (SetupDraft) -> SetupDraft) {
        val now = editor ?: return
        val before = now.draft
        if (before.deleting) return
        var next = change(before)
        // A rule being made keeps the name it was sent with.
        val naming = before.saving && before.newRule
        if (naming) next = next.copy(name = before.name, nameTouched = before.nameTouched)
        if (next.text != before.text || next.name != before.name || next.types != before.types || next.typesOn != before.typesOn || next.who != before.who) {
            next = next.copy(status = null, refused = null)
            if (next.who != before.who) next = next.copy(gone = false)
            nav++
        }
        if (next.text != before.text && next.newRule && !next.nameTouched && !naming) {
            next = next.copy(name = draftName(next.kind == SetupKind.Agent, next.text))
        }
        page = now.copy(draft = next)
    }

    fun openNew(who: SetupWho = SetupWho.everyone(), kind: SetupKind = SetupKind.Rule) {
        notice = null
        nav++
        page = SetupPage.Editor(null, SetupDraft(++opened, null, "", "", false, false, "", who, !who.all, SetupBase("", who, null, 0), kind = kind))
    }

    private fun draftOf(rule: SetupRule, text: String, view: SetupView, serial: Int, kind: SetupKind) = SetupDraft(
        serial, rule.id, text, rule.name, true, rule.paths != null, typesField(rule.paths), rule.who,
        !everyone(rule.who, view.accounts), SetupBase(text, rule.who, rule.paths, rule.rev), kind = kind,
    )

    fun openInstructions() {
        notice = null
        val at = ++nav
        scope.launch {
            val answer = api.instructions(origin)
            val latest = reload()
            if (at != nav) return@launch
            if (answer !is SetupAnswer.Ok || latest == null) {
                if (answer is SetupAnswer.Failed) notice = SetupStatus.Refused(refusal(answer))
                from = null
                page = SetupPage.Library
                return@launch
            }
            page = SetupPage.Editor(null, instructionsDraft(answer.body, latest))
        }
    }

    private fun instructionsDraft(reply: SetupInstructionsReply, view: SetupView): SetupDraft {
        val who = reply.instructions.who
        val text = reply.text.orEmpty()
        return SetupDraft(
            ++opened, null, text, "", false, false, "", who, !everyone(who, view.accounts),
            SetupBase(text, who, null, 0, reply.instructions.sha256), kind = SetupKind.Instructions,
        )
    }

    /** A hand-made file of the list: read, never changed by looking at it. */
    fun openHand(group: SetupHandGroup, kind: SetupKind = SetupKind.Rule) {
        notice = null
        nav++
        page = SetupPage.Hand(group, kind = kind)
        scope.launch {
            val text = (apiOf(kind).file(origin, group.accountIds.first(), group.file) as? SetupAnswer.Ok)?.body?.text
            val now = (page as? SetupPage.Hand)?.takeIf { it.group == group && it.kind == kind } ?: return@launch
            page = now.copy(text = text.orEmpty(), unread = text == null)
        }
    }

    fun askShare(on: Boolean) {
        val now = page as? SetupPage.Hand ?: return
        page = now.copy(asking = on)
    }

    /** Take the hand-made copies into Tether, then open the rule. The files stay as they are. */
    fun takeHand(mode: SetupTake) {
        val shown = page as? SetupPage.Hand ?: return
        take(shown.group, mode, null, shown.kind)
    }

    /** [account]: asked on an account's page, else on the file's own page. */
    private fun take(group: SetupHandGroup, mode: SetupTake, account: SetupFrom?, kind: SetupKind) {
        if (busy) return
        busy = true
        notice = null
        val at = ++nav
        val ids = if (mode == SetupTake.Here) group.accountIds.take(1) else group.accountIds
        scope.launch {
            val files = ids.map { SetupAdoptFile(it, group.file, group.sha256) }
            val answer = try {
                apiOf(kind).adopt(origin, files, if (mode == SetupTake.All) SetupWho.everyone() else SetupWho.only(ids))
            } finally {
                busy = false
            }
            val here = at == nav && (account != null || (page as? SetupPage.Hand)?.let { it.group == group && it.kind == kind } == true)
            if (answer !is SetupAnswer.Ok) {
                // On an account page the reason stays there.
                if (account != null) {
                    if (here) notice = refusedStatus(answer as SetupAnswer.Failed, kind)
                } else if (here) {
                    page = SetupPage.Library
                    notice = refusedStatus(answer as SetupAnswer.Failed, kind)
                }
                reload()
                return@launch
            }
            if (!here) {
                reload()
                return@launch
            }
            if (account != null) {
                from = account
                route = SetupRoute.Setup
            }
            load(answer.body.rule.id, at, kind) { draft, rule, view ->
                when (mode) {
                    SetupTake.All -> draft.copy(status = savedStatus(rule, view))
                    SetupTake.Choose -> draft.copy(listOpen = true)
                    SetupTake.Here -> draft.copy(status = SetupStatus.Managed)
                }
            }
        }
    }

    /** A row of the list, or Use the shared one on a stale draft. */
    fun openRule(id: String, listOpen: Boolean = false, kind: SetupKind = SetupKind.Rule) {
        notice = null
        val at = ++nav
        scope.launch { load(id, at, kind) { draft, _, _ -> if (listOpen) draft.copy(listOpen = true) else draft } }
    }

    private suspend fun load(
        id: String,
        at: Int,
        kind: SetupKind,
        finish: (SetupDraft, SetupRule, SetupView) -> SetupDraft = { draft, _, _ -> draft },
    ) {
        val answer = apiOf(kind).rule(origin, id)
        val latest = reload(kind)?.let { shelf(kind) }
        // He moved on while it was read.
        if (at != nav) return
        if (answer !is SetupAnswer.Ok || latest == null) {
            if (answer is SetupAnswer.Failed) notice = refusedStatus(answer, kind)
            from = null
            page = SetupPage.Library
            return
        }
        val rule = answer.body.rule
        page = SetupPage.Editor(rule, finish(draftOf(rule, answer.body.text, latest, ++opened, kind), rule, latest))
    }

    /** Change the draft an answer is for. He may have left it meanwhile: then nothing changes. */
    private fun amend(serial: Int, rule: SetupRule? = null, make: (SetupDraft) -> SetupDraft) {
        val now = editor?.takeIf { it.draft.serial == serial } ?: return
        page = SetupPage.Editor(rule ?: now.rule, make(now.draft))
    }

    fun save() {
        if (!canSave()) return
        val sent = draft ?: return
        start(sent.serial)
        scope.launch { writing(sent.serial) { send(sent) } }
    }

    private fun start(serial: Int) = amend(serial) { it.copy(saving = true, status = null, refused = null) }

    /** One write of one draft: however it ends, "Saving" is released. */
    private suspend fun <T> writing(serial: Int, write: suspend () -> T): T = try {
        write()
    } finally {
        amend(serial) { if (it.saving || it.deleting) it.copy(saving = false, deleting = false) else it }
    }

    private fun savedStatus(rule: SetupRule, view: SetupView): SetupStatus.Saved {
        val total = reach(rule.who, view.accounts).size
        val failed = rule.targets.count { rule.who.includes(it.accountId) && it.state != "written" }
        return SetupStatus.Saved((total - failed).coerceAtLeast(0), total)
    }

    private fun accountsOf(kind: SetupKind): List<SetupAccount> = shelf(kind)?.accounts.orEmpty()

    private suspend fun sendInstructions(sent: SetupDraft, again: Boolean): Boolean {
        val text = sent.text.takeIf { it != sent.base.text || sent.base.sha256 == null }
        // Ticks he did not change are not sent: they would undo another tab's. A file that was not written needs them again.
        val who = sent.who.takeUnless { sameWho(it, sent.base.who) && sent.failed.isEmpty() }
        val answer = api.saveInstructions(origin, sent.base.sha256, text, who)
        if (answer !is SetupAnswer.Ok) return refused(sent, answer as SetupAnswer.Failed, again)
        val instructions = answer.body.instructions
        val failed = answer.body.failed
        wrote { it.copy(instructions = instructions) }
        val total = reach(instructions.who, accountsOf(sent.kind)).size
        amend(sent.serial) { now ->
            val (next, _) = rebase(sent.fields(), now, SetupBase(sent.text, instructions.who, null, 0, instructions.sha256), accountsOf(sent.kind))
            next.copy(
                saving = false, theirs = null, failed = failed,
                status = if (next.dirty) null else SetupStatus.Saved((total - failed.size).coerceAtLeast(0), total),
            )
        }
        return true
    }

    private suspend fun sendOwn(sent: SetupDraft, again: Boolean): Boolean {
        val id = sent.id ?: return false
        val answer = api.saveOwn(origin, id, sent.base.sha256, sent.text)
        if (answer !is SetupAnswer.Ok) return refused(sent, answer as SetupAnswer.Failed, again)
        val own = answer.body.own
        wrote { it.copy(own = it.own.filterNot { each -> each.accountId == own.accountId } + own) }
        amend(sent.serial) { now ->
            now.copy(
                saving = false, theirs = null,
                status = if (now.text != sent.text) null else SetupStatus.Saved(1, 1),
                base = sent.base.copy(text = sent.text, sha256 = own.sha256),
            )
        }
        return true
    }

    /** Send [sent], the draft as it was at the press. True when the server took it. [again]: it is the second try. */
    private suspend fun send(sent: SetupDraft, again: Boolean = false): Boolean {
        if (sent.kind == SetupKind.Skill) return sendSkill(sent, again)
        if (sent.kind == SetupKind.Own) return sendOwn(sent, again)
        if (sent.kind == SetupKind.Instructions) return sendInstructions(sent, again)
        val answer = if (sent.id == null) {
            apiOf(sent.kind).create(origin, sent.name.trim(), sent.text, sent.paths, sent.who)
        } else {
            apiOf(sent.kind).save(
                origin, sent.id, sent.base.rev, text = sent.text, setPaths = sent.sendsPaths,
                paths = if (sent.sendsPaths) sent.paths else null, who = sent.who.takeUnless { sameWho(it, sent.base.who) },
            )
        }
        if (answer is SetupAnswer.Failed) return refused(sent, answer, again)
        val rule = (answer as SetupAnswer.Ok).body.rule
        wrote { it }
        // The write is in the draft before the list is read again. What he changed meanwhile stays.
        amend(sent.serial, rule) { now ->
            val list = shelf(sent.kind) ?: return@amend now
            val saved = draftOf(rule, sent.text, list, now.serial, sent.kind)
            val (next, _) = rebase(sent.fields(), now, saved.base, list.accounts)
            // From here it is that rule: only as one is what is still unsent compared with what was saved.
            val kept = next.copy(
                id = rule.id, name = rule.name, nameTouched = true, saving = false, theirs = null,
                listOpen = if (now.listOpen != sent.listOpen) now.listOpen else now.listOpen && !everyone(rule.who, list.accounts),
            )
            kept.copy(status = if (kept.dirty) null else savedStatus(rule, list))
        }
        scope.launch { reload() }
        return true
    }

    /** The newer version of what [sent] edits, rule and text from one request. null: it could not be read. */
    private suspend fun read(sent: SetupDraft, failed: (SetupAnswer.Failed) -> Unit = {}): Pair<SetupBase, SetupRule?>? {
        fun <T> SetupAnswer<T>.body(): T? = when (this) {
            is SetupAnswer.Ok -> body
            is SetupAnswer.Failed -> null.also { failed(this) }
        }
        return when (sent.kind) {
        SetupKind.Rule, SetupKind.Agent -> apiOf(sent.kind).rule(origin, sent.id.orEmpty()).body()?.let {
            SetupBase(it.text, it.rule.who, it.rule.paths, it.rule.rev) to it.rule
        }
        SetupKind.Skill -> api.skills(origin).body()?.let { reply ->
            wroteSkills(reply)
            val skill = reply.skills.firstOrNull { it.name == sent.id }
            if (skill == null) {
                failed(SetupAnswer.Failed(404, "not_found"))
                null
            } else {
                SetupBase("", skill.who, null, skill.rev) to null
            }
        }
        SetupKind.Instructions -> api.instructions(origin).body()?.let {
            SetupBase(it.text.orEmpty(), it.instructions.who, null, 0, it.instructions.sha256) to null
        }
        SetupKind.Own -> api.own(origin, sent.id.orEmpty()).body()?.let {
            SetupBase(it.text.orEmpty(), sent.base.who, null, 0, it.own.sha256) to null
        }
        }
    }

    /**
     * Put the draft of [sent] on the newer version. [stale]: it was refused as old, so the band stays up until
     * he picks a side, whether or not a field clashes.
     */
    private fun settle(sent: SetupDraft, fresh: SetupBase, rule: SetupRule?, stale: Boolean, finish: (SetupDraft) -> SetupDraft = { it }) {
        amend(sent.serial, rule) { now ->
            val accounts = accountsOf(sent.kind)
            val (next, clash) = rebase(fieldsOf(sent.base), now, fresh, accounts)
            val theirs = if (stale || clash.isNotEmpty()) SetupTheirs(fresh.text.takeIf { sent.kind != SetupKind.Skill }, fresh.rev, fresh.sha256, fresh.paths, clash) else null
            finish(
                next.copy(
                    saving = false, theirs = theirs, name = rule?.name ?: next.name,
                    listOpen = now.listOpen || (rule != null && !everyone(next.who, accounts)),
                    shown = if (fresh.rev == sent.base.rev) now.shown else emptyMap(),
                ),
            )
        }
    }

    /** It could not be read: his draft stays and nothing is written until it is. */
    private fun unread(serial: Int, said: SetupTheirs? = null) =
        amend(serial) { it.copy(saving = false, theirs = SetupTheirs(said?.text, said?.rev, said?.sha256, unread = true)) }

    /** A skill deleted meanwhile has no newer version to pick: no band. His draft stays, and the bar says it is gone. */
    private fun deletedSkill(sent: SetupDraft, failed: SetupAnswer.Failed?): Boolean {
        if (sent.kind != SetupKind.Skill || failed == null || failed.status != 404) return false
        amend(sent.serial) { it.copy(saving = false, theirs = null, refused = refusal(failed)) }
        return true
    }

    /** A refused write. True when it was sent again and taken. */
    private suspend fun refused(sent: SetupDraft, answer: SetupAnswer.Failed, again: Boolean): Boolean {
        if (answer.code == "unknown_account" && !again) {
            // An account he ticked may be gone meanwhile: then the same write goes again without it, once.
            val left = reload(sent.kind)?.let { shelf(sent.kind) }?.let { present(sent, it.accounts) }
            if (left != null && left !== sent && !left.gone) return send(left, again = true)
        }
        val why = refusal(answer)
        if (why == SetupRefusal.Stale) {
            var failed: SetupAnswer.Failed? = null
            val read = read(sent) { failed = it }
            if (read == null) {
                if (!deletedSkill(sent, failed)) unread(sent.serial, SetupTheirs(answer.text, answer.rev, answer.sha256))
            } else {
                settle(sent, read.first, read.second, stale = true)
            }
            return false
        }
        amend(sent.serial) { it.copy(saving = false, deleting = false, refused = why) }
        if (answer.code == "account_skipped") refresh()
        // A locked line comes back ticked.
        if (answer.code == "line_inline" && sent.kind == SetupKind.Instructions) {
            scope.launch {
                val read = api.instructions(origin)
                reload()
                if (read is SetupAnswer.Ok) {
                    val server = read.body.instructions.who
                    amend(sent.serial) { it.copy(who = if (it.who == sent.who) server else mergeWho(sent.who, it.who, server, accountsOf(sent.kind))) }
                }
            }
        }
        return false
    }

    /** Stale: keep his draft and save it over the newer one. One he has not seen is read and asked about again. */
    fun saveMine() {
        val now = draft?.takeUnless { it.saving } ?: return
        val theirs = now.theirs ?: return
        if (!theirs.unread) {
            amend(now.serial) { it.copy(theirs = null) }
            save()
            return
        }
        reread(now)
    }

    /** Stale: take the newer value where both changed. What only he changed stays. */
    fun useTheirs() {
        val now = draft?.takeUnless { it.saving } ?: return
        val theirs = now.theirs ?: return
        if (!theirs.unread) {
            take(now.serial, theirs)
            return
        }
        reread(now) { draft?.theirs?.let { take(now.serial, it) } }
    }

    private fun take(serial: Int, theirs: SetupTheirs) = amend(serial) {
        // A skill is only its ticks, so the new version is the server's ticks as a whole.
        val ticks = if (it.kind == SetupKind.Skill) it.base.who else it.who
        it.copy(
            theirs = null, status = null, refused = null,
            who = ticks, gone = it.gone && it.kind != SetupKind.Skill,
            listOpen = it.listOpen || (it.kind == SetupKind.Skill && !sameWho(ticks, SetupWho.everyone())),
            text = if (SetupField.Text in theirs.clash) theirs.text.orEmpty() else it.text,
            typesOn = if (SetupField.Types in theirs.clash) theirs.types != null else it.typesOn,
            types = if (SetupField.Types in theirs.clash) typesField(theirs.types) else it.types,
        )
    }

    /** Read the version that could not be read before, then go on with [then]. */
    private fun reread(sent: SetupDraft, then: () -> Unit = {}) {
        val at = nav
        start(sent.serial)
        scope.launch {
            var failed: SetupAnswer.Failed? = null
            val read = writing(sent.serial) { read(sent) { failed = it } }
            if (read == null) {
                deletedSkill(sent, failed)
                return@launch
            }
            settle(sent, read.first, read.second, stale = true)
            if (at == nav && draft?.serial == sent.serial) then()
        }
    }

    /** A rule not in use: give it back to all accounts. */
    fun useAgainAll() {
        edit { it.copy(who = SetupWho.everyone(), listOpen = false) }
        save()
    }

    /** An account waits: "keep", "shared" or "share-this", with the sha256 he was shown. */
    fun choose(accountId: String, choice: String, sha256: String) {
        val sent = draft?.takeUnless { it.saving || it.theirs != null } ?: return
        val id = sent.id ?: return
        start(sent.serial)
        scope.launch {
            writing(sent.serial) {
                val answer = apiOf(sent.kind).choose(origin, id, sent.base.rev, accountId, choice, sha256)
                wrote { it }
                val read = read(sent)
                reload(sent.kind)
                if (read == null) {
                    unread(sent.serial)
                    return@writing
                }
                val why = (answer as? SetupAnswer.Failed)?.let(::refusal)
                val used = (answer as? SetupAnswer.Ok)?.body?.saved?.takeIf { choice == "shared" }?.let { SetupStatus.UsedShared(accountId, it.name) }
                settle(sent, read.first, read.second, stale = why == SetupRefusal.Stale) {
                    when (why) {
                        SetupRefusal.Stale -> it
                        null -> it.copy(status = used)
                        else -> it.copy(refused = why)
                    }
                }
            }
        }
    }

    /** "Show its text" on a band, and hide it again. [unreadable] is what to say when the server sends none. */
    fun showOwn(accountId: String, unreadable: (reason: String?, said: String) -> String) {
        val now = draft ?: return
        val file = editor?.rule?.file ?: return
        if (accountId in now.shown) {
            amend(now.serial) { it.copy(shown = it.shown - accountId) }
            return
        }
        val rev = now.base.rev
        scope.launch {
            val text = when (val answer = apiOf(now.kind).file(origin, accountId, file)) {
                is SetupAnswer.Ok -> answer.body.text ?: unreadable(answer.body.reason, "")
                is SetupAnswer.Failed -> unreadable(null, answer.error)
            }
            amend(now.serial) { if (it.base.rev == rev) it.copy(shown = it.shown + (accountId to text)) else it }
        }
    }

    /** The confirmed Delete rule. */
    fun delete() {
        val sent = draft?.takeUnless { it.saving || it.theirs != null } ?: return
        val id = sent.id ?: return
        val at = nav
        amend(sent.serial) { it.copy(saving = true, deleting = true, status = null, refused = null) }
        scope.launch {
            writing(sent.serial) {
                val answer = apiOf(sent.kind).delete(origin, id, sent.base.rev)
                if (answer is SetupAnswer.Failed) {
                    refused(sent, answer, again = true)
                    return@writing
                }
                fun without(list: SetupView) = list.copy(rules = list.rules.filterNot { rule -> rule.id == id })
                if (sent.kind == SetupKind.Agent) {
                    agentView = agentView?.let(::without)
                    wrote { it }
                } else {
                    wrote(::without)
                }
                if (draft?.serial == sent.serial && at == nav) {
                    toLibrary()
                } else {
                    // The rule is gone. He went elsewhere: only its page goes.
                    if (draft?.serial == sent.serial) page = SetupPage.Library
                    reload()
                }
            }
        }
    }

    /** "Make it one shared rule". */
    fun accept(offer: SetupOffer, kind: SetupKind = SetupKind.Rule) {
        val view = shelf(kind)?.takeUnless { busy } ?: return
        val all = writable(view.accounts).all { it.id in offer.accountIds }
        busy = true
        notice = null
        val at = nav
        scope.launch {
            try {
                val files = offer.accountIds.map { SetupAdoptFile(it, offer.file, offer.sha256) }
                val answer = apiOf(kind).adopt(origin, files, if (all) SetupWho.everyone() else SetupWho.only(offer.accountIds))
                wrote { it }
                if (at == nav) {
                    notice = when (answer) {
                        is SetupAnswer.Ok -> SetupStatus.OfferDone(answer.body.rule.name, agent = kind == SetupKind.Agent)
                        is SetupAnswer.Failed -> refusedStatus(answer, kind)
                    }
                }
                reload(kind)
            } finally {
                busy = false
            }
        }
    }

    /** "Not now", remembered on the server. */
    fun dismiss(offer: SetupOffer, kind: SetupKind = SetupKind.Rule) {
        if (busy) return
        busy = true
        notice = null
        val at = nav
        scope.launch {
            try {
                val answer = apiOf(kind).dismiss(origin, offer.file, offer.sha256)
                wrote { it }
                if (answer is SetupAnswer.Failed && at == nav) notice = refusedStatus(answer, kind)
                reload(kind)
            } finally {
                busy = false
            }
        }
    }

    /** Run [go] now, or ask first when the draft has unsaved changes. */
    private fun guard(go: () -> Unit) {
        if (draft?.dirty == true) {
            then = go
            asking = true
        } else {
            go()
        }
    }

    /** To the list, or back to the account page this one was opened from. */
    private fun toLibrary() {
        val left = draft
        val back = from
        asking = false
        nav++
        page = SetupPage.Library
        if (back != null) {
            from = null
            cameBack = when (left?.kind) {
                SetupKind.Own -> "own"
                SetupKind.Agent -> left.id?.let(::agentRow)
                SetupKind.Skill -> left.id?.let(::skillRow)
                else -> left?.id
            }
            route = SetupRoute.Account(back.entity)
        }
        refresh()
    }

    /** Back and Cancel. False on the list: the desk's own Back applies. */
    fun back(): Boolean {
        if (page == SetupPage.Library) return false
        guard(::toLibrary)
        return true
    }

    /** "Open the other rule", from a name that is taken. */
    fun openOther(id: String) {
        val kind = draft?.kind ?: SetupKind.Rule
        guard { openRule(id, kind = kind) }
    }

    fun keepEditing() {
        asking = false
    }

    fun discard() {
        asking = false
        nav++
        then()
    }

    fun saveAndLeave() {
        asking = false
        val sent = draft ?: return
        if (!canSave()) return
        start(sent.serial)
        val at = nav
        scope.launch {
            // Anything typed or pressed during that save: stay with it.
            if (writing(sent.serial) { send(sent) } && at == nav && draft?.serial == sent.serial && draft?.dirty != true) {
                asking = false
                then()
            }
        }
    }
}

/**
 * The controller in the activity's store, one per server: rotation, an expired session, a sign-out and the
 * next sign-in to the same server keep the draft (a Tether server has one owner); another server drops it.
 */
class SharedSetupViewModel(
    private val api: ClaudeSetupApi,
    initial: GitHubIdentity,
    identities: Flow<GitHubIdentity>,
) : ViewModel() {
    private var bound = initial
    internal var controller: SharedSetupController? by mutableStateOf(make(initial))
        private set

    init {
        viewModelScope.launch { identities.distinctUntilChanged().collect(::bind) }
    }

    private fun make(identity: GitHubIdentity) = identity.origin?.let { SharedSetupController(api, it, viewModelScope) }

    private fun bind(identity: GitHubIdentity) {
        if (identity == bound) return
        bound = identity
        // Signed out: kept, unseen, for the next sign-in to the same server.
        val origin = identity.origin ?: return
        val now = controller
        if (now?.origin == origin) {
            now.signedInAgain()
        } else {
            now?.close()
            controller = make(identity)
        }
    }

    override fun onCleared() {
        controller?.close()
    }
}
