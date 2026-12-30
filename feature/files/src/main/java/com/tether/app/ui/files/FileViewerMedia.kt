package com.tether.app.ui.files

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.components.Spinner
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.video.LocalVideoSurfaceEnabled
import com.tether.app.ui.video.PlaybackFocus
import com.tether.app.ui.video.VideoControlBar
import com.tether.app.ui.video.VideoPhase
import com.tether.app.ui.video.VideoPlayer
import com.tether.app.ui.video.VideoSurface

/** A video in the viewer sheet: the picture, and its controls under it. */
@Composable
internal fun VideoPanel(player: VideoPlayer, onFullscreen: () -> Unit) {
    Column(Modifier.fillMaxSize().testTag("file-viewer-video")) {
        VideoPicture(player, Modifier.weight(1f).fillMaxWidth())
        VideoControlBar(player, showMute = true, onFullscreen = onFullscreen)
    }
}

/** A sound file: no picture, only the controls. It pauses when the app is left, as a video does. */
@Composable
internal fun AudioPanel(player: VideoPlayer) {
    PlaybackFocus(player)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(player, lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) player.pause() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val t = LocalTetherTokens.current
    Box(Modifier.fillMaxWidth().padding(12.dp).testTag("file-viewer-audio"), contentAlignment = Alignment.Center) {
        if (player.phase is VideoPhase.Opening) {
            Box(Modifier.semantics { contentDescription = tr("Loading audio") }) { Spinner(22.dp, t.faint) }
        } else {
            VideoControlBar(player, showMute = true)
        }
    }
}

/** The video over the whole window, the system bars hidden; a tap shows or hides the controls. */
@Composable
internal fun FullscreenVideo(player: VideoPlayer, onExit: () -> Unit) {
    HideSystemBars()
    var barShown by remember(player) { mutableStateOf(true) }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        VideoPicture(player, Modifier.fillMaxSize())
        Box(
            Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { barShown = !barShown },
        )
        if (barShown) {
            VideoControlBar(player, Modifier.align(Alignment.BottomCenter).navigationBarsPadding(), showMute = true, onFullscreen = onExit, fullscreen = true)
        }
    }
}

/** The frame, fitted into the box [modifier] gives; the platform controller is off (the bar is ours). */
@Composable
private fun VideoPicture(player: VideoPlayer, modifier: Modifier) {
    val t = LocalTetherTokens.current
    BoxWithConstraints(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        val ready = player.phase as? VideoPhase.Ready
        val box = PreviewSizing.video(ready?.width, ready?.height, maxWidth.value, maxHeight.value)
        if (LocalVideoSurfaceEnabled.current) {
            VideoSurface(player, box.videoWidth.dp, box.videoHeight.dp, Modifier.fillMaxSize(), cornerRadius = 0.dp, controllerAllowed = false)
        }
        if (ready == null || player.buffering) {
            Box(Modifier.semantics { contentDescription = tr("Loading video") }) { Spinner(22.dp, t.faint) }
        }
    }
}

@Composable
private fun HideSystemBars() {
    val view = LocalView.current
    val context = LocalContext.current
    DisposableEffect(view, context) {
        val window = (view.parent as? DialogWindowProvider)?.window
        val insets = window?.let { WindowCompat.getInsetsController(it, view) }
        insets?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insets?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { insets?.show(WindowInsetsCompat.Type.systemBars()) }
    }
}
