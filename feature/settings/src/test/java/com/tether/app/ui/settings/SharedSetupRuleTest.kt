package com.tether.app.ui.settings

import com.tether.app.client.SetupAccount
import com.tether.app.client.SetupRule
import com.tether.app.client.SetupTarget
import com.tether.app.client.SetupWho
import org.junit.Assert.assertEquals
import org.junit.Test

class SharedSetupRuleTest {
    private val off = SetupAccount("o", "Off", enabled = false)
    private val linked = SetupAccount("l", "Linked", skipped = "linked")

    private fun rule(vararg targets: SetupTarget) = SetupRule("r", "n", who = SetupWho.only(listOf("a", "b", "c")), targets = targets.toList())

    @Test fun deletingCountsTheFilesTetherRemovesAndNamesTheOnesThatStay() {
        val asked = deletion(rule(SetupTarget("a", "written"), SetupTarget("b", "changed"), SetupTarget("c", "pending"), SetupTarget("d", "written")))
        assertEquals(SetupDeletion(2, listOf("b")), asked)
    }

    @Test fun aTickRowSaysWhyItIsLockedOrWaits() {
        val on = SetupWho.everyone()
        assertEquals(SetupTick(false, true, listOf(SetupTickNote.Skipped("linked"))), tickRow(on, linked, rule()))
        assertEquals(SetupTick(true, false, listOf(SetupTickNote.Hidden)), tickRow(on, off, null))
        val a = SetupAccount("a", "Work")
        assertEquals(listOf(SetupTickNote.Failed("link")), tickRow(on, a, rule(SetupTarget("a", "error", reason = "link"))).notes)
        assertEquals(listOf(SetupTickNote.Pending), tickRow(on, a, rule(SetupTarget("a", "pending"))).notes)
        assertEquals(listOf(SetupTickNote.Missing), tickRow(on, a, rule(SetupTarget("a", "missing"))).notes)
        assertEquals(listOf(SetupTickNote.Kept), tickRow(on, a, rule(SetupTarget("a", "kept"))).notes)
    }
}
