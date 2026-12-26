package com.tether.app.ui.usage

import com.tether.app.client.ClaudeSignIn
import com.tether.app.ui.usage.UsageAccountsModel.SignInNotice
import com.tether.app.ui.usage.UsageAccountsModel.SignInTone
import com.tether.app.ui.usage.UsageClaudeSignInFixtures.D
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The sign-in line's words and tone, counted to `endsFrom`. */
class UsageClaudeSignInTest {
    private val now = UsageFixtures.NOW.toDouble()

    private fun at(fromMs: Double, ended: Boolean = false): SignInNotice? =
        UsageAccountsModel.signInNotice(ClaudeSignIn(now + fromMs, now + fromMs + 3 * D, ended), now, UsageFixtures.env)

    @Test fun daysAreCountedToTheEarlierDate() {
        assertEquals(SignInNotice("Sign-in may end in 20 days, from Nov 1.", SignInTone.Calm), at(20.0 * D))
        assertEquals(SignInNotice("Sign-in may end in 8 days, from Oct 19.", SignInTone.Calm), at(7.0 * D + 1))
        assertEquals(SignInNotice("Sign-in may end in 7 days, from Oct 19.", SignInTone.Soon), at(7.0 * D))
        assertEquals(SignInNotice("Sign-in may end in 1 day, from Oct 12.", SignInTone.Soon), at(60_000.0))
    }

    @Test fun betweenTheTwoDatesItMayEndAnyDay() {
        assertEquals(SignInNotice("Sign-in may end any day now (since Oct 11, by Oct 14).", SignInTone.Soon), at(-1.0 * D))
    }

    @Test fun endedByTheServerOrByTheDate() {
        val ended = SignInNotice("Sign-in ended. Sign in again to use this account.", SignInTone.Ended)
        assertEquals(ended, at(20.0 * D, ended = true))
        // A held reading whose later date has passed since it was fetched.
        assertEquals(ended, at(-3.0 * D))
    }

    @Test fun nothingWithoutTheFact() {
        assertNull(UsageAccountsModel.signInNotice(null, now, UsageFixtures.env))
    }
    @Test fun aTokensLinesFollowItsEndAndTheCredentialInUse() {
        val env = UsageFixtures.env
        val now = UsageFixtures.NOW.toDouble()
        val token = com.tether.app.client.ClaudeYearToken(now + 3 * 86_400_000.0, endsAtKnown = true, ended = false)
        val lines = UsageAccountsModel.yearTokenLines(token, com.tether.app.client.ClaudeCredential.YearToken, now, env)
        org.junit.Assert.assertEquals(2, lines.size)
        org.junit.Assert.assertEquals(UsageAccountsModel.SignInTone.Soon, lines[0].tone)
        org.junit.Assert.assertTrue(lines[1].text.startsWith("In use now: the one-year token."))
        org.junit.Assert.assertTrue(UsageAccountsModel.yearTokenLines(null, com.tether.app.client.ClaudeCredential.Login, now, env).isEmpty())
    }
}
