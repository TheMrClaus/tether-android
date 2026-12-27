package com.tether.app.ui.settings

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.tether.app.client.ClientIpCopy
import com.tether.app.client.LabelText
import com.tether.app.client.ServerSetting
import com.tether.app.client.ServerSettingsPatch
import com.tether.app.client.ServerSettingsView
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.components.TetherSelect
import com.tether.app.ui.components.TetherSelectOption
import com.tether.app.ui.theme.LocalTetherTypography

/** Tags of the Client IP rows. */
object ClientIpSourceTags {
    const val Group = "client-ip-source-rows"
}

/** settings-dialog.tsx:2309-2312 and :128-190, :302-331: the copy words of the two rows. */
internal object ClientIpRowCopy {
    val TITLE: String get() = tr("Client IP source")
    val MANAGED: String get() = tr("Managed by environment.")
    val HEADER_TITLE: String get() = tr("Header name")
    val HEADER_DESCRIPTION: String get() = tr("The header your proxy adds with the visitor's address")
    val HEADER_PLACEHOLDER: String get() = ClientIpCopy.HEADER_PLACEHOLDER

    /** `source === "auto" ? "Detected on each request. Now: …." : the instruction` (backtick parts are code). */
    fun description(source: String, view: ServerSettingsView): String =
        if (source == "auto") tr("Detected on each request. Now: {signInLimitsFromStatus}.", "signInLimitsFromStatus" to ClientIpCopy.signInLimitsFromStatus(view.clientIpStatus)) else ClientIpCopy.instruction(source, settings = true)
}

/**
 * Settings > Server & integrations > Authentication, after Proxy token: the "Client IP source" select, its "Header name" field
 * (only while the STORED source is "custom") and the no-visitor-address warning (web settings-dialog.tsx:336-382, 3053).
 * Drawn only when the server's frame carries `clientIpSource` (a key absent from an older server draws no row). Read-only
 * when the environment pins the key or TETHER_TRUSTED_PROXY overrides it. Every write is the web's patch ([ServerSettingsPatch.clientIpSource],
 * [ServerSettingsPatch.clientIpHeader]) and goes to the server the frame came from.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ClientIpSourceRows(view: ServerSettingsView, binding: ServerSettingsBinding, narrow: Boolean) {
    if (!view.has(ServerSetting.ClientIpSource)) return
    val status = view.clientIpStatus
    val source = view.choice(ServerSetting.ClientIpSource).ifEmpty { "auto" }
    val sourceLocked = view.clientIpLocked(ServerSetting.ClientIpSource)
    val headerLocked = view.clientIpLocked(ServerSetting.ClientIpHeader)
    val focus = binding.clientIpFocus
    val bring = remember { BringIntoViewRequester() }
    LaunchedEffect(focus) { if (focus > 0) bring.bringIntoView() }
    Column(Modifier.fillMaxWidth().bringIntoViewRequester(bring).testTag(ClientIpSourceTags.Group)) {
        SettingsRow(
            kind = RowKind.Server,
            narrow = narrow,
            modifier = Modifier.testTag(ServerSettingsTags.row(ServerSetting.ClientIpSource)),
            text = { m ->
                SettingsRowText(
                    ClientIpRowCopy.TITLE,
                    if (sourceLocked) AnnotatedString(ClientIpRowCopy.MANAGED) else codeCaption(ClientIpRowCopy.description(source, view)),
                    m,
                    tip = ClientIpCopy.TOOLTIP,
                    locked = sourceLocked,
                )
            },
            control = { m ->
                Box(m) {
                    TetherSelect(
                        options = ClientIpCopy.SETTINGS_OPTIONS.map { TetherSelectOption(it.value, it.label) },
                        selectedValue = source,
                        onSelect = { binding.send(ServerSettingsPatch.clientIpSource(view, it.value)) },
                        enabled = !sourceLocked,
                        placeholder = LabelText.visibleValue(source),
                        contentDescription = ClientIpRowCopy.TITLE,
                        modifier = (if (LocalSettingsRowsStack.current) Modifier.fillMaxWidth(0.52f) else Modifier.maxWidthFraction(if (narrow) 0.52f else 0.50f))
                            .testTag(ServerSettingsTags.input(ServerSetting.ClientIpSource)),
                    )
                }
            },
        )
        if (source == "custom") {
            val shown = remember(view.text(ServerSetting.ClientIpHeader)) { LabelText.withoutHidden(view.text(ServerSetting.ClientIpHeader)) }
            SettingsRow(
                kind = RowKind.Server,
                narrow = narrow,
                modifier = Modifier.testTag(ServerSettingsTags.row(ServerSetting.ClientIpHeader)),
                text = { m ->
                    SettingsRowText(
                        ClientIpRowCopy.HEADER_TITLE,
                        AnnotatedString(if (headerLocked) ClientIpRowCopy.MANAGED else ClientIpRowCopy.HEADER_DESCRIPTION),
                        m,
                        locked = headerLocked,
                    )
                },
                control = { m ->
                    CommitField(
                        shown = shown,
                        label = ClientIpRowCopy.HEADER_TITLE,
                        tag = ServerSettingsTags.input(ServerSetting.ClientIpHeader),
                        enabled = !headerLocked,
                        narrow = narrow,
                        placeholder = ClientIpRowCopy.HEADER_PLACEHOLDER,
                        onCommit = { serverCommit(ServerSettingsPatch.clientIpHeader(view, it, shown), binding::send) },
                        modifier = m.serverInputWidth(narrow),
                    )
                },
            )
        }
        if (status?.noVisitorAddress == true) {
            ClientIpWarning(status.mode, Modifier.padding(top = 12.dp), open = focus > 0)
        }
    }
}

/** A caption whose backtick parts are code (client-ip-confirm.tsx:83-89 `ClientIpFixText`). */
@Composable
private fun codeCaption(text: String): AnnotatedString {
    val mono = LocalTetherTypography.current.mono
    return buildAnnotatedString {
        for (span in ClientIpCopy.spans(text)) if (span.code) withStyle(SpanStyle(fontFamily = mono)) { append(span.text) } else append(span.text)
    }
}
