package com.tether.app.ui.settings

import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.Flow
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.ViewModel
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tether.app.client.ClaudeSetupApi
import com.tether.app.client.SetupAdoptFile
import com.tether.app.client.SetupAnswer
import com.tether.app.client.SetupFailedAccount
import com.tether.app.client.SetupHand
import com.tether.app.client.SetupInstructionsReply
import com.tether.app.client.SetupOffer
import com.tether.app.client.SetupRule
import com.tether.app.client.SetupView
import com.tether.app.client.SetupWho
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** The draft as last read or saved: what it is compared with, and what a save says it was made from. */
data class SetupBase(val text: String, val who: SetupWho, val paths: List<String>?, val rev: Int, val sha256: String? = null)

/** The newer version a stale save met. */
data class SetupTheirs(val text: String?, val rev: Int?, val sha256: String? = null)

/** A rule, the shared instructions (the host's CLAUDE.md), or one account's own CLAUDE.md. */
internal enum class SetupKind { Rule, Instructions, Own }

internal sealed interface SetupStatus {
    data class Saved(val done: Int, val total: Int) : SetupStatus
    data class UsedShared(val accountId: String, val name: String) : SetupStatus
    data class OfferDone(val name: String) : SetupStatus
    data object Managed : SetupStatus
    data class Refused(val why: SetupRefusal) : SetupStatus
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
) {
    val newRule: Boolean get() = kind == SetupKind.Rule && id == null

    val paths: List<String>? get() = if (typesOn) typesPaths(types) else null
    private val typesChanged: Boolean get() = typesOn != (base.paths != null) || (typesOn && types != typesField(base.paths))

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
    data class Hand(val group: SetupHandGroup, val text: String? = null, val asking: Boolean = false, val unread: Boolean = false) : SetupPage
}

/** The account page a page here was opened from: its Back returns there. */
internal data class SetupFrom(val entity: String, val accountId: String)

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

    /** The account whose "Show all" he pressed. */
    var allShown: String? by mutableStateOf(null)
        private set

    fun routed() {
        route = null
    }

    /** How often he picked a page: an answer from an account page takes him nowhere after that. */
    private var nav = 0

    /** He picked a page himself: Back no longer returns to an account. */
    fun moved() {
        nav++
        from = null
        route = null
        cameBack = null
        sharing = null
    }

    fun ask(key: String?) {
        sharing = key
    }

    fun showAll(accountId: String) {
        allShown = accountId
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
        val at = page
        scope.launch {
            val answer = api.own(origin, accountId)
            val latest = reload()
            if (!still(at)) return@launch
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

    /** Share one of this account's rules with every account, from its row. */
    fun shareRule(from: SetupFrom, rule: SetupRule) {
        sharing = null
        if (busy) return
        busy = true
        notice = null
        val at = nav
        scope.launch {
            val answer = api.save(origin, rule.id, rule.rev, who = SetupWho.everyone())
            busy = false
            if (answer !is SetupAnswer.Ok) {
                notice = SetupStatus.Refused(refusal(answer as SetupAnswer.Failed))
                reload()
                return@launch
            }
            if (at != nav || draft?.dirty == true) {
                reload()
                return@launch
            }
            this@SharedSetupController.from = from
            route = SetupRoute.Setup
            load(answer.body.rule.id) { draft, saved, view -> draft.copy(status = savedStatus(saved, view)) }
        }
    }

    /** Take a hand-made file (and its identical copies) into Tether, from an account's row. */
    fun shareHand(from: SetupFrom, hand: SetupHand, mode: SetupTake) {
        sharing = null
        val view = view ?: return
        take(handCopies(view, hand), mode, from)
    }
    private var opened = 0

    private val editor: SetupPage.Editor? get() = page as? SetupPage.Editor
    private val draft: SetupDraft? get() = editor?.draft

    fun close() = scope.cancel()

    fun refresh() {
        scope.launch { reload() }
    }

    private suspend fun reload(): SetupView? = when (val answer = api.view(origin)) {
        is SetupAnswer.Ok -> answer.body.also {
            view = it
            failure = null
            hidden = false
        }
        is SetupAnswer.Failed -> {
            failure = answer
            hidden = answer.status == 404
            if (answer.status == 404 || answer.status == 503) view = null
            null
        }
    }

    fun canSave(): Boolean {
        val view = view ?: return false
        val draft = draft ?: return false
        val paths = draft.paths
        if (draft.saving || draft.theirs != null || draft.text.toByteArray().size > view.maxTextBytes || paths?.isEmpty() == true) return false
        if (draft.kind == SetupKind.Own) return view.own.firstOrNull { it.accountId == draft.id }?.editable != false && draft.dirty
        if (draft.kind == SetupKind.Instructions) {
            return view.instructions.editable && (draft.dirty || draft.base.sha256 == null || draft.failed.isNotEmpty())
        }
        if (draft.id == null) return draft.text.isNotBlank() && draft.name.isNotBlank()
        return draft.dirty || editor?.rule?.targets.orEmpty().any { it.state in setOf("missing", "pending", "error") }
    }

    /** A change by him. A new rule's name follows its text until he types a name; an answered refusal goes. */
    fun edit(change: (SetupDraft) -> SetupDraft) {
        val now = editor ?: return
        val before = now.draft
        var next = change(before)
        if (next.text != before.text || next.name != before.name || next.types != before.types || next.typesOn != before.typesOn || next.who != before.who) {
            next = next.copy(status = null, refused = null)
        }
        if (next.text != before.text && next.newRule && !next.nameTouched) next = next.copy(name = nameFrom(next.text))
        page = now.copy(draft = next)
    }

    fun openNew(who: SetupWho = SetupWho.everyone()) {
        notice = null
        page = SetupPage.Editor(null, SetupDraft(++opened, null, "", "", false, false, "", who, !who.all, SetupBase("", who, null, 0)))
    }

    private fun draftOf(rule: SetupRule, text: String, view: SetupView, serial: Int) = SetupDraft(
        serial, rule.id, text, rule.name, true, rule.paths != null, typesField(rule.paths), rule.who,
        !everyone(rule.who, view.accounts), SetupBase(text, rule.who, rule.paths, rule.rev),
    )

    /** Whether he is still where [from] was: what was read for him may be shown. */
    private fun still(from: SetupPage) = if (from is SetupPage.Editor) draft?.serial == from.draft.serial else page == from

    fun openInstructions() {
        notice = null
        val from = page
        scope.launch {
            val answer = api.instructions(origin)
            val latest = reload()
            if (!still(from)) return@launch
            if (answer !is SetupAnswer.Ok || latest == null) {
                if (answer is SetupAnswer.Failed) notice = SetupStatus.Refused(refusal(answer))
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
    fun openHand(group: SetupHandGroup) {
        notice = null
        page = SetupPage.Hand(group)
        scope.launch {
            val text = (api.file(origin, group.accountIds.first(), group.file) as? SetupAnswer.Ok)?.body?.text
            val now = (page as? SetupPage.Hand)?.takeIf { it.group == group } ?: return@launch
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
        take(shown.group, mode, null)
    }

    /** [account]: asked on an account's page, else on the file's own page. */
    private fun take(group: SetupHandGroup, mode: SetupTake, account: SetupFrom?) {
        if (busy) return
        busy = true
        notice = null
        val at = nav
        val ids = if (mode == SetupTake.Here) group.accountIds.take(1) else group.accountIds
        scope.launch {
            val files = ids.map { SetupAdoptFile(it, group.file, group.sha256) }
            val answer = api.adopt(origin, files, if (mode == SetupTake.All) SetupWho.everyone() else SetupWho.only(ids))
            busy = false
            val here = if (account == null) (page as? SetupPage.Hand)?.group == group else at == nav && draft?.dirty != true
            if (answer !is SetupAnswer.Ok) {
                // On an account page the reason stays there.
                if (account != null) {
                    notice = SetupStatus.Refused(refusal(answer as SetupAnswer.Failed))
                } else if (here) {
                    page = SetupPage.Library
                    notice = SetupStatus.Refused(refusal(answer as SetupAnswer.Failed))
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
            load(answer.body.rule.id) { draft, rule, view ->
                when (mode) {
                    SetupTake.All -> draft.copy(status = savedStatus(rule, view))
                    SetupTake.Choose -> draft.copy(listOpen = true)
                    SetupTake.Here -> draft.copy(status = SetupStatus.Managed)
                }
            }
        }
    }

    /** A row of the list, or Use the shared one on a stale draft. */
    fun openRule(id: String, listOpen: Boolean = false) {
        notice = null
        scope.launch { load(id) { draft, _, _ -> if (listOpen) draft.copy(listOpen = true) else draft } }
    }

    private suspend fun load(id: String, finish: (SetupDraft, SetupRule, SetupView) -> SetupDraft = { draft, _, _ -> draft }) {
        val from = page
        val answer = api.rule(origin, id)
        val latest = reload()
        // He moved on while it was read.
        if (!still(from)) return
        if (answer !is SetupAnswer.Ok || latest == null) {
            if (answer is SetupAnswer.Failed) notice = SetupStatus.Refused(refusal(answer))
            from = null
            page = SetupPage.Library
            return
        }
        val rule = answer.body.rule
        page = SetupPage.Editor(rule, finish(draftOf(rule, answer.body.text, latest, ++opened), rule, latest))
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
        scope.launch { send(sent) }
    }

    private fun start(serial: Int) = amend(serial) { it.copy(saving = true, status = null, refused = null) }

    private fun savedStatus(rule: SetupRule, view: SetupView): SetupStatus.Saved {
        val total = reach(rule.who, view.accounts).size
        val failed = rule.targets.count { rule.who.includes(it.accountId) && it.state != "written" }
        return SetupStatus.Saved((total - failed).coerceAtLeast(0), total)
    }

    private suspend fun sendInstructions(sent: SetupDraft): Boolean {
        val text = sent.text.takeIf { it != sent.base.text || sent.base.sha256 == null }
        val answer = api.saveInstructions(origin, sent.base.sha256, text, sent.who)
        if (answer !is SetupAnswer.Ok) {
            refused(sent.serial, answer as SetupAnswer.Failed)
            return false
        }
        val instructions = answer.body.instructions
        val failed = answer.body.failed
        view = view?.copy(instructions = instructions)
        val total = view?.let { reach(instructions.who, it.accounts).size } ?: 0
        amend(sent.serial) { now ->
            val typed = now.text != sent.text || now.who != sent.who
            now.copy(
                saving = false, theirs = null, failed = failed,
                who = if (now.who == sent.who) instructions.who else now.who,
                status = if (typed) null else SetupStatus.Saved((total - failed.size).coerceAtLeast(0), total),
                base = SetupBase(sent.text, instructions.who, null, 0, instructions.sha256),
            )
        }
        return true
    }

    private suspend fun sendOwn(sent: SetupDraft): Boolean {
        val id = sent.id ?: return false
        val answer = api.saveOwn(origin, id, sent.base.sha256, sent.text)
        if (answer !is SetupAnswer.Ok) {
            refused(sent.serial, answer as SetupAnswer.Failed)
            return false
        }
        val own = answer.body.own
        view = view?.let { it.copy(own = it.own.filterNot { each -> each.accountId == own.accountId } + own) }
        amend(sent.serial) { now ->
            now.copy(
                saving = false, theirs = null,
                status = if (now.text != sent.text) null else SetupStatus.Saved(1, 1),
                base = sent.base.copy(text = sent.text, sha256 = own.sha256),
            )
        }
        return true
    }

    private suspend fun send(sent: SetupDraft): Boolean {
        if (sent.kind == SetupKind.Own) return sendOwn(sent)
        if (sent.kind == SetupKind.Instructions) return sendInstructions(sent)
        val answer = if (sent.id == null) {
            api.create(origin, sent.name.trim(), sent.text, sent.paths, sent.who)
        } else {
            api.save(
                origin, sent.id, sent.base.rev, text = sent.text, setPaths = sent.sendsPaths,
                paths = if (sent.sendsPaths) sent.paths else null, who = sent.who.takeUnless { sameWho(it, sent.base.who) },
            )
        }
        if (answer is SetupAnswer.Failed) {
            refused(sent.serial, answer)
            return false
        }
        val rule = (answer as SetupAnswer.Ok).body.rule
        val latest = reload() ?: view ?: return true
        // What he typed or ticked while it was being saved stays.
        amend(sent.serial, rule) { now ->
            val saved = draftOf(rule, sent.text, latest, now.serial)
            val text = if (now.text != sent.text) now.text else saved.text
            val types = if (now.types != sent.types) now.types else saved.types
            val typesOn = if (now.typesOn != sent.typesOn) now.typesOn else saved.typesOn
            val who = if (now.who != sent.who) now.who else saved.who
            val typed = now.text != sent.text || now.types != sent.types || now.typesOn != sent.typesOn || now.who != sent.who
            saved.copy(
                text = text, types = types, typesOn = typesOn, who = who,
                listOpen = if (now.listOpen != sent.listOpen) now.listOpen else now.listOpen && !everyone(rule.who, latest.accounts),
                status = if (typed) null else savedStatus(rule, latest),
            )
        }
        return true
    }

    private suspend fun refused(serial: Int, answer: SetupAnswer.Failed) {
        val why = refusal(answer)
        if (why == SetupRefusal.Stale) {
            amend(serial) { it.copy(saving = false, theirs = SetupTheirs(answer.text, answer.rev, answer.sha256)) }
            return
        }
        amend(serial) { it.copy(saving = false, refused = why) }
        if (answer.code == "unknown_account" || answer.code == "account_skipped") reload()
        // A locked line comes back ticked.
        if (answer.code == "line_inline" && draft?.kind == SetupKind.Instructions) {
            val read = api.instructions(origin)
            reload()
            if (read is SetupAnswer.Ok) amend(serial) { it.copy(who = read.body.instructions.who) }
        }
    }

    /** Stale: keep his draft and save it over the newer one. */
    fun saveMine() {
        val now = draft ?: return
        val theirs = now.theirs ?: return
        amend(now.serial) { it.copy(theirs = null, base = it.base.copy(
            rev = theirs.rev ?: it.base.rev, text = theirs.text ?: it.base.text,
            // None sent: there is no file any more.
            sha256 = if (it.kind == SetupKind.Rule) it.base.sha256 else theirs.sha256,
        )) }
        save()
    }

    /** Stale: drop his draft and read the newer one. */
    fun useTheirs() {
        val now = draft ?: return
        when (now.kind) {
            SetupKind.Instructions -> openInstructions()
            SetupKind.Own -> now.id?.let(::openOwn)
            SetupKind.Rule -> now.id?.let { openRule(it) }
        }
    }

    /** A rule not in use: give it back to all accounts. */
    fun useAgainAll() {
        edit { it.copy(who = SetupWho.everyone(), listOpen = false) }
        save()
    }

    /** An account waits: "keep", "shared" or "share-this", with the sha256 he was shown. */
    fun choose(accountId: String, choice: String, sha256: String) {
        val sent = draft?.takeUnless { it.saving } ?: return
        val id = sent.id ?: return
        start(sent.serial)
        scope.launch {
            val answer = api.choose(origin, id, sent.base.rev, accountId, choice, sha256)
            val reread = api.rule(origin, id)
            val latest = reload()
            if (reread !is SetupAnswer.Ok || latest == null) {
                refused(sent.serial, (reread as? SetupAnswer.Failed) ?: (answer as? SetupAnswer.Failed) ?: SetupAnswer.Failed(0))
                return@launch
            }
            val rule = if (answer is SetupAnswer.Ok) answer.body.rule else reread.body.rule
            val why = (answer as? SetupAnswer.Failed)?.let(::refusal)
            val used = (answer as? SetupAnswer.Ok)?.body?.saved?.takeIf { choice == "shared" }?.let { SetupStatus.UsedShared(accountId, it.name) }
            amend(sent.serial, rule) { now ->
                val read = draftOf(reread.body.rule, reread.body.text, latest, now.serial)
                val next = if (now.dirty) now.copy(saving = false, shown = emptyMap(), base = read.base) else read
                when {
                    why == SetupRefusal.Stale -> next.copy(theirs = SetupTheirs(reread.body.text, reread.body.rule.rev))
                    why != null -> next.copy(refused = why)
                    else -> next.copy(status = used)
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
        scope.launch {
            val text = when (val answer = api.file(origin, accountId, file)) {
                is SetupAnswer.Ok -> answer.body.text ?: unreadable(answer.body.reason, "")
                is SetupAnswer.Failed -> unreadable(null, answer.error)
            }
            amend(now.serial) { it.copy(shown = it.shown + (accountId to text)) }
        }
    }

    /** The confirmed Delete rule. */
    fun delete() {
        val sent = draft?.takeUnless { it.saving } ?: return
        val id = sent.id ?: return
        start(sent.serial)
        scope.launch {
            val answer = api.delete(origin, id, sent.base.rev)
            if (answer is SetupAnswer.Failed) {
                refused(sent.serial, answer)
                return@launch
            }
            if (draft?.serial == sent.serial) toLibrary() else reload()
        }
    }

    /** "Make it one shared rule". */
    fun accept(offer: SetupOffer) {
        val view = view?.takeUnless { busy } ?: return
        val all = writable(view.accounts).all { it.id in offer.accountIds }
        busy = true
        notice = null
        scope.launch {
            val files = offer.accountIds.map { SetupAdoptFile(it, offer.file, offer.sha256) }
            when (val answer = api.adopt(origin, files, if (all) SetupWho.everyone() else SetupWho.only(offer.accountIds))) {
                is SetupAnswer.Ok -> notice = SetupStatus.OfferDone(answer.body.rule.name)
                is SetupAnswer.Failed -> notice = SetupStatus.Refused(refusal(answer))
            }
            reload()
            busy = false
        }
    }

    /** "Not now", remembered on the server. */
    fun dismiss(offer: SetupOffer) {
        if (busy) return
        busy = true
        notice = null
        scope.launch {
            val answer = api.dismiss(origin, offer.file, offer.sha256)
            if (answer is SetupAnswer.Failed) notice = SetupStatus.Refused(refusal(answer))
            reload()
            busy = false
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
        page = SetupPage.Library
        if (back != null) {
            from = null
            cameBack = if (left?.kind == SetupKind.Own) "own" else left?.id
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
    fun openOther(id: String) = guard { openRule(id) }

    fun keepEditing() {
        asking = false
    }

    fun discard() {
        asking = false
        then()
    }

    fun saveAndLeave() {
        asking = false
        val sent = draft ?: return
        if (!canSave()) return
        start(sent.serial)
        scope.launch {
            // Text typed during that save is still unsaved: stay with it.
            if (send(sent) && draft?.serial == sent.serial && draft?.dirty != true) then()
        }
    }
}

/**
 * The controller in the activity's store, bound to the signed-in server and credential like the GitHub
 * connection's: rotation keeps the draft, another sign-in drops it.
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
        controller?.close()
        controller = make(identity)
    }

    override fun onCleared() {
        controller?.close()
    }
}
