package com.tether.app.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** ACTROW-a S3 (chat-view.tsx:5908, step-sheet.tsx:182): the sheet's target carries the denial and the turn's openness. */
class ActivityTargetContextTest {
    @Test fun aDenialAnchoredToTheOpenBlockMakesTheSheetsViewSayDenied() {
        val f = ApprovalFixtures.denials
        val target = activityTarget(f.projection, f.tree, "t1/toolu_b", showThinking = true) as ActivityTarget.Tool
        assertTrue(target.denied)
        assertEquals("denied", target.stepView(StepRowContext())!!.stateWord)
    }

    @Test fun aBlockWithoutADenialIsNotDenied() {
        val f = ActivityFixtures.kinds
        val target = activityTarget(f.projection, f.tree, "t1/k2", showThinking = true) as ActivityTarget.Tool
        assertFalse(target.denied)
        assertEquals("done", target.stepView(StepRowContext())!!.stateWord)
    }

    @Test fun aThinkingTargetIsTurnOpenWhileItsTurnIsNotDone() {
        val s = ActivityFixtures.Script()
        s.start("Think.")
        s.thinking("th1", "weighing", done = false)
        val open = s.fold()
        val key = "t1/th1"
        val running = activityTarget(open.projection, open.tree, key, showThinking = true) as ActivityTarget.Thinking
        assertTrue(running.turnOpen)
        assertEquals("Thinking", running.stepView(StepRowContext())!!.verb)
        val done = ChatFixtures.thinking
        val finished = activityTarget(done.projection, done.tree, "t1/t1:th0", showThinking = true) as ActivityTarget.Thinking
        assertFalse(finished.turnOpen)
        assertEquals("Thought", finished.stepView(StepRowContext())!!.verb)
    }
}
