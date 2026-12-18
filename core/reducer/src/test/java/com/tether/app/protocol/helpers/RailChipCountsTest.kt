package com.tether.app.protocol.helpers

import com.tether.app.protocol.tree.JsArr
import com.tether.app.protocol.tree.JsBool
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsStr
import com.tether.app.protocol.tree.JsValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** L2 (D1-18): lib/rail-chip-counts.ts and tests/rail-chip-counts.test.mjs, ported; the basis is the LENSED rows. */
class RailChipCountsTest {
    private fun s(v: String) = JsStr(v)
    private fun row(key: String, status: String? = null, unread: Boolean? = null, archived: Boolean = false, cli: Boolean = false): JsObj = JsObj.of(
        "key" to s(key),
        "workspace" to s("/w"),
        "live" to status?.let { st -> JsObj.of("status" to s(st), "runtimeArchived" to if (archived) JsBool.TRUE else null) },
        "unread" to unread?.let { JsBool.of(it) },
    )

    private fun count(vararg rows: JsValue) = SessionSidebar.countRailChips(rows.toList())

    @Test fun emptyRowsCountZero() = assertEquals(SessionSidebar.RailChipCounts(0, 0), count())

    @Test fun runningIsActiveOrWaitingOnly() =
        assertEquals(SessionSidebar.RailChipCounts(2, 0), count(row("a", "active"), row("b", "waiting"), row("c", "ready"), row("d")))

    @Test fun unreadIsTheFlagOrADigest() {
        val digest = JsObj.of("key" to s("d"), "digest" to JsObj.of("turns" to com.tether.app.protocol.tree.js(1)))
        assertEquals(SessionSidebar.RailChipCounts(0, 2), count(row("u", unread = true), digest, row("n"), row("r", "ready")))
    }

    @Test fun aRowBothRunningAndUnreadCountsInBoth() = assertEquals(SessionSidebar.RailChipCounts(1, 1), count(row("a", "active", unread = true)))

    @Test fun anEndedUnreadRowAndAnArchivedLikeRunningRowAreCounted() =
        assertEquals(SessionSidebar.RailChipCounts(1, 1), count(row("e", "exited", unread = true), row("x", "active", archived = true)))

    @Test fun formatChipCount() {
        assertNull(SessionSidebar.formatChipCount(0))
        assertNull(SessionSidebar.formatChipCount(-1))
        assertEquals("1", SessionSidebar.formatChipCount(1))
        assertEquals("99", SessionSidebar.formatChipCount(99))
        assertEquals("99+", SessionSidebar.formatChipCount(100))
        assertEquals("99+", SessionSidebar.formatChipCount(12345))
    }

    // The basis is the lensed list: it ignores the toggles (Active on still counts the unread rows) and keeps the archived-like rows.
    @Test fun sidebarRowsExposesTheLensedRowsWhateverTheToggles() {
        val rows = JsArr.of(listOf(row("a", "active"), row("u", "ready", unread = true), row("x", "active", archived = true)))
        val off = SessionSidebar.sidebarRows(rows, "", false, false, false, null)
        val activeOn = SessionSidebar.sidebarRows(rows, "", true, false, false, null)
        assertEquals(3, off.lensedRows.size)
        assertEquals(off.lensedRows.map { (it["key"] as JsStr).value }, activeOn.lensedRows.map { (it["key"] as JsStr).value })
        assertEquals(SessionSidebar.RailChipCounts(2, 1), SessionSidebar.countRailChips(activeOn.lensedRows))
    }
}
