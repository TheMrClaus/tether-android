package com.tether.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.onFocusChanged
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.serverSentence
import com.tether.app.ui.components.focusRing
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tether.app.client.ForkActions
import com.tether.app.ui.components.SpinningIcon
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import com.tether.app.ui.theme.TetherTypography

const val FORKING_HOLD_TAG = "fork-status-hold"
const val FORK_FAILED_HOLD_TAG = "fork-failed-hold"
const val FORK_AGAIN_TAG = "fork-again"

/** chat-view.tsx :5361-5368: the hold while this device's fork of THIS session is being made. */
val FORKING_LEAD: String get() = tr("Forking…")
val FORKING_BODY: String get() = tr("The new session opens when it is ready.")

/** The `.chat-hold` frame (globals.css :7437-7443): a bordered raised row above the well. */
@Composable
private fun Modifier.chatHold(): Modifier {
    val t = LocalTetherTokens.current
    val shape = RoundedCornerShape(t.radiusMd)
    return this.fillMaxWidth().padding(bottom = 8.dp)
        .background(t.graphiteRaised, shape).border(1.dp, t.lineStrong, shape)
        .padding(horizontal = 12.dp, vertical = 8.dp)
}

@Composable
private fun holdText(): TextStyle {
    val type = LocalTetherTypography.current
    return TextStyle(
        fontFamily = type.body.fontFamily,
        fontSize = (0.8f * TetherTypography.SP_PER_REM).sp,
        lineHeight = (0.8f * 1.45f * TetherTypography.SP_PER_REM).sp,
    )
}

/** chat-view.tsx :5361 `forkingHere`: this device's fork in flight is of THIS session (the fork's source), not another's. */
fun forkingHereOf(state: com.tether.app.client.ForkState, sessionId: String?): Boolean =
    sessionId != null && state.pending?.sessionId == sessionId

/** W110 U2 (chat-view.tsx :5361-5368): "Forking… The new session opens when it is ready." The source's composer stays usable. */
@Composable
fun ForkingHold(modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    Row(
        modifier.chatHold().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }.testTag(FORKING_HOLD_TAG),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm),
    ) {
        SpinningIcon(TetherIcons.Loader, tint = t.muted, size = 15.dp, modifier = Modifier.padding(top = 2.dp))
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(FORKING_LEAD) }
                append(' ').append(FORKING_BODY)
            },
            style = holdText(),
            color = t.ink,
        )
    }
}

/**
 * W110 U2 (chat-view.tsx :5369-5376): the native fork was refused; the copied history stays readable and "Fork again" re-arms this
 * same session ([onForkAgain] null = a server below 183: the text shows, no key). The key stays enabled after a press, as the web's.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ForkFailedHold(reason: String?, onForkAgain: (() -> Unit)?, forkAgainFocus: FocusRequester, modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    FlowRow(
        modifier.chatHold().testTag(FORK_FAILED_HOLD_TAG),
        verticalArrangement = Arrangement.Center,
        horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(TetherIcons.GitFork, contentDescription = null, tint = t.danger, modifier = Modifier.size(15.dp))
        Text(ForkActions.forkFailedText(reason?.let(::serverSentence)), style = holdText(), color = t.ink, modifier = Modifier.weight(1f))
        if (onForkAgain != null) {
            val shape = RoundedCornerShape(t.css.rMd)
            var focused by remember { mutableStateOf(false) }
            Box(
                Modifier.heightIn(min = 44.dp)
                    .focusRing(focused, shape, t.accent) // globals.css:11623 `.fork-again:focus-visible`: 2px accent, 2px offset
                    .background(t.accent, shape).border(1.dp, t.accent, shape)
                    .onFocusChanged { focused = it.hasFocus }
                    // ONE focus target (ta-opy0): clickable is it. A bare focusable() beside it was a second Tab stop (the ring on the
                    // first, Enter only on the second). canFocus keeps a programmatic focus landing in touch mode too, as the web's button.focus().
                    .focusRequester(forkAgainFocus).focusProperties { canFocus = true }
                    .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onForkAgain) // no hover/press fill: the web's .fork-again changes only its outline on focus (globals.css:11623)
                    .padding(horizontal = 14.dp)
                    .testTag(FORK_AGAIN_TAG),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    tr("Fork again"),
                    color = t.accentInk,
                    style = TextStyle(fontFamily = type.body.fontFamily, fontWeight = FontWeight.SemiBold, fontSize = (0.8125f * TetherTypography.SP_PER_REM).sp),
                )
            }
        }
    }
}
