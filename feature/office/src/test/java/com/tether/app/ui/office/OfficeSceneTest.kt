package com.tether.app.ui.office

import androidx.compose.ui.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.tether.app.protocol.office.DrawOp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** L8b R12-R19 model rows: chips, the Workspaces entry, the strip, the plate texts, the foot, the pills (office-view.tsx:716-830, 859-930). */
@RunWith(RobolectricTestRunner::class)
class OfficeSceneTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test fun theWholeOfficeHasTheChipsOfTheWebCaptureAndTheWorkspacesEntry() {
        val s = OfficeFixture.scene(ctx)
        assertEquals(
            listOf("5 accounts", "1 lead working", "0 waiting on you", "0 need attention", "4 No sessions: Codex, Pi, DeepSeek Harness, Antigravity", "3 subagents"),
            s.chips.map { it.text },
        )
        assertEquals("Open the workspace view (1 workspace)", s.workspaceEntry?.name)
        assertEquals("Workspaces", s.workspaceEntry?.label)
    }

    // Plant: show the entry in the harness view -> red (C-1).
    @Test fun theWorkspacesEntryIsTheWholeOfficeOnly() {
        assertNull(OfficeFixture.scene(ctx, search = "view=office&harness=claude").workspaceEntry)
        assertNull(OfficeFixture.scene(ctx, search = "view=office&group=workspace").workspaceEntry)
    }

    @Test fun theHarnessOfficeHasItsOwnChipsStripAndTitle() {
        val s = OfficeFixture.scene(ctx, search = "view=office&harness=codex")
        assertEquals("Codex", s.harnessLabel)
        assertTrue(s.chips.any { it.text == "No sessions in any Codex account" })
        assertEquals(listOf("Codex"), s.strip.map { it.text })
        assertTrue(s.fixedView)
    }

    // Plant: kind "waiting" mapped to the muted colour -> red (R14).
    @Test fun theStripStateColourFollowsTheKind() {
        val t = com.tether.app.ui.theme.TetherSkin.Studio.tokens
        assertEquals(t.wait, stripStateColour("waiting", t.faint, t.wait, t.warning, t.muted))
        assertEquals(t.warning, stripStateColour("attention", t.faint, t.wait, t.warning, t.muted))
        assertEquals(t.faint, stripStateColour("idle", t.faint, t.wait, t.warning, t.muted))
        assertEquals(t.muted, stripStateColour("working", t.faint, t.wait, t.warning, t.muted))
    }

    @Test fun theStripHasOneRowPerRoomWithTheStateWord() {
        val s = OfficeFixture.scene(ctx)
        assertEquals(5, s.strip.size)
        assertEquals("3 working", s.strip.first().state)
        assertEquals("idle", s.strip[1].kind)
    }

    // Plant: the plate link drops the account count -> red.
    @Test fun thePlateOfAWholeOfficeRoomIsTheHarnessEntry() {
        val s = OfficeFixture.scene(ctx)
        val claude = s.rooms.first()
        assertEquals("Open the Claude Code office (1 account)", claude.entry?.name)
        assertEquals("Default", claude.plateName)
        assertEquals("3 working", claude.nameplate)
        assertTrue(claude.entry!!.href.contains("harness=claude") && claude.entry!!.href.contains("from=harness%3Aclaude"))
    }

    @Test fun theHarnessViewPlateIsPlainAndTheWorkspacePlateIsAGroup() {
        assertNull(OfficeFixture.scene(ctx, search = "view=office&harness=claude").rooms.first().entry)
        val w = OfficeFixture.scene(ctx, search = "view=office&group=workspace").rooms.first()
        assertTrue(w.workspacePlate)
        assertNull(w.entry)
    }

    // Plant: a lead idle over 12 h is counted at 0 (foot shows at 0) -> red.
    @Test fun theFootShowsOnlyForALeadIdleOver12HoursAndShortensAtOneX() {
        val idle = OfficeFixture.lead("old", status = "ready", agoMs = 13 * 3_600_000.0)
        val at2 = OfficeFixture.scene(ctx, listOf(idle), "view=office&zoom=2").rooms.first { it.harness == "claude" }
        assertEquals("+1 lead idle >12 h not drawn", at2.foot?.full)
        val at1 = OfficeFixture.scene(ctx, listOf(idle), "view=office&zoom=1").rooms.first { it.harness == "claude" }
        assertEquals("+1 not drawn", at1.foot?.visible)
        assertEquals("+1 lead idle >12 h not drawn", at1.foot?.full)
        assertTrue(OfficeFixture.scene(ctx).rooms.all { it.foot == null })
    }

    // Plant: sort the lead first -> red (W-6').
    @Test fun theLeadPillIsLastSoItPaintsAboveTheSubagents() {
        val room = OfficeFixture.scene(ctx).rooms.first()
        val lead = room.pills.last().charId
        assertEquals("c1", lead)
        assertTrue(room.pills.size >= 2)
    }

    @Test fun pillsArePlacedOnTheWalkedTilesAndFoldedOnlyAtOneX() {
        val at2 = OfficeFixture.scene(ctx).rooms.first()
        val widths = at2.pills.associate { it.charId to 30.0 }
        val placed = placePills(at2, widths)
        assertEquals(at2.pills.map { it.charId }, placed.map { it.spec.charId })
        assertFalse(placed.any { it.folded })
    }

    @Test fun theRoomDrawsItsFrameAndTheEmptyOfficeIsDimmed() {
        val s = OfficeFixture.scene(ctx, emptyList())
        assertTrue(s.rooms.all { it.ops.any { op -> op is DrawOp.FillRect && op.fillStyle == OfficeFixture.input(emptyList()).dim } })
        assertEquals("5 accounts", s.chips.first().text)
    }

    @Test fun theNotAllShownNoteNamesTheCounts() {
        assertEquals("Not all sessions are shown: 1 of 7.", OfficeFixture.scene(ctx, total = 7).notAllShown)
        assertNull(OfficeFixture.scene(ctx).notAllShown)
    }

    // Plant: the pinned roots are not handed to the workspace chips -> no "Pinned, no sessions" chip -> red (host wiring, office-view.tsx:340-345).
    @Test fun thePinnedWorkspacesWithNoSessionsAreAChipInTheWorkspaceView() {
        val s = OfficeFixture.scene(ctx, search = "view=office&group=workspace", pinned = listOf("/work/pinned"))
        assertTrue(s.chips.any { it.id == "pinned" && it.text.startsWith("Pinned, no sessions: ") })
        assertTrue(OfficeFixture.scene(ctx, search = "view=office&group=workspace").chips.none { it.id == "pinned" })
    }

    // Plant: the ">" is not pulled in (letterSpacing 0) -> red (R12, office-view.tsx:196).
    @Test fun theGreaterThanOfAnIdleChipIsPulledInBy014Em() {
        val t = tightGt("3 idle >12 h")
        assertEquals("3 idle >12 h", t.text)
        val span = t.spanStyles.single()
        assertEquals(-0.14f, span.item.letterSpacing.value, 0.001f)
        assertEquals(" ", t.text.substring(span.start, span.end))
        assertEquals("3 idle", tightGt("3 idle").text.substring(0, 6)); assertTrue(tightGt("3 idle").spanStyles.isEmpty())
    }

    @Test fun cssColoursOfTheEngineParse() {
        assertEquals(Color(6, 10, 20, 107), parseCssColour("rgb(6 10 20 / 0.42)"))
        assertEquals(Color(255, 0, 128, 255), parseCssColour("#ff0080"))
        assertEquals(Color(0, 0, 0, 128), parseCssColour("#00000080"))
        assertNotNull(parseCssColour("rgba(1, 2, 3, 0.5)"))
    }
}
