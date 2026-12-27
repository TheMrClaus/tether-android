package com.tether.app.ui.scheduled

import org.junit.Assert.assertEquals
import org.junit.Test

/** The English of every counted and composed schedules sentence. */
class ScheduledPhrasesTest {
    @Test fun `completed runs`() {
        assertEquals("0 completed", ScheduledPhrases.completed(0))
        assertEquals("1 completed", ScheduledPhrases.completed(1))
        assertEquals("2 completed", ScheduledPhrases.completed(2))
        assertEquals("1500 completed", ScheduledPhrases.completed(1500))
    }

    @Test fun `relative minutes`() {
        assertEquals("this minute", ScheduledRules.relative(0L, "minute"))
        assertEquals("in 1 minute", ScheduledRules.relative(1L, "minute"))
        assertEquals("in 2 minutes", ScheduledRules.relative(2L, "minute"))
        assertEquals("in 1500 minutes", ScheduledRules.relative(1500L, "minute"))
        assertEquals("this minute", ScheduledRules.relative(-0L, "minute"))
        assertEquals("1 minute ago", ScheduledRules.relative(-1L, "minute"))
        assertEquals("2 minutes ago", ScheduledRules.relative(-2L, "minute"))
        assertEquals("1500 minutes ago", ScheduledRules.relative(-1500L, "minute"))
    }

    @Test fun `relative hours`() {
        assertEquals("this hour", ScheduledRules.relative(0L, "hour"))
        assertEquals("in 1 hour", ScheduledRules.relative(1L, "hour"))
        assertEquals("in 2 hours", ScheduledRules.relative(2L, "hour"))
        assertEquals("in 1500 hours", ScheduledRules.relative(1500L, "hour"))
        assertEquals("this hour", ScheduledRules.relative(-0L, "hour"))
        assertEquals("1 hour ago", ScheduledRules.relative(-1L, "hour"))
        assertEquals("2 hours ago", ScheduledRules.relative(-2L, "hour"))
        assertEquals("1500 hours ago", ScheduledRules.relative(-1500L, "hour"))
    }

    @Test fun `relative days`() {
        assertEquals("today", ScheduledRules.relative(0L, "day"))
        assertEquals("tomorrow", ScheduledRules.relative(1L, "day"))
        assertEquals("in 2 days", ScheduledRules.relative(2L, "day"))
        assertEquals("in 1500 days", ScheduledRules.relative(1500L, "day"))
        assertEquals("today", ScheduledRules.relative(-0L, "day"))
        assertEquals("yesterday", ScheduledRules.relative(-1L, "day"))
        assertEquals("2 days ago", ScheduledRules.relative(-2L, "day"))
        assertEquals("1500 days ago", ScheduledRules.relative(-1500L, "day"))
    }

    @Test fun `status pill words`() {
        assertEquals("Running", ScheduledPhrases.statusLabel("Running"))
        assertEquals("Active", ScheduledPhrases.statusLabel("active"))
        assertEquals("Paused", ScheduledPhrases.statusLabel("paused"))
        assertEquals("Completed", ScheduledPhrases.statusLabel("completed"))
        assertEquals("other", ScheduledPhrases.statusLabel("other"))
    }

    @Test fun `consent sentence parts`() {
        val parts = ScheduledPhrases.setupConsent("main")
        assertEquals(listOf("Its committed ", "tether.json", " on ", "main"), parts.take(4))
        assertEquals(5, parts.size)
        assertEquals(
            " declares setup that runs outside the agent's sandbox. Approving saves these exact commands with the schedule; a run whose setup " +
                "differs runs none. The files they run come from the branch as it is at each run. Teardown is not approved here: it is asked " +
                "for when a run's session is ended.",
            parts[4],
        )
    }
}
