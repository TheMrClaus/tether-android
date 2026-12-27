package com.tether.app.ui.usage

import com.tether.app.client.ClaudeSignIn
import com.tether.app.protocol.helpers.ClaudeResetGrantsView
import com.tether.app.ui.usage.UsageFixtures.NOW
import com.tether.app.ui.usage.UsageFixtures.env
import org.junit.Assert.assertEquals
import org.junit.Test

/** W127: the English of the Usage surfaces' counted texts and whole sentences. */
class UsagePluralTest {

    private val counts = listOf(0, 1, 2, 1500)

    /** As the web prints whole numbers. */
    private fun shown(n: Int) = if (n == 1500) "1,500" else "$n"

    @Test
    fun sessionAndTurnCounts() {
        for (n in counts) {
            val v = n.toDouble()
            assertEquals("${shown(n)} sessions", UsageDashboardModel.sessionCount(v, short = false))
            assertEquals("${shown(n)} sess", UsageDashboardModel.sessionCount(v, short = true))
            assertEquals("${shown(n)} turns", UsageDashboardModel.turnCount(v, short = false))
            assertEquals("${shown(n)} runs · 5%", agentRuns(v, 5.0))
            assertEquals("$n days · stacked by component", daysStacked(n))
        }
    }

    @Test
    fun resetCounts() {
        for (n in counts) {
            assertEquals("$n available", availableCredits(n.toDouble()))
            assertEquals("$n of 3 left", grantsLeft(n.toDouble(), 3.0))
            val grant = ClaudeResetGrantsView.ResetGrant("available", "s", "$n", false, emptyList(), false)
            assertEquals("$n left", UsageAccountsModel.grantSummary(grant).first)
            assertEquals("$n left · paused", UsageAccountsModel.grantSummary(grant.copy(paused = true)).first)
        }
        assertEquals("Limit resets", grantsTitle(0))
        assertEquals("Limit resets · 1 grant available", grantsTitle(1))
        assertEquals("Limit resets · 2 grants available", grantsTitle(2))
        assertEquals("Limit resets · 1500 grants available", grantsTitle(1500))
    }

    @Test
    fun windowLengths() {
        for (n in counts.drop(1)) {
            assertEquals("$n day", UsageAccountsModel.durationLabel(n * 1440.0))
        }
        assertEquals("1 hour", UsageAccountsModel.durationLabel(60.0))
        assertEquals("2 hour", UsageAccountsModel.durationLabel(120.0))
        assertEquals("0 min", UsageAccountsModel.durationLabel(0.0))
        assertEquals("25 hour", UsageAccountsModel.durationLabel(1500.0))
    }

    @Test
    fun signInDays() {
        val day = 86_400_000.0
        fun text(days: Int): String {
            val from = NOW + days * day
            return UsageAccountsModel.signInNotice(ClaudeSignIn(from, from + day, false), NOW.toDouble(), env)!!.text
        }
        assertEquals(true, text(1).startsWith("Sign-in may end in 1 day, from "))
        assertEquals(true, text(2).startsWith("Sign-in may end in 2 days, from "))
        assertEquals(true, text(1500).startsWith("Sign-in may end in 1500 days, from "))
        // No days left is the other sentence, never "0 days".
        assertEquals(true, text(0).startsWith("Sign-in may end any day now (since "))
    }

    @Test
    fun wholeSentences() {
        assertEquals("Could not update usage. Showing the last available readings. x", UsageDashboardModel.errorBanner("x", hasData = true))
        assertEquals("Could not update usage. x", UsageDashboardModel.errorBanner("x", hasData = false))
        assertEquals("Generated t · Cost estimates cover known models. Some models are unpriced.", usageFootnote("t", partial = true))
        assertEquals("Generated t · Cost estimates cover known models. ", usageFootnote("t", partial = false))
        assertEquals("Lead — it stays Thu (in 2d).", weeklyDaySentence("Lead", "Thu", "2d"))
        assertEquals("Lead — it stays Thu.", weeklyDaySentence("Lead", "Thu", null))
        assertEquals("Lead.", weeklyDaySentence("Lead", null, "2d"))
        assertEquals("At the limit now (weekly).", limitSentence(true, "weekly", null))
        assertEquals("At the limit now.", limitSentence(true, "", "2d"))
        assertEquals("Not at a limit right now · the week frees itself in 2d.", limitSentence(false, "", "2d"))
        assertEquals("Not at a limit right now.", limitSentence(false, "", null))
        assertEquals("Limit resets: none.", noGrantsLine(null))
        assertEquals("Limit resets: none — why.", noGrantsLine("why"))
        assertEquals("Could not read balance: unknown error.", balanceErrorLine(null))
        assertEquals("Could not read balance: unknown error.", balanceErrorLine(""))
        assertEquals("Could not read balance: boom.", balanceErrorLine("boom"))
    }
}
