package com.tether.editorbench

import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.util.TypedValue
import android.view.FrameMetrics
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.sp
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.tether.app.client.EditOpen
import com.tether.app.client.EditRead
import com.tether.app.client.WorkspaceFiles
import com.tether.app.ui.files.edit.EditorPhase
import com.tether.app.ui.files.edit.EditorDocument
import com.tether.app.ui.files.edit.FileEditorTags
import com.tether.app.ui.files.edit.FileEditorScreen
import com.tether.app.ui.files.edit.FileEditorState
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.mode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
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
 * - jank = share of frames over 20 ms in a max-velocity fling: with the keyboard hidden, full-speed swipes inside the
 *   editor list's real bounds (85 % -> 15 % of the rectangle) every ~250 ms for 6 s, read from the semantics tree
 *   (outside every timed window). The run FAILS when the document did not move by half the platform's maximum fling
 *   velocity over 6 s (BenchStats.flingThresholdLines), so a fling that scrolls nothing can never produce a number;
 * - typing in the middle: the caret is placed at the middle line of the document, and the run asserts the typed
 *   characters landed on that line.
 * It logs ONE JSON line under the tag `EDITORBENCH` (before the assertions, so a failed run keeps its evidence) and asks the
 * host (`SHOT <name>` lines) for a screencap after the fling and after the middle typing (run.sh takes them).
 */
class EditorBenchTest {
    private val path = "/bench/big.txt"
    private val text = BenchFile.generate(5 * 1024 * 1024)
    private val main = Handler(Looper.getMainLooper())

    /** The control target's rows: the same generated file, one row per line (no gutter, no editing). */
    private val controlLines: List<String> by lazy(LazyThreadSafetyMode.NONE) { text.split('\n') }

    private class Frame(val vsync: Long, val total: Long, val stages: FrameStages)

    private val frames = ArrayList<Frame>()

    /** Phase marks (System.nanoTime of the start, name): a frame belongs to the last mark at or before its intended vsync. */
    private val marks = ArrayList<Pair<Long, String>>()
    private fun mark(name: String) = synchronized(marks) { marks += System.nanoTime() to name }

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

    /**
     * One fast upward swipe inside [body]: DOWN, 8 MOVEs and UP dispatched back to back in ONE UI-thread block, with synthetic
     * event times `down + 4 ms x i` (a 32 ms drag from 85 % to 15 % of the height, whatever the main thread was busy with, so the
     * velocity tracker sees a clean fast drag). Returns the wall ms the block took (DOWN to UP) and the ms from the post to its end.
     * The release velocity is NOT assumed to be the platform's maximum: the per-swipe wall times are logged.
     */
    private fun swipeUp(activity: ComponentActivity, body: Rect): Pair<Double, Double> {
        val x = body.left + body.width / 2; val y0 = body.top + body.height * 0.85f; val y1 = body.top + body.height * 0.15f; val steps = 8
        val posted = System.nanoTime()
        val blockMs = onUi {
            val t0 = System.nanoTime()
            val down = SystemClock.uptimeMillis()
            activity.dispatchTouchEvent(MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, x, y0, 0))
            for (i in 1..steps) {
                val y = y0 + (y1 - y0) * i / steps
                activity.dispatchTouchEvent(MotionEvent.obtain(down, down + 4L * i, MotionEvent.ACTION_MOVE, x, y, 0))
            }
            activity.dispatchTouchEvent(MotionEvent.obtain(down, down + 4L * steps, MotionEvent.ACTION_UP, x, y1, 0))
            (System.nanoTime() - t0) / 1e6
        }
        return blockMs to (System.nanoTime() - posted) / 1e6
    }

    private class FlingLog(val swipes: Int, val tFling: Long, val tEnd: Long, val blockMs: List<Double>, val wallMs: List<Double>)

    /** The fling phase, the same for both targets: [FLING_SECONDS] of full-speed swipes inside [body], one about every 250 ms. */
    private fun flingPhase(activity: ComponentActivity, body: Rect): FlingLog {
        mark("fling")
        val tFling = System.nanoTime()
        var swipes = 0
        val blockMs = ArrayList<Double>(); val wallMs = ArrayList<Double>()
        while (System.nanoTime() - tFling < 6_000_000_000L) {
            swipeUp(activity, body).let { blockMs += it.first; wallMs += it.second }; swipes++
            val next = tFling + swipes * 250_000_000L
            val wait = (next - System.nanoTime()) / 1_000_000L
            if (wait > 0) Thread.sleep(wait)
        }
        return FlingLog(swipes, tFling, System.nanoTime(), blockMs, wallMs)
    }

    /** A sample of fling frames (every [every]th) with their stage parts, to check that UI + render + unknown delay is the total. */
    private fun logStageSample(fling: List<Frame>, every: Int = 40) {
        fling.filterIndexed { i, _ -> i % every == 0 }.take(12).forEach {
            val s = it.stages
            Log.i("EDITORBENCH", "STAGE total=${"%.1f".format(s.total / 1e6)} ui=${"%.1f".format(s.ui / 1e6)} render=${"%.1f".format(s.render / 1e6)} " +
                "swap=${"%.1f".format(s.swap / 1e6)} unknown=${"%.1f".format(s.unknown / 1e6)} total-ui-render-unknown=${"%.1f".format((s.total - s.ui - s.render - s.unknown) / 1e6)}")
        }
    }

    private class Rect(val left: Float, val top: Float, val width: Float, val height: Float)

    /** What the editor list shows right now: its rectangle in the window, the first and last visible document line, rows per line. */
    private class Seen(val body: Rect, val firstLine: Int, val lastLine: Int, val rowsPerLine: Double, val focusedBlockLive: Boolean)

    @OptIn(InternalComposeUiApi::class)
    private fun semanticsRoot(activity: ComponentActivity): SemanticsNode {
        fun find(v: View): ViewRootForTest? =
            if (v is ViewRootForTest) v else if (v is ViewGroup) (0 until v.childCount).firstNotNullOfOrNull { find(v.getChildAt(it)) } else null
        return checkNotNull(find(activity.window.decorView)) { "no Compose root in the window" }.semanticsOwner.unmergedRootSemanticsNode
    }

    private fun collect(n: SemanticsNode, out: MutableList<SemanticsNode>) { out += n; n.children.forEach { collect(it, out) } }

    private fun lineStartsBefore(s: String, end: Int): Int { var n = 0; for (k in 0 until end) if (s[k] == '\n') n++; return n }

    /** Read the semantics tree on the UI thread: the list rectangle and the visible document lines. Never inside a timed window. */
    private fun seen(activity: ComponentActivity, doc: EditorDocument): Seen = onUi {
        val nodes = ArrayList<SemanticsNode>().also { collect(semanticsRoot(activity), it) }
        val tag = { n: SemanticsNode -> n.config.getOrNull(SemanticsProperties.TestTag) }
        val bodyNode = checkNotNull(nodes.firstOrNull { tag(it) == FileEditorTags.Body }) { "the editor list (${FileEditorTags.Body}) is not on screen" }
        val pos = bodyNode.positionInWindow
        val body = Rect(pos.x, pos.y, bodyNode.size.width.toFloat(), bodyNode.size.height.toFloat())
        val prefix = FileEditorTags.block(0).dropLast(1)
        class B(val index: Int, val top: Float, val height: Float, val layout: TextLayoutResult, val focused: Boolean)
        val blocks = nodes.mapNotNull { n ->
            val i = tag(n)?.takeIf { it.startsWith(prefix) }?.removePrefix(prefix)?.toIntOrNull() ?: return@mapNotNull null
            val list = ArrayList<TextLayoutResult>()
            n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(list)
            val layout = list.firstOrNull() ?: return@mapNotNull null
            B(i, n.positionInWindow.y, n.size.height.toFloat(), layout, n.config.getOrNull(SemanticsProperties.Focused) == true)
        }.sortedBy { it.index }
        check(blocks.isNotEmpty()) { "no editor block is composed" }
        fun lineAt(b: B, yLocal: Float): Int {
            val text = doc.blockText(b.index)
            val off = b.layout.getLineStart(b.layout.getLineForVerticalPosition(yLocal.coerceIn(0f, b.height - 1f)))
            return doc.firstLine(b.index) + lineStartsBefore(text, off.coerceIn(0, text.length))
        }
        val bodyBottom = body.top + body.height
        val first = blocks.first { it.top + it.height > body.top }
        val last = blocks.last { it.top < bodyBottom }
        var rows = 0.0; var breaks = 0.0
        for (b in blocks) {
            val text = doc.blockText(b.index)
            val n = text.count { it == '\n' }
            if (n > 0) { rows += b.layout.lineCount - (if (text.endsWith('\n')) 1 else 0); breaks += n }
        }
        Seen(body, lineAt(first, body.top - first.top), lineAt(last, bodyBottom - 1f - last.top), if (breaks > 0) rows / breaks else 1.0, blocks.any { it.focused })
    }

    private fun imeVisible(activity: ComponentActivity): Boolean = onUi { activity.window.decorView.rootWindowInsets?.isVisible(WindowInsets.Type.ime()) == true }

    /** Hide the soft keyboard and wait (untimed) until it is gone and the list's rectangle holds still. Returns whether the IME is still visible. */
    private fun hideIme(activity: ComponentActivity, doc: EditorDocument): Boolean {
        onUi { activity.window.insetsController?.hide(WindowInsets.Type.ime()) }
        val deadline = System.nanoTime() + 8_000_000_000L
        while (imeVisible(activity) && System.nanoTime() < deadline) Thread.sleep(50)
        var last = -1f; var stable = 0
        while (stable < 3 && System.nanoTime() < deadline) {
            awaitAfter(System.nanoTime(), activity, nudgeMs = 20)
            val h = seen(activity, doc).body.height
            if (h == last) stable++ else { stable = 0; last = h }
            Thread.sleep(100)
        }
        return imeVisible(activity)
    }

    /** Ask the host to take a screencap named [name] (run.sh watches this tag) and wait for it, untimed. */
    private fun shot(name: String) { Log.i("EDITORBENCH", "SHOT $name"); Thread.sleep(2500) }

    /** The control's list: its rectangle, the first and last visible row (= document line), and the rows (screen lines) per document line. */
    private fun controlSeen(activity: ComponentActivity, ls: LazyListState, rowPx: Float): Seen = onUi {
        val nodes = ArrayList<SemanticsNode>().also { collect(semanticsRoot(activity), it) }
        val bodyNode = checkNotNull(nodes.firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == FileEditorTags.Body }) { "the control list is not on screen" }
        val pos = bodyNode.positionInWindow
        val vis = ls.layoutInfo.visibleItemsInfo
        check(vis.isNotEmpty()) { "no control row is composed" }
        Seen(Rect(pos.x, pos.y, bodyNode.size.width.toFloat(), bodyNode.size.height.toFloat()), vis.first().index, vis.last().index, vis.map { it.size }.average() / rowPx, false)
    }

    /** The control run: the same stimulus, phases, frame accounting and 20 ms bar as the editor's fling, over a plain list of text rows. */
    private fun controlMeasure(activity: ComponentActivity, ls: LazyListState, ctx: android.content.Context, hostLoad: String, debuggable: Boolean) {
        val dm = activity.resources.displayMetrics
        val rowPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 24f, dm)
        mark("prepare")
        awaitAfter(System.nanoTime(), activity, nudgeMs = 20)
        val before = controlSeen(activity, ls, rowPx)
        val body = before.body
        assertTrue("the control list has no height (${body.height} px)", body.height > 100f)
        val fl = flingPhase(activity, body)
        mark("tail")
        val afterFling = controlSeen(activity, ls, rowPx)
        Thread.sleep(2000)
        val afterTail = controlSeen(activity, ls, rowPx)
        mark("shot")
        shot("after-fling")
        val maxFling = ViewConfiguration.get(ctx).scaledMaximumFlingVelocity.toFloat()
        val threshold = BenchStats.flingThresholdLines(maxFling, BenchStats.FLING_SECONDS, rowPx.toDouble(), afterTail.rowsPerLine)
        val scrolled = BenchStats.flingScrolled(before.firstLine, afterTail.firstLine, threshold)
        val snapshot = synchronized(frames) { frames.toList() }
        val phases = synchronized(marks) { marks.toList() }
        val fling = snapshot.filter { BenchStats.phaseOf(phases, it.vsync) == "fling" }
        val run = ControlRun(
            jankPct = BenchStats.barJankPct(fling.map { it.total }),
            flingFrames = fling.size,
            flingJankyFrames = BenchStats.jankyFrames(fling.map { it.total }, BenchStats.BAR_JANK_NS),
            flingFirstLineBefore = before.firstLine,
            flingFirstLineAfter = afterTail.firstLine,
            flingThresholdLines = threshold,
            flingRowsPerLine = afterTail.rowsPerLine,
            stagesJson = StageStats.json(fling.map { it.stages }),
            debuggable = debuggable,
            fileBytes = text.toByteArray(Charsets.UTF_8).size,
            device = "${Build.MANUFACTURER} ${Build.MODEL}",
            api = Build.VERSION.SDK_INT,
            hostLoad = hostLoad,
        )
        Log.i("EDITORBENCH", run.toJson())
        logStageSample(fling)
        Log.i(
            "EDITORBENCH",
            "FLING target=control swipes=${fl.swipes} seconds=${(fl.tEnd - fl.tFling) / 1e9} body=${body.top}+${body.height} maxFlingPxPerS=$maxFling rowPx=$rowPx " +
                "firstLine before=${before.firstLine} afterFling=${afterFling.firstLine} afterTail=${afterTail.firstLine} lastLineAfterTail=${afterTail.lastLine} " +
                "tailLines=${afterTail.firstLine - afterFling.firstLine} swipeBlockMs=${fl.blockMs.joinToString(",") { "%.1f".format(it) }} thresholdLines=$threshold",
        )
        assertTrue(
            "the control fling did not scroll the list: first visible row ${before.firstLine} -> ${afterTail.firstLine} (needs >= ${"%.0f".format(threshold)} rows)",
            scrolled,
        )
        assertTrue("no frames were drawn during the control fling", fling.isNotEmpty())
    }

    @Test fun measure() {
        val args = InstrumentationRegistry.getArguments()
        val hostLoad = args.getString("hostLoad") ?: "unknown"
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val debuggable = (ctx.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        assertFalse("the app under test is debuggable: run the benchmark build type (editorbench/run.sh)", debuggable)

        val target = args.getString("target") ?: "editor"
        require(target == "editor" || target == "control") { "target must be editor or control, not $target" }
        var current by mutableStateOf(newState())
        val controlState = LazyListState()
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            lateinit var activity: ComponentActivity
            scenario.onActivity { a ->
                activity = a
                a.setContent {
                    TetherTheme(TetherSkin.Studio.mode) {
                        Box(Modifier.fillMaxSize()) { if (target == "control") ControlList(controlLines, controlState) else FileEditorScreen(current, onClose = {}) }
                    }
                }
            }
            val ht = HandlerThread("editorbench-frames").also { it.start() }
            activity.window.addOnFrameMetricsAvailableListener({ _, m, _ ->
                val total = m.getMetric(FrameMetrics.TOTAL_DURATION)
                val ui = m.getMetric(FrameMetrics.INPUT_HANDLING_DURATION) + m.getMetric(FrameMetrics.ANIMATION_DURATION) +
                    m.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION) + m.getMetric(FrameMetrics.DRAW_DURATION)
                val swap = m.getMetric(FrameMetrics.SWAP_BUFFERS_DURATION)
                val render = m.getMetric(FrameMetrics.SYNC_DURATION) + m.getMetric(FrameMetrics.COMMAND_ISSUE_DURATION) + swap
                val f = Frame(m.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP), total, FrameStages(total, ui, render, swap, m.getMetric(FrameMetrics.UNKNOWN_DELAY_DURATION)))
                synchronized(frames) { frames += f }
            }, Handler(ht.looper))
            val dm = activity.resources.displayMetrics
            val w = dm.widthPixels.toFloat(); val h = dm.heightPixels.toFloat()
            Thread.sleep(1500) // the first frames of the empty screen are not the editor's

            if (target == "control") {
                controlMeasure(activity, controlState, ctx, hostLoad, debuggable)
                ht.quitSafely()
                return@use
            }

            /** Open [state] and return ms from the start of the file read to the first frame after the focusing tap. */
            fun firstEditable(state: FileEditorState): Double {
                mark("open")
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
            mark("type-top")
            val top = type(activity, 10, 100)
            assertTrue("typing reached no editor block", state.dirty)
            val doc = checkNotNull(state.document) { "the editor has no document" }

            // 4. Fling. Untimed set-up: hide the keyboard, wait a frame, read the list's real rectangle and the first visible line.
            mark("prepare")
            val imeStill = hideIme(activity, doc)
            awaitAfter(System.nanoTime(), activity, nudgeMs = 20)
            val before = seen(activity, doc)
            val body = before.body
            assertTrue("the editor list has no height (${body.height} px)", body.height > 100f)
            // Timed: 6 s of full-speed swipes inside that rectangle, one about every 250 ms; only these 6 s are the "fling" phase.
            val fl = flingPhase(activity, body)
            val swipes = fl.swipes; val tFling = fl.tFling; val tEnd = fl.tEnd; val swipeBlockMs = fl.blockMs; val swipeWallMs = fl.wallMs
            mark("tail") // the 2 s after the last swipe (the final fling settling) is its own phase
            val afterFling = seen(activity, doc)
            Thread.sleep(2000)
            val afterTail = seen(activity, doc)
            mark("shot")
            shot("after-fling")

            // The fail-closed check (the report is logged below first, so a failed run keeps its evidence).
            val rowPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 24f, dm) // the editor's 24 sp row
            val maxFling = ViewConfiguration.get(ctx).scaledMaximumFlingVelocity.toFloat()
            val threshold = BenchStats.flingThresholdLines(maxFling, BenchStats.FLING_SECONDS, rowPx.toDouble(), afterTail.rowsPerLine)
            val scrolled = BenchStats.flingScrolled(before.firstLine, afterTail.firstLine, threshold)

            // 5. Typing in a block mid-document: put the caret at the middle line (the bar types at the middle line), 10 warm-up + 50 timed keys.
            mark("settle")
            // The document now holds the 110 keys typed at the top, so its offsets are not the generated file's: read the live text.
            val liveText = onUi { doc.text() }
            val lines = doc.lineCount
            val midLine = BenchStats.middleLine(lines)
            val midLen = BenchStats.lineLength(liveText, midLine)
            val midOffset = BenchStats.lineStartOffset(liveText, midLine)
            check(midOffset >= 0 && midLen in 1..1000) { "the middle line $midLine is not an ordinary line (length $midLen)" }
            val typedBefore = onUi { doc.slice(midOffset, midOffset + 60) }
            var landed = 0
            var midTypedLine = -1
            var midSeen: Seen? = null
            val mid: List<Double>
            // Runs whether or not the fling scrolled (the asserts are at the end): the caret goes to the middle line, which scrolls the list there.
            onUi { doc.placeCaret(midOffset); state.caretMoved() }
            val caretLive = runCatching {
                waitFor(10_000) { onUi { doc.lineOf(doc.focus) } == midLine && runCatching { seen(activity, doc).focusedBlockLive }.getOrDefault(false) }
            }.isSuccess
            Thread.sleep(1000)
            awaitAfter(System.nanoTime(), activity, nudgeMs = 20)
            midSeen = runCatching { seen(activity, doc) }.getOrNull()
            mark("type-mid")
            mid = type(activity, 10, 50)
            mark("shot")
            midTypedLine = onUi { doc.lineOf(doc.focus) }
            landed = onUi { if (doc.focus == midOffset + 60 && doc.slice(midOffset, midOffset + 60) == "a".repeat(60)) 60 else 0 }
            shot("type-mid")
            Thread.sleep(300)

            val snapshot = synchronized(frames) { frames.toList() }
            val phases = synchronized(marks) { marks.toList() }
            fun inPhase(vararg names: String) = snapshot.filter { BenchStats.phaseOf(phases, it.vsync) in names }
            val fling = inPhase("fling").map { it.total }
            val legacyBudget = (1e9 / (activity.display?.refreshRate?.takeIf { it > 0f } ?: 60f)).toLong()
            val legacy = inPhase("fling", "type-top", "type-mid").map { it.total }
            val run = BenchRun(
                firstEditableMs = cold,
                firstEditableWarmMs = warm,
                typingP50Ms = BenchStats.percentile(mid, 50),
                typingP95Ms = BenchStats.percentile(mid, 95),
                typingTopP50Ms = BenchStats.percentile(top, 50),
                jankPct = BenchStats.barJankPct(fling),
                flingFrames = fling.size,
                flingJankyFrames = BenchStats.jankyFrames(fling, BenchStats.BAR_JANK_NS),
                flingFirstLineBefore = before.firstLine,
                flingFirstLineAfter = afterTail.firstLine,
                flingLastLineAfter = afterTail.lastLine,
                flingThresholdLines = threshold,
                flingRowsPerLine = afterTail.rowsPerLine,
                imeVisibleAtFling = imeStill,
                midLine = midLine,
                midTypedLine = midTypedLine,
                midCharsLanded = landed,
                jank1667TypingScrollPct = BenchStats.jankPct(legacy, legacyBudget),
                frames = snapshot.size,
                keystrokes = top.size + mid.size,
                debuggable = debuggable,
                fileBytes = text.toByteArray(Charsets.UTF_8).size,
                device = "${Build.MANUFACTURER} ${Build.MODEL}",
                api = Build.VERSION.SDK_INT,
                hostLoad = hostLoad,
                stagesJson = StageStats.json(snapshot.filter { BenchStats.phaseOf(phases, it.vsync) == "fling" }.map { it.stages }),
            )
            Log.i("EDITORBENCH", run.toJson())
            logStageSample(snapshot.filter { BenchStats.phaseOf(phases, it.vsync) == "fling" })
            Log.i(
                "EDITORBENCH",
                "FLING swipes=$swipes seconds=${(tEnd - tFling) / 1e9} body=${body.top}+${body.height} maxFlingPxPerS=$maxFling rowPx=$rowPx " +
                    "firstLine before=${before.firstLine} afterFling=${afterFling.firstLine} afterTail=${afterTail.firstLine} lastLineAfterTail=${afterTail.lastLine} " +
                    "tailLines=${afterTail.firstLine - afterFling.firstLine} swipeBlockMs=${swipeBlockMs.joinToString(",") { "%.1f".format(it) }} " +
                    "swipeWallMs=${swipeWallMs.joinToString(",") { "%.1f".format(it) }} caretLive=$caretLive " +
                    "thresholdLines=$threshold midVisible=${midSeen?.firstLine}..${midSeen?.lastLine} midTypedBefore='${typedBefore.take(20)}'",
            )
            ht.quitSafely()
            // Fail closed: no number counts when the stimulus did not happen.
            assertTrue(
                "the fling did not scroll the document: first visible line ${before.firstLine} -> ${afterTail.firstLine} " +
                    "(${afterTail.firstLine - before.firstLine} lines, needs >= ${"%.0f".format(threshold)} lines = half of the max fling velocity " +
                    "$maxFling px/s x 6 s at $rowPx px per row and ${"%.2f".format(afterTail.rowsPerLine)} rows per line)",
                scrolled,
            )
            assertTrue("no frames were drawn during the fling", fling.isNotEmpty())
            assertEquals("the middle-document keys did not all land on line $midLine (caret ended on line $midTypedLine)", midLine, midTypedLine)
            assertEquals("not all 60 typed characters landed at the middle line", 60, landed)
        }
    }
}

/** The control target: a plain list of [Text]-style rows in the editor's font, size and line height, with no gutter and no editing. */
@Composable
private fun ControlList(lines: List<String>, state: LazyListState) {
    val t = LocalTetherTokens.current
    val style = TextStyle(
        fontFamily = LocalTetherTypography.current.mono,
        fontSize = 14.sp,
        lineHeight = 24.sp,
        color = t.white,
        fontFeatureSettings = "liga 0, calt 0",
        textDirection = TextDirection.Ltr,
    )
    LazyColumn(state = state, modifier = Modifier.fillMaxWidth().testTag(FileEditorTags.Body)) {
        items(count = lines.size) { i -> BasicText(lines[i].ifEmpty { " " }, style = style) }
    }
}
