package com.tether.editorbench

import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.FrameMetrics
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.platform.app.InstrumentationRegistry
import com.tether.app.client.EditOpen
import com.tether.app.client.EditRead
import com.tether.app.client.WorkspaceFiles
import com.tether.app.ui.files.edit.FileEditorScreen
import com.tether.app.ui.files.edit.FileEditorState
import com.tether.app.ui.files.edit.FileEditorTags
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.mode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * The file editor's measurement (GH #312) on a device: opens a ~5 MiB generated file through a fake client (no
 * network: the number is the client side only), types, scrolls, types again, and logs ONE JSON line under the tag
 * `EDITORBENCH`. Start/stop points are in editorbench/README-style header of run.sh and the receipt.
 */
class EditorBenchTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val path = "/bench/big.txt"
    private val text = BenchFile.generate(5 * 1024 * 1024)

    private fun fake(): WorkspaceFiles = object : WorkspaceFiles by WorkspaceFiles.Unavailable {
        override suspend fun readForEdit(path: String): EditOpen =
            EditOpen.Ok(EditRead(path, path, false, text.length.toLong(), "1", "a".repeat(64), "lf", false, text.endsWith("\n"), 420, text))
    }

    private fun newState() = FileEditorState(fake(), path, "big.txt", text.length.toLong(), CoroutineScope(Dispatchers.Main))

    private fun hasBlock() = SemanticsMatcher("is an editor block") { n ->
        n.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("file-editor-block-") == true
    }

    /** Open the editor on [state] and return ms from open() to the first accepted keystroke drawn (idle). */
    private fun firstEditable(state: FileEditorState, holder: () -> Unit): Double {
        val t0 = System.nanoTime()
        rule.runOnUiThread { holder(); state.open() }
        rule.waitUntil(timeoutMillis = 60_000) {
            rule.onAllNodes(hasBlock()).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithTag(FileEditorTags.block(0)).performTextInput("x")
        rule.waitForIdle()
        return BenchStats.nsToMs(System.nanoTime() - t0)
    }

    @Test fun measure() {
        val args = InstrumentationRegistry.getArguments()
        val hostLoad = args.getString("hostLoad") ?: "unknown"
        var current by mutableStateOf(newState())
        rule.setContent {
            TetherTheme(TetherSkin.Studio.mode) { Box(Modifier.fillMaxSize()) { FileEditorScreen(current, onClose = {}) } }
        }
        // 1. Cold first editable: a fresh process, the first open of a 5 MiB file.
        val first = firstEditable(current) {}
        // 2. Warm first editable: the same file opened again on a new editor state (JIT and font caches are warm).
        val warm = firstEditable(newState().also { current = it }) { }

        val frames = ArrayList<Long>()
        val window = rule.activity.window
        val listener = Window_OnFrameMetrics { m -> synchronized(frames) { frames += m.getMetric(FrameMetrics.TOTAL_DURATION) } }
        val handler = Handler(Looper.getMainLooper())
        window.addOnFrameMetricsAvailableListener(listener, handler)
        val refresh = rule.activity.display?.refreshRate?.takeIf { it > 0f } ?: 60f
        val budgetNs = (1e9 / refresh).toLong()

        // 3. Typing at the top of the file: 10 warm-up keys (dropped), then 100 timed ones.
        val top = ArrayList<Double>()
        val node = rule.onNodeWithTag(FileEditorTags.block(0))
        repeat(110) { i ->
            val t0 = System.nanoTime()
            node.performTextInput("a")
            rule.waitForIdle()
            if (i >= 10) top += BenchStats.nsToMs(System.nanoTime() - t0)
        }
        // 4. Scrolling: 20 swipes up the list (jank counts these frames too).
        repeat(20) { rule.onNodeWithTag(FileEditorTags.Body).performTouchInput { swipeUp() }; rule.waitForIdle() }
        // 5. Typing again, in whatever block is on screen now (a mid-document block): 50 timed keys.
        val mid = ArrayList<Double>()
        val visible = rule.onAllNodes(hasBlock()).onFirst()
        repeat(50) {
            val t0 = System.nanoTime()
            visible.performTextInput("b")
            rule.waitForIdle()
            mid += BenchStats.nsToMs(System.nanoTime() - t0)
        }
        Thread.sleep(500)
        window.removeOnFrameMetricsAvailableListener(listener)
        val all = top + mid
        val snapshot = synchronized(frames) { frames.toList() }
        val run = BenchRun(
            firstEditableMs = first,
            firstEditableWarmMs = warm,
            typingP50Ms = BenchStats.percentile(all, 50),
            typingP95Ms = BenchStats.percentile(all, 95),
            typingMidP50Ms = BenchStats.percentile(mid, 50),
            jankPct = BenchStats.jankPct(snapshot, budgetNs),
            frames = snapshot.size,
            keystrokes = all.size,
            fileBytes = text.toByteArray(Charsets.UTF_8).size,
            device = "${Build.MANUFACTURER} ${Build.MODEL}",
            api = Build.VERSION.SDK_INT,
            hostLoad = hostLoad,
        )
        Log.i("EDITORBENCH", run.toJson())
        assertTrue("no frames were measured", snapshot.isNotEmpty())
    }
}

/** `Window.OnFrameMetricsAvailableListener` as a lambda. */
private fun Window_OnFrameMetrics(block: (FrameMetrics) -> Unit) = object : android.view.Window.OnFrameMetricsAvailableListener {
    override fun onFrameMetricsAvailable(window: android.view.Window, frameMetrics: FrameMetrics, dropCountSinceLastInvocation: Int) = block(frameMetrics)
}
