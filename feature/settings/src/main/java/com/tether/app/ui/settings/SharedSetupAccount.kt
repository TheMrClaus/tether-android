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
        c.notice?.let { SetupLine(noticeText(it, view.accounts.associateBy { a -> a.id }), Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }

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
                        AccountRuleRow(row, onClick = { c.fromAccount(from) { c.openRule(row.rule.id) } })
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
        setup.only.forEach { row ->
            Returned(c, row.rule.id) {
                Column {
                    AccountRuleRow(row, onClick = null)
                    Keys {
                        ShareKey(c, row.rule.id)
                        TetherKey(
                            onClick = { c.fromAccount(from) { c.openRule(row.rule.id) } },
                            modifier = Modifier.weight(1f).testTag(SetupAccountTags.edit(row.rule.id)),
                            classes = KeyClasses.ButtonSecondary,
                            enabled = !c.busy,
                            label = tr("Edit"),
                        )
                    }
                    if (c.sharing == row.rule.id) {
                        ShareAsk(row.rule.name, onAll = { c.shareRule(from, row.rule) }, onChoose = { c.fromAccount(from) { c.openRule(row.rule.id, listOpen = true) } }) { c.ask(null) }
                    }
                }
            }
        }
        setup.hand.forEach { hand ->
            val key = "hand:${hand.file}"
            val title = hand.file.removeSuffix(".md")
            ListRow(
                title = SafeText.line(title),
                sub = hand.reason?.let(::readReason) ?: SafeText.line(hand.firstLine),
                chip = SetupText.chipHand,
            )
            if (hand.adoptable) {
                Keys {
                    ShareKey(c, key)
                    TetherKey(
                        onClick = { c.shareHand(from, hand, SetupTake.Here) },
                        modifier = Modifier.weight(1f).testTag(SetupAccountTags.here(hand.file)),
                        classes = KeyClasses.ButtonSecondary,
                        enabled = !c.busy,
                        label = SetupText.accManage,
                    )
                }
                if (c.sharing == key) {
                    ShareAsk(title, onAll = { c.shareHand(from, hand, SetupTake.All) }, onChoose = { c.shareHand(from, hand, SetupTake.Choose) }) { c.ask(null) }
                }
            }
        }
        if (!account.isDefault && setup.only.isEmpty() && setup.hand.isEmpty() && (setup.own?.lines ?: 0) == 0) SetupLine(SetupText.accOnlyEmpty)
        TetherKey(
            onClick = { c.fromAccount(from) { c.openNew(SetupWho.only(listOf(id))) } },
            modifier = Modifier.padding(top = 16.dp).testTag(SetupAccountTags.Add),
            classes = KeyClasses.ButtonSecondary,
            icon = TetherIcons.Plus,
            label = SetupText.accAdd,
        )
    }
}

/** A rule row: name, first line, file types, and what is wrong with this account's copy. */
@Composable
private fun AccountRuleRow(row: SetupAccountRule, onClick: (() -> Unit)?) {
    val state = row.state
    ListRow(
        title = SafeText.line(row.rule.name),
        sub = SafeText.line(row.rule.firstLine),
        extra = listOfNotNull(
            row.rule.paths?.let { SetupText.rowFiles(shownTypes(it)) },
            SetupText.ownKept.takeIf { state == SetupAccountState.Kept },
        ).joinToString(" · ").ifEmpty { null },
        chip = SetupText.chipChanged.takeIf { row.changed },
        warn = when (state) {
            SetupAccountState.Choose -> SetupText.whoChoose(1)
            is SetupAccountState.SameName -> SetupAgentText.readSameName
            SetupAccountState.Pending -> SetupText.statePending
            SetupAccountState.Missing -> SetupText.stateMissing
            is SetupAccountState.Failed -> SetupText.stateError(readReason(state.reason))
            SetupAccountState.Kept, null -> null
        },
        tag = SharedSetupTags.rule(row.rule.id),
        onClick = onClick,
    )
}

/** The row he came back from is brought into view. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Returned(c: SharedSetupController, id: String, row: @Composable () -> Unit) {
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
internal fun SetupOwnPage(c: SharedSetupController, draft: SetupDraft, view: com.tether.app.client.SetupView) {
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
