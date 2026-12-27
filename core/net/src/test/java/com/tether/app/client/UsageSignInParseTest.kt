package com.tether.app.client

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The `signIn` member of a Claude entry of GET /api/usage/accounts (tether lib/claude-signin-expiry.ts). */
class UsageSignInParseTest {
    private fun read(extra: String): AccountUsage =
        UsageJson.accounts(FixedRouteHttp.parseObject("""{"ok":true,"generatedAt":1000,"claude":[{"id":"default","label":"Host"$extra}],"codex":[]}""")!!)!!.claude.single()

    @Test fun theThreeFactsAreRead() {
        assertEquals(ClaudeSignIn(2000.0, 3000.0, false), read(""","signIn":{"endsFrom":2000,"endsBy":3000,"ended":false}""").signIn)
        assertEquals(ClaudeSignIn(2000.0, 3000.0, true), read(""","signIn":{"endsFrom":2000,"endsBy":3000,"ended":true}""").signIn)
    }

    @Test fun anOlderServerOrABrokenValueSaysNothing() {
        assertNull(read("").signIn)
        assertNull(read(""","signIn":null""").signIn)
        assertNull(read(""","signIn":"soon"""").signIn)
        assertNull(read(""","signIn":{"endsBy":3000,"ended":false}""").signIn)
        assertNull(read(""","signIn":{"endsFrom":"2000","endsBy":3000}""").signIn)
    }
}
