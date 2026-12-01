package com.tether.app.ui.chat

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tether.app.ui.components.CssBorder
import com.tether.app.ui.components.cssSurface
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.text.copyExact
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import kotlinx.coroutines.delay

/** W10c-A: the clipboard write behind a message's Copy key; false when it fails. Tests inject their own. */
internal fun interface MessageCopier { fun copy(text: String): Boolean }

internal val LocalMessageCopier = staticCompositionLocalOf<MessageCopier?> { null }

internal const val MESSAGE_FOOTER_TAG = "message-footer"
internal const val MESSAGE_COPY_TAG = "message-copy"
internal const val MESSAGE_COPY_CHIP_TAG = "message-copy-chip"
internal const val MESSAGE_COPY_DESCRIPTION = "Copy message"
internal const val MESSAGE_COPIED = "Copied"
internal const val MESSAGE_COPY_FAILED = "Copy failed"
internal const val MESSAGE_COPIED_MS = 1500L
internal const val MESSAGE_COPY_FAILED_MS = 2000L

/** Copy's visual (<= the time text's height) and its touch box (S6: 44dp); the box adds no layout height. */
internal val MessageCopyVisual = 16.dp
internal val MessageCopyTouch = 44.dp

private enum class CopyState { Idle, Copied, Failed }

/**
 * W10c-A: `.chat-msg-footer` under the bubble's own side. User: [Copy][time] at the end; agent: [time][Copy] at the start.
 * [copyText] is the STORED message text (null or blank: no Copy). The row is exactly the time text's height.
 */
@Composable
internal fun MessageFooter(label: String, ink: Color, userSide: Boolean, copyText: String?) {
    val type = LocalTetherTypography.current
    Spacer(Modifier.height(3.2.dp))
    val time: @Composable () -> Unit = {
        Text(label, style = type.timestamp, color = ink, textAlign = TextAlign.End, modifier = Modifier.alpha(0.55f))
    }
    val copy = !copyText.isNullOrBlank()
    Row(
        Modifier.fillMaxWidth().testTag(MESSAGE_FOOTER_TAG),
        horizontalArrangement = if (userSide) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (userSide) {
            if (copy) { MessageCopyButton(copyText!!, userSide = true); Spacer(Modifier.width(12.dp)) }
            time()
        } else {
            time()
            if (copy) { Spacer(Modifier.width(12.dp)); MessageCopyButton(copyText!!, userSide = false) }
        }
    }
}

@Composable
private fun MessageCopyButton(text: String, userSide: Boolean) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val context = LocalContext.current
    val copier = LocalMessageCopier.current ?: remember(context) { MessageCopier { s -> copyExact(context, s, notices = null, raw = s, label = "message") } }
    var state by remember { mutableStateOf(CopyState.Idle) }
    var press by remember { mutableStateOf(0) }
    LaunchedEffect(press) {
        if (press == 0) return@LaunchedEffect
        delay(if (state == CopyState.Failed) MESSAGE_COPY_FAILED_MS else MESSAGE_COPIED_MS)
        state = CopyState.Idle
    }
    DisableSelection {
        // The layout box is the visual's size; the 44dp touch box overflows it, centred (no height added).
        Box(Modifier.size(MessageCopyVisual), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .wrapContentSize(Alignment.Center, unbounded = true)
                    .size(MessageCopyTouch)
                    .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button) {
                        state = if (copier.copy(text)) CopyState.Copied else CopyState.Failed
                        press++
                    }
                    .testTag(MESSAGE_COPY_TAG)
                    .semantics {
                        contentDescription = MESSAGE_COPY_DESCRIPTION
                        stateDescription = when (state) { CopyState.Idle -> ""; CopyState.Copied -> MESSAGE_COPIED; CopyState.Failed -> MESSAGE_COPY_FAILED }
                        liveRegion = LiveRegionMode.Polite
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    when (state) { CopyState.Idle -> TetherIcons.Copy; CopyState.Copied -> TetherIcons.Check; CopyState.Failed -> TetherIcons.X },
                    contentDescription = null,
                    tint = when (state) { CopyState.Idle -> t.muted; CopyState.Copied -> t.running; CopyState.Failed -> t.danger },
                    modifier = Modifier.size(MessageCopyVisual),
                )
            }
            if (state != CopyState.Idle) {
                val failed = state == CopyState.Failed
                // Beside the key, out of the row's layout: agent to the right, user inward (left).
                Box(
                    Modifier
                        .wrapContentSize(if (userSide) Alignment.CenterEnd else Alignment.CenterStart, unbounded = true)
                        .offset(x = if (userSide) -(MessageCopyVisual + 4.dp) else MessageCopyVisual + 4.dp),
                ) {
                    Text(
                        if (failed) MESSAGE_COPY_FAILED else MESSAGE_COPIED,
                        style = type.chatBody.copy(fontSize = 10.88.sp, fontWeight = FontWeight(600), lineHeight = 1.25.em),
                        color = if (failed) t.danger else t.running,
                        softWrap = false,
                        modifier = Modifier
                            .cssSurface(RoundedCornerShape(t.radiusSm), background = t.keyFace, border = CssBorder(1.dp, t.keySide))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                            .testTag(MESSAGE_COPY_CHIP_TAG),
                    )
                }
            }
        }
    }
}
