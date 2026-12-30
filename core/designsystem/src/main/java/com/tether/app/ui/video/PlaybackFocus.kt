package com.tether.app.ui.video

import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext

/**
 * Audio focus for [player] while it plays and is on screen. Another request (another player of this
 * app, another app, a call) takes the focus away and [player] pauses, so one thing is heard at a time.
 */
@Composable
fun PlaybackFocus(player: VideoPlayer) {
    val context = LocalContext.current.applicationContext
    val playing = player.playing
    DisposableEffect(player, playing) {
        val audio = if (playing) context.getSystemService(AudioManager::class.java) else null
        val request = audio?.let {
            AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                        .build(),
                )
                .setOnAudioFocusChangeListener { change -> if (change < 0) player.pause() }
                .build()
        }
        if (request != null) audio?.requestAudioFocus(request)
        onDispose { if (request != null) audio?.abandonAudioFocusRequest(request) }
    }
}
