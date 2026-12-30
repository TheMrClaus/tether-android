package com.tether.app.ui.video

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import kotlinx.coroutines.delay

/**
 * Play / pause, the place in the clip and a seek bar, drawn in the caller's own window. The platform
 * [android.widget.MediaController] is a window of its own, and while it is held (a paused or ended clip)
 * it sat over a full-screen viewer and the viewer's Close could not be pressed on a device; nothing
 * here is a window, so everything around it stays reachable. Reads and drives [VideoPlayer.control].
 */
@Composable
fun VideoControlBar(
    player: VideoPlayer,
    modifier: Modifier = Modifier,
    /** A mute key after the times. */
    showMute: Boolean = false,
    /** A full screen key at the end, when the caller has a full screen; [fullscreen] says which way it goes. */
    onFullscreen: (() -> Unit)? = null,
    fullscreen: Boolean = false,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val control = player.control
    var position by remember(player) { mutableIntStateOf(control.currentPosition) }
    var duration by remember(player) { mutableIntStateOf(control.duration) }
    var dragging by remember(player) { mutableFloatStateOf(-1f) }
    val playing = player.playing
    // The place only moves while it plays: one read when it stops, a few a second while it goes.
    LaunchedEffect(player, playing) {
        // An ended clip reads a place of 0 for an instant: right after play stopped, a 0 over a place we had
        // just seen is that, not a seek to the start, so the last place stays.
        val now = control.currentPosition
        position = if (!playing && now == 0 && position > 0) position else now
        duration = control.duration
        while (playing) {
            delay(250)
            position = control.currentPosition
            duration = control.duration
        }
    }
    val shown = if (dragging >= 0f) (dragging * duration).toInt() else position
    Row(
        modifier
            .fillMaxWidth()
            .background(t.scrim.copy(alpha = 0.92f))
            .padding(horizontal = t.css.spaceSm),
        horizontalArrangement = Arrangement.spacedBy(t.css.spaceXs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(t.radiusSm))
                .clickable(role = Role.Button) { if (playing) control.pause() else control.start() }
                .semantics { contentDescription = if (playing) tr("Pause") else tr("Play") }
                .testTag("video-play-pause"),
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (playing) TetherIcons.Pause else TetherIcons.Play, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
        Text(clock(shown), style = TextStyle(fontFamily = type.mono, fontSize = 11.52.sp), color = Color.White)
        SeekBar(
            fraction = if (duration > 0) (shown.toFloat() / duration).coerceIn(0f, 1f) else 0f,
            buffered = (control.bufferPercentage / 100f).coerceIn(0f, 1f),
            onSeek = { f, done ->
                dragging = if (done) -1f else f
                if (done && duration > 0) {
                    control.seekTo((f * duration).toInt())
                    position = (f * duration).toInt()
                }
            },
            modifier = Modifier.weight(1f),
        )
        Text(clock(duration), style = TextStyle(fontFamily = type.mono, fontSize = 11.52.sp), color = Color.White)
        if (showMute) {
            val muted = player.muted
            BarKey(if (muted) TetherIcons.VolumeX else TetherIcons.Volume2, if (muted) tr("Unmute") else tr("Mute"), "video-mute") { player.mute(!muted) }
        }
        if (onFullscreen != null) {
            BarKey(if (fullscreen) TetherIcons.Minimize2 else TetherIcons.Maximize2, if (fullscreen) tr("Exit full screen") else tr("Full screen"), "video-fullscreen", onFullscreen)
        }
    }
}

@Composable
private fun BarKey(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, tag: String, onClick: () -> Unit) {
    val t = LocalTetherTokens.current
    Box(
        Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(t.radiusSm))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun SeekBar(fraction: Float, buffered: Float, onSeek: (Float, Boolean) -> Unit, modifier: Modifier) {
    val t = LocalTetherTokens.current
    var width by remember { mutableIntStateOf(1) }
    val inset = with(androidx.compose.ui.platform.LocalDensity.current) { 8.dp.toPx() }
    // The track runs between two insets so the knob never spills over the time labels beside it.
    fun at(x: Float): Float = ((x - inset) / (width - 2 * inset).coerceAtLeast(1f)).coerceIn(0f, 1f)
    Box(
        modifier
            .height(44.dp)
            .semantics { contentDescription = tr("Seek") }
            .testTag("video-seek")
            .onSizeChanged { width = it.width.coerceAtLeast(1) }
            .pointerInput(Unit) {
                detectTapGestures { p -> onSeek(at(p.x), true) }
            }
            .pointerInput(Unit) {
                var last = 0f
                detectDragGestures(
                    onDragStart = { p: Offset -> last = at(p.x); onSeek(last, false) },
                    onDragEnd = { onSeek(last, true) },
                    onDragCancel = { onSeek(last, true) },
                ) { change, _ ->
                    last = at(change.position.x)
                    onSeek(last, false)
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(20.dp)) {
            val y = size.height / 2f
            val h = 3.dp.toPx()
            val r = androidx.compose.ui.geometry.CornerRadius(h / 2f)
            val track = (size.width - 2 * inset).coerceAtLeast(1f)
            drawRoundRect(Color.White.copy(alpha = 0.25f), Offset(inset, y - h / 2f), androidx.compose.ui.geometry.Size(track, h), r)
            drawRoundRect(Color.White.copy(alpha = 0.45f), Offset(inset, y - h / 2f), androidx.compose.ui.geometry.Size(track * buffered, h), r)
            drawRoundRect(t.accent, Offset(inset, y - h / 2f), androidx.compose.ui.geometry.Size(track * fraction, h), r)
            drawCircle(t.accent, 6.dp.toPx(), Offset(inset + track * fraction, y))
        }
    }
}

/** `m:ss` (`h:mm:ss` from an hour). */
internal fun clock(ms: Int): String {
    val total = (ms.coerceAtLeast(0) + 500) / 1000
    val h = total / 3600
    val m = total % 3600 / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
