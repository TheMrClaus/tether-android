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

    /** Percent of frames whose total duration is over the [budgetNs] (one display interval); 0 when there are no frames. */
    fun jankPct(frameNs: List<Long>, budgetNs: Long): Double =
        if (frameNs.isEmpty()) 0.0 else 100.0 * frameNs.count { it > budgetNs } / frameNs.size

    fun nsToMs(ns: Long): Double = ns / 1_000_000.0
}

/** One run's numbers: one line of JSON ([toJson]) or tab-separated ([toTsv], columns in [TSV_HEADER]). */
data class BenchRun(
    val firstEditableMs: Double,
    val firstEditableWarmMs: Double,
    val typingP50Ms: Double,
    val typingP95Ms: Double,
    val typingMidP50Ms: Double,
    val jankPct: Double,
    val frames: Int,
    val keystrokes: Int,
    val fileBytes: Int,
    val device: String,
    val api: Int,
    val hostLoad: String,
) {
    private fun f(v: Double) = String.format(Locale.ROOT, "%.1f", v)

    fun toJson(): String =
        "{\"first_editable_ms\":${f(firstEditableMs)},\"first_editable_warm_ms\":${f(firstEditableWarmMs)}," +
            "\"typing_p50_ms\":${f(typingP50Ms)},\"typing_p95_ms\":${f(typingP95Ms)},\"typing_mid_p50_ms\":${f(typingMidP50Ms)}," +
            "\"jank_pct\":${f(jankPct)},\"frames\":$frames,\"keystrokes\":$keystrokes,\"file_bytes\":$fileBytes," +
            "\"device\":\"${device.replace("\"", "'")}\",\"api\":$api,\"host_load\":\"${hostLoad.replace("\"", "'")}\"}"

    fun toTsv(): String = listOf(
        f(firstEditableMs), f(firstEditableWarmMs), f(typingP50Ms), f(typingP95Ms), f(typingMidP50Ms), f(jankPct),
        frames, keystrokes, fileBytes, device, api, hostLoad,
    ).joinToString("\t")

    companion object {
        const val TSV_HEADER = "first_editable_ms\tfirst_editable_warm_ms\ttyping_p50_ms\ttyping_p95_ms\ttyping_mid_p50_ms\tjank_pct\tframes\tkeystrokes\tfile_bytes\tdevice\tapi\thost_load"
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
