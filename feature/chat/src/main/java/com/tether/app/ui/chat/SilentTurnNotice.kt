package com.tether.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.silentNoticeText
import com.tether.app.ui.components.TetherKey
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import com.tether.app.ui.theme.TetherTypography
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private fun rem(r: Float): TextUnit = (r * TetherTypography.SP_PER_REM).sp

internal const val SILENT_TURN_TAG = "silent-turn-notice"
internal const val SILENT_TURN_STOP_TAG = "silent-turn-stop"

/**
 * `components/silent-turn-notice.tsx`: a running turn with no engine output for 30 minutes or more, above the
 * composer. Nothing is stopped by it; [onStop] (null = no key) is the composer's ordinary Stop, with its guard: a press that
 * began before [stopIdentity] (the session and the turn) changed is dropped, and while [stopLock] says why it cannot send,
 * the key is off and TalkBack reads the reason.
 * [since] is a server time of day, so it is read against the device's time of day ([wallClock]), as the web
 * and the Overview card do. The transcript's event-anchored clock restarts at the row's `updatedAt`, which in a
 * silent turn is about [since], so it would read 30 minutes for a turn silent for hours.
 */
@Composable
internal fun SilentTurnNotice(
    since: Long,
    onStop: (() -> Unit)?,
    modifier: Modifier = Modifier,
    stopLock: String? = null,
    stopIdentity: Any = Unit,
    wallClock: () -> Long = System::currentTimeMillis,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val clock by rememberUpdatedState(wallClock)
    var now by remember(since) { mutableLongStateOf(wallClock()) }
    LaunchedEffect(since) {
        while (true) {
            delay(60_000)
            now = clock()
        }
    }
    val card = RoundedCornerShape(t.css.rMd)
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = t.css.spaceSm)
            .background(t.css.bgPanel, card)
            .border(1.dp, t.css.border, card)
            .padding(horizontal = t.css.spaceMd, vertical = t.css.spaceSm)
            .testTag(SILENT_TURN_TAG),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm),
    ) {
        Icon(TetherIcons.Clock, contentDescription = null, tint = t.css.inkMuted, modifier = Modifier.size(14.dp))
        Text(
            silentNoticeText(since, now),
            style = TextStyle(fontFamily = type.body.fontFamily, fontSize = rem(0.82f)),
            color = t.css.inkMuted,
            modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (onStop != null) StaleTapGuard(stopIdentity) { guard ->
            val description = tr("Stop the current turn")
            TetherKey(
                onClick = { if (stopLock == null) onStop() },
                label = tr("Stop"),
                enabled = stopLock == null,
                contentDescription = if (stopLock == null) description else tr("{description}, unavailable: {lock}", "description" to description, "lock" to stopLock),
                modifier = guard.testTag(SILENT_TURN_STOP_TAG),
            )
        }
    }
}
