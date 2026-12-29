package com.tether.app.ui.settings

import com.tether.app.client.SetupAccount
import com.tether.app.client.SetupHand
import com.tether.app.client.SetupInstructions
import com.tether.app.client.SetupLine
import com.tether.app.client.SetupOffer
import com.tether.app.client.SetupRule
import com.tether.app.client.SetupTarget
import com.tether.app.client.SetupView
import com.tether.app.client.SetupWho
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedSetupLibraryTest {
    private val accounts = listOf(SetupAccount("a", "Work"), SetupAccount("b", "Home"), SetupAccount("c", "Lab"), SetupAccount("s", "Linked", skipped = "linked"))

    private fun rule(name: String, who: SetupWho, vararg targets: SetupTarget) = SetupRule(name, name, "$name.md", who = who, targets = targets.toList())

    private fun view(
        rules: List<SetupRule> = emptyList(),
        hand: List<SetupHand> = emptyList(),
        offers: List<SetupOffer> = emptyList(),
        accounts: List<SetupAccount> = this.accounts,
        lines: List<SetupLine> = emptyList(),
    ) = SetupView(1, 65536, accounts, rules, hand, offers, SetupInstructions(who = SetupWho.everyone(), accounts = lines))

    @Test fun rulesGoToTheirGroupsWaitingOnesFirst() {
        val built = library(
            view(
                listOf(
                    rule("all", SetupWho.everyone()),
                    rule("choose", SetupWho.everyone(), SetupTarget("a", "own")),
                    rule("one", SetupWho.only(listOf("a"))),
                    rule("none", SetupWho.only(emptyList())),
                ),
            ),
        )
        assertEquals(listOf("choose", "all"), built.shared.map { it.rule.name })
        assertEquals(SetupWhoEnd.All, built.shared[1].end)
        assertEquals(listOf("one"), built.notShared.map { it.rule.name })
        assertEquals(listOf("none"), built.unused.map { it.rule.name })
        assertNull(built.unused[0].end)
        assertEquals(3, built.total)
    }

    @Test fun oneAccountHasNoGroupsAndSaysWhoOnlyWhenItAsks() {
        val built = library(
            view(
                listOf(rule("a-all", SetupWho.everyone()), rule("b-one", SetupWho.only(listOf("a")), SetupTarget("a", "error"))),
                accounts = listOf(SetupAccount("a", "Work")),
            ),
        )
        assertTrue(built.single)
        assertEquals(listOf("a-all", "b-one"), built.shared.map { it.rule.name })
        assertTrue(built.notShared.isEmpty())
        assertNull(built.shared[0].end)
        assertEquals(SetupWhoEnd.Problem(1), built.shared[1].end)
        assertNull(built.instructionsEnd)
    }

    @Test fun threeOffersAtMostAndAllOnlyWhenEveryAccountHasTheCopy() {
        val offers = listOf(SetupOffer("a.md", "1", listOf("a", "b", "c"))) + (2..4).map { SetupOffer("$it.md", "$it", listOf("a", "b")) }
        val built = library(view(offers = offers))
        assertEquals(listOf(true, false, false), built.offers.map { it.all })
        assertEquals(false, built.empty)
    }

    @Test fun handMadeFilesSayWhoHasThem() {
        val built = library(
            view(hand = listOf(SetupHand("a", "x.md", sha256 = "1", adoptable = true), SetupHand("b", "x.md", sha256 = "1", adoptable = true), SetupHand("a", "y.md"))),
        )
        assertEquals(listOf(SetupWhoEnd.Some(2, 3, andNew = false), SetupWhoEnd.Only(accounts[0])), built.hand.map { it.end })
    }

    @Test fun instructionsAnAccountCannotReadShowAsAProblem() {
        assertEquals(SetupWhoEnd.Problem(1), library(view(lines = listOf(SetupLine("a", "unreadable")))).instructionsEnd)
        assertEquals(SetupWhoEnd.All, library(view()).instructionsEnd)
        assertTrue(library(view()).empty)
    }
}
