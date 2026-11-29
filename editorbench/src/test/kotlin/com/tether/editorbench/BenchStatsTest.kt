package com.tether.editorbench

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BenchStatsTest {
    @Test fun p50AndP95AreNearestRankOnFixedInput() {
        val v = (1..100).map { it.toDouble() }.shuffled(java.util.Random(1))
        assertEquals(50.0, BenchStats.percentile(v, 50), 0.0)
        assertEquals(95.0, BenchStats.percentile(v, 95), 0.0)
        assertEquals(20.0, BenchStats.percentile(listOf(10.0, 20.0, 30.0, 40.0), 50), 0.0)
        assertEquals(7.0, BenchStats.percentile(listOf(7.0), 95), 0.0)
        assertTrue(BenchStats.percentile(emptyList(), 50).isNaN())
    }

    @Test fun jankIsTheShareOfFramesOverTheBudget() {
        val budget = 16_666_667L
        // 3 of 20 frames are over budget; exactly on budget is not jank.
        val frames = List(17) { 10_000_000L } + listOf(budget, 16_666_668L, 40_000_000L, 90_000_000L)
        assertEquals(3 / 21.0 * 100.0, BenchStats.jankPct(frames, budget), 1e-9)
        assertEquals(0.0, BenchStats.jankPct(emptyList(), budget), 0.0)
        assertEquals(15.0, BenchStats.jankPct(List(17) { 1L } + List(3) { 99_000_000L }, budget), 1e-9)
    }

    @Test fun barJankCountsFlingFramesOver20Ms() {
        // 4 of 20 fling frames are over 20 ms; exactly 20 ms is not jank, and 16.8 ms (a pinned 60 Hz frame) is not either.
        val frames = List(15) { 16_800_000L } + listOf(20_000_000L, 20_000_001L, 35_000_000L, 80_000_000L, 21_000_000L)
        assertEquals(4 / 20.0 * 100.0, BenchStats.barJankPct(frames), 1e-9)
        assertEquals(0.0, BenchStats.barJankPct(emptyList()), 0.0)
    }

    @Test fun keyToFrameEndRunsFromTheInputToTheEndOfTheFrame() {
        // key at t=1000 ms, frame intended at 1010 ms, took 22 ms: the frame ends at 1032 ms, 32 ms after the key.
        assertEquals(32.0, BenchStats.keyToFrameEndMs(1_000_000_000L, 1_010_000_000L, 22_000_000L), 1e-9)
        assertEquals(16.5, BenchStats.keyToFrameEndMs(5_000_000L, 5_000_000L, 16_500_000L), 1e-9)
    }

    @Test fun reportLinesCarryEveryColumn() {
        val r = BenchRun(812.34, 301.0, 12.5, 31.0, 14.0, 7.14, 150, 88.2, 210, 100, false, 5_242_880, "sdk_gphone64_x86_64", 36, "load 1.50")
        assertEquals(BenchRun.TSV_HEADER.split('\t').size, r.toTsv().split('\t').size)
        assertTrue(r.toJson().startsWith("{\"first_editable_ms\":812.3,"))
        assertTrue(r.toJson().contains("\"jank_pct\":7.1,\"fling_frames\":150,\"jank_1667_typing_scroll_pct\":88.2,\"frames\":210"))
        assertTrue(r.toJson().contains("\"debuggable\":false"))
        assertTrue(r.toJson().endsWith("\"api\":36,\"host_load\":\"load 1.50\"}"))
    }

    @Test fun generatedFileIsAboutFiveMiBWithMixedLinesAndOneLongLine() {
        val text = BenchFile.generate(5 * 1024 * 1024)
        assertTrue(text.length in 5 * 1024 * 1024..5 * 1024 * 1024 + 300_000)
        val lines = text.split('\n')
        assertEquals(1, lines.count { it.length >= BenchFile.LONG_LINE_CHARS })
        assertTrue(lines.any { it.isEmpty() } && lines.any { it.length in 1..30 } && lines.any { it.length > 150 })
        assertEquals(text, BenchFile.generate(5 * 1024 * 1024))
    }
}
