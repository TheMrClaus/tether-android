package com.tether.app.ui.chat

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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tether.app.client.PromptSuggestionCopy
import com.tether.app.ui.components.CssBorder
import com.tether.app.ui.components.cssSurface
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import com.tether.app.ui.theme.TetherDimens

internal const val PROMPT_SUGGESTION_CHIP_TAG = "chat-suggestion-chip"

/** The chip's accessible name: the web's "Use suggestion" key plus the text it would put in the box (chat-view.tsx's hidden hint carries the text too). */
internal fun promptSuggestionChipDescription(text: String): String = "${PromptSuggestionCopy.CHIP_LABEL}: $text"

/**
 * v188 (W118 SUGGEST-1): the tap-to-use chip, the well's first row (a phone has no Tab). [text] is the CLI's suggested next message;
 * a tap calls [onUse] (the composer puts the text in the field and never sends it). 44dp tall at least (the web's
 * `.chat-suggestion-chip`: min-height 44px, `--line` border, radius-md, muted ink), the text up to two lines.
 */
@Composable
internal fun PromptSuggestionChipRow(text: String, onUse: () -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Box(Modifier.fillMaxWidth().padding(start = 10.dp, top = 10.dp, end = 10.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .heightIn(min = TetherDimens.touchTargetDp)
                .cssSurface(RoundedCornerShape(t.radiusMd), background = t.graphiteRaised, border = CssBorder(1.dp, t.line))
                .clickable(role = Role.Button, onClick = onUse)
                .semantics(mergeDescendants = true) { contentDescription = promptSuggestionChipDescription(text) }
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .testTag(PROMPT_SUGGESTION_CHIP_TAG),
        ) {
            Icon(TetherIcons.TextQuote, contentDescription = null, tint = t.muted, modifier = Modifier.size(16.dp))
            Column(Modifier.weight(1f, fill = false)) {
                Text(
                    PromptSuggestionCopy.CHIP_LABEL,
                    style = type.chatBody.copy(fontSize = 11.sp, fontWeight = FontWeight(650), lineHeight = 1.2.em),
                    color = t.muted,
                    maxLines = 1,
                    softWrap = false,
                )
                Text(
                    text,
                    style = type.chatBody.copy(fontSize = 13.sp, lineHeight = 1.25.em),
                    color = t.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
