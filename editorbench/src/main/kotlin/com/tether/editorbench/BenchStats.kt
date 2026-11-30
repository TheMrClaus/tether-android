package com.tether.editorbench

import java.util.Locale
import kotlin.math.ceil

/** The driver's pure part: statistics, the one-line report, and the generated file. No Android, no Compose. */
object BenchStats {
    /** Nearest-rank percentile (p in 1..100) of [values]; NaN for an empty list. */
    fun percentile(values: List<Double>, p: Int): Double {
        if (values.isEmpty()) return Double.NaN
        val sorted = values.sorted()
        val rank = ceil(p / 100.0 * sorted.size).toInt().coerceIn(1, sorted.size)
        return sorted[rank - 1]
    }

    /** Percent of frames whose total duration is over [budgetNs]; 0 when there are no frames. */
    fun jankPct(frameNs: List<Long>, budgetNs: Long): Double =
        if (frameNs.isEmpty()) 0.0 else 100.0 * frameNs.count { it > budgetNs } / frameNs.size

    /** The bar's jank line: a frame over 20 ms (TOTAL_DURATION) is janky. */
    const val BAR_JANK_NS = 20_000_000L

    /** The bar's jank: percent of [flingFrameNs] over [BAR_JANK_NS]. Frames of a max-velocity fling only. */
    fun barJankPct(flingFrameNs: List<Long>): Double = jankPct(flingFrameNs, BAR_JANK_NS)

    /**
     * The bar's keystroke-to-frame-end: from [startNs] (the moment the input was dispatched) to the END of the frame that
     * drew it, which is FrameMetrics INTENDED_VSYNC_TIMESTAMP + TOTAL_DURATION. All on the System.nanoTime clock.
     */
    fun keyToFrameEndMs(startNs: Long, intendedVsyncNs: Long, totalNs: Long): Double = nsToMs(intendedVsyncNs + totalNs - startNs)

    fun nsToMs(ns: Long): Double = ns / 1_000_000.0

    /** How many of [frameNs] are over [budgetNs] (the janky frames themselves, for pooling several runs). */
    fun jankyFrames(frameNs: List<Long>, budgetNs: Long): Int = frameNs.count { it > budgetNs }

    /** The fling phase is 6 s of chained swipes (the bar's S1 window). */
    const val FLING_SECONDS = 6.0

    /**
     * The fling must have moved the document at least this many LINES: half of the platform's maximum fling velocity
     * ([maxFlingPxPerS], ViewConfiguration.scaledMaximumFlingVelocity) held for [seconds], in rows of [rowPx] px, with
     * [rowsPerLine] rows per document line (a long line wraps into several rows).
     */
    fun flingThresholdLines(maxFlingPxPerS: Float, seconds: Double, rowPx: Double, rowsPerLine: Double): Double =
        0.5 * maxFlingPxPerS * seconds / (rowPx * rowsPerLine)

    /** True when the first visible line moved down by at least [thresholdLines]; a fling that did not move the document is false. */
    fun flingScrolled(firstLineBefore: Int, firstLineAfter: Int, thresholdLines: Double): Boolean =
        firstLineAfter - firstLineBefore >= thresholdLines

    /** The 0-based middle line of a document of [lineCount] lines (the bar types at the middle line). */
    fun middleLine(lineCount: Int): Int = lineCount / 2

    /** The text offset of the first character of the 0-based [line]; -1 when the text has fewer lines. */
    fun lineStartOffset(text: String, line: Int): Int {
        var start = 0
        repeat(line) {
            val nl = text.indexOf('\n', start)
            if (nl < 0) return -1
            start = nl + 1
        }
        return if (start <= text.length) start else -1
    }

    /** Length of the 0-based [line] without its line break; -1 when the text has fewer lines. */
    fun lineLength(text: String, line: Int): Int {
        val start = lineStartOffset(text, line)
        if (start < 0) return -1
        val nl = text.indexOf('\n', start)
        return (if (nl < 0) text.length else nl) - start
    }

    /** The phase a frame belongs to: the last mark at or before its intended vsync ([marks] sorted by time); "setup" before the first. */
    fun phaseOf(marks: List<Pair<Long, String>>, vsyncNs: Long): String =
        marks.lastOrNull { it.first <= vsyncNs }?.second ?: "setup"
}

/**
 * One frame's FrameMetrics stage durations, in ns. ui = INPUT_HANDLING + ANIMATION + LAYOUT_MEASURE + DRAW (the main thread's part),
 * render = SYNC + COMMAND_ISSUE + SWAP_BUFFERS (the render thread's part), swap = SWAP_BUFFERS alone, unknown = UNKNOWN_DELAY.
 */
class FrameStages(val total: Long, val ui: Long, val render: Long, val swap: Long, val unknown: Long) {
    /** What the UI and render stages do not account for (the delay before the frame, and anything else in the total). */
    val gap: Long get() = total - ui - render
}

/** The stage split of a set of frames as a JSON object: p50/p90 of each part, the jank share from the same frames, the gap. */
object StageStats {
    private fun f(v: Double) = String.format(Locale.ROOT, "%.1f", v)
    private fun ms(v: List<Long>, p: Int) = f(BenchStats.percentile(v.map { it / 1e6 }, p).let { if (it.isNaN()) 0.0 else it })

    fun json(frames: List<FrameStages>): String {
        val t = frames.map { it.total }; val u = frames.map { it.ui }; val r = frames.map { it.render }
        val s = frames.map { it.swap }; val g = frames.map { it.gap }; val k = frames.map { it.unknown }
        return "{\"frames\":${frames.size},\"janky\":${BenchStats.jankyFrames(t, BenchStats.BAR_JANK_NS)},\"jank_pct\":${f(BenchStats.barJankPct(t))}," +
            "\"total_p50_ms\":${ms(t, 50)},\"total_p90_ms\":${ms(t, 90)},\"ui_p50_ms\":${ms(u, 50)},\"ui_p90_ms\":${ms(u, 90)}," +
            "\"render_p50_ms\":${ms(r, 50)},\"render_p90_ms\":${ms(r, 90)},\"swap_p50_ms\":${ms(s, 50)},\"swap_p90_ms\":${ms(s, 90)}," +
            "\"gap_p50_ms\":${ms(g, 50)},\"gap_p90_ms\":${ms(g, 90)},\"unknown_p50_ms\":${ms(k, 50)}}"
    }
}

/** The control run's numbers (a plain list of text rows over the same file): one JSON line, same fling fields as [BenchRun]. */
data class ControlRun(
    val jankPct: Double,
    val flingFrames: Int,
    val flingJankyFrames: Int,
    val flingFirstLineBefore: Int,
    val flingFirstLineAfter: Int,
    val flingThresholdLines: Double,
    val flingRowsPerLine: Double,
    val stagesJson: String,
    val debuggable: Boolean,
    val fileBytes: Int,
    val device: String,
    val api: Int,
    val hostLoad: String,
) {
    private fun f(v: Double) = String.format(Locale.ROOT, "%.1f", v)

    fun toJson(): String =
        "{\"target\":\"control\",\"jank_pct\":${f(jankPct)},\"fling_frames\":$flingFrames,\"fling_janky_frames\":$flingJankyFrames," +
            "\"fling_first_line_before\":$flingFirstLineBefore,\"fling_first_line_after\":$flingFirstLineAfter," +
            "\"fling_scroll_lines\":${flingFirstLineAfter - flingFirstLineBefore},\"fling_threshold_lines\":${f(flingThresholdLines)}," +
            "\"fling_rows_per_line\":${f(flingRowsPerLine)},\"stages\":$stagesJson,\"debuggable\":$debuggable,\"file_bytes\":$fileBytes," +
            "\"device\":\"${device.replace("\"", "'")}\",\"api\":$api,\"host_load\":\"${hostLoad.replace("\"", "'")}\"}"
}

/** One run's numbers: one line of JSON ([toJson]) or tab-separated ([toTsv], columns in [TSV_HEADER]). */
data class BenchRun(
    val firstEditableMs: Double,
    val firstEditableWarmMs: Double,
    val typingP50Ms: Double,
    val typingP95Ms: Double,
    val typingTopP50Ms: Double,
    val jankPct: Double,
    val flingFrames: Int,
    val flingJankyFrames: Int,
    val flingFirstLineBefore: Int,
    val flingFirstLineAfter: Int,
    val flingLastLineAfter: Int,
    val flingThresholdLines: Double,
    val flingRowsPerLine: Double,
    val imeVisibleAtFling: Boolean,
    val midLine: Int,
    val midTypedLine: Int,
    val midCharsLanded: Int,
    val jank1667TypingScrollPct: Double,
    val frames: Int,
    val keystrokes: Int,
    val debuggable: Boolean,
    val fileBytes: Int,
    val device: String,
    val api: Int,
    val hostLoad: String,
    val stagesJson: String = "{}",
) {
    private fun f(v: Double) = String.format(Locale.ROOT, "%.1f", v)

    fun toJson(): String =
        "{\"target\":\"editor\",\"first_editable_ms\":${f(firstEditableMs)},\"first_editable_warm_ms\":${f(firstEditableWarmMs)}," +
            "\"typing_p50_ms\":${f(typingP50Ms)},\"typing_p95_ms\":${f(typingP95Ms)},\"typing_top_p50_ms\":${f(typingTopP50Ms)}," +
            "\"jank_pct\":${f(jankPct)},\"fling_frames\":$flingFrames,\"fling_janky_frames\":$flingJankyFrames," +
            "\"fling_first_line_before\":$flingFirstLineBefore,\"fling_first_line_after\":$flingFirstLineAfter,\"fling_last_line_after\":$flingLastLineAfter," +
            "\"fling_scroll_lines\":${flingFirstLineAfter - flingFirstLineBefore},\"fling_threshold_lines\":${f(flingThresholdLines)},\"fling_rows_per_line\":${f(flingRowsPerLine)}," +
            "\"ime_visible_at_fling\":$imeVisibleAtFling,\"mid_line\":$midLine,\"mid_typed_line\":$midTypedLine,\"mid_chars_landed\":$midCharsLanded," +
            "\"jank_1667_typing_scroll_pct\":${f(jank1667TypingScrollPct)}," +
            "\"frames\":$frames,\"keystrokes\":$keystrokes,\"debuggable\":$debuggable,\"file_bytes\":$fileBytes," +
            "\"device\":\"${device.replace("\"", "'")}\",\"api\":$api,\"host_load\":\"${hostLoad.replace("\"", "'")}\",\"stages\":$stagesJson}"

    fun toTsv(): String = listOf(
        f(firstEditableMs), f(firstEditableWarmMs), f(typingP50Ms), f(typingP95Ms), f(typingTopP50Ms), f(jankPct),
        flingFrames, flingJankyFrames, flingFirstLineBefore, flingFirstLineAfter, flingLastLineAfter, f(flingThresholdLines), f(flingRowsPerLine),
        imeVisibleAtFling, midLine, midTypedLine, midCharsLanded, f(jank1667TypingScrollPct), frames, keystrokes, debuggable, fileBytes, device, api, hostLoad,
    ).joinToString("\t")

    companion object {
        const val TSV_HEADER = "first_editable_ms\tfirst_editable_warm_ms\ttyping_p50_ms\ttyping_p95_ms\ttyping_top_p50_ms\tjank_pct\tfling_frames\tfling_janky_frames\tfling_first_line_before\tfling_first_line_after\tfling_last_line_after\tfling_threshold_lines\tfling_rows_per_line\time_visible_at_fling\tmid_line\tmid_typed_line\tmid_chars_landed\tjank_1667_typing_scroll_pct\tframes\tkeystrokes\tdebuggable\tfile_bytes\tdevice\tapi\thost_load"
    }
}

/** The generated test file: mixed line lengths, a few blank lines, and ONE very long line. Deterministic for a seed. */
object BenchFile {
    const val LONG_LINE_CHARS = 200_000

    fun generate(targetChars: Int, seed: Long = 312): String {
        val rnd = java.util.Random(seed)
        val words = listOf("alpha", "beta", "gamma", "delta", "value", "config", "render", "frame", "token", "path", "= ", "=> ", "{ }", "0x1f")
        val sb = StringBuilder(targetChars + 4096)
        var n = 0
        val longAt = targetChars / 2
        var longDone = false
        while (sb.length < targetChars) {
            if (!longDone && sb.length >= longAt) {
                repeat(LONG_LINE_CHARS / 8) { sb.append("longword") }
                sb.append('\n')
                longDone = true
                continue
            }
            val len = when (rnd.nextInt(10)) { 0 -> 0; 1, 2 -> 4 + rnd.nextInt(16); 9 -> 160 + rnd.nextInt(120); else -> 30 + rnd.nextInt(60) }
            val line = StringBuilder()
            while (line.length < len) line.append(words[rnd.nextInt(words.size)]).append(' ')
            sb.append(n++).append(": ").append(line.toString().trimEnd()).append('\n')
        }
        return sb.toString()
    }
}
