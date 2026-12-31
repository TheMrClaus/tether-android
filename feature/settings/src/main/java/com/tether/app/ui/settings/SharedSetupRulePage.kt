package com.tether.app.ui.settings

import android.icu.text.ListFormatter
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.tether.app.client.SetupAccount
import com.tether.app.client.SetupRule
import com.tether.app.client.SetupTarget
import com.tether.app.client.SetupView
import com.tether.app.protocol.accountLabelText
import com.tether.app.protocol.i18n.I18n
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.components.KeyClasses
import com.tether.app.ui.components.TetherDialog
import com.tether.app.ui.components.TetherDialogText
import com.tether.app.ui.components.TetherKey
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.text.SafeText
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import java.util.Locale

internal object SetupRuleTags {
    const val Page = "shared-setup-rule-page"
    const val Text = "shared-setup-rule-text"
    const val Name = "shared-setup-rule-name"
    const val Types = "shared-setup-rule-types"
    const val Save = "shared-setup-save"
    const val Delete = "shared-setup-delete"
    const val DeleteGo = "shared-setup-delete-go"
    fun tick(id: String) = "shared-setup-tick-$id"
}

private fun SetupAccount.shownName(): String = SafeText.line(accountLabelText(label).ifEmpty { id })
private fun joined(items: List<String>): String = ListFormatter.getInstance(I18n.locale(Locale.US)).format(items)

/** The web's EditorView for a rule. The page scrolls (the desk's scroll), never the text field. */
@Composable
internal fun SetupRulePage(c: SharedSetupController, page: SetupPage.Editor, view: SetupView, narrow: Boolean) {
    val draft = page.draft
    val rule = page.rule
    val byId = view.accounts.associateBy { it.id }
    fun nameOf(id: String) = byId[id]?.shownName() ?: id
    val ins = draft.kind == SetupKind.Instructions
    val agent = draft.kind == SetupKind.Agent
    val isNew = draft.newRule
    val readOnly = ins && !view.instructions.editable
    val textLabel = when {
        ins -> SetupText.libInstructions
        agent -> SetupAgentText.ruleText
        else -> SetupText.ruleText
    }
    var askAgain by remember(draft.serial) { mutableStateOf(false) }
    var deleting by remember(draft.serial) { mutableStateOf(false) }
    val refused = draft.refused

    Column(
        Modifier.fillMaxWidth().testTag(SetupRuleTags.Page).onPreviewKeyEvent {
            val save = it.type == KeyEventType.KeyDown && it.key == Key.S && (it.isCtrlPressed || it.isMetaPressed)
            if (save) c.save()
            save
        },
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SetupStaleBand(c, draft)
        rule?.targets.orEmpty().forEach { target ->
            val account = nameOf(target.accountId)
            // Another file there holds the agent's name: nothing to choose, only that file or the tick.
            if (sameName(target)) {
                Band(
                    SetupAgentText.sameNameTitle(account),
                    SetupAgentText.sameNameBody(SafeText.line(target.file.orEmpty()), SafeText.line(rule!!.agentName ?: draft.name)),
                    quote = null,
                ) {}
            } else if (needsChoice(target)) {
                ChoiceBand(c, draft, rule!!, target, account)
            }
        }

        if (rule != null && !draft.base.who.all && reach(draft.base.who, view.accounts).isEmpty()) {
            val unused = if (agent) SetupAgentText.ruleUnused else SetupText.ruleUnused
            CardRow(narrow, SetupText.whoNone, androidx.compose.ui.text.AnnotatedString(unused), first = true) {
                TetherKey(onClick = { askAgain = true }, classes = KeyClasses.ButtonPrimary, label = SetupText.ruleAgain)
            }
        }
        if (askAgain) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SetupLine(SetupText.accShareAsk(SafeText.line(draft.name)))
                SetupBandKey(SetupText.accShareAll, primary = true) { askAgain = false; c.useAgainAll() }
                SetupBandKey(SetupText.accShareChoose) { askAgain = false; c.edit { it.copy(listOpen = true) } }
                SetupBandKey(tr("Cancel")) { askAgain = false }
            }
        }

        // The text.
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SetupLabel(textLabel)
            SetupTextArea(
                draft.serial, draft.text, textLabel,
                when {
                    ins -> ""
                    agent -> SetupAgentText.rulePlaceholder
                    else -> SetupText.rulePlaceholder
                },
                openKeyboard = isNew && draft.text.isEmpty(), readOnly = readOnly, verbatim = agent,
            ) { text -> c.edit { it.copy(text = text) } }
            if (ins) SetupLine(SetupText.insWhere(SafeText.line(view.instructions.path)))
            if (readOnly) SetupLine(readReason(view.instructions.reason.orEmpty()))
            val error = when {
                draft.text.toByteArray().size > view.maxTextBytes -> SetupText.ruleTooLong
                refused is SetupRefusal.Text -> refusalText(refused, agent)
                else -> null
            }
            error?.let { SetupWarn(it) }
        }

        // Who gets it.
        Column {
            SettingsToggleRow(
                SetupText.ruleAll, SetupText.ruleAllSub, null,
                checked = !draft.listOpen && everyone(draft.who, view.accounts),
                enabled = !readOnly,
                onToggle = { c.edit { it.copy(listOpen = !it.listOpen, who = if (it.listOpen) com.tether.app.client.SetupWho.everyone() else it.who) } },
                narrow = narrow,
            )
            if (draft.listOpen && view.accounts.size > 1) {
                SetupLabel(SetupText.ruleWho, Modifier.padding(vertical = 8.dp))
                view.accounts.forEach { account ->
                    val tick = tickRow(
                        draft.who, account, rule,
                        line = if (ins) view.instructions.accounts.firstOrNull { it.accountId == account.id }?.line else null,
                        failed = draft.failed.firstOrNull { it.accountId == account.id }?.reason,
                    )
                    TickRow(account.shownName(), tick.checked, !tick.locked && !readOnly, SetupRuleTags.tick(account.id), tick.notes.map { noteText(it, account, agent) }) { on ->
                        c.edit { it.copy(who = tick(it.who, account.id, on)) }
                    }
                }
                TickRow(SetupText.ruleLater, draft.who.all, !readOnly, SetupRuleTags.tick("later"), emptyList()) { on ->
                    c.edit { it.copy(who = tickLater(it.who, on, view.accounts)) }
                }
            }
            // The default account reads the shared instructions whatever is ticked.
            val lost = if (isNew) emptyList() else losing(draft.base.who, draft.who, view.accounts).filterNot { ins && it.isDefault }
            if (lost.isNotEmpty()) {
                val names = joined(lost.map { it.shownName() })
                val said = when {
                    ins -> if (lost.size > 1) SetupText.insLoseMany(names) else SetupText.insLose(names)
                    agent -> if (lost.size > 1) SetupAgentText.ruleLoseMany(names) else SetupAgentText.ruleLose(names)
                    lost.size > 1 -> SetupText.ruleLoseMany(names)
                    else -> SetupText.ruleLose(names)
                }
                SetupWarn(if (rule?.adopted == true) "$said ${SetupText.ruleLoseAdopted(lost.size)}" else said)
            }
            if (!ins && !draft.who.all && reach(draft.who, view.accounts).isEmpty()) SetupLine(if (agent) SetupAgentText.ruleNobody else SetupText.ruleNobody)
        }
        if (!ins) {
            // A saved rule's name clash is about the ticks: it shows under them.
            val nameError = when {
                refused is SetupRefusal.Name -> refusalText(refused, agent)
                isNew && draft.nameTouched && draft.name.isBlank() -> if (agent) SetupAgentText.ruleNameEmpty else SetupText.ruleNameEmpty
                else -> null
            }
            val taken = (refused as? SetupRefusal.Name)?.ruleId
            @Composable fun NameError() {
                nameError?.let { SetupWarn(it) }
                taken?.let { SetupBandKey(if (agent) SetupAgentText.ruleOpenOther else SetupText.ruleOpenOther) { c.openOther(it) } }
            }
            if (!isNew) NameError()

            // Name.
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val nameLabel = if (agent) SetupAgentText.ruleName else SetupText.ruleName
                SetupLabel(nameLabel)
                if (isNew) {
                    SetupLineField(draft.name, nameLabel, "", SetupRuleTags.Name, focus = refused is SetupRefusal.Name) { name ->
                        c.edit { it.copy(name = name.take(80), nameTouched = true) }
                    }
                    SetupLine(if (agent) SetupAgentText.ruleNameAuto else SetupText.ruleNameAuto)
                    NameError()
                } else {
                    Text(SafeText.line(draft.name), color = LocalTetherTokens.current.ink, style = settingsText(LocalTetherTypography.current.ui, 16f, 400))
                    SetupLine(if (agent) SetupAgentText.ruleNameFixed else SetupText.ruleNameFixed)
                }
            }

            // File types: an agent has none.
            if (!agent) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val paths = draft.paths
                    SettingsToggleRow(
                        SetupText.ruleTypes,
                        if (paths.isNullOrEmpty()) SetupText.ruleTypesOff else SetupText.ruleTypesHint(joined(paths.map { p -> PLAIN_TYPE.find(p)?.let { ".${it.groupValues[1]}" } ?: SafeText.line(p) })),
                        null,
                        checked = draft.typesOn,
                        onToggle = { c.edit { it.copy(typesOn = !it.typesOn) } },
                        narrow = narrow,
                    )
                    if (draft.typesOn) {
                        SetupLabel(SetupText.ruleTypesField)
                        SetupLineField(draft.types, SetupText.ruleTypesField, SetupText.ruleTypesPlaceholder, SetupRuleTags.Types, focus = refused == SetupRefusal.Types) { types ->
                            c.edit { it.copy(types = types) }
                        }
                        if (paths?.isEmpty() == true) SetupWarn(SetupText.ruleTypesEmpty) else if (refused == SetupRefusal.Types) SetupWarn(SetupText.ruleTypesInvalid)
                    }
                }
            }
        }

        if (rule != null) {
            TetherKey(
                onClick = { deleting = true },
                modifier = Modifier.padding(top = 16.dp).testTag(SetupRuleTags.Delete),
                classes = KeyClasses.ButtonSecondary,
                icon = TetherIcons.Trash2,
                enabled = !draft.saving && draft.theirs == null,
                label = if (agent) SetupAgentText.delButton else SetupText.delButton,
            )
        }
    }

    if (deleting && rule != null) {
        val asked = deletion(rule)
        TetherDialog(
            onDismiss = { deleting = false },
            title = SetupText.delTitle(SafeText.line(rule.name)),
            footer = {
                TetherKey(onClick = { deleting = false }, classes = KeyClasses.ButtonSecondary, label = tr("Cancel"))
                TetherKey(
                    onClick = { deleting = false; c.delete() },
                    modifier = Modifier.testTag(SetupRuleTags.DeleteGo),
                    classes = KeyClasses.ButtonDanger,
                    label = if (agent) SetupAgentText.delButton else SetupText.delButton,
                )
            },
        ) {
            val body = when {
                asked.count > 0 -> SetupText.delBody(asked.count)
                agent -> SetupAgentText.delBodyUnused
                else -> SetupText.delBodyUnused
            }
            TetherDialogText(if (asked.kept.isEmpty()) body else "$body ${SetupText.delKept(joined(asked.kept.map(::nameOf)))}")
        }
    }
}

/** The server has a newer version than the one the draft was made from. */
@Composable
internal fun SetupStaleBand(c: SharedSetupController, draft: SetupDraft) {
    val theirs = draft.theirs ?: return
    var show by remember(draft.serial, theirs.rev) { mutableStateOf(false) }
    val body = if (SetupField.Types !in theirs.clash) {
        SetupText.staleBody
    } else {
        SetupText.staleBody + " " + (theirs.types?.let { SetupText.staleTypes(SafeText.line(typesField(it))) } ?: SetupText.staleTypesAll)
    }
    Band(SetupText.staleTitle, body, quote = theirs.text?.takeIf { show }) {
        if (theirs.text != null) SetupBandKey(if (show) SetupText.staleHide else SetupText.staleShow, primary = true) { show = !show }
        SetupBandKey(SetupText.staleMine, enabled = !draft.saving, onClick = c::saveMine)
        SetupBandKey(SetupText.staleTheirs, enabled = !draft.saving, onClick = c::useTheirs)
    }
}

/** "Save your changes to X?", the file editor's question. */
@Composable
internal fun SetupLeaveDialog(c: SharedSetupController) {
    val draft = (c.page as? SetupPage.Editor)?.draft ?: return
    TetherDialog(
        onDismiss = c::keepEditing,
        title = SetupText.leaveTitle(
            when (draft.kind) {
                SetupKind.Instructions -> SetupText.libInstructions
                SetupKind.Own -> SetupText.accOwnIns
                SetupKind.Rule -> SafeText.line(draft.name.ifEmpty { SetupText.ruleNew })
                SetupKind.Agent -> SafeText.line(draft.name.ifEmpty { SetupAgentText.ruleNew })
                SetupKind.Skill -> SafeText.line(draft.name)
            },
        ),
        footerContent = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SetupBandKey(SetupText.leaveSave, primary = true, enabled = c.canSave(), onClick = c::saveAndLeave)
                SetupBandKey(SetupText.leaveDiscard, onClick = c::discard)
                SetupBandKey(SetupText.leaveKeep, onClick = c::keepEditing)
            }
        },
    ) { TetherDialogText(SetupText.leaveBody) }
}

/** The bar above the keyboard: what happened, Cancel, and Save saying for whom. */
@Composable
internal fun SetupSaveBar(c: SharedSetupController, draft: SetupDraft) {
    val view = c.shelf(draft.kind) ?: return
    val agent = draft.kind == SetupKind.Agent
    val status = removedReason(draft, view, c.skillNames)
        ?: draft.refused?.takeIf { it is SetupRefusal.Bar || it is SetupRefusal.Failed }?.let { if (draft.kind == SetupKind.Skill) skillSaveRefusal(it) else refusalText(it, agent) }
        ?: (draft.status as? SetupStatus.Saved)?.let { if (it.done < it.total) SetupText.savePart(it.done, it.total) else SetupText.saveDone(it.done) }
        ?: (draft.status as? SetupStatus.UsedShared)?.let { used ->
            val account = view.accounts.firstOrNull { it.id == used.accountId }?.shownName() ?: used.accountId
            val name = SafeText.line(used.name)
            if (agent) SetupAgentText.ownUseDone(account, name) else SetupText.ownUseDone(account, name)
        }
        ?: (if (agent) SetupAgentText.accManaged else SetupText.accManaged).takeIf { draft.status == SetupStatus.Managed }
    // Own instructions are saved for their one account.
    val label = if (draft.kind == SetupKind.Own) {
        SetupText.saveOnly(view.accounts.firstOrNull { it.id == draft.id }?.shownName() ?: draft.id.orEmpty())
    } else when (val saves = saveLabel(draft.who, view.accounts)) {
        SetupSaveLabel.All -> SetupText.saveAll
        SetupSaveLabel.None -> SetupText.saveNone
        SetupSaveLabel.Later -> SetupText.saveLater
        is SetupSaveLabel.Only -> SetupText.saveOnly(saves.account.shownName())
        is SetupSaveLabel.Some -> SetupText.saveSome(saves.count)
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        status?.let { SetupLine(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            TetherKey(onClick = { c.back() }, classes = KeyClasses.ButtonSecondary, label = tr("Cancel"))
            TetherKey(
                onClick = c::save,
                modifier = Modifier.weight(1f).testTag(SetupRuleTags.Save),
                classes = KeyClasses.ButtonPrimary,
                icon = TetherIcons.Check,
                enabled = c.canSave(),
                label = if (draft.saving) tr("Saving…") else label,
            )
        }
    }
}

@Composable
private fun ChoiceBand(c: SharedSetupController, draft: SetupDraft, rule: SetupRule, target: SetupTarget, account: String) {
    val changed = target.state == "changed"
    val agent = draft.kind == SetupKind.Agent
    val sha = target.sha256
    val shown = draft.shown[target.accountId]
    val body = if (sha == null) {
        SetupText.readOther
    } else {
        listOfNotNull(
            when {
                changed -> SetupText.ownChangedBody
                agent -> SetupAgentText.ownBody
                else -> SetupText.ownBody
            },
            "${SafeText.line(rule.name)}-own".let { if (agent) SetupAgentText.ownUseNote(it) else SetupText.ownUseNote(it) },
            (if (agent) SetupAgentText.ownShareNote else SetupText.ownShareNote).takeIf { changed },
            SetupText.errFileChanged.takeIf { draft.refused == SetupRefusal.Bar(SetupKey.FileChanged) },
        ).joinToString(" ")
    }
    val title = when {
        !changed -> SetupText.ownTitle(account)
        agent -> SetupAgentText.ownChanged(account)
        else -> SetupText.ownChanged(account)
    }
    Band(title, body, quote = shown) {
        if (sha != null) {
            SetupBandKey(if (agent) SetupAgentText.ownKeep else SetupText.ownKeep, primary = true, enabled = !draft.saving && draft.theirs == null) { c.choose(target.accountId, "keep", sha) }
            SetupBandKey(if (agent) SetupAgentText.ownUse else SetupText.ownUse, enabled = !draft.saving && draft.theirs == null) { c.choose(target.accountId, "shared", sha) }
            if (changed) SetupBandKey(SetupText.ownShare, enabled = !draft.saving && draft.theirs == null) { c.choose(target.accountId, "share-this", sha) }
            SetupBandKey(if (shown == null) SetupText.ownShow else SetupText.ownHide) {
                c.showOwn(target.accountId) { _, said -> said.ifEmpty { SetupText.readUnreadable } }
            }
        }
    }
}

private fun noteText(note: SetupTickNote, account: SetupAccount, agent: Boolean): String = when (note) {
    is SetupTickNote.Skipped -> if (note.why == "linked") SetupText.skipLinked else SetupText.skipExternal
    is SetupTickNote.Failed -> SetupText.stateError(
        when (note.reason) {
            "link" -> SetupText.readLink
            "too_large" -> SetupText.readTooLarge
            "not_utf8" -> SetupText.readNotText
            "other_account" -> SetupText.readOtherLink
            else -> SetupText.readUnreadable
        },
    )
    SetupTickNote.Pending -> if (agent) SetupAgentText.statePending else SetupText.statePending
    SetupTickNote.Missing -> SetupText.stateMissing
    SetupTickNote.Kept -> SetupText.ownKept
    SetupTickNote.Hidden -> SetupText.ruleHidden(account.shownName())
    SetupTickNote.Always -> SetupText.insAlways
    SetupTickNote.Inline -> SetupText.insInline
    SetupTickNote.Unreadable -> SetupText.readUnreadable
}

@Composable
internal fun TickRow(label: String, checked: Boolean, enabled: Boolean, tag: String, notes: List<String>, onChange: (Boolean) -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    RowRule()
    Row(
        Modifier
            .fillMaxWidth()
            .testTag(tag)
            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onChange)
            .heightIn(min = 48.dp)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Checkbox(
            checked = checked, onCheckedChange = null, enabled = enabled,
            colors = CheckboxDefaults.colors(checkedColor = t.violetStrong, uncheckedColor = t.muted),
        )
        Column {
            Text(label, color = if (enabled) t.ink else t.muted, style = settingsText(type.ui, 14f, 600))
            notes.forEach { Text(it, color = t.muted, style = settingsText(type.ui, 12f, 400, lineHeight = 1.6f)) }
        }
    }
}

/** The multi-line field: at least five lines, grows with the text, the caret line stays in view. */
@Composable
internal fun SetupTextArea(serial: Int, text: String, label: String, placeholder: String, openKeyboard: Boolean, readOnly: Boolean = false, verbatim: Boolean = false, onText: (String) -> Unit) {
    val t = LocalTetherTokens.current
    val style = settingsText(LocalTetherTypography.current.ui, 16f, 400, lineHeight = 1.55f).copy(color = t.ink)
    var held by remember(serial) { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
    val value = if (held.text == text) held else TextFieldValue(text, TextRange(text.length))
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val focus = remember { FocusRequester() }
    val bring = remember { BringIntoViewRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    LaunchedEffect(serial) {
        if (openKeyboard) {
            // The desk focuses the page's heading when the page opens: this comes after it.
            repeat(2) { withFrameNanos {} }
            focus.requestFocus()
            keyboard?.show()
        }
    }
    LaunchedEffect(value.selection, layout, focused) {
        val at = layout ?: return@LaunchedEffect
        if (focused) bring.bringIntoView(at.getCursorRect(value.selection.end.coerceIn(0, at.layoutInput.text.length)))
    }
    BasicTextField(
        value = value,
        onValueChange = {
            held = it
            if (it.text != text) onText(it.text)
        },
        modifier = Modifier.fillMaxWidth().testTag(SetupRuleTags.Text).focusRequester(focus).semantics { contentDescription = label },
        readOnly = readOnly,
        textStyle = style,
        singleLine = false,
        minLines = 5,
        // An agent's text has a header the keyboard must not rewrite (`name:`).
        keyboardOptions = KeyboardOptions(
            capitalization = if (verbatim) KeyboardCapitalization.None else KeyboardCapitalization.Sentences,
            autoCorrectEnabled = !verbatim,
        ),
        cursorBrush = SolidColor(t.violetStrong),
        interactionSource = source,
        onTextLayout = { layout = it },
        decorationBox = { inner ->
            ServerFieldBox(true, focused, style, placeholder.takeIf { value.text.isEmpty() && it.isNotEmpty() }?.let { androidx.compose.ui.text.AnnotatedString(it) }, {
                Box(Modifier.fillMaxWidth().bringIntoViewRequester(bring)) { inner() }
            }, alignTop = true)
        },
    )
}

@Composable
private fun SetupLineField(value: String, label: String, placeholder: String, tag: String, focus: Boolean, onValue: (String) -> Unit) {
    val t = LocalTetherTokens.current
    val style = settingsText(LocalTetherTypography.current.ui, 16f, 400).copy(color = t.ink)
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val requester = remember { FocusRequester() }
    LaunchedEffect(focus) { if (focus) requester.requestFocus() }
    BasicTextField(
        value = value,
        onValueChange = onValue,
        modifier = Modifier.fillMaxWidth().testTag(tag).focusRequester(requester).semantics { contentDescription = label },
        textStyle = style,
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
        cursorBrush = SolidColor(t.violetStrong),
        interactionSource = source,
        decorationBox = { inner ->
            ServerFieldBox(true, focused, style, placeholder.takeIf { value.isEmpty() && it.isNotEmpty() }?.let { androidx.compose.ui.text.AnnotatedString(it) }, inner)
        },
    )
}

@Composable
internal fun SetupLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, color = LocalTetherTokens.current.ink, style = settingsText(LocalTetherTypography.current.ui, 14f, 700), modifier = modifier.semantics { heading() })
}

@Composable
internal fun SetupLine(text: String, modifier: Modifier = Modifier) {
    Text(text, color = LocalTetherTokens.current.muted, style = settingsText(LocalTetherTypography.current.ui, 13f, 400, lineHeight = 1.6f), modifier = modifier)
}

@Composable
internal fun SetupWarn(text: String) {
    val t = LocalTetherTokens.current
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(TetherIcons.TriangleAlert, contentDescription = null, tint = t.attentionInk, modifier = Modifier.padding(top = 3.dp).size(15.dp))
        Text(text, color = t.attentionInk, style = settingsText(LocalTetherTypography.current.ui, 13f, 500, lineHeight = 1.6f))
    }
}

@Composable
internal fun SetupBandKey(label: String, primary: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    TetherKey(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        classes = if (primary) KeyClasses.ButtonPrimary else KeyClasses.ButtonSecondary,
        enabled = enabled,
        label = label,
    )
}

/** A question that waits for him, in amber. */
@Composable
internal fun Band(title: String, body: String, quote: String?, keys: @Composable () -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val shape = RoundedCornerShape(10.dp)
    Column(
        Modifier.fillMaxWidth().background(t.amberWash, shape).border(1.dp, t.attentionBorder, shape).padding(16.dp)
            .semantics { liveRegion = LiveRegionMode.Assertive },
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(TetherIcons.TriangleAlert, contentDescription = null, tint = t.attentionInk, modifier = Modifier.size(18.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, color = t.ink, style = settingsText(type.ui, 14f, 700), modifier = Modifier.semantics { heading() })
                Text(body, color = t.ink, style = settingsText(type.ui, 13f, 400, lineHeight = 1.6f))
            }
        }
        quote?.let {
            Text(SafeText.prose(it), color = t.ink, style = settingsText(type.ui, 13f, 400, lineHeight = 1.6f),
                modifier = Modifier.fillMaxWidth().background(t.graphite, RoundedCornerShape(8.dp)).border(1.dp, t.lineStrong, RoundedCornerShape(8.dp)).padding(12.dp))
        }
        keys()
    }
}
