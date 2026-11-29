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
    val jank1667TypingScrollPct: Double,
    val frames: Int,
    val keystrokes: Int,
    val debuggable: Boolean,
    val fileBytes: Int,
    val device: String,
    val api: Int,
    val hostLoad: String,
) {
    private fun f(v: Double) = String.format(Locale.ROOT, "%.1f", v)

    fun toJson(): String =
        "{\"first_editable_ms\":${f(firstEditableMs)},\"first_editable_warm_ms\":${f(firstEditableWarmMs)}," +
            "\"typing_p50_ms\":${f(typingP50Ms)},\"typing_p95_ms\":${f(typingP95Ms)},\"typing_top_p50_ms\":${f(typingTopP50Ms)}," +
            "\"jank_pct\":${f(jankPct)},\"fling_frames\":$flingFrames,\"jank_1667_typing_scroll_pct\":${f(jank1667TypingScrollPct)}," +
            "\"frames\":$frames,\"keystrokes\":$keystrokes,\"debuggable\":$debuggable,\"file_bytes\":$fileBytes," +
            "\"device\":\"${device.replace("\"", "'")}\",\"api\":$api,\"host_load\":\"${hostLoad.replace("\"", "'")}\"}"

    fun toTsv(): String = listOf(
        f(firstEditableMs), f(firstEditableWarmMs), f(typingP50Ms), f(typingP95Ms), f(typingTopP50Ms), f(jankPct),
        flingFrames, f(jank1667TypingScrollPct), frames, keystrokes, debuggable, fileBytes, device, api, hostLoad,
    ).joinToString("\t")

    companion object {
        const val TSV_HEADER = "first_editable_ms\tfirst_editable_warm_ms\ttyping_p50_ms\ttyping_p95_ms\ttyping_top_p50_ms\tjank_pct\tfling_frames\tjank_1667_typing_scroll_pct\tframes\tkeystrokes\tdebuggable\tfile_bytes\tdevice\tapi\thost_load"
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
