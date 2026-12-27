package com.tether.app.ui.usage

import com.tether.app.client.AccountsUsage

/** One Claude account with its limits and each state of `signIn`, against [UsageFixtures.NOW] (2026-10-12T07:00Z). */
object UsageClaudeSignInFixtures {
    private val NOW = UsageFixtures.NOW
    const val H = 3_600_000L
    const val D = 24 * H

    /** (golden suffix, days from now to `endsFrom`, `ended`); `endsBy` is three days after `endsFrom`. */
    enum class State(val id: String, val endsFromDays: Long, val ended: Boolean) {
        TwentyDays("20-days", 20, false),
        SevenDays("7-days", 7, false),
        AnyDay("any-day", -1, false),
        Ended("ended", -4, true),
    }

    fun accounts(state: State): AccountsUsage {
        val from = NOW + state.endsFromDays * D
        return UsageFixtures.accounts(
            """
            {"ok":true,"generatedAt":$NOW,"codex":[],
             "claude":[{"id":"work","label":"Work","managed":true,
               "windows":{"fiveHour":{"usedPercent":42,"windowMinutes":300,"resetsAt":${NOW + 2 * H}},
                          "weekly":{"usedPercent":61,"windowMinutes":10080,"resetsAt":${NOW + 50 * H}}},
               "at":${NOW - 3 * 60_000},"source":"http",
               "signIn":{"endsFrom":$from,"endsBy":${from + 3 * D},"ended":${state.ended}}}]}
            """.trimIndent(),
        )
    }
}
