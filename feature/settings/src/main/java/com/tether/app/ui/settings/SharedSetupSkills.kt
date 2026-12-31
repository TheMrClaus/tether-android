package com.tether.app.ui.settings

import android.icu.text.ListFormatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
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

private fun joined(accounts: List<SetupAccount>): String =
    ListFormatter.getInstance(I18n.locale(Locale.US)).format(accounts.map(::setupAccountName))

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

internal enum class SetupSkillHold { Has, Not, Choose, Missed, Own }

/**
 * Does this account really have the skill? Every row, note and sentence about it asks here. Not: unticked. Choose:
 * the name is also his. Own: his own folder or link, which does not lead to it. Missed: it did not arrive.
 */
internal fun skillHold(name: String, who: SetupWho, id: String, reply: SetupSkills): SetupSkillHold {
    if (!who.includes(id)) return SetupSkillHold.Not
    val view = reply.accounts.firstOrNull { it.id == id }
    if (view?.problems.orEmpty().any { it.name == name && (it.kind == "taken" || it.kind == "same-name") }) return SetupSkillHold.Choose
    if (view != null && name in view.has) return SetupSkillHold.Has
    return if (view?.state == "own" || view?.state == "foreign") SetupSkillHold.Own else SetupSkillHold.Missed
}

/** A ticked skill that not every account has, in the Agents page's words. Null: every ticked account has it. */
internal fun skillEnd(name: String, who: SetupWho, accounts: List<SetupAccount>, reply: SetupSkills): SetupWhoEnd? {
    val holds = reach(who, accounts).map { skillHold(name, who, it.id, reply) }
    val choose = holds.count { it == SetupSkillHold.Choose }
    if (choose > 0) return SetupWhoEnd.Choose(choose)
    val missed = holds.count { it == SetupSkillHold.Missed }
    if (missed > 0) return SetupWhoEnd.Problem(missed)
    val own = holds.count { it == SetupSkillHold.Own }
    return if (own > 0) SetupWhoEnd.Own(own) else null
}

/** The accounts this draft unticks that still hold the whole shared folder: they keep getting what is new in it. */
internal fun keptReaching(before: SetupWho, after: SetupWho, accounts: List<SetupAccount>, reply: SetupSkills): List<SetupAccount> =
    losing(before, after, accounts).filter { account -> reply.accounts.firstOrNull { it.id == account.id }?.state == "whole" }

/** How a save of one skill went: of the ticked accounts, those that have it. */
internal fun skillCount(name: String, who: SetupWho, accounts: List<SetupAccount>, reply: SetupSkills): SetupStatus.Saved {
    val got = reach(who, accounts)
    return SetupStatus.Saved(got.count { skillHold(name, who, it.id, reply) == SetupSkillHold.Has }, got.size)
}

/** Who page, under one account's tick: his folder first; else what the saved ticks have not brought there. */
internal fun skillTickNote(name: String, saved: SetupWho, id: String, reply: SetupSkills): String? =
    when (reply.accounts.firstOrNull { it.id == id }?.state) {
        "own" -> SetupSkillText.ownFolder
        "foreign" -> SetupSkillText.foreign
        "none" -> SetupSkillText.accNone
        else -> when (skillHold(name, saved, id, reply)) {
            SetupSkillHold.Choose -> SetupSkillText.accTakenName
            SetupSkillHold.Missed -> SetupSkillText.accFailed
            else -> null
        }
    }

/** The `rev` a share or a choice of [name] carries: 0 when it never had ticks. */
internal fun skillRev(reply: SetupSkills, name: String): Int = reply.skills.firstOrNull { it.name == name }?.rev ?: 0

internal data class SetupSkillOnly(val name: String, val kind: String, val taken: Boolean, val share: Boolean)

internal data class SetupSkillSetup(
    val state: String,
    val shared: List<SetupSkill>,
    val only: List<SetupSkillOnly>,
    val questions: List<SetupSkillProblem>,
    val faults: List<SetupSkillProblem>,
)

/** One account's page: what it gets, what only it has, what waits for him and what went wrong. Null: not listed. */
internal fun skillSetup(reply: SetupSkills, id: String): SetupSkillSetup? {
    val account: SetupSkillAccount = reply.accounts.firstOrNull { it.id == id } ?: return null
    val listed = reply.skills.map { it.name }.toSet()
    // Only a shared skill's name can be answered.
    val (questions, faults) = account.problems.partition { (it.kind == "taken" || it.kind == "same-name") && it.name in listed }
    val asked = questions.map { it.name }.toSet()
    val only = account.hand.filter { it.kind != "ours" }.map {
        SetupSkillOnly(it.name, it.kind, it.name in listed, reply.readable && it.kind == "folder" && it.name !in listed && !it.name.startsWith("."))
    }
    val shared = reply.skills.filter { it.name !in asked && skillHold(it.name, it.who, id, reply) == SetupSkillHold.Has }
        .sortedBy { it.name.lowercase() }
    return SetupSkillSetup(account.state, shared, only, questions, faults)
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
    is SetupStatus.SkillShared -> SafeText.line(status.name).let { if (status.missed) SetupSkillText.accShareSome(it) else SetupSkillText.accShareDone(it) }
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
    val missed = skillEnd(skill.name, skill.who, shelf.accounts, reply)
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
        reply.skills.isEmpty() -> SetupLine(SetupSkillText.empty)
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
        if (!reply.readable) {
            SetupLine(SetupSkillText.accUnreadable)
            return@SettingsSection
        }
        setup.questions.forEach { problem ->
            val skill = problem.name.orEmpty()
            val waits = problem.kept?.takeIf { problem.kind == "same-name" }?.let { SetupSkillText.accWaits(SafeText.line(it)) + " " }.orEmpty()
            Column(Modifier.padding(bottom = 12.dp)) {
                Band(SetupSkillText.accTakenTitle(name, SafeText.line(skill)), waits + SetupSkillText.accTakenBody, quote = null) {
                    TetherKey(onClick = { c.chooseSkill(id, skill, "keep-mine") }, modifier = Modifier.fillMaxWidth().testTag(SetupSkillTags.keep(skill)), classes = KeyClasses.ButtonSecondary, enabled = !c.busy, label = SetupSkillText.accKeep)
                    TetherKey(onClick = { c.chooseSkill(id, skill, "use-shared") }, modifier = Modifier.fillMaxWidth().testTag(SetupSkillTags.use(skill)), classes = KeyClasses.ButtonSecondary, enabled = !c.busy, label = SetupSkillText.accUse)
                }
            }
        }
        Group(SetupText.accShared)
        val why = when (setup.state) {
            "own" -> SetupSkillText.accOwn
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
        Group(SetupText.accOnly)
        if (setup.only.isEmpty()) SetupLine(SetupSkillText.accOnlyEmpty)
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
    Column(Modifier.fillMaxWidth().testTag(SetupRuleTags.Page), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SetupStaleBand(c, draft)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SetupLabel(SetupText.ruleName)
            SetupLine(SafeText.line(draft.name))
        }
        SetupLine(SetupSkillText.note)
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
                    val name = setupAccountName(account)
                    val notes = tick.notes.mapNotNull {
                        when (it) {
                            is SetupTickNote.Skipped -> if (it.why == "linked") SetupText.skipLinked else SetupText.skipExternal
                            SetupTickNote.Hidden -> SetupSkillText.hidden(name)
                            else -> null
                        }
                    } + listOfNotNull(skillTickNote(draft.id.orEmpty(), draft.base.who, account.id, reply))
                    TickRow(name, tick.checked, !tick.locked, SetupRuleTags.tick(account.id), notes) { on -> c.edit { it.copy(who = tick(it.who, account.id, on)) } }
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
