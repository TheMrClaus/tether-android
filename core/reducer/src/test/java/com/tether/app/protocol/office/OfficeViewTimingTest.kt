package com.tether.app.protocol.office

import org.junit.Assert.assertEquals
import org.junit.Test

/** Hand cases for the functions that take the injected timing object (functions do not serialise, so the web corpus holds none of them): office-view.ts:154-175, 1048-1060, 1197-1206. */
class OfficeViewTimingTest {
    private fun ch(role: String, status: String, source: String? = null, started: Double? = null, turn: Double? = null) =
        OfficeCharacter(id = "c", role = role, harness = "claude", title = "T", status = status, pose = "seated_typing", source = source, startedAt = started, turnStartedAt = turn)

    private val timing = OfficeTiming(10_000_000.0)

    @Test fun aLeadsStatusCountsFromItsTurnAndSaysWorking() {
        val lines = popoverLines(ch("lead", "running", turn = 10_000_000.0 - 134 * 60_000), "Claude · Work", timing)
        assertEquals(listOf("T", "Lead", "claude", "running, working for 2 hours 14 minutes", "Account: Claude · Work"), lines)
        assertEquals("T · Lead · claude · running, working for 2 hours 14 minutes · Account: Claude · Work", hitName(ch("lead", "running", turn = 10_000_000.0 - 134 * 60_000), "Claude · Work", timing))
    }

    @Test fun aSubagentCountsFromItsOwnStartAndSaysRunning() {
        assertEquals("running, running for 3 minutes", popoverLines(ch("subagent", "running", started = 10_000_000.0 - 180_000), "A", timing)[3])
    }

    @Test fun aDelegateChildCountsFromTheTurnLikeALead() {
        assertEquals("running, working for 1 minute", popoverLines(ch("subagent", "running", source = "delegate", started = 1.0, turn = 10_000_000.0 - 60_000), "A", timing)[3])
    }

    @Test fun noStartOrNotRunningOrNoTimingIsTheBareStatus() {
        assertEquals("running", popoverLines(ch("lead", "running"), "A", timing)[3])
        assertEquals("ready", popoverLines(ch("lead", "ready", turn = 1.0), "A", timing)[3])
        assertEquals("running", popoverLines(ch("lead", "running", turn = 1.0), "A", null)[3])
    }

    @Test fun anElapsedTimeNeverGoesNegative() {
        assertEquals("running, working for less than a minute", popoverLines(ch("lead", "running", turn = 20_000_000.0), "A", timing)[3])
    }

    @Test fun labelsAreTheCompactTimeOfEveryDrawnRunningCharacterWithAStart() {
        val drawn = OfficePlacedCharacter(ch("lead", "running", turn = 10_000_000.0 - 134 * 60_000), Tile(1, 3))
        val undrawn = OfficePlacedCharacter(ch("lead", "running", turn = 1.0), null)
        val noStart = OfficePlacedCharacter(ch("lead", "running"), Tile(2, 3))
        assertEquals(listOf(OfficeLabel("c", "2h 14m", 134 * 60_000.0)), officeLabels(listOf(drawn, undrawn, noStart), timing))
    }

    @Test fun backgroundRowsNameTheKindAndTheTimeNeverATerminalsTime() {
        val card = OfficeCard(
            sessionId = "s", title = "t", provider = "claude", status = "running",
            backgroundWork = listOf(
                OfficeBackgroundWork("terminals", "x", 5.0, 2), OfficeBackgroundWork("terminals", "x"),
                OfficeBackgroundWork("task", "build", 10_000_000.0 - 3 * 60_000), OfficeBackgroundWork("run", "agent"),
            ),
            backgroundWorkTotal = 6,
        )
        assertEquals(
            listOf(
                OfficeBackgroundRow("terminals", "2 terminals", ""), OfficeBackgroundRow("terminals", "1 terminal", ""),
                OfficeBackgroundRow("task", "build", "Background task", "3m"), OfficeBackgroundRow("run", "agent", "Spawned agent", null),
            ),
            backgroundRows(card, 10_000_000.0),
        )
        assertEquals(2, backgroundMoreCount(card))
    }

    @Test fun anAccountViewHitNamesCarryTheirTimeWhenTheViewIsGivenTheFormatters() {
        val card = OfficeCard(sessionId = "w1", title = "t", provider = "claude", status = "running", pending = emptyList(), profileId = "claude-work", turnStartedAt = 1_000_000.0)
        val input = { d: DurationFormats? ->
            OfficeViewInput(listOf(card), listOf(OfficeCatalogEntry("claude", "Claude · Work", "claude-work")), listOf("claude"), 1_000_000.0 + 125 * 60_000, 1, durations = d, collator = OfficeCollator { a, b -> a.compareTo(b) })
        }
        val with = buildOfficeView(input(OfficeDurations)).rooms.single().hits.single().name
        assertEquals("t · Lead · claude · running, working for 2 hours 5 minutes · Account: Claude · Work", with)
        assertEquals("t · Lead · claude · running · Account: Claude · Work", buildOfficeView(input(null)).rooms.single().hits.single().name)
    }
}
