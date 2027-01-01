package com.tether.app.ui.settings

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.unit.dp
import com.tether.app.client.SetupView
import com.tether.app.client.SetupWho
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.components.KeyClasses
import com.tether.app.ui.components.TetherKey
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.text.SafeText
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography

// Shared setup on one Claude account's page (spec section 6): what it gets, what only it has.

internal object SetupAccountTags {
    const val Section = "shared-setup-account"
    const val Own = "shared-setup-own"
    const val Add = "shared-setup-add-here"
    const val ShowAll = "shared-setup-show-all"
    const val Agents = "shared-setup-account-agents"
    const val AddAgent = "shared-setup-add-agent-here"
    fun share(key: String) = "shared-setup-share-$key"
    fun edit(id: String) = "shared-setup-edit-$id"
    fun here(file: String) = "shared-setup-here-$file"
}

private const val SHOWN = 5

/**
 * The section of the account [accountId]; [hostDefault] stands for the server's default account. Nothing on
 * an older server. [entity] is the page Back returns to.
 */
@Composable
internal fun SharedSetupAccountSection(c: SharedSetupController?, accountId: String, hostDefault: Boolean, entity: String, narrow: Boolean) {
    if (c == null || c.hidden) return
    // An account skipped as a whole is one line with the reason, nothing else (the web's AccountView).
    val view = c.view
    val id = if (hostDefault) view?.accounts?.firstOrNull { it.isDefault }?.id ?: accountId else accountId
    val skipped = view?.accounts?.firstOrNull { it.id == id }?.skipped
    if (skipped != null) {
        val agents = c.agentView?.accounts?.firstOrNull { it.id == id }
        val agentsSkipped = if (agents != null) agents.skipped == skipped else c.agentFailure == null
        if (skipped == "external" || (agentsSkipped && c.skills == null && c.skillsFailure == null)) {
            SetupLine(if (skipped == "linked") SetupText.skipLinked else SetupText.skipExternal, Modifier.testTag(SetupAccountTags.Section))
            return
        }
    }
    RulesSection(c, accountId, hostDefault, entity, narrow)
    AgentsSection(c, accountId, hostDefault, entity, narrow)
    SkillsSection(c, id, entity, narrow)
}

@Composable
private fun RulesSection(c: SharedSetupController, accountId: String, hostDefault: Boolean, entity: String, narrow: Boolean) {
    val view = c.view
    val id = if (hostDefault) view?.accounts?.firstOrNull { it.isDefault }?.id ?: accountId else accountId
    val setup = view?.let { accountSetup(it, id) }
    val failure = c.failure
    if (view != null && setup == null) return
    SettingsSection(
        SetupText.accTitle,
        androidx.compose.ui.text.AnnotatedString(if (setup?.account?.skipped == null) SetupText.accIntro else ""),
        narrow,
        modifier = Modifier.testTag(SetupAccountTags.Section),
    ) {
        if (setup == null) {
            SetupLine(if (failure != null) SetupText.libFailed else SetupText.libLoading)
            if (failure != null) TetherKey(onClick = c::refresh, classes = KeyClasses.ButtonSecondary, icon = TetherIcons.RefreshCw, label = tr("Try again"))
            return@SettingsSection
        }
        val account = setup.account
        account.skipped?.let {
            SetupLine(if (it == "linked") SetupText.skipLinked else SetupText.skipExternal)
            return@SettingsSection
        }
        val from = SetupFrom(entity, id)
        val name = setupAccountName(account)
        Notice(c, view, agent = false)

        val instructions = view.instructions
        val rows = setup.shared.size + if (setup.instructions) 1 else 0
        if (rows > 0) {
            Group(SetupText.accShared)
            val ask = setup.shared.filter { it.state?.asks == true }
            val rest = setup.shared - ask.toSet()
            // Those that wait for him come first, then the instructions, then the others.
            val all: List<SetupAccountRule?> = ask + listOfNotNull(if (setup.instructions) listOf<SetupAccountRule?>(null) else null).flatten() + rest
            val open = c.allShown == id || all.indexOfFirst { it != null && it.rule.id == c.cameBack } >= SHOWN
            (if (open) all else all.take(SHOWN)).forEach { row ->
                if (row == null) {
                    ListRow(
                        title = SetupText.libInstructions,
                        sub = if (instructions.exists && instructions.lines > 0) SetupText.libInstructionsSub(instructions.lines) else SetupText.libInstructionsEmpty,
                        extra = SetupText.readUnreadable.takeIf { setup.unreadable },
                        tag = SharedSetupTags.Instructions,
                        onClick = { c.fromAccount(from) { c.openInstructions() } },
                    )
                } else {
                    Returned(c, row.rule.id) {
                        AccountRuleRow(row, SetupKind.Rule, name, onClick = { c.fromAccount(from) { c.openRule(row.rule.id) } })
                    }
                }
            }
            if (!open && all.size > SHOWN) {
                SetupBandKey(tr("Show all {n}", "n" to all.size)) { c.showAll(id) }
            }
        }

        Group(SetupText.accOnly)
        if (account.isDefault) {
            SetupLine(SetupText.accOwnDefault)
        } else {
            val lines = setup.own?.lines ?: 0
            Returned(c, "own") {
                ListRow(
                    title = SetupText.accOwnIns,
                    sub = if (lines > 0) SetupText.libInstructionsSub(lines) else SetupText.accOwnInsEmpty,
                    tag = SetupAccountTags.Own,
                    onClick = { c.fromAccount(from) { c.openOwn(id) } },
                )
            }
        }
        OnlyRows(c, setup, SetupKind.Rule, from)
        if (!account.isDefault && setup.only.isEmpty() && setup.hand.isEmpty() && (setup.own?.lines ?: 0) == 0) SetupLine(SetupText.accOnlyEmpty)
        AddHere(SetupText.accAdd, SetupAccountTags.Add) { c.fromAccount(from) { c.openNew(SetupWho.only(listOf(id))) } }
    }
}

/** The account's agents. A server without them: nothing; a failed read: the retry row. */
@Composable
private fun AgentsSection(c: SharedSetupController, accountId: String, hostDefault: Boolean, entity: String, narrow: Boolean) {
    val view = c.agentView
    val failure = c.agentFailure.takeIf { view == null }
    val id = if (hostDefault) c.view?.accounts?.firstOrNull { it.isDefault }?.id ?: accountId else accountId
    val setup = view?.let { accountSetup(it, id) }
    if (setup == null && failure == null) return
    SettingsSection(
        SetupAgentText.libTitle,
        androidx.compose.ui.text.AnnotatedString(if (setup?.account?.skipped == null) SetupAgentText.accIntro else ""),
        narrow,
        modifier = Modifier.testTag(SetupAccountTags.Agents),
    ) {
        if (view == null || setup == null) {
            SetupLine(SetupAgentText.libFailed)
            TetherKey(onClick = c::refresh, classes = KeyClasses.ButtonSecondary, icon = TetherIcons.RefreshCw, label = tr("Try again"))
            return@SettingsSection
        }
        val account = setup.account
        account.skipped?.let {
            SetupLine(if (it == "linked") SetupText.skipLinked else SetupText.skipExternal)
            return@SettingsSection
        }
        val from = SetupFrom(entity, id)
        Notice(c, view, agent = true)
        if (setup.shared.isNotEmpty()) {
            Group(SetupText.accShared)
            // Already in order: those that wait for him first.
            val rows = setup.shared
            val open = c.allAgentsShown == id || rows.indexOfFirst { agentRow(it.rule.id) == c.cameBack } >= SHOWN
            (if (open) rows else rows.take(SHOWN)).forEach { row ->
                Returned(c, agentRow(row.rule.id)) {
                    AccountRuleRow(row, SetupKind.Agent, setupAccountName(account)) { c.fromAccount(from) { c.openRule(row.rule.id, kind = SetupKind.Agent) } }
                }
            }
            if (!open && rows.size > SHOWN) {
                SetupBandKey(tr("Show all {n}", "n" to rows.size)) { c.showAll(id, SetupKind.Agent) }
            }
        }
        Group(SetupText.accOnly)
        OnlyRows(c, setup, SetupKind.Agent, from)
        if (!account.isDefault && setup.only.isEmpty() && setup.hand.isEmpty()) SetupLine(SetupText.accOnlyEmpty)
        AddHere(SetupAgentText.accAdd, SetupAccountTags.AddAgent) {
            c.fromAccount(from) { c.openNew(SetupWho.only(listOf(id)), SetupKind.Agent) }
        }
    }
}

/** A refused share or adopt is said in its own section. */
@Composable
private fun Notice(c: SharedSetupController, view: SetupView, agent: Boolean) {
    // A skill's answer is said in the skills section.
    val notice = c.notice?.takeIf { it !is SetupStatus.Skill }?.takeIf { ((it as? SetupStatus.Refused)?.agent ?: (it as? SetupStatus.OfferDone)?.agent ?: false) == agent } ?: return
    SetupLine(noticeText(notice, view.accounts.associateBy { it.id }), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

@Composable
private fun AddHere(label: String, tag: String, onClick: () -> Unit) {
    TetherKey(
        onClick = onClick,
        modifier = Modifier.padding(top = 16.dp).testTag(tag),
        classes = KeyClasses.ButtonSecondary,
        icon = TetherIcons.Plus,
        label = label,
    )
}

/** What only this account has: its own rules or agents, and the files made by hand. */
@Composable
private fun OnlyRows(c: SharedSetupController, setup: SetupAccountSetup, kind: SetupKind, from: SetupFrom) {
    val agent = kind == SetupKind.Agent
    fun key(id: String) = if (agent) agentRow(id) else id
    val name = setupAccountName(setup.account)
    setup.only.forEach { row ->
        val id = row.rule.id
        val asked = key(id)
        Returned(c, asked) {
            Column {
                AccountRuleRow(row, kind, name, onClick = null)
                Keys {
                    // An agent whose header is faulty cannot be given to more accounts.
                    if (row.rule.reason == null) ShareKey(c, asked)
                    TetherKey(
                        onClick = { c.fromAccount(from) { c.openRule(id, kind = kind) } },
                        modifier = Modifier.weight(1f).testTag(SetupAccountTags.edit(asked)),
                        classes = KeyClasses.ButtonSecondary,
                        enabled = !c.busy,
                        label = tr("Edit"),
                    )
                }
                if (c.sharing == asked) {
                    ShareAsk(
                        row.rule.name,
                        onAll = { c.shareRule(from, row.rule, kind) },
                        onChoose = { c.fromAccount(from) { c.openRule(id, listOpen = true, kind = kind) } },
                    ) { c.ask(null) }
                }
            }
        }
    }
    setup.hand.forEach { hand ->
        val asked = key("hand:${hand.file}")
        val title = hand.file.removeSuffix(".md")
        ListRow(
            title = SafeText.line(title),
            sub = hand.reason?.let(::readReason) ?: SafeText.line(about(hand)),
            chip = if (agent) SetupAgentText.chipHand else SetupText.chipHand,
        )
        if (hand.adoptable) {
            Keys {
                ShareKey(c, asked)
                TetherKey(
                    onClick = { c.shareHand(from, hand, SetupTake.Here, kind) },
                    modifier = Modifier.weight(1f).testTag(SetupAccountTags.here(key(hand.file))),
                    classes = KeyClasses.ButtonSecondary,
                    enabled = !c.busy,
                    label = SetupText.accManage,
                )
            }
            if (c.sharing == asked) {
                ShareAsk(title, onAll = { c.shareHand(from, hand, SetupTake.All, kind) }, onChoose = { c.shareHand(from, hand, SetupTake.Choose, kind) }) { c.ask(null) }
            }
        }
    }
}

/** A rule row: name, first line, file types, and what is wrong with this account's copy. */
@Composable
private fun AccountRuleRow(row: SetupAccountRule, kind: SetupKind, account: String, onClick: (() -> Unit)?) {
    val state = row.state
    val agent = kind == SetupKind.Agent
    ListRow(
        title = SafeText.line(row.rule.name),
        sub = SafeText.line(about(row.rule)),
        extra = listOfNotNull(
            row.rule.paths?.let { SetupText.rowFiles(shownTypes(it)) },
            row.rule.reason?.let(::readReason),
            SetupText.ownKept.takeIf { state == SetupAccountState.Kept },
        ).joinToString(" · ").ifEmpty { null },
        chip = (if (agent) SetupAgentText.chipChanged else SetupText.chipChanged).takeIf { row.changed },
        warn = when (state) {
            SetupAccountState.Choose -> SetupText.whoChoose(1)
            is SetupAccountState.SameName -> SetupAgentText.sameNameTitle(account)
            SetupAccountState.Pending -> if (agent) SetupAgentText.statePending else SetupText.statePending
            SetupAccountState.Missing -> SetupText.stateMissing
            is SetupAccountState.Failed -> SetupText.stateError(readReason(state.reason))
            SetupAccountState.Kept, null -> null
        },
        tag = if (agent) SharedSetupTags.agent(row.rule.id) else SharedSetupTags.rule(row.rule.id),
        onClick = onClick,
    )
}

/** The row he came back from is brought into view. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Returned(c: SharedSetupController, id: String, row: @Composable () -> Unit) {
    val bring = remember { BringIntoViewRequester() }
    val came = c.cameBack == id
    LaunchedEffect(came) {
        if (came) {
            repeat(2) { withFrameNanos {} }
            bring.bringIntoView()
        }
    }
    Column(Modifier.bringIntoViewRequester(bring)) { row() }
}

@Composable
private fun Keys(keys: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), content = keys)
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.ShareKey(c: SharedSetupController, key: String) {
    TetherKey(
        onClick = { c.ask(if (c.sharing == key) null else key) },
        modifier = Modifier.weight(1f).testTag(SetupAccountTags.share(key)),
        classes = KeyClasses.ButtonSecondary,
        icon = TetherIcons.Share2,
        enabled = !c.busy,
        label = SetupText.accShare,
    )
}

/** Share asks in the row. */
@Composable
private fun ShareAsk(name: String, onAll: () -> Unit, onChoose: () -> Unit, onCancel: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            buildAnnotatedString {
                val mark = "\u0000"
                val parts = SetupText.accShareAsk(mark).split(mark, limit = 2)
                append(parts[0])
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(SafeText.line(name)) }
                append(parts.getOrElse(1) { "" })
            },
            color = LocalTetherTokens.current.ink,
            style = settingsText(LocalTetherTypography.current.ui, 13f, 400, lineHeight = 1.6f),
        )
        SetupBandKey(SetupText.accShareAll, primary = true, onClick = onAll)
        SetupBandKey(SetupText.accShareChoose, onClick = onChoose)
        SetupBandKey(tr("Cancel"), onClick = onCancel)
    }
}

/** One account's own CLAUDE.md: read only, with the reason, when Tether must not write it. */
@Composable
internal fun SetupOwnPage(c: SharedSetupController, draft: SetupDraft, view: SetupView) {
    val own = view.own.firstOrNull { it.accountId == draft.id }
    val name = view.accounts.firstOrNull { it.id == draft.id }?.let(::setupAccountName) ?: draft.id.orEmpty()
    val readOnly = own?.editable == false
    val label = SetupText.accOwnTitle(name)
    Column(
        Modifier.fillMaxWidth().testTag(SetupRuleTags.Page).onPreviewKeyEvent {
            val save = it.type == KeyEventType.KeyDown && it.key == Key.S && (it.isCtrlPressed || it.isMetaPressed)
            if (save) c.save()
            save
        },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SetupStaleBand(c, draft)
        SetupLabel(label)
        SetupTextArea(draft.serial, draft.text, label, "", openKeyboard = false, readOnly = readOnly) { text -> c.edit { it.copy(text = text) } }
        SetupLine(if (readOnly) readReason(own?.reason.orEmpty()) else SetupText.accOwnHint)
        val refused = draft.refused
        val error = when {
            draft.text.toByteArray().size > view.maxTextBytes -> SetupText.ruleTooLong
            refused is SetupRefusal.Text -> refusalText(refused)
            else -> null
        }
        error?.let { SetupWarn(it) }
    }
}
