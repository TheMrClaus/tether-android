package com.tether.app.ui.inspector

import org.junit.Assert.assertEquals
import org.junit.Test

/** The English counted texts of the inspector at n = 0, 1, 2 and 1500. */
class InspectorPluralTest {
    private fun servers(n: Int, status: String) = List(n) { McpServerView("s$it", status, null) }

    private fun each(expected: List<String>, text: (Int) -> String) = assertEquals(expected, listOf(0, 1, 2, 1500).map(text))

    @Test
    fun mcpCounts() {
        each(listOf("0/0 ready", "1 issue", "2 issues", "1500 issues")) { mcpCountText(servers(it, "failed")) }
        each(listOf("0/0 ready", "1/1 ready", "2/2 ready", "1500/1500 ready")) { mcpCountText(servers(it, "ready")) }
        each(listOf("0 servers", "1 server", "2 servers", "1500 servers")) { mcpServerCountText(it) }
        each(listOf("0 loaded", "1 loaded", "2 loaded", "1500 loaded")) { mcpLoadedCountText(it) }
    }
}
