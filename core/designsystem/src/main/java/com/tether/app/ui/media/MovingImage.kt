package com.tether.app.ui.media

import android.graphics.ImageDecoder
import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * ta-7qtd: a full-screen viewer counts itself in [count] while it is up; a picture not inside it
 * ([LocalAbovePictureCover] false) stops moving behind it.
 */
object PictureCover {
    var count by mutableIntStateOf(0)
}

val LocalAbovePictureCover = staticCompositionLocalOf { false }

/** Opens [file] as a playing picture at [width] x [height] pixels, or null when it cannot. */
fun interface MotionDecoder {
    suspend fun decode(file: File, width: Int, height: Int): Drawable?
}

/** The platform's `AnimatedImageDrawable`: it reads frames as it goes and loops as the file says. */
private val PlatformMotionDecoder = MotionDecoder { file, width, height ->
    withContext(Dispatchers.IO) {
        if (!AnimatedPictures.fitsToPlay(file)) return@withContext null
        try {
            ImageDecoder.decodeDrawable(ImageDecoder.createSource(file)) { decoder, _, _ ->
                decoder.setTargetSize(width, height)
            }
        } catch (_: IOException) {
            null
        } catch (_: RuntimeException) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }
    }
}

/** The seam tests decode through (the JVM cannot play an `AnimatedImageDrawable`). */
val LocalMotionDecoder = staticCompositionLocalOf { PlatformMotionDecoder }

/**
 * ta-7qtd: a picture that may move, like the web's `<img>`. [poster] is the bounded still decode and
 * fixes the size; [motion] is the animated file (null: a still picture, drawn exactly as `Image`
 * always did). The file is opened only once the picture is on screen, at the poster's pixel size,
 * and it plays only while it is on screen and the app is started. A file that is gone or cannot be
 * opened leaves the poster.
 */
@Composable
fun MovingImage(
    poster: ImageBitmap,
    motion: File?,
    contentDescription: String?,
    contentScale: ContentScale,
    modifier: Modifier = Modifier,
) {
    if (motion == null) {
        Image(poster, contentDescription, modifier, contentScale = contentScale)
        return
    }
    val decoder = LocalMotionDecoder.current
    var onScreen by remember { mutableStateOf(false) }
    var drawable by remember(motion, poster) { mutableStateOf<Drawable?>(null) }
    val owner = LocalLifecycleOwner.current
    val covered = !LocalAbovePictureCover.current && PictureCover.count > 0
    LaunchedEffect(motion, poster, onScreen) {
        if (onScreen && drawable == null) drawable = decoder.decode(motion, poster.width, poster.height)
    }
    val watched = modifier.onGloballyPositioned {
        val bounds = it.boundsInWindow()
        onScreen = bounds.width > 0f && bounds.height > 0f
    }
    val current = drawable
    if (current == null) {
        Image(poster, contentDescription, watched, contentScale = contentScale)
        return
    }
    val painter = remember(current) { DrawablePainter(current, Size(poster.width.toFloat(), poster.height.toFloat())) }
    DisposableEffect(painter) {
        painter.attach()
        onDispose { painter.detach() }
    }
    // A lifecycle observer, not composed state: recomposition pauses once the app stops.
    DisposableEffect(current, onScreen, covered, owner) {
        val animation = current as? Animatable
        val observer = LifecycleEventObserver { _, _ ->
            if (onScreen && !covered && owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) animation?.start() else animation?.stop()
        }
        owner.lifecycle.addObserver(observer) // replays the current state at once
        onDispose {
            owner.lifecycle.removeObserver(observer)
            animation?.stop()
        }
    }
    Image(painter, contentDescription, watched, contentScale = contentScale)
}

/** A platform drawable as a Compose painter: every frame it asks for is redrawn. */
private class DrawablePainter(private val drawable: Drawable, override val intrinsicSize: Size) : Painter() {
    private var frame by mutableIntStateOf(0)
    private val handler by lazy { Handler(Looper.getMainLooper()) }
    private val callback = object : Drawable.Callback {
        override fun invalidateDrawable(who: Drawable) {
            frame++
        }

        override fun scheduleDrawable(who: Drawable, what: Runnable, `when`: Long) {
            handler.postAtTime(what, who, `when`.coerceAtLeast(SystemClock.uptimeMillis()))
        }

        override fun unscheduleDrawable(who: Drawable, what: Runnable) {
            handler.removeCallbacks(what, who)
        }
    }

    fun attach() {
        drawable.callback = callback
    }

    fun detach() {
        drawable.callback = null
        handler.removeCallbacksAndMessages(drawable)
    }

    override fun DrawScope.onDraw() {
        frame // redraw when the drawable asks
        drawIntoCanvas { canvas ->
            drawable.setBounds(0, 0, size.width.roundToInt(), size.height.roundToInt())
            drawable.draw(canvas.nativeCanvas)
        }
    }
}
