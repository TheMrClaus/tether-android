package com.tether.app.ui.settings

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.tether.app.client.ClientIpCopy
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.components.cssSurface
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography

/** Tags of the sign-in-limits warning (shared by Settings > Client IP source and Blocked addresses). */
object ClientIpWarningTags {
    const val Box = "client-ip-warning"
    const val Fix = "client-ip-warning-fix"
    const val FixText = "client-ip-warning-fix-text"
}

/**
 * The sign-in-limits warning (web client-ip-confirm.tsx:107-125 `ClientIpWarning`; globals.css:3224-3233 and
 * studio.css:822-831): the attention box (14 x 16dp, 8dp radius, 13/1.6 `attentionInk`, a polite status),
 * a `TriangleAlert` 15dp in `warning` (top-aligned, 8dp gap), [ClientIpCopy.NO_VISITOR_ADDRESS], then the
 * "See how to fix it" disclosure: a 44dp tap target, `ink` 630, underlined, opening the fix line for [mode]
 * 4dp below (wraps anywhere, backtick parts as code). [open] is only the INITIAL state; the operator toggles
 * from there (the web's `<details open>`).
 */
@Composable
internal fun ClientIpWarning(mode: String?, modifier: Modifier = Modifier, open: Boolean = false) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    var expanded by remember(open) { mutableStateOf(open) }
    val body = settingsText(type.ui, 13f, 400, lineHeight = 1.6f)
    Row(
        modifier
            .testTag(ClientIpWarningTags.Box)
            .fillMaxWidth()
            .cssSurface(RoundedCornerShape(8.dp), t.attentionBg, null, emptyList())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(TetherIcons.TriangleAlert, contentDescription = null, tint = t.warning, modifier = Modifier.padding(top = 1.3.dp).size(15.dp))
        Column(Modifier.weight(1f)) {
            Text(
                ClientIpCopy.NO_VISITOR_ADDRESS,
                color = t.attentionInk,
                style = body,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            Box(
                Modifier
                    .testTag(ClientIpWarningTags.Fix)
                    .heightIn(min = 44.dp)
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .semantics { stateDescription = if (expanded) tr("Expanded") else tr("Collapsed") },
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    tr("See how to fix it"),
                    color = t.ink,
                    style = settingsText(type.ui, 13f, 630, lineHeight = 1.6f),
                    textDecoration = TextDecoration.Underline,
                )
            }
            if (expanded) {
                val code = SpanStyle(fontFamily = type.mono)
                val text = buildAnnotatedString {
                    for (span in ClientIpCopy.spans(ClientIpCopy.fix(mode))) {
                        if (span.code) withStyle(code) { append(span.text) } else append(span.text)
                    }
                }
                Text(
                    text,
                    color = t.attentionInk,
                    style = body,
                    modifier = Modifier.padding(top = 4.dp).testTag(ClientIpWarningTags.FixText),
                )
            }
        }
    }
}
