package com.tether.editorbench

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test fun flingMustMoveTheDocumentAtLeastHalfTheMaxVelocityOverSixSeconds() {
        // 21 000 px/s max velocity, 6 s, 63 px rows, 2 rows per line: half the distance is 63 000 px = 1 000 rows = 500 lines.
        val threshold = BenchStats.flingThresholdLines(21_000f, BenchStats.FLING_SECONDS, 63.0, 2.0)
        assertEquals(500.0, threshold, 1e-9)
        assertTrue(BenchStats.flingScrolled(0, 500, threshold))
        assertTrue(BenchStats.flingScrolled(120, 900, threshold))
        assertFalse(BenchStats.flingScrolled(0, 499, threshold))
        // The document that stayed at line 0 (the earlier driver's fling) is never a scroll.
        assertFalse(BenchStats.flingScrolled(0, 0, threshold))
        assertFalse(BenchStats.flingScrolled(40, 10, threshold))
    }

    @Test fun middleLineAndLineOffsetsFindTheRealLine() {
        val text = "zero\n\ntwo is here\nthree"
        assertEquals(2, BenchStats.middleLine(5))
        assertEquals(0, BenchStats.lineStartOffset(text, 0))
        assertEquals(5, BenchStats.lineStartOffset(text, 1))
        assertEquals(6, BenchStats.lineStartOffset(text, 2))
        assertEquals(18, BenchStats.lineStartOffset(text, 3))
        assertEquals(-1, BenchStats.lineStartOffset(text, 4))
        assertEquals(4, BenchStats.lineLength(text, 0))
        assertEquals(0, BenchStats.lineLength(text, 1))
        assertEquals(11, BenchStats.lineLength(text, 2))
        assertEquals(5, BenchStats.lineLength(text, 3))
        assertEquals(-1, BenchStats.lineLength(text, 9))
    }

    @Test fun theGeneratedFilesMiddleLineIsAnOrdinaryLine() {
        val text = BenchFile.generate(5 * 1024 * 1024)
        val lines = text.count { it == '\n' } + 1
        val mid = BenchStats.middleLine(lines)
        assertTrue(BenchStats.lineLength(text, mid) in 1..1000)
        assertTrue(text.startsWith("0: ", BenchStats.lineStartOffset(text, 0)))
    }

    @Test fun framesAreFilteredIntoPhasesByTheirVsync() {
        val marks = listOf(100L to "open", 200L to "fling", 800L to "tail", 1000L to "settle")
        assertEquals("setup", BenchStats.phaseOf(marks, 99))
        assertEquals("open", BenchStats.phaseOf(marks, 100))
        assertEquals("fling", BenchStats.phaseOf(marks, 200))
        assertEquals("fling", BenchStats.phaseOf(marks, 799))
        assertEquals("tail", BenchStats.phaseOf(marks, 800))
        assertEquals("settle", BenchStats.phaseOf(marks, 5000))
        assertEquals(3, BenchStats.jankyFrames(listOf(1L, 21_000_000L, 20_000_001L, 90_000_000L, 20_000_000L), BenchStats.BAR_JANK_NS))
    }

    @Test fun reportLinesCarryEveryColumn() {
        val r = BenchRun(812.34, 301.0, 12.5, 31.0, 14.0, 7.14, 150, 11, 0, 1450, 1490, 500.0, 1.9, false, 37_000, 37_000, 60, 88.2, 210, 100, false, 5_242_880, "sdk_gphone64_x86_64", 36, "load 1.50")
        assertEquals(BenchRun.TSV_HEADER.split('\t').size, r.toTsv().split('\t').size)
        assertTrue(r.toJson().startsWith("{\"target\":\"editor\",\"first_editable_ms\":812.3,"))
        assertTrue(r.toJson().contains("\"jank_pct\":7.1,\"fling_frames\":150,\"fling_janky_frames\":11,\"fling_first_line_before\":0,\"fling_first_line_after\":1450,\"fling_last_line_after\":1490,"))
        assertTrue(r.toJson().contains("\"fling_scroll_lines\":1450,\"fling_threshold_lines\":500.0,\"fling_rows_per_line\":1.9,\"ime_visible_at_fling\":false,\"mid_line\":37000,\"mid_typed_line\":37000,\"mid_chars_landed\":60,"))
        assertTrue(r.toJson().contains("\"jank_1667_typing_scroll_pct\":88.2,\"frames\":210"))
        assertTrue(r.toJson().contains("\"debuggable\":false"))
        assertTrue(r.toJson().endsWith("\"api\":36,\"host_load\":\"load 1.50\",\"stages\":{}}"))
    }

    @Test fun generatedFileIsAboutFiveMiBWithMixedLinesAndOneLongLine() {
        val text = BenchFile.generate(5 * 1024 * 1024)
        assertTrue(text.length in 5 * 1024 * 1024..5 * 1024 * 1024 + 300_000)
        val lines = text.split('\n')
        assertEquals(1, lines.count { it.length >= BenchFile.LONG_LINE_CHARS })
        assertTrue(lines.any { it.isEmpty() } && lines.any { it.length in 1..30 } && lines.any { it.length > 150 })
        assertEquals(text, BenchFile.generate(5 * 1024 * 1024))
    }

    @Test fun stageSplitReportsPercentilesJankAndTheGapFromTheSameFrames() {
        // 10 frames: totals 10..100 ms; ui 1 ms, render = total - 3 ms, so the gap is 2 ms (the unknown delay) on every frame.
        val ms = 1_000_000L
        val frames = (1..10).map { FrameStages(total = it * 10 * ms, ui = 1 * ms, render = (it * 10 - 3) * ms, swap = (it * 10 - 5) * ms, unknown = 2 * ms) }
        assertTrue(frames.all { it.gap == 2 * ms })
        val j = StageStats.json(frames)
        assertTrue(j, j.startsWith("{\"frames\":10,\"janky\":8,\"jank_pct\":80.0,\"total_p50_ms\":50.0,\"total_p90_ms\":90.0,\"ui_p50_ms\":1.0,\"ui_p90_ms\":1.0,"))
        assertTrue(j, j.contains("\"render_p50_ms\":47.0,\"render_p90_ms\":87.0,\"swap_p50_ms\":45.0,\"swap_p90_ms\":85.0,\"gap_p50_ms\":2.0,\"gap_p90_ms\":2.0,\"unknown_p50_ms\":2.0}"))
        assertTrue(StageStats.json(emptyList()).startsWith("{\"frames\":0,\"janky\":0,\"jank_pct\":0.0,"))
    }

    @Test fun controlRunLineCarriesTheTargetAndTheStages() {
        val c = ControlRun(4.2, 360, 15, 0, 1200, 450.0, 1.5, StageStats.json(emptyList()), false, 5_242_880, "sdk", 36, "load 2.00")
        assertTrue(c.toJson().startsWith("{\"target\":\"control\",\"jank_pct\":4.2,\"fling_frames\":360,\"fling_janky_frames\":15,"))
        assertTrue(c.toJson().contains("\"fling_scroll_lines\":1200,\"fling_threshold_lines\":450.0,"))
        assertTrue(c.toJson().endsWith("\"host_load\":\"load 2.00\"}"))
    }
}
