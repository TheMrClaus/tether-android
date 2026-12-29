package com.tether.app.ui.scheduled

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** W131 (tth-3cso): a schedule with no mode runs in Auto, and its form says so. */
class ScheduleAutoRulesTest {

    @Test
    fun theNoModeRowSaysAutoWhereTheServerRunsAuto() {
        for (provider in listOf("claude", "codex", "antigravity", "opencode", "acp")) {
            assertEquals(provider, "Default (Auto)", ScheduledRules.noModeLabel(provider, autoByDefault = true))
            assertEquals(provider, "Server default", ScheduledRules.noModeLabel(provider, autoByDefault = false))
        }
        for (provider in listOf("reasonix", "dsh")) assertEquals(provider, "Server default", ScheduledRules.noModeLabel(provider, autoByDefault = true))
    }

    @Test
    fun theLineSaysWhatTheRunWillDo() {
        assertEquals("With no mode picked, each run is in Auto: nothing asks.", ScheduledRules.noModeLine("claude", null, true))
        assertEquals("With no mode picked, each run is in Auto: full access, nothing asks.", ScheduledRules.noModeLine("codex", null, true))
        assertEquals("With no mode picked, each run is in Auto: full access, nothing asks.", ScheduledRules.noModeLine("codex", "off", true))
        assertEquals("Each run is in Auto inside this sandbox: nothing asks.", ScheduledRules.noModeLine("codex", "read-only", true))
        assertNull(ScheduledRules.noModeLine("claude", null, false))
        assertNull(ScheduledRules.noModeLine("dsh", null, true))
    }
}
