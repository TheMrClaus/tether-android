package com.tether.app.ui.media

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import androidx.activity.ComponentActivity
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** ta-7qtd: a moving picture is opened once it is on screen and plays only there, while the app is started. */
@RunWith(RobolectricTestRunner::class)
class MovingImageTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private class FakeMovie : Drawable(), Animatable {
        var running = false
        override fun start() { running = true }
        override fun stop() { running = false }
        override fun isRunning() = running
        override fun draw(canvas: Canvas) = Unit
        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(filter: ColorFilter?) = Unit
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.OPAQUE
    }

    private val movie = FakeMovie()
    private val sizes = mutableListOf<Pair<Int, Int>>()
    private val scroll = ScrollState(0)
    private lateinit var lifecycle: LifecycleRegistry
    private val owner = object : LifecycleOwner {
        override val lifecycle: Lifecycle get() = this@MovingImageTest.lifecycle
    }

    private fun show(motion: File?) {
        rule.runOnUiThread {
            lifecycle = LifecycleRegistry(owner)
            lifecycle.currentState = Lifecycle.State.RESUMED
        }
        val poster = Bitmap.createBitmap(20, 10, Bitmap.Config.ARGB_8888).asImageBitmap()
        val decoder = MotionDecoder { _, width, height -> movie.also { sizes += width to height } }
        rule.setContent {
            CompositionLocalProvider(LocalMotionDecoder provides decoder, LocalLifecycleOwner provides owner) {
                Column(Modifier.size(100.dp).verticalScroll(scroll)) {
                    Spacer(Modifier.height(400.dp))
                    MovingImage(poster, motion, "movie", ContentScale.Fit, Modifier.size(40.dp))
                    Spacer(Modifier.height(400.dp))
                }
            }
        }
        rule.waitForIdle()
    }

    private fun scrollTo(dp: Int) {
        val px = with(rule.density) { dp.dp.roundToPx() }
        rule.runOnIdle { runBlocking { scroll.scrollTo(px) } }
        rule.waitForIdle()
    }

    @Test fun itPlaysOnlyWhileOnScreen() {
        show(File("movie.gif"))
        assertEquals("off screen: not even opened", emptyList<Pair<Int, Int>>(), sizes)
        scrollTo(380)
        assertEquals(listOf(20 to 10), sizes)
        assertTrue(movie.running)
        scrollTo(0)
        assertFalse(movie.running)
        scrollTo(380)
        assertTrue(movie.running)
    }

    @Test fun itStopsWithTheAppAndResumes() {
        show(File("movie.gif"))
        scrollTo(380)
        rule.runOnUiThread { lifecycle.currentState = Lifecycle.State.CREATED }
        rule.waitForIdle()
        assertFalse(movie.running)
        rule.runOnUiThread { lifecycle.currentState = Lifecycle.State.RESUMED }
        rule.waitForIdle()
        assertTrue(movie.running)
    }

    @Test fun itStopsBehindAFullScreenViewer() {
        show(File("movie.gif"))
        scrollTo(380)
        try {
            rule.runOnUiThread { PictureCover.count++ }
            rule.waitForIdle()
            assertFalse(movie.running)
        } finally {
            rule.runOnUiThread { PictureCover.count = 0 }
        }
        rule.waitForIdle()
        assertTrue(movie.running)
    }

    @Test fun aStillPictureOpensNothing() {
        show(null)
        scrollTo(380)
        assertTrue(sizes.isEmpty())
    }
}
