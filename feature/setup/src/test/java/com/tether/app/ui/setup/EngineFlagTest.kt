package com.tether.app.ui.setup

import com.tether.app.client.EngineDetection
import org.junit.Assert.assertEquals
import org.junit.Test

/** AI-A1b: logic here reads structure, never the drawn words. Each case hands it other words (pt-BR) and expects the same behaviour. */
class EngineFlagTest {
    @Test fun theFlagIsTheStateOfTheRow() {
        fun det(found: Boolean, source: String) = EngineDetection(found = found, version = null, source = source, configDir = null, binPath = null)
        assertEquals(EngineFlag.Bundled, engineFlag(true, true, null, ""))
        assertEquals(EngineFlag.None, engineFlag(true, false, null, ""))
        assertEquals(EngineFlag.Bundled, engineFlag(false, true, det(true, "bundled"), ""))
        assertEquals(EngineFlag.Detected, engineFlag(false, true, det(true, "host install"), ""))
        assertEquals(EngineFlag.Manual, engineFlag(false, true, det(false, "not found"), "/opt/bin"))
        assertEquals(EngineFlag.NotFound, engineFlag(false, true, det(false, "not found"), ""))
        assertEquals(EngineFlag.Scanning, engineFlag(false, true, null, ""))
        assertEquals(listOf("", "BUNDLED", "DETECTED", "MANUAL", "NOT FOUND", "SCANNING"), EngineFlag.entries.map { it.text })
    }
}
