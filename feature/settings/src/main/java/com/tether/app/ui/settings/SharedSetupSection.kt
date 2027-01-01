package com.tether.app.ui.settings

import android.icu.text.ListFormatter
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.tether.app.client.SetupAccount
import com.tether.app.client.SetupAnswer
import com.tether.app.client.SetupView
import com.tether.app.protocol.accountLabelText
import com.tether.app.protocol.i18n.I18n
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.serverSentence
import com.tether.app.ui.components.KeyClasses
import com.tether.app.ui.components.TetherKey
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.text.SafeText
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import java.util.Locale

/** Settings > Accounts > Shared setup. A null [controller]: not signed in to a server. */
class SharedSetupBinding internal constructor(internal val controller: SharedSetupController?) {
    companion object {
        val None = SharedSetupBinding(null)
    }
}

internal object SharedSetupTags {
    const val Page = "shared-setup"
    const val Add = "shared-setup-add"
    const val Instructions = "shared-setup-instructions"
    const val Sync = "shared-setup-sync"
    const val AddAgent = "shared-setup-add-agent"
    fun rule(id: String) = "shared-setup-rule-$id"
    fun hand(file: String) = "shared-setup-hand-$file"
    fun agent(id: String) = "shared-setup-agent-$id"
    fun agentHand(file: String) = "shared-setup-agent-hand-$file"
}

@Composable
internal fun SharedSetupSection(controller: SharedSetupController?, narrow: Boolean, onSync: () -> Unit) {
    SettingsSection("", null, narrow, modifier = Modifier.testTag(SharedSetupTags.Page), last = true) {
        val view = controller?.view
        val failure = controller?.failure
        // The list a page is drawn from: an agent's pages have the agents' own.
        val shelf = controller?.let { c ->
            when (val page = c.page) {
                is SetupPage.Editor -> c.shelf(page.draft.kind)
                is SetupPage.Hand -> c.shelf(page.kind)
                SetupPage.Library -> null
            }
        }
        when {
            controller != null && shelf != null && controller.page is SetupPage.Editor -> {
                val page = controller.page as SetupPage.Editor
                when (page.draft.kind) {
                    SetupKind.Own -> SetupOwnPage(controller, page.draft, shelf)
                    SetupKind.Skill -> SetupSkillPage(controller, page.draft, shelf, narrow)
                    else -> SetupRulePage(controller, page, shelf, narrow)
                }
                if (controller.asking) SetupLeaveDialog(controller)
            }
            controller != null && shelf != null && controller.page is SetupPage.Hand -> SetupHandPage(controller, controller.page as SetupPage.Hand, shelf, narrow)
            controller != null && view != null -> SetupList(controller, view, narrow, onSync)
            failure != null && failure.status == 404 -> Caption(SetupText.libTooOld)
            failure != null -> LoadFailed(failure, narrow, controller::refresh)
            else -> Caption(SetupText.libLoading, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
    }
}

@Composable
private fun LoadFailed(failure: SetupAnswer.Failed, narrow: Boolean, retry: () -> Unit, agent: Boolean = false) {
    val why = when {
        failure.code == "library_unreadable" -> if (agent) SetupAgentText.errLibrary else SetupText.errLibrary
        failure.code == "accounts_unreadable" -> SetupText.errAccounts
        failure.status == 403 -> SetupText.errSignIn
        else -> serverSentence(failure.error)
    }
    CardRow(narrow, if (agent) SetupAgentText.libFailed else SetupText.libFailed, AnnotatedString(SafeText.line(why)), first = true, live = true) {
        TetherKey(onClick = retry, classes = KeyClasses.ButtonSecondary, icon = TetherIcons.RefreshCw, label = tr("Try again"))
    }
}

@Composable
private fun SetupList(c: SharedSetupController, view: SetupView, narrow: Boolean, onSync: () -> Unit) {
    val library = library(view)
    val accounts = view.accounts.associateBy { it.id }
    Caption(SetupText.libIntro, Modifier.padding(bottom = 16.dp))
    AddKey(SetupText.libAdd, SharedSetupTags.Add, narrow) { c.openNew() }
    c.notice?.let { notice ->
        Caption(noticeText(notice, accounts), Modifier.padding(top = 12.dp).semantics { liveRegion = LiveRegionMode.Polite })
    }
    if (library.single) Caption(SetupText.libOneAccount, Modifier.padding(top = 16.dp))
    val instructions = view.instructions
    ItemRows(c, library, SetupKind.Rule) {
        ListRow(
            title = SetupText.libInstructions,
            sub = if (instructions.exists && instructions.lines > 0) SetupText.libInstructionsSub(instructions.lines) else SetupText.libInstructionsEmpty,
            end = library.instructionsEnd,
            tag = SharedSetupTags.Instructions,
            onClick = c::openInstructions,
        )
    }
    // A server without shared agents: nothing of the kind is shown or said.
    val agents = c.agentView
    val failed = c.agentFailure
    if (agents != null || failed != null) {
        Group(SetupAgentText.libTitle, SetupAgentText.libIntro)
        if (agents != null) {
            AddKey(SetupAgentText.libAdd, SharedSetupTags.AddAgent, narrow) { c.openNew(kind = SetupKind.Agent) }
            ItemRows(c, library(agents), SetupKind.Agent)
        } else if (failed != null) {
            LoadFailed(failed, narrow, c::refresh, agent = true)
        }
    }
    SkillList(c, narrow)
    Box(Modifier.padding(top = 24.dp)) {
        ListRow(if (c.skills != null) SetupSkillText.libSyncRest else SetupText.libSync, SetupText.libSyncSub, tag = SharedSetupTags.Sync, onClick = onSync)
    }
}

@Composable
private fun AddKey(label: String, tag: String, narrow: Boolean, onClick: () -> Unit) {
    TetherKey(
        onClick = onClick,
        modifier = (if (narrow) Modifier.fillMaxWidth() else Modifier).testTag(tag),
        classes = KeyClasses.ButtonPrimary,
        icon = TetherIcons.Plus,
        label = label,
    )
}

/** One kind's offers and rows: the rules', or the agents'. [first] is the shared instructions. */
@Composable
private fun ItemRows(c: SharedSetupController, library: SetupLibrary, kind: SetupKind, first: @Composable () -> Unit = {}) {
    val agent = kind == SetupKind.Agent
    library.offers.forEach { OfferBand(it, c, kind) }
    if (!library.single) Group(SetupText.libShared)
    first()
    library.shared.forEach { RuleRow(it, c, kind) }
    if (library.empty) {
        ListRow(
            if (agent) SetupAgentText.libEmpty else SetupText.libEmpty,
            when {
                library.single -> null
                agent -> SetupAgentText.libEmptySub(library.total)
                else -> SetupText.libEmptySub(library.total)
            },
        )
    }
    if (library.notShared.isNotEmpty() || library.hand.isNotEmpty()) {
        Group(SetupText.libNotShared, if (agent) SetupAgentText.libNotSharedSub else SetupText.libNotSharedSub)
        library.notShared.forEach { RuleRow(it, c, kind) }
        library.hand.forEach { row ->
            val reason = row.group.reason
            ListRow(
                title = SafeText.line(row.group.file.removeSuffix(".md")),
                sub = if (reason != null) readReason(reason) else SafeText.line(row.group.firstLine),
                chip = if (agent) SetupAgentText.chipHand else SetupText.chipHand,
                end = row.end,
                tag = if (agent) SharedSetupTags.agentHand(row.group.file) else SharedSetupTags.hand(row.group.file),
                onClick = if (reason != null) null else ({ c.openHand(row.group, kind) }),
            )
        }
    }
    if (library.unused.isNotEmpty()) {
        Group(SetupText.libNotInUse, if (agent) SetupAgentText.libNotInUseSub else SetupText.libNotInUseSub)
        library.unused.forEach { RuleRow(it, c, kind) }
    }
}

@Composable
private fun RuleRow(row: SetupRuleRow, c: SharedSetupController, kind: SetupKind) {
    ListRow(
        title = SafeText.line(row.rule.name),
        sub = SafeText.line(about(row.rule)),
        extra = row.rule.paths?.let { SetupText.rowFiles(shownTypes(it)) } ?: row.rule.reason?.let(::readReason),
        end = row.end,
        tag = if (kind == SetupKind.Agent) SharedSetupTags.agent(row.rule.id) else SharedSetupTags.rule(row.rule.id),
        onClick = { c.openRule(row.rule.id, kind = kind) },
    )
}

internal fun shownTypes(paths: List<String>): String = ListFormatter.getInstance(I18n.locale(Locale.US))
    .format(paths.map { path -> PLAIN_TYPE.find(path)?.let { ".${it.groupValues[1]}" } ?: SafeText.line(path) })

internal fun setupAccountName(account: SetupAccount): String = SafeText.line(accountLabelText(account.label).ifEmpty { account.id })

internal fun whoText(end: SetupWhoEnd): String = when (end) {
    SetupWhoEnd.All -> SetupText.whoAll
    SetupWhoEnd.Nobody -> SetupText.whoNone
    is SetupWhoEnd.Only -> SetupText.whoOnly(setupAccountName(end.account))
    is SetupWhoEnd.Some -> if (end.andNew) SetupText.whoSomeNew(end.count, end.total) else SetupText.whoSome(end.count, end.total)
    is SetupWhoEnd.Choose -> SetupText.whoChoose(end.count)
    is SetupWhoEnd.Problem -> SetupText.whoProblem(end.count)
    is SetupWhoEnd.Own -> SetupText.whoOwn(end.count)
    is SetupWhoEnd.Differs -> SetupText.whoDiffers(end.count)
}

internal fun readReason(reason: String): String = when (reason) {
    "subfolder" -> SetupText.readSubfolder
    "link" -> SetupText.readLink
    "odd_name" -> SetupText.readOddName
    "too_large" -> SetupText.readTooLarge
    "not_utf8" -> SetupText.readNotText
    "unreadable" -> SetupText.readUnreadable
    "other_account" -> SetupText.readOtherLink
    "bad_header" -> SetupAgentText.readBadHeader
    "no_name" -> SetupAgentText.readNoName
    "bad_name" -> SetupAgentText.readBadName
    "no_description" -> SetupAgentText.readNoDescription
    "same_name" -> SetupAgentText.readSameName
    else -> SetupText.readOther
}

/** [agent]: the page is about an agent, for the sentences that would name a rule. */
internal fun setupKeyText(key: SetupKey, agent: Boolean = false): String = when (key) {
    SetupKey.NameInvalid -> SetupText.ruleNameInvalid
    SetupKey.NameTaken -> if (agent) SetupAgentText.ruleNameTaken else SetupText.ruleNameTaken
    SetupKey.TypesInvalid -> SetupText.ruleTypesInvalid
    SetupKey.TooLong -> SetupText.ruleTooLong
    SetupKey.NotText -> SetupText.readNotText
    SetupKey.BadRequest -> SetupText.errBadRequest
    SetupKey.AccountGone -> SetupText.errAccountGone
    SetupKey.AccountSkipped -> SetupText.errAccountSkipped
    SetupKey.SignIn -> SetupText.errSignIn
    SetupKey.Gone -> if (agent) SetupAgentText.errGone else SetupText.errGone
    SetupKey.FileChanged -> SetupText.errFileChanged
    SetupKey.LineInline -> SetupText.insInline
    SetupKey.SaveFailed -> SetupText.saveFailed
    SetupKey.Write -> SetupText.errWrite
    SetupKey.Library -> if (agent) SetupAgentText.errLibrary else SetupText.errLibrary
    SetupKey.Accounts -> SetupText.errAccounts
    SetupKey.HeaderInvalid -> SetupAgentText.readBadHeader
    SetupKey.AgentNameMissing -> SetupAgentText.readNoName
    SetupKey.AgentNameInvalid -> SetupAgentText.readBadName
    SetupKey.DescriptionMissing -> SetupAgentText.readNoDescription
    SetupKey.NameInAccount -> SetupAgentText.errNameInAccount("")
}

internal fun refusalText(why: SetupRefusal, agent: Boolean = false): String = when (why) {
    SetupRefusal.Stale -> SetupText.staleTitle
    is SetupRefusal.Name -> setupKeyText(why.key, agent)
    SetupRefusal.Types -> SetupText.ruleTypesInvalid
    is SetupRefusal.Text -> setupKeyText(why.key)
    is SetupRefusal.Bar -> if (why.key == SetupKey.NameInAccount) SetupAgentText.errNameInAccount(SafeText.line(why.file)) else setupKeyText(why.key, agent)
    is SetupRefusal.Failed -> listOf(SetupText.saveFailed, why.more?.let { setupKeyText(it, agent) } ?: SafeText.line(serverSentence(why.said)))
        .filter { it.isNotEmpty() }.joinToString(" ")
}

/** The bar counts the ticked accounts; an unticked one that still has the skill is said after, in the row's words. */
internal fun savedText(status: SetupStatus.Saved): String {
    val counted = if (status.done < status.total) SetupText.savePart(status.done, status.total) else SetupText.saveDone(status.done)
    return if (status.extra > 0) "$counted. ${SetupText.whoDiffers(status.extra)}." else counted
}

internal fun noticeText(status: SetupStatus, accounts: Map<String, SetupAccount>): String = when (status) {
    is SetupStatus.OfferDone -> SafeText.line(status.name).let { if (status.agent) SetupAgentText.offerDone(it) else SetupText.offerDone(it) }
    SetupStatus.Managed -> SetupText.accManaged
    is SetupStatus.Refused -> refusalText(status.why, status.agent)
    is SetupStatus.Saved -> savedText(status)
    is SetupStatus.Skill -> skillNoticeText(status)
    is SetupStatus.UsedShared -> SetupText.ownUseDone(accounts[status.accountId]?.let(::setupAccountName) ?: status.accountId, SafeText.line(status.name))
}

@Composable
private fun Caption(text: String, modifier: Modifier = Modifier) {
    Text(text, color = LocalTetherTokens.current.muted, style = settingsText(LocalTetherTypography.current.ui, 13f, 400, lineHeight = 1.65f), modifier = modifier)
}

@Composable
internal fun Group(title: String, sub: String? = null) {
    Column(Modifier.padding(top = 24.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            title,
            color = LocalTetherTokens.current.ink,
            style = settingsText(LocalTetherTypography.current.ui, 14f, 700),
            modifier = Modifier.semantics { heading() },
        )
        sub?.let { Caption(it) }
    }
}

/** A list row: name (and chip), first line, file types, who has it. The whole row opens its page. */
@Composable
internal fun ListRow(
    title: String,
    sub: String?,
    extra: String? = null,
    chip: String? = null,
    end: SetupWhoEnd? = null,
    endText: String? = null,
    warn: String? = null,
    tag: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    RowRule()
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier.semantics(mergeDescendants = true) {})
            .heightIn(min = 64.dp)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, color = t.ink, style = settingsText(type.ui, 14f, 650), modifier = Modifier.weight(1f, fill = false))
                chip?.let {
                    Text(
                        it,
                        color = t.muted,
                        style = settingsText(type.ui, 12f, 650),
                        modifier = Modifier.border(1.dp, t.lineStrong, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 2.dp),
                    )
                }
            }
            sub?.takeIf { it.isNotEmpty() }?.let {
                Text(it, color = t.muted, style = settingsText(type.ui, 12f, 400, lineHeight = 1.6f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            extra?.let { Text(it, color = t.muted, style = settingsText(type.ui, 12f, 400, lineHeight = 1.6f)) }
            warn?.let { SetupWarn(it) }
            end?.let { Who(it, endText) }
        }
        if (onClick != null) Icon(TetherIcons.ChevronRight, contentDescription = null, tint = t.muted, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun Who(end: SetupWhoEnd, said: String? = null) {
    val t = LocalTetherTokens.current
    val icon: ImageVector = when {
        end.asks -> TetherIcons.TriangleAlert
        end is SetupWhoEnd.Only -> TetherIcons.User
        else -> TetherIcons.Users
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = if (end.asks) t.attentionInk else t.muted, modifier = Modifier.size(15.dp))
        Text(said ?: whoText(end), color = if (end.asks) t.attentionInk else t.ink, style = settingsText(LocalTetherTypography.current.ui, 13f, 600))
    }
}

/** Identical hand-made copies: one question, at most three at a time (spec 3.2). */
@Composable
private fun OfferBand(card: SetupOfferCard, c: SharedSetupController, kind: SetupKind) {
    val agent = kind == SetupKind.Agent
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val shape = RoundedCornerShape(10.dp)
    val count = card.offer.accountIds.size
    val title = if (agent) SetupAgentText.offerTitle(count) else SetupText.offerTitle(count)
    Column(
        Modifier.fillMaxWidth().padding(top = 16.dp).background(t.violetWash, shape).border(1.dp, t.lineStrong, shape).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(TetherIcons.Copy, contentDescription = null, tint = t.violetStrong, modifier = Modifier.size(18.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, color = t.ink, style = settingsText(type.ui, 14f, 700), modifier = Modifier.semantics { heading() })
                Text(offerBody(card, agent), color = t.ink, style = settingsText(type.ui, 13f, 400, lineHeight = 1.6f))
            }
        }
        TetherKey(onClick = { c.accept(card.offer, kind) }, modifier = Modifier.fillMaxWidth(), classes = KeyClasses.ButtonPrimary, enabled = !c.busy, label = if (agent) SetupAgentText.offerAccept else SetupText.offerAccept)
        TetherKey(onClick = { c.dismiss(card.offer, kind) }, modifier = Modifier.fillMaxWidth(), classes = KeyClasses.ButtonSecondary, enabled = !c.busy, label = SetupText.offerLater)
    }
}

/** The sentence with the rule's name in bold, wherever the language puts it. */
private fun offerBody(card: SetupOfferCard, agent: Boolean): AnnotatedString = buildAnnotatedString {
    val mark = "\u0000"
    val parts = (if (agent) SetupAgentText.offerBody(mark) else SetupText.offerBody(mark)).split(mark, limit = 2)
    append(parts[0])
    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(SafeText.line(card.offer.file.removeSuffix(".md"))) }
    append(parts.getOrElse(1) { "" })
    if (card.all) append(" ${if (agent) SetupAgentText.offerNew else SetupText.offerNew}")
}
