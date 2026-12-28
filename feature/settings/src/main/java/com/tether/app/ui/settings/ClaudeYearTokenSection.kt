package com.tether.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentDataType
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDataType
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.password
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.tether.app.client.ClaudeAccount
import com.tether.app.client.ClaudeYearTokenText
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.serverSentence
import com.tether.app.ui.components.KeyClasses
import com.tether.app.ui.components.TetherKey
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography

object YearTokenTags {
    fun part(id: String) = "claude-year-token:$id"
    fun status(id: String) = "claude-year-token-status:$id"
    fun explain(id: String) = "claude-year-token-explain:$id"
    fun make(id: String) = "claude-year-token-make:$id"
    fun paste(id: String) = "claude-year-token-paste:$id"
    fun replace(id: String) = "claude-year-token-replace:$id"
    fun remove(id: String) = "claude-year-token-remove:$id"
    fun confirmRemove(id: String) = "claude-year-token-confirm-remove:$id"
    fun dismiss(id: String) = "claude-year-token-dismiss:$id"
    fun flow(id: String) = "claude-year-token-flow:$id"
    fun cancel(id: String) = "claude-year-token-cancel:$id"
    fun open(id: String) = "claude-year-token-open:$id"
    fun code(id: String) = "claude-year-token-code:$id"
    fun submit(id: String) = "claude-year-token-submit:$id"
    fun anyway(id: String) = "claude-year-token-anyway:$id"
    fun token(id: String) = "claude-year-token-token:$id"
    fun madeOn(id: String) = "claude-year-token-made-on:$id"
    fun save(id: String) = "claude-year-token-save:$id"
    fun line(id: String) = "claude-year-token-line:$id"
}

/** The account card's "One-year token" rows. Nothing is drawn for a server that knows no tokens. */
@Composable
internal fun YearTokenRows(
    account: ClaudeAccount,
    title: String,
    y: ClaudeYearTokenController,
    narrow: Boolean,
    opener: LoginLinkOpener,
) {
    val id = y.tokenId(account)
    LaunchedEffect(y, id) { y.look(id) }
    if (!y.supported(id)) return
    DisposableEffect(y, id) { onDispose { y.dismiss(id) } }
    val t = LocalTetherTokens.current
    val reading = y.readings[id]
    val token = if (reading != null) reading.yearToken else y.polled[id]
    val flow = y.flows[id]
    val replacing = y.replacing == id
    val pasting = y.pasting == id
    val removing = y.removing == id
    val status = buildAnnotatedString {
        when {
            token != null -> {
                val ends = ClaudeYearTokenText.ends(token, y.now().toDouble())
                val color = when (ends.tone) {
                    ClaudeYearTokenText.Tone.Calm -> t.muted
                    ClaudeYearTokenText.Tone.Soon -> t.warning
                    ClaudeYearTokenText.Tone.Ended -> t.danger
                }
                withStyle(SpanStyle(color = color)) { append(ends.text) }
                ClaudeYearTokenText.inUse(reading?.credentialInUse)?.let { append("\n$it") }
            }
            !y.loaded -> append(YearTokenCopy.READING)
            y.unread -> append(YearTokenCopy.UNREAD)
            else -> append(YearTokenCopy.NONE)
        }
    }
    Column(Modifier.fillMaxWidth().testTag(YearTokenTags.part(id))) {
        CardRow(narrow = narrow, title = YearTokenCopy.TITLE, caption = status, captionTag = YearTokenTags.status(id), live = true, stack = true) {
            val idle = !y.busy(id) && (flow == null || flow.step == YearTokenStep.Success || flow.step == YearTokenStep.Error)
            when {
                removing || pasting || !idle -> Unit
                token != null && !replacing -> {
                    YearKey(YearTokenCopy.REPLACE, tr("Replace the one-year token of {title}", "title" to title), YearTokenTags.replace(id)) { y.askReplace(id) }
                    YearKey(YearTokenCopy.REMOVE, tr("Remove the one-year token of {title}", "title" to title), YearTokenTags.remove(id)) { y.askRemove(id) }
                }
                else -> {
                    YearKey(YearTokenCopy.MAKE, tr("Make a one-year token for {title}", "title" to title), YearTokenTags.make(id)) { y.start(id) }
                    YearKey(YearTokenCopy.PASTE, tr("Paste a one-year token for {title}", "title" to title), YearTokenTags.paste(id)) { y.openPaste(id) }
                    if (replacing) YearKey(YearTokenCopy.CANCEL, tr("Cancel replacing the token of {title}", "title" to title), YearTokenTags.dismiss(id)) { y.dismiss(id) }
                }
            }
        }
        if (flow == null && !removing && (token == null || replacing || pasting)) {
            Text(
                YearTokenCopy.EXPLAIN,
                color = t.muted,
                style = settingsText(LocalTetherTypography.current.ui, 12f, 400, lineHeight = 1.6f),
                modifier = Modifier.testTag(YearTokenTags.explain(id)).padding(bottom = 12.dp),
            )
        }
        if (removing) {
            CardRow(narrow = narrow, title = YearTokenCopy.REMOVE, caption = AnnotatedString(YearTokenCopy.removeQuestion(title)), stack = true) {
                YearKey(YearTokenCopy.CONFIRM_REMOVE, tr("Confirm removing the token of {title}", "title" to title), YearTokenTags.confirmRemove(id)) { y.remove(id) }
                YearKey(YearTokenCopy.KEEP, tr("Keep the token of {title}", "title" to title), YearTokenTags.dismiss(id)) { y.dismiss(id) }
            }
        }
        if (pasting) PasteRows(id, title, y, narrow)
        flow?.let { FlowRows(id, title, it, y, narrow, opener) }
        y.lines[id]?.let { NoteLine(AccountsLine(it, error = true), YearTokenTags.line(id)) }
    }
}

@Composable
private fun PasteRows(id: String, title: String, y: ClaudeYearTokenController, narrow: Boolean) {
    CardRow(narrow = narrow, title = YearTokenCopy.TOKEN, caption = AnnotatedString(""), stack = true) {
        YearField(y.pasted, y::editPaste, tr("{title} one-year token", "title" to title), YearTokenTags.token(id), narrow, secret = true, onDone = { y.paste(id) }, modifier = Modifier.weight(1f))
    }
    CardRow(narrow = narrow, title = YearTokenCopy.MADE_ON, caption = AnnotatedString(""), stack = true) {
        YearField(y.madeOn, { y.madeOn = it }, tr("Day the token of {title} was made", "title" to title), YearTokenTags.madeOn(id), narrow, secret = false, onDone = { y.paste(id) }, modifier = Modifier.weight(1f))
        YearKey(YearTokenCopy.SAVE, tr("Save the token of {title}", "title" to title), YearTokenTags.save(id), enabled = y.pasted.isNotBlank()) { y.paste(id) }
        YearKey(YearTokenCopy.CANCEL, tr("Cancel pasting a token for {title}", "title" to title), YearTokenTags.dismiss(id)) { y.dismiss(id) }
    }
}

@Composable
private fun FlowRows(id: String, title: String, flow: YearTokenPanel, y: ClaudeYearTokenController, narrow: Boolean, opener: LoginLinkOpener) {
    var unopened by remember(flow.link) { mutableStateOf(false) }
    val done = flow.step == YearTokenStep.Success || flow.step == YearTokenStep.Error
    val words = when (flow.step) {
        YearTokenStep.Starting -> YearTokenCopy.STARTING
        YearTokenStep.PendingUrl -> if (flow.link == null) YearTokenCopy.WAITING else YearTokenCopy.PASTE_CODE
        YearTokenStep.AwaitingCode -> YearTokenCopy.PASTE_CODE
        YearTokenStep.Checking -> YearTokenCopy.CHECKING
        YearTokenStep.ConfirmAccount -> flow.message?.takeIf { it.isNotEmpty() }?.let(::serverSentence) ?: YearTokenCopy.OTHER_ACCOUNT
        YearTokenStep.Success -> YearTokenCopy.SAVED
        YearTokenStep.Error -> flow.message?.let(::serverSentence) ?: YearTokenCopy.FAILED
    }
    val asking = flow.step == YearTokenStep.PendingUrl || flow.step == YearTokenStep.AwaitingCode
    Column(Modifier.fillMaxWidth().testTag(YearTokenTags.flow(id))) {
        CardRow(narrow = narrow, title = YearTokenCopy.SETUP, caption = AnnotatedString(words), live = true, stack = flow.step == YearTokenStep.ConfirmAccount) {
            if (flow.step == YearTokenStep.ConfirmAccount) {
                YearKey(YearTokenCopy.USE_ANYWAY, tr("Use this token for {title} anyway", "title" to title), YearTokenTags.anyway(id), enabled = !y.busy(id)) { y.confirm(id) }
            }
            if (done) {
                YearKey(YearTokenCopy.CLOSE, tr("Close the token setup of {title}", "title" to title), YearTokenTags.cancel(id)) { y.closeFlow(id) }
            } else {
                YearKey(YearTokenCopy.CANCEL, tr("Cancel the token setup of {title}", "title" to title), YearTokenTags.cancel(id)) { y.cancel(id) }
            }
        }
        val link = flow.link
        if (asking && link != null) {
            val caption = if (link.web) ClaudeAccountsCopy.openCaption(link.shownHost) else ClaudeAccountsCopy.OPEN_CAPTION_WEB
            CardRow(narrow = narrow, title = ClaudeAccountsCopy.OPEN_TITLE, caption = AnnotatedString(caption)) {
                YearKey(ClaudeAccountsCopy.OPEN, tr("Open the token link in the browser"), YearTokenTags.open(id)) { unopened = !opener.open(link) }
            }
            if (!link.anthropic) NoteLine(AccountsLine(ClaudeAccountsCopy.NOT_ANTHROPIC, error = true), YearTokenTags.open(id) + ":not-anthropic")
            if (unopened) NoteLine(AccountsLine(if (link.web) ClaudeAccountsCopy.LINK_UNOPENED else ClaudeAccountsCopy.LINK_UNOPENED_APP, error = true), YearTokenTags.open(id) + ":unopened")
        }
        if (asking && link == null && flow.linkRefused) {
            NoteLine(AccountsLine(ClaudeAccountsCopy.LINK_REFUSED, error = true), YearTokenTags.open(id) + ":refused")
        }
        if (flow.step == YearTokenStep.AwaitingCode || (flow.step == YearTokenStep.PendingUrl && link != null)) {
            CardRow(narrow = narrow, title = ClaudeAccountsCopy.CODE_TITLE, caption = AnnotatedString(ClaudeAccountsCopy.CODE_CAPTION), stack = true) {
                val code = y.codes[id].orEmpty()
                YearField(code, { y.editCode(id, it) }, tr("{title} token code", "title" to title), YearTokenTags.code(id), narrow, secret = false, onDone = { y.submitCode(id) }, modifier = Modifier.weight(1f))
                YearKey(YearTokenCopy.SUBMIT, tr("Submit the code"), YearTokenTags.submit(id), enabled = !y.busy(id) && code.isNotBlank()) { y.submitCode(id) }
            }
        }
    }
}

@Composable
private fun YearKey(label: String, description: String, tag: String, enabled: Boolean = true, onClick: () -> Unit) {
    TetherKey(
        onClick = onClick,
        enabled = enabled,
        classes = KeyClasses.ButtonSecondary,
        label = label,
        contentDescription = description,
        modifier = Modifier.testTag(tag),
    )
}

/**
 * A field of the token part. [secret]: masked like a password field, no copy or cut, no autofill (so
 * nothing is offered to be saved) and nothing for the keyboard to learn.
 */
@Composable
private fun YearField(
    value: String,
    onChange: (String) -> Unit,
    description: String,
    tag: String,
    narrow: Boolean,
    secret: Boolean,
    onDone: () -> Unit,
    modifier: Modifier,
) {
    val t = LocalTetherTokens.current
    var focused by remember { mutableStateOf(false) }
    val style = serverFieldStyle(narrow)
    NoCopyScope(secret) { guard ->
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = style.copy(color = t.ink),
            cursorBrush = SolidColor(t.violet),
            visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(
                keyboardType = if (secret) KeyboardType.Password else KeyboardType.Text,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            modifier = guard
                .then(modifier)
                .testTag(tag)
                .semantics {
                    contentDescription = description
                    if (secret) {
                        password()
                        contentDataType = ContentDataType.None
                    }
                }
                .onFocusChanged { focused = it.isFocused },
            decorationBox = { inner -> ServerFieldBox(true, focused, style, null, inner) },
        )
    }
}
