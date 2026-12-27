package com.tether.app.ui.overview

import com.tether.app.client.HostMetrics
import com.tether.app.client.OverviewUsage
import com.tether.app.protocol.i18n.I18n
import org.junit.Assert.assertEquals
import org.junit.Test

/** W127-A12: the server's fixed scope and token labels follow the language; English as sent. */
class HostUsageServerWordsTest {
    private fun words(scope: String, label: String): Pair<String, String> {
        val host = MetricsReading<HostMetrics>(data = HostUsageFixtures.host.copy(scopeLabel = scope), at = 0L)
        val usage = MetricsReading<OverviewUsage>(data = OverviewUsage(1.0, label, false, emptyList()), at = 0L)
        val tile = HostUsagePresentation.tile(host, usage, 0L, connected = true)
        return tile.scope to tile.tokensLabel
    }

    @Test fun inEnglishAsSent() {
        assertEquals("OS-visible (host)" to "Tokens today", words("OS-visible (host)", "Tokens today"))
        assertEquals("OS-visible (container)" to "Reported tokens today", words("OS-visible (container)", "Reported tokens today"))
    }

    @Test fun inPortuguese() {
        I18n.use("pt-BR") {
            assertEquals("Visto pelo SO (host)" to "Tokens de hoje", words("OS-visible (host)", "Tokens today"))
            assertEquals("Visto pelo SO (contêiner)" to "Tokens informados hoje", words("OS-visible (container)", "Reported tokens today"))
            assertEquals("Another scope" to "Another label", words("Another scope", "Another label"))
        }
    }
}
