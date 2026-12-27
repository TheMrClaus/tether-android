package com.tether.app.ui.usage

import com.tether.app.client.AccountsUsage

/** [UsageFixtures.ACCOUNTS_JSON] with the server's `antigravity` array; the plain fixture has none (the engine off). */
object UsageAntigravityFixtures {
    private val NOW = UsageFixtures.NOW
    private const val H = 3_600_000L

    val LIVE: String = """
        {"id":"default","label":"Antigravity","isDefault":true,"windows":null,"source":"live","at":${NOW - 4 * 60_000},"planName":"Pro","credits":25,
         "groups":[{"id":"gemini","name":"Gemini models","windows":{"fiveHour":{"usedPercent":35,"windowMinutes":300,"resetsAt":${NOW + 2 * H}},
                    "weekly":{"usedPercent":80,"windowMinutes":10080,"resetsAt":${NOW + 60 * H}}}},
                   {"id":"other","name":"Other models","windows":{}}]}
    """.trimIndent()

    fun accounts(row: String = LIVE): AccountsUsage =
        UsageFixtures.accounts(UsageFixtures.ACCOUNTS_JSON.trimEnd().removeSuffix("}") + ""","antigravity":[$row]}""")
}
