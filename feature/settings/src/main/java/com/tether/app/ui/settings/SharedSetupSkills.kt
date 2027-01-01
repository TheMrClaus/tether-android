package com.tether.app.ui.settings

import android.icu.text.ListFormatter
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.tether.app.client.SetupAccount
import com.tether.app.client.SetupAnswer
import com.tether.app.client.SetupSkill
import com.tether.app.client.SetupSkillAccount
import com.tether.app.client.SetupSkillProblem
import com.tether.app.client.SetupSkills
import com.tether.app.client.SetupView
import com.tether.app.client.SetupWho
import com.tether.app.protocol.i18n.I18n
import com.tether.app.protocol.serverSentence
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.components.KeyClasses
import com.tether.app.ui.components.TetherKey
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.text.SafeText
import java.util.Locale

// Shared skills: named, not numbered; an account has no file of its own to write, only the ticks
// (the web's lib/shared-setup-ui.ts, shared-setup-views.tsx and shared-setup-account.tsx).

internal fun skillRow(name: String): String = "skill:$name"

internal object SetupSkillTags {
    const val Section = "shared-setup-account-skills"
    fun skill(name: String) = "shared-setup-skill-$name"
    fun share(name: String) = "shared-setup-share-skill-$name"
    fun keep(name: String) = "shared-setup-keep-skill-$name"
    fun use(name: String) = "shared-setup-use-skill-$name"
}

private const val SHOWN = 5

/** The list as a skill's page reads it: the accounts, each skipped as the skills reply says. */
internal fun skillShelf(view: SetupView, reply: SetupSkills): SetupView = view.copy(
    accounts = view.accounts.map { account ->
        val state = reply.accounts.firstOrNull { it.id == account.id }?.state
        // Not listed: its folder is another listed account's.
        account.copy(skipped = when (state) { null -> "linked"; "external" -> "external"; else -> null })
    },
    rules = emptyList(), hand = emptyList(), offers = emptyList(),
)

private fun listed(names: List<String>): String = ListFormatter.getInstance(I18n.locale(Locale.US)).format(names)

private fun joined(accounts: List<SetupAccount>): String = listed(accounts.map(::setupAccountName))

private fun nameOf(id: String, accounts: List<SetupAccount>): String =
    accounts.firstOrNull { it.id == id }?.let(::setupAccountName) ?: SafeText.line(id)

/** Who gets a skill, in the list's words. */
internal fun skillWhoText(who: SetupWho, accounts: List<SetupAccount>): String {
    val got = reach(who, accounts)
    return when {
        everyone(who, accounts) -> SetupText.whoAll
        got.isEmpty() -> SetupText.whoNone
        who.all -> SetupSkillText.except(joined(writable(accounts).filterNot { who.includes(it.id) }))
        else -> joined(got)
    }
}

/**
 * One account and one shared skill, and the only place every row, note and sentence asks. [wish] is the saved tick,
 * [has] is what its folder really leads to; neither follows from the other, and a problem only says why.
 */
internal data class SetupSkillFacts(
    val wish: Boolean,
    val has: Boolean,
    val state: String,
    val dangling: Boolean,
    val choice: Boolean,
    val faults: List<SetupSkillProblem>,
)

internal fun skillFacts(name: String, who: SetupWho, account: SetupSkillAccount) = SetupSkillFacts(
    wish = who.includes(account.id),
    has = name in account.has,
    state = account.state,
    dangling = name in account.dangling,
    choice = account.problems.any { it.name == name && (it.kind == "taken" || it.kind == "same-name") },
    faults = account.problems.filter { (it.kind == "blocked" || it.kind == "failed") && (it.name == null || it.name == name) },
)

/** Ok: ticked and has it. Not: neither. Extra: unticked and has it. Missed and Own: ticked and lacks it. */
internal enum class SetupSkillOutcome { Ok, Not, Extra, Missed, Own }

internal fun skillOutcome(facts: SetupSkillFacts): SetupSkillOutcome {
    if (facts.has) return if (facts.wish) SetupSkillOutcome.Ok else SetupSkillOutcome.Extra
    if (!facts.wish) return SetupSkillOutcome.Not
    val his = (facts.state == "own" || facts.state == "foreign") && !facts.dangling && facts.faults.isEmpty()
    return if (his) SetupSkillOutcome.Own else SetupSkillOutcome.Missed
}

/** Every writable account of the reply (one added since the list was read, too), the unticked and turned-off ones as well. */
private fun skillAccounts(reply: SetupSkills): List<SetupSkillAccount> = reply.accounts.filter { it.state != "external" }

/** A skill's row where the plain list of who gets it would not be true. Null: it is. */
internal fun skillEnd(name: String, who: SetupWho, reply: SetupSkills): SetupWhoEnd? {
    val all = skillAccounts(reply).map { skillFacts(name, who, it) }
    val choose = all.count { it.choice }
    if (choose > 0) return SetupWhoEnd.Choose(choose)
    val outcomes = all.map(::skillOutcome)
    val extra = outcomes.count { it == SetupSkillOutcome.Extra }
    if (extra > 0) return SetupWhoEnd.Differs(extra)
    val missed = outcomes.count { it == SetupSkillOutcome.Missed }
    if (missed > 0) return SetupWhoEnd.Problem(missed)
    val own = outcomes.count { it == SetupSkillOutcome.Own }
    return if (own > 0) SetupWhoEnd.Own(own) else null
}

internal data class SetupSkillSaved(val done: Int, val total: Int, val extra: Int, val wrong: List<String>)

/**
 * Against the saved ticks [who]: how many accounts are ticked, how many of those have it, how many unticked ones have
 * it too, and which accounts are not as ticked.
 */
internal fun skillSaved(name: String, who: SetupWho, reply: SetupSkills): SetupSkillSaved {
    val all = skillAccounts(reply).map { it.id to skillFacts(name, who, it) }
    val ticked = all.filter { it.second.wish }
    return SetupSkillSaved(
        done = ticked.count { it.second.has },
        total = ticked.size,
        extra = all.count { !it.second.wish && it.second.has },
        wrong = all.filter { it.second.wish != it.second.has }.map { it.first },
    )
}

internal enum class SetupShareWord { Done, Some, Unsaved }

/** What a share says. An account that lacks it outranks the write for "all accounts" that failed ([unsaved]). */
internal fun shareWord(name: String, reply: SetupSkills, unsaved: Boolean): SetupShareWord = when {
    skillAccounts(reply).any { !skillFacts(name, SetupWho.everyone(), it).has } -> SetupShareWord.Some
    unsaved -> SetupShareWord.Unsaved
    else -> SetupShareWord.Done
}

/** The lines under one account's tick on a skill's page. */
internal fun skillNotes(facts: SetupSkillFacts): List<String> = listOfNotNull(
    when (facts.state) {
        "own" -> SetupSkillText.ownFolder
        "foreign" -> SetupSkillText.foreign
        "none" -> SetupSkillText.accNone
        else -> null
    },
    SetupSkillText.dangling.takeIf { facts.dangling },
    SetupSkillText.accTakenName.takeIf { facts.choice },
    SetupSkillText.accBlocked.takeIf { facts.faults.any { fault -> fault.kind == "blocked" } },
    SetupSkillText.accFailed.takeIf { facts.faults.any { fault -> fault.kind == "failed" } },
)

/** The accounts this draft unticks that still hold the whole shared folder: they keep getting what is new in it. */
internal fun keptReaching(before: SetupWho, after: SetupWho, accounts: List<SetupAccount>, reply: SetupSkills): List<SetupAccount> =
    losing(before, after, accounts).filter { account -> reply.accounts.firstOrNull { it.id == account.id }?.state == "whole" }

/** The `rev` a share or a choice of [name] carries: 0 when it never had ticks. */
internal fun skillRev(reply: SetupSkills, name: String): Int = reply.skills.firstOrNull { it.name == name }?.rev ?: 0

internal data class SetupSkillOnly(val name: String, val kind: String, val taken: Boolean, val share: Boolean)

/** One name that waits for his choice. [waits]: where copies of his wait. [reaches]: what he has there leads to the shared skill. */
internal data class SetupSkillQuestion(val kind: String, val name: String, val waits: List<String>, val reaches: Boolean)

internal data class SetupSkillSetup(
    val state: String,
    val shared: List<SetupSkill>,
    val dangling: List<String>,
    val only: List<SetupSkillOnly>,
    val questions: List<SetupSkillQuestion>,
    val faults: List<SetupSkillProblem>,
    /** A copy of his waits to go back, so he is not without skills of his own. */
    val waiting: Boolean,
)

/** One account's page: what it gets, what only it has, what waits for him and what went wrong. Null: not listed. */
internal fun skillSetup(reply: SetupSkills, id: String): SetupSkillSetup? {
    val account: SetupSkillAccount = reply.accounts.firstOrNull { it.id == id } ?: return null
    val listed = reply.skills.map { it.name }.toSet()
    // Only a shared skill's name can be answered, and one answer settles every copy under it.
    val (asked, faults) = account.problems.partition { (it.kind == "taken" || it.kind == "same-name") && it.name in listed }
    val questions = asked.groupBy { it.name.orEmpty() }.map { (name, problems) ->
        val same = problems.filter { it.kind == "same-name" }
        SetupSkillQuestion(
            kind = if (same.isEmpty()) "taken" else "same-name",
            name = name,
            waits = same.mapNotNull { it.kept },
            reaches = name in account.has && account.hand.any { it.name == name && it.kind != "ours" },
        )
    }
    // What he has that reaches the shared skill is listed once, among what it gets.
    val only = account.hand.filter { it.kind != "ours" && it.name !in account.has }.map {
        SetupSkillOnly(it.name, it.kind, it.name in listed, reply.readable && it.kind == "folder" && it.name !in listed && !it.name.startsWith("."))
    }
    return SetupSkillSetup(
        state = account.state,
        shared = reply.skills.filter { it.name in account.has }.sortedBy { it.name.lowercase() },
        dangling = reply.skills.filter { it.name in account.dangling }.map { it.name },
        only = only,
        questions = questions,
        faults = faults,
        waiting = account.problems.any { it.kind == "same-name" },
    )
}

internal fun skillFaultText(problem: SetupSkillProblem): String {
    val kept = problem.kept?.let(SafeText::line)
    val name = SafeText.line(problem.name.orEmpty())
    val text = when (problem.kind) {
        "blocked" -> kept?.let(SetupSkillText::accBlockedKept) ?: SetupSkillText.accBlocked
        "taken" -> SetupSkillText.accOwnName(name)
        "same-name" -> SetupSkillText.accWaits(kept ?: name)
        else -> kept?.let(SetupSkillText::accFailedKept) ?: SetupSkillText.accFailed
    }
    return if (problem.undone == false) "$text ${SetupSkillText.accUndone}" else text
}

/** The refusals only a share or a choice meets. */
private fun skillCodeText(code: String): String? = when (code) {
    "not_a_skill" -> SetupSkillText.errNotASkill
    "inner_link" -> SetupSkillText.errInnerLink
    "shared_is_link" -> SetupSkillText.errSharedIsLink
    "skill_taken" -> SetupSkillText.errSkillTaken
    "other_disk" -> SetupSkillText.errOtherDisk
    "no_shared_folder" -> SetupSkillText.errNoSharedFolder
    "no_question" -> SetupSkillText.errNoQuestion
    else -> null
}

/** A refused save of the ticks, for the save bar. */
internal fun skillSaveRefusal(why: SetupRefusal): String = when {
    why == SetupRefusal.Bar(SetupKey.Gone) -> SetupSkillText.gone
    why is SetupRefusal.Failed -> {
        val more = why.more?.let { if (it == SetupKey.Library) SetupSkillText.errLibrary else setupKeyText(it) }
            ?: SafeText.line(serverSentence(why.said))
        listOf(SetupSkillText.saveFailed, more).filter { it.isNotEmpty() }.joinToString(" ")
    }
    else -> refusalText(why)
}

internal fun skillNoticeText(status: SetupStatus.Skill): String = when (status) {
    is SetupStatus.SkillShared -> SafeText.line(status.name).let {
        when (status.word) {
            SetupShareWord.Done -> SetupSkillText.accShareDone(it)
            SetupShareWord.Some -> SetupSkillText.accShareSome(it)
            SetupShareWord.Unsaved -> SetupSkillText.accShareUnsaved(it)
        }
    }
    SetupStatus.SkillGone -> SetupSkillText.gone
    SetupStatus.SkillsUnread -> SetupSkillText.failed
    is SetupStatus.SkillRefused -> skillCodeText(status.code) ?: when (val why = status.why) {
        SetupRefusal.Stale -> SetupSkillText.accStale
        is SetupRefusal.Failed -> {
            val more = if (why.more == SetupKey.Library) SetupSkillText.errLibrary else SafeText.line(serverSentence(status.error))
            listOf(SetupSkillText.accActFailed, more).filter { it.isNotEmpty() }.joinToString(" ")
        }
        else -> refusalText(why)
    }
}

/** The list could not be read: what happened, and Try again. */
@Composable
internal fun SkillsFailed(failure: SetupAnswer.Failed, narrow: Boolean, retry: () -> Unit) {
    val why = when {
        failure.code == "library_unreadable" -> SetupSkillText.errLibrary
        failure.code == "accounts_unreadable" -> SetupText.errAccounts
        failure.status == 403 -> SetupText.errSignIn
        else -> serverSentence(failure.error)
    }
    CardRow(narrow, SetupSkillText.failed, AnnotatedString(SafeText.line(why)), first = true, live = true) {
        TetherKey(onClick = retry, classes = KeyClasses.ButtonSecondary, icon = TetherIcons.RefreshCw, label = tr("Try again"))
    }
}

/** One shared skill's row, with who gets it where the Agents page says it. */
@Composable
private fun SkillRow(skill: SetupSkill, reply: SetupSkills, shelf: SetupView, onClick: () -> Unit) {
    val missed = skillEnd(skill.name, skill.who, reply)
    ListRow(
        title = SafeText.line(skill.name),
        sub = null,
        end = missed ?: whoEnd(skill.who, shelf.accounts),
        endText = if (missed == null) skillWhoText(skill.who, shelf.accounts) else null,
        tag = SetupSkillTags.skill(skill.name),
        onClick = onClick,
    )
}

/** The section of the list page. A server without skills: nothing is shown or said. */
@Composable
internal fun SkillList(c: SharedSetupController, narrow: Boolean) {
    val reply = c.skills
    val shelf = c.shelf(SetupKind.Skill)
    val failed = c.skillsFailure
    if (reply == null && failed == null) return
    Group(SetupSkillText.title, SetupSkillText.intro)
    when {
        reply == null || shelf == null -> failed?.let { SkillsFailed(it, narrow, c::refresh) }
        !reply.readable -> SetupLine(SetupSkillText.unreadable)
        reply.skills.isEmpty() -> SetupLine(if (reply.primaryKeeps) SetupSkillText.emptyKept else SetupSkillText.empty)
        else -> reply.skills.sortedBy { it.name.lowercase() }.forEach { skill -> SkillRow(skill, reply, shelf) { c.openSkill(skill.name) } }
    }
}

/** The skills on an account's page: what waits for him, what it gets and what only it has. */
@Composable
internal fun SkillsSection(c: SharedSetupController, id: String, entity: String, narrow: Boolean) {
    val reply = c.skills
    val shelf = c.shelf(SetupKind.Skill)
    val failed = c.skillsFailure.takeIf { reply == null }
    if (reply == null && failed == null) return
    val account = shelf?.accounts?.firstOrNull { it.id == id }
    SettingsSection(
        SetupSkillText.title,
        AnnotatedString(if (account?.skipped == null) SetupSkillText.accIntro else ""),
        narrow,
        modifier = Modifier.testTag(SetupSkillTags.Section),
    ) {
        (c.notice as? SetupStatus.Skill)?.let { SetupLine(skillNoticeText(it), Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        if (reply == null || shelf == null) {
            failed?.let { SkillsFailed(it, narrow, c::refresh) }
            return@SettingsSection
        }
        account?.skipped?.let {
            SetupLine(if (it == "linked") SetupText.skipLinked else SetupText.skipExternal)
            return@SettingsSection
        }
        val setup = skillSetup(reply, id) ?: return@SettingsSection
        val from = SetupFrom(entity, id)
        val name = account?.let(::setupAccountName) ?: id
        setup.faults.forEach { SetupWarn(skillFaultText(it)) }
        setup.dangling.forEach { SetupWarn(SetupSkillText.accDangling(SafeText.line(it))) }
        if (!reply.readable) {
            SetupLine(SetupSkillText.accUnreadable)
            return@SettingsSection
        }
        setup.questions.forEach { question ->
            val skill = question.name
            val waits = question.waits.joinToString("") { SetupSkillText.accWaits(SafeText.line(it)) + " " }
            val body = if (question.reaches) SetupSkillText.accTakenBodyReaches else SetupSkillText.accTakenBody
            Column(Modifier.padding(bottom = 12.dp)) {
                Band(SetupSkillText.accTakenTitle(name, SafeText.line(skill)), waits + body, quote = null) {
                    TetherKey(onClick = { c.chooseSkill(id, skill, "keep-mine") }, modifier = Modifier.fillMaxWidth().testTag(SetupSkillTags.keep(skill)), classes = KeyClasses.ButtonSecondary, enabled = !c.busy, label = SetupSkillText.accKeep)
                    TetherKey(onClick = { c.chooseSkill(id, skill, "use-shared") }, modifier = Modifier.fillMaxWidth().testTag(SetupSkillTags.use(skill)), classes = KeyClasses.ButtonSecondary, enabled = !c.busy, label = SetupSkillText.accUse)
                }
            }
        }
        Group(SetupText.accShared)
        val why = when (setup.state) {
            "own" -> if (setup.shared.isEmpty()) SetupSkillText.accOwn else SetupSkillText.accOwnShared
            "foreign" -> SetupSkillText.accForeign
            "none" -> SetupSkillText.accNone
            else -> null
        }
        if (why != null) SetupLine(why) else if (setup.shared.isEmpty()) SetupLine(SetupSkillText.accSharedEmpty)
        val open = c.allSkillsShown == id || setup.shared.indexOfFirst { skillRow(it.name) == c.cameBack } >= SHOWN
        (if (open) setup.shared else setup.shared.take(SHOWN)).forEach { skill ->
            Returned(c, skillRow(skill.name)) { SkillRow(skill, reply, shelf) { c.fromAccount(from) { c.openSkill(skill.name) } } }
        }
        if (!open && setup.shared.size > SHOWN) SetupBandKey(tr("Show all {n}", "n" to setup.shared.size)) { c.showAll(id, SetupKind.Skill) }
        if (setup.only.isNotEmpty() || !setup.waiting) Group(SetupText.accOnly)
        if (setup.only.isEmpty() && !setup.waiting) SetupLine(SetupSkillText.accOnlyEmpty)
        setup.only.forEach { entry ->
            ListRow(
                title = SafeText.line(entry.name),
                sub = null,
                extra = when {
                    entry.kind == "file" -> SetupSkillText.accFile
                    entry.kind == "foreign-link" -> SetupSkillText.accLink
                    entry.taken -> SetupSkillText.accTakenName
                    else -> SetupSkillText.accFolder
                },
            )
            if (entry.share) {
                TetherKey(
                    onClick = { c.shareSkill(id, entry.name) },
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp).testTag(SetupSkillTags.share(entry.name)),
                    classes = KeyClasses.ButtonSecondary,
                    icon = TetherIcons.Share2,
                    enabled = !c.busy,
                    label = SetupSkillText.accShare,
                )
            }
        }
    }
}

/** One shared skill: who gets it, nothing else. */
@Composable
internal fun SetupSkillPage(c: SharedSetupController, draft: SetupDraft, shelf: SetupView, narrow: Boolean) {
    val reply = c.skills ?: return
    // Without the shared folder there is nothing to tick.
    if (!reply.readable) {
        Column(Modifier.fillMaxWidth().testTag(SetupRuleTags.Page)) { SetupWarn(SetupSkillText.unreadable) }
        return
    }
    val name = draft.id.orEmpty()
    // The page has no text field: it takes the focus itself, so that Ctrl+S saves as on the web.
    val focus = remember { FocusRequester() }
    LaunchedEffect(draft.serial) { focus.requestFocus() }
    // Not as ticked both in the saved choice and in the one on the page: a tick he has just changed is not judged yet.
    val shown = skillSaved(name, draft.who, reply).wrong
    val wrong = skillSaved(name, draft.base.who, reply).wrong.filter { it in shown }
    Column(
        Modifier
            .fillMaxWidth()
            .testTag(SetupRuleTags.Page)
            .onPreviewKeyEvent {
                val save = it.type == KeyEventType.KeyDown && it.key == Key.S && (it.isCtrlPressed || it.isMetaPressed)
                if (save) c.save()
                save
            }
            .focusRequester(focus)
            .focusable(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SetupStaleBand(c, draft)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SetupLabel(SetupText.ruleName)
            SetupLine(SafeText.line(draft.name))
        }
        SetupLine(SetupSkillText.note)
        reply.primary?.takeIf { !draft.who.includes(it) }?.let { SetupLine(SetupSkillText.mainStays(nameOf(it, shelf.accounts))) }
        if (wrong.isNotEmpty()) {
            SetupLine(SetupSkillText.diff(listed(wrong.map { nameOf(it, shelf.accounts) })), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        Column {
            SettingsToggleRow(
                SetupText.ruleAll, SetupText.ruleAllSub, null,
                checked = !draft.listOpen && everyone(draft.who, shelf.accounts),
                onToggle = { c.edit { it.copy(listOpen = !it.listOpen, who = if (it.listOpen) SetupWho.everyone() else it.who) } },
                narrow = narrow,
            )
            if (draft.listOpen && shelf.accounts.size > 1) {
                SetupLabel(SetupText.ruleWho, Modifier.padding(vertical = 8.dp))
                shelf.accounts.forEach { account ->
                    val tick = tickRow(draft.who, account, null)
                    val called = setupAccountName(account)
                    // The saved ticks against the folders; the draft only edits.
                    val found = reply.accounts.firstOrNull { it.id == account.id }
                    val notes = tick.notes.mapNotNull {
                        when (it) {
                            is SetupTickNote.Skipped -> if (it.why == "linked") SetupText.skipLinked else SetupText.skipExternal
                            SetupTickNote.Hidden -> SetupSkillText.hidden(called)
                            else -> null
                        }
                    } + found?.let { skillNotes(skillFacts(name, draft.base.who, it)) }.orEmpty()
                    TickRow(called, tick.checked, !tick.locked, SetupRuleTags.tick(account.id), notes) { on -> c.edit { it.copy(who = tick(it.who, account.id, on)) } }
                }
                TickRow(SetupText.ruleLater, draft.who.all, true, SetupRuleTags.tick("later"), emptyList()) { on ->
                    c.edit { it.copy(who = tickLater(it.who, on, shelf.accounts)) }
                }
            }
            val kept = keptReaching(draft.base.who, draft.who, shelf.accounts, reply)
            if (kept.isNotEmpty()) SetupLine(SetupSkillText.keeps(joined(kept)), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            if (!draft.who.all && reach(draft.who, shelf.accounts).isEmpty()) SetupLine(SetupSkillText.nobody)
        }
    }
}
