package com.tether.app.ui

import com.tether.app.protocol.i18n.I18n
import com.tether.app.ui.inspector.mcpStatusCopy
import com.tether.app.ui.usage.UsageTab
import org.junit.Assert.assertEquals
import org.junit.Test

/** W127 design findings 1 and 10. */
class W127PortugueseWordsTest {
    @Test fun theHeatmapTabFitsAPhone() {
        I18n.use(I18n.ENGLISH) { assertEquals("Heatmap", UsageTab.Heatmap.label) }
        I18n.use(I18n.PT_BR) { assertEquals("Mapa", UsageTab.Heatmap.label) }
    }

    @Test fun aReadyMcpServerTakesTheServerWord() {
        I18n.use(I18n.ENGLISH) { assertEquals("Ready", mcpStatusCopy("ready")) }
        I18n.use(I18n.PT_BR) { assertEquals("Pronto", mcpStatusCopy("ready")) }
    }
}
