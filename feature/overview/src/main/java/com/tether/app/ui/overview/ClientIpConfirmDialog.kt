package com.tether.app.ui.overview

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tether.app.client.ClientIpCopy
import com.tether.app.client.ClientIpModel
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.components.CssBorder
import com.tether.app.ui.components.KeyClasses
import com.tether.app.ui.components.TetherDialog
import com.tether.app.ui.components.TetherDialogText
import com.tether.app.ui.components.TetherKey
import com.tether.app.ui.components.cssSurface
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography

/**
 * The "Confirm how visitors arrive." dialog (web client-ip-confirm.tsx:132-301, `surface="dialog"`, opened from the
 * Overview question). The pure model is [ClientIpModel]. "Not now" (and Back, and a tap outside) closes and sends nothing;
 * the primary button is the only thing that saves, and it is off until the answer is ready.
 */
@Composable
internal fun ClientIpConfirmDialog(
    detection: ClientIpModel.Detection,
    answer: ClientIpModel.Answer,
    onAnswer: (ClientIpModel.Answer) -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
) {
    val variant = ClientIpModel.variant(detection, answer)
    val showList = variant != ClientIpModel.Variant.Confirm
    TetherDialog(
        onDismiss = onDismiss,
        title = tr("Confirm how visitors arrive."),
        footer = {
            TetherKey(onClick = onDismiss, classes = KeyClasses.ButtonSecondary, label = tr("Not now"), modifier = Modifier.testTag(ClientIpTags.NotNow))
            TetherKey(
                onClick = onSave,
                classes = KeyClasses.ButtonPrimary,
                label = ClientIpModel.primaryLabel(variant),
                enabled = ClientIpModel.answerReady(answer),
                modifier = Modifier.testTag(ClientIpTags.Primary),
            )
        },
    ) {
        Column(Modifier.testTag(ClientIpTags.Dialog), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Intro(variant, detection)
            if (variant == ClientIpModel.Variant.Confirm) {
                TetherKey(
                    onClick = { onAnswer(answer.copy(editing = true)) },
                    classes = KeyClasses.ButtonSecondary,
                    label = tr("No, change it"),
                    modifier = Modifier.testTag(ClientIpTags.NoChange),
                )
            }
            if (showList) {
                ChoiceList(answer, onAnswer)
                if (answer.source == "custom") HeaderField(answer.header) { onAnswer(answer.copy(header = it)) }
            }
            Details(answer)
        }
    }
}

@Composable
private fun Intro(variant: ClientIpModel.Variant, detection: ClientIpModel.Detection) {
    val t = LocalTetherTokens.current
    val bold = SpanStyle(fontWeight = FontWeight(700), color = t.white)
    val text = buildAnnotatedString {
        when (variant) {
            ClientIpModel.Variant.Confirm -> {
                val direct = detection.suggestedSource == "none"
                // One whole sentence each; the bold word goes where the translation puts its placeholder.
                val (slot, sentence) = if (direct) {
                    "{directly}" to tr("Visitors reach Tether {directly}.")
                } else {
                    "{proxy}" to tr("Visitors reach Tether through {proxy}.")
                }
                append(sentence.substringBefore(slot))
                withStyle(bold) { append(if (direct) tr("directly") else ClientIpModel.proxyLabel(detection.suggestedSource)) }
                append(sentence.substringAfter(slot, ""))
                append(tr(" Tether will use each visitor's own address, so one person's failed sign-ins don't affect anyone else."))
            }
            ClientIpModel.Variant.Found -> append(tr("Tether can see a proxy in front of it, but not which one. Pick it below so each visitor gets their own limit."))
            else -> append(tr("Tether can't tell how visitors reach it. If Cloudflare, a web server, or another proxy sits in front of it, pick it below. If Tether is reached directly, choose \"Nothing\"."))
        }
    }
    // `.confirm-dialog p` keeps its own 12dp top margin on top of the body's 12dp gap (studio.css:762).
    TetherDialogText(text, Modifier.padding(top = 12.dp))
    if (variant == ClientIpModel.Variant.Confirm) TetherDialogText(tr("Is that right?"), Modifier.padding(top = 12.dp))
}

@Composable
private fun ChoiceList(answer: ClientIpModel.Answer, onAnswer: (ClientIpModel.Answer) -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            tr("How do visitors reach Tether?"),
            style = css(type.ui, 0.8125f, 700),
            color = t.ink,
            modifier = Modifier.padding(bottom = 4.dp).semantics { heading() },
        )
        for (choice in ClientIpCopy.CHOICES) {
            val selected = answer.source == choice.value
            Row(
                Modifier
                    .testTag(ClientIpTags.choice(choice.value))
                    .fillMaxWidth()
                    .cssSurface(
                        RoundedCornerShape(10.dp),
                        if (selected) t.violetWash else t.graphite,
                        CssBorder(1.dp, if (selected) t.violetStrong else t.line),
                    )
                    .selectable(selected = selected, role = Role.RadioButton) { onAnswer(answer.copy(source = choice.value)) }
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    Modifier
                        .padding(top = 1.dp)
                        .size(16.8.dp)
                        .border(1.5.dp, if (selected) t.violetStrong else t.lineStrong, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) Box(Modifier.size(8.4.dp).cssSurface(CircleShape, t.violetStrong))
                }
                Column(Modifier.weight(1f)) {
                    Text(choice.label, style = settingsLike(type.ui, 14f, 650), color = t.white)
                    Text(choice.instruction, style = settingsLike(type.ui, 12f, 400, 1.6f), color = t.muted, modifier = Modifier.padding(top = 6.4.dp))
                }
            }
        }
    }
}

private fun settingsLike(family: androidx.compose.ui.text.font.FontFamily, sp: Float, weight: Int, lineHeight: Float? = null) =
    css(family, sp / 16f, weight, lineHeight = lineHeight)

/** "Header your proxy adds": a text field with the three common names offered under it while it is focused (the web's datalist; a pick fills the field and saves nothing). */
@Composable
private fun HeaderField(value: String, onChange: (String) -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    var focused by remember { mutableStateOf(false) }
    val typed = value.trim()
    val suggestions = ClientIpCopy.HEADER_SUGGESTIONS.filter { it.startsWith(typed, ignoreCase = true) && !it.equals(typed, ignoreCase = true) }
    Column(Modifier.padding(top = 4.dp)) {
        Text(tr("Header your proxy adds"), style = settingsLike(type.ui, 13f, 650), color = t.ink, modifier = Modifier.padding(bottom = 8.dp))
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = settingsLike(type.ui, 16f, 400).copy(color = t.ink),
            cursorBrush = SolidColor(t.violetStrong),
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, capitalization = KeyboardCapitalization.None),
            modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }.testTag(ClientIpTags.Header),
            decorationBox = { inner ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .cssSurface(RoundedCornerShape(8.dp), t.graphite, CssBorder(1.dp, if (focused) t.violetStrong else t.lineStrong))
                        .padding(12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (value.isEmpty()) Text(ClientIpCopy.HEADER_PLACEHOLDER, style = settingsLike(type.ui, 16f, 400), color = t.faint)
                    inner()
                }
            },
        )
        if (focused && suggestions.isNotEmpty()) {
            Column(Modifier.fillMaxWidth().padding(top = 4.dp).cssSurface(RoundedCornerShape(8.dp), t.graphite, CssBorder(1.dp, t.line))) {
                for (name in suggestions) {
                    Box(
                        Modifier
                            .testTag(ClientIpTags.suggestion(name))
                            .fillMaxWidth()
                            .heightIn(min = 44.dp)
                            .clickable(role = Role.Button) { onChange(name) }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) { Text(name, style = css(type.mono, 0.82f, 500), color = t.ink) }
                }
            }
        }
        // `.confirm-dialog p`: muted (not the faint field note), 12sp, 8dp + the paragraph's 12dp margin under the input.
        Text(tr("Usually one of the three suggested."), style = settingsLike(type.ui, 12f, 400, 1.65f), color = t.muted, modifier = Modifier.padding(top = 20.dp))
    }
}

/** Technical details: a collapsed disclosure (no Nearest hop / headers seen / Pinned by rows: this surface has no request or env name). */
@Composable
private fun Details(answer: ClientIpModel.Answer) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    var open by remember { mutableStateOf(false) }
    val preferred = ClientIpCopy.preferredHeaders(answer.source, answer.header)
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(1.dp).cssSurface(RoundedCornerShape(0.dp), t.line))
        Row(
            Modifier
                .padding(top = 4.dp)
                .testTag(ClientIpTags.Details)
                .heightIn(min = 44.dp)
                .clickable(role = Role.Button, interactionSource = remember { MutableInteractionSource() }, indication = null) { open = !open }
                .semantics { stateDescription = if (open) tr("Expanded") else tr("Collapsed") },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(TetherIcons.ChevronRight, contentDescription = null, tint = t.muted, modifier = Modifier.size(14.dp).rotate(if (open) 90f else 0f))
            Text(tr("Technical details"), style = css(type.ui, 0.75f, 650), color = t.muted)
        }
        if (open) {
            Column(Modifier.testTag(ClientIpTags.DetailsBody), verticalArrangement = Arrangement.spacedBy(5.6.dp)) {
                val mono = css(type.mono, 0.72f, 400, lineHeight = 1.5f)
                if (preferred.isNotEmpty()) Text(tr("Header the chosen option reads: {preferred}", "preferred" to preferred), style = mono, color = t.muted)
                Text("nginx: ${ClientIpCopy.NGINX_REAL_IP_LINE}", style = mono, color = t.muted)
                Text(tr("Override: TETHER_TRUSTED_PROXY"), style = mono, color = t.muted)
            }
        }
    }
}
