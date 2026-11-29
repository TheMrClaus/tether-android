package com.tether.editorbench

import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.FrameMetrics
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.tether.app.client.EditOpen
import com.tether.app.client.EditRead
import com.tether.app.client.WorkspaceFiles
import com.tether.app.ui.files.edit.EditorPhase
import com.tether.app.ui.files.edit.FileEditorScreen
import com.tether.app.ui.files.edit.FileEditorState
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.mode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The file editor's measurement (GH #312) on a device, in the definitions of the owner's bar (the spike, w5n-s4a2):
 * - a NON-debuggable build (the `benchmark` build type; the run fails if the app is debuggable);
 * - no Compose test rule and no test-sync call anywhere: input is injected straight into the activity and the clock is
 *   FrameMetrics (INTENDED_VSYNC_TIMESTAMP + TOTAL_DURATION) from the window;
 * - first editable = from the start of the file read (open()) to the first frame after the tap that focuses the editor;
 * - typing = synthetic KeyEvent dispatched on the UI thread -> end of the next frame, 40 ms apart;
 * - jank = share of frames over 20 ms in a max-velocity fling (repeated full-speed swipes for 6 s).
 * It logs ONE JSON line under the tag `EDITORBENCH`.
 */
class EditorBenchTest {
    private val path = "/bench/big.txt"
    private val text = BenchFile.generate(5 * 1024 * 1024)
    private val main = Handler(Looper.getMainLooper())

    private class Frame(val vsync: Long, val total: Long, val phase: String)

    private val frames = ArrayList<Frame>()
    @Volatile private var phase = "setup"

    private fun fake(): WorkspaceFiles = object : WorkspaceFiles by WorkspaceFiles.Unavailable {
        override suspend fun readForEdit(path: String): EditOpen =
            EditOpen.Ok(EditRead(path, path, false, text.length.toLong(), "1", "a".repeat(64), "lf", false, text.endsWith("\n"), 420, text))
    }

    private fun newState() = FileEditorState(fake(), path, "big.txt", text.length.toLong(), CoroutineScope(Dispatchers.Main))

    /** Run [block] on the UI thread and wait for it; returns what it returns. */
    private fun <T> onUi(block: () -> T): T {
        var out: Result<T>? = null
        val latch = CountDownLatch(1)
        main.post { out = runCatching(block); latch.countDown() }
        check(latch.await(30, TimeUnit.SECONDS)) { "the UI thread did not answer" }
        return out!!.getOrThrow()
    }

    /** The first frame whose intended vsync is at or after [t]. An idle UI draws no frame, so a redraw is nudged every [nudgeMs]. */
    private fun awaitAfter(t: Long, activity: ComponentActivity, timeoutMs: Long = 60_000, nudgeMs: Long = 150): Frame {
        val deadline = System.nanoTime() + timeoutMs * 1_000_000
        var lastNudge = System.nanoTime()
        var from = 0
        while (System.nanoTime() < deadline) {
            synchronized(frames) {
                while (from < frames.size) { val f = frames[from++]; if (f.vsync >= t) return f }
            }
            if (System.nanoTime() - lastNudge > nudgeMs * 1_000_000L) { activity.window.decorView.postInvalidate(); lastNudge = System.nanoTime() }
            Thread.sleep(0, 500_000)
        }
        error("no frame after the input within $timeoutMs ms")
    }

    private fun waitFor(timeoutMs: Long = 60_000, cond: () -> Boolean) {
        val deadline = System.nanoTime() + timeoutMs * 1_000_000
        while (!cond()) { check(System.nanoTime() < deadline) { "timed out" }; Thread.sleep(1) }
    }

    /** A one-finger tap at [x],[y] (the way a user focuses the editor). Returns System.nanoTime() just before the DOWN. */
    private fun tap(activity: ComponentActivity, x: Float, y: Float): Long = onUi {
        val t0 = System.nanoTime()
        val down = SystemClock.uptimeMillis()
        activity.dispatchTouchEvent(MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, x, y, 0))
        activity.dispatchTouchEvent(MotionEvent.obtain(down, down + 30, MotionEvent.ACTION_UP, x, y, 0))
        t0
    }

    /** One synthetic `a` key (DOWN + UP) on the UI thread. Returns System.nanoTime() just before it was dispatched. */
    private fun key(activity: ComponentActivity): Long = onUi {
        val t0 = System.nanoTime()
        val t = SystemClock.uptimeMillis()
        activity.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_A, 0))
        activity.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_A, 0))
        t0
    }

    /** [warmup] keys that are dropped, then [timed] keys 40 ms apart; each timed one is keystroke -> end of its frame. */
    private fun type(activity: ComponentActivity, warmup: Int, timed: Int): List<Double> {
        val out = ArrayList<Double>(timed)
        repeat(warmup + timed) { i ->
            val t0 = key(activity)
            val f = awaitAfter(t0, activity)
            if (i >= warmup) out += BenchStats.keyToFrameEndMs(t0, f.vsync, f.total)
            Thread.sleep(40)
        }
        return out
    }

    /** One fast upward swipe: a 32 ms drag over 60 % of the height with real-time events, released at the platform's maximum fling velocity. */
    private fun swipeUp(activity: ComponentActivity, w: Float, h: Float) {
        val x = w / 2; val y0 = h * 0.8f; val y1 = h * 0.2f; val steps = 8
        val down = SystemClock.uptimeMillis()
        onUi { activity.dispatchTouchEvent(MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, x, y0, 0)) }
        for (i in 1..steps) {
            Thread.sleep(4)
            val y = y0 + (y1 - y0) * i / steps
            onUi { activity.dispatchTouchEvent(MotionEvent.obtain(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_MOVE, x, y, 0)) }
        }
        onUi { activity.dispatchTouchEvent(MotionEvent.obtain(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y1, 0)) }
    }

    @Test fun measure() {
        val args = InstrumentationRegistry.getArguments()
        val hostLoad = args.getString("hostLoad") ?: "unknown"
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val debuggable = (ctx.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        assertFalse("the app under test is debuggable: run the benchmark build type (editorbench/run.sh)", debuggable)

        var current by mutableStateOf(newState())
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            lateinit var activity: ComponentActivity
            scenario.onActivity { a ->
                activity = a
                a.setContent { TetherTheme(TetherSkin.Studio.mode) { Box(Modifier.fillMaxSize()) { FileEditorScreen(current, onClose = {}) } } }
            }
            val ht = HandlerThread("editorbench-frames").also { it.start() }
            activity.window.addOnFrameMetricsAvailableListener({ _, m, _ ->
                val f = Frame(m.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP), m.getMetric(FrameMetrics.TOTAL_DURATION), phase)
                synchronized(frames) { frames += f }
            }, Handler(ht.looper))
            val dm = activity.resources.displayMetrics
            val w = dm.widthPixels.toFloat(); val h = dm.heightPixels.toFloat()
            Thread.sleep(1500) // the first frames of the empty screen are not the editor's

            /** Open [state] and return ms from the start of the file read to the first frame after the focusing tap. */
            fun firstEditable(state: FileEditorState): Double {
                phase = "open"
                val t0 = onUi { val t = System.nanoTime(); current = state; state.open(); t }
                waitFor { state.phase == EditorPhase.Ready }
                awaitAfter(System.nanoTime(), activity, nudgeMs = 20) // the frame that draws the blocks (a nudged one if it already ran)
                val tFocus = tap(activity, w / 2, h * 0.3f)
                val f = awaitAfter(tFocus, activity)
                return BenchStats.nsToMs(f.vsync + f.total - t0)
            }

            // 1. Cold: a fresh process, the first open of a 5 MiB file.
            val cold = firstEditable(newState())
            // 2. Warm: the same file on a new editor state.
            val state = newState()
            val warm = firstEditable(state)
            Thread.sleep(1000)

            // 3. Typing at the top of the file (the tap above focused its first block): 10 warm-up keys, 100 timed.
            phase = "type-top"
            val top = type(activity, 10, 100)
            assertTrue("typing reached no editor block", state.dirty)

            // 4. Fling: repeated max-velocity swipes for 6 s; the frames drawn meanwhile are the jank sample.
            phase = "fling"
            val tFling = System.nanoTime()
            while (System.nanoTime() - tFling < 6_000_000_000L) { swipeUp(activity, w, h); Thread.sleep(500) }
            Thread.sleep(2000)

            // 5. Typing in a block mid-document (tap the one now on screen): 10 warm-up keys, 50 timed.
            phase = "settle"
            awaitAfter(tap(activity, w / 2, h * 0.3f), activity)
            Thread.sleep(500)
            phase = "type-mid"
            val mid = type(activity, 10, 50)
            Thread.sleep(500)

            val snapshot = synchronized(frames) { frames.toList() }
            val fling = snapshot.filter { it.phase == "fling" }.map { it.total }
            val legacyBudget = (1e9 / (activity.display?.refreshRate?.takeIf { it > 0f } ?: 60f)).toLong()
            val legacy = snapshot.filter { it.phase == "fling" || it.phase.startsWith("type") }.map { it.total }
            val run = BenchRun(
                firstEditableMs = cold,
                firstEditableWarmMs = warm,
                typingP50Ms = BenchStats.percentile(mid, 50),
                typingP95Ms = BenchStats.percentile(mid, 95),
                typingTopP50Ms = BenchStats.percentile(top, 50),
                jankPct = BenchStats.barJankPct(fling),
                flingFrames = fling.size,
                jank1667TypingScrollPct = BenchStats.jankPct(legacy, legacyBudget),
                frames = snapshot.size,
                keystrokes = top.size + mid.size,
                debuggable = debuggable,
                fileBytes = text.toByteArray(Charsets.UTF_8).size,
                device = "${Build.MANUFACTURER} ${Build.MODEL}",
                api = Build.VERSION.SDK_INT,
                hostLoad = hostLoad,
            )
            Log.i("EDITORBENCH", run.toJson())
            ht.quitSafely()
            assertTrue("no frames were drawn during the fling", fling.isNotEmpty())
        }
    }
}
