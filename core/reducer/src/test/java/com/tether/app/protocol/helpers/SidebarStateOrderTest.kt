package com.tether.app.protocol.helpers

import com.tether.app.protocol.tree.JsArr
import com.tether.app.protocol.tree.JsBool
import com.tether.app.protocol.tree.JsNum
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsStr
import com.tether.app.protocol.tree.JsValue
import org.junit.Assert.assertEquals
import org.junit.Test

/** W126: tether tests/session-order.test.mjs "Last Active follows when the session entered its current state", ported case by case. */
class SidebarStateOrderTest {
    private fun n(v: Long) = JsNum(v.toDouble())

    private fun row(
        id: String,
        since: Long,
        state: String = "ready",
        status: String = "ready",
        lastMessageAt: Long = since,
        updatedAt: Long = since,
        createdAt: Long = 1,
        startedAt: Long = 1,
        name: String = id,
        handedOffFrom: String? = null,
        handedOffTo: String? = null,
        parentSessionId: String? = null,
        nameIsCustom: Boolean = false,
        historyUpdatedAt: Long? = null,
    ): JsObj = JsObj.of(
        "key" to JsStr("live:$id"),
        "createdAt" to n(createdAt),
        "updatedAt" to n(updatedAt),
        "lastMessageAt" to n(lastMessageAt),
        "live" to JsObj.of(
            "id" to JsStr(id),
            "name" to JsStr(name),
            "status" to JsStr(status),
            "startedAt" to n(startedAt),
            "activity" to JsObj.of("state" to JsStr(state), "since" to n(since)),
            "handedOffFrom" to handedOffFrom?.let(::JsStr),
            "handedOffTo" to handedOffTo?.let(::JsStr),
            "parentSessionId" to parentSessionId?.let(::JsStr),
            "nameIsCustom" to if (nameIsCustom) JsBool.TRUE else null,
        ),
        "history" to historyUpdatedAt?.let { JsObj.of("updatedAt" to n(it)) },
    )

    // A: a long turn started at 100 that ended at 900. B: started later (500) and ended first (600).
    private val a = row("a", 900, lastMessageAt = 100)
    private val b = row("b", 600, lastMessageAt = 500)

    private val collator = JsCollator { x, y -> x.compareTo(y) }

    private fun sorted(rows: List<JsValue>, mode: String = "last-active"): JsArr =
        SidebarOrder.sortSidebarEntries(JsArr.of(rows), JsStr(mode), collator) { SessionSidebar.sidebarSessionName(it) }

    private fun order(vararg rows: JsValue, mode: String = "last-active"): List<String> =
        sorted(rows.toList(), mode).map { (it["key"] as JsStr).value.removePrefix("live:") }

    @Test fun theLongTurnThatEndedLastIsFirstAndTelemetryOpeningAndARestartMoveNothing() {
        assertEquals(listOf("a", "b"), order(b, a))
        assertEquals(listOf("a", "b"), order(a, row("b", 600, lastMessageAt = 500, updatedAt = 5000)))
        assertEquals(listOf("a", "b"), order(a, row("b", 600, lastMessageAt = 500, updatedAt = 6000, startedAt = 6000)))
    }

    @Test fun rowsThatNeedTheOperatorComeFirstNewestFirstAndFailedIsNotOneOfThem() {
        val askedOld = row("asked-old", 200, state = "needs_you", status = "waiting")
        val askedNew = row("asked-new", 300, state = "needs_you")
        val failed = row("failed", 950, state = "failed")
        assertEquals(listOf("asked-new", "asked-old", "failed", "a"), order(a, askedOld, askedNew, failed))
    }

    @Test fun aHandoverChainMovesAsOneUnit() {
        val successor = row("successor", 100, handedOffFrom = "source", lastMessageAt = 400)
        val source = row("source", 50, state = "needs_you", status = "waiting", lastMessageAt = 50, handedOffTo = "successor")
        assertEquals(listOf("successor", "source", "a", "b"), order(a, successor, source, b))
    }

    @Test fun aNameGroupIsPlacedByItsNewestMemberAndKeepsItsOwnOrder() {
        val first = row("n1", 1000, lastMessageAt = 10, nameIsCustom = true, name = "lane 1")
        val second = row("n2", 20, lastMessageAt = 20, nameIsCustom = true, name = "lane 2")
        assertEquals(listOf("n2", "n1", "a"), order(a, first, second))
    }

    @Test fun aDelegateFamilyMovesAsOneUnit() {
        val parent = row("parent", 100)
        val child = row("child", 950, parentSessionId = "parent")
        assertEquals(listOf("child", "parent"), order(a, parent, child, b).take(2).sorted())
    }

    @Test fun createdModeAndADraggedOrderIgnoreTheNewClock() {
        val older = row("a", 900, lastMessageAt = 100, createdAt = 1)
        val newer = row("b", 600, createdAt = 2, state = "needs_you", status = "waiting")
        assertEquals(listOf("b", "a"), order(older, newer, mode = "created"))
        val dragged = SidebarOrder.applySidebarOrder(sorted(listOf(older, newer)), JsArr.of(listOf(JsStr("live:a"), JsStr("live:b"))))
        assertEquals(listOf("live:a", "live:b"), dragged.map { (it["key"] as JsStr).value })
    }

    @Test fun withoutTheFieldTheMessageClockDecides() {
        fun old(id: String, lastMessageAt: Long) = JsObj.of(
            "key" to JsStr("live:$id"),
            "createdAt" to n(1),
            "updatedAt" to n(9000 - lastMessageAt),
            "lastMessageAt" to n(lastMessageAt),
            "live" to JsObj.of("id" to JsStr(id), "status" to JsStr("ready")),
        )
        assertEquals(listOf("y", "x"), order(old("x", 100), old("y", 200)))
    }

    @Test fun aReopenedChatWithNoTurnYetKeepsTheTranscriptsTime() {
        val reopened = row("reopened", 5000, startedAt = 5000, historyUpdatedAt = 10)
        assertEquals(listOf("a", "reopened"), order(reopened, a))
    }

    @Test fun theAgeClockIsSinceAndNothingWithoutTheField() {
        assertEquals(900.0, SidebarOrder.stateSince(a))
        assertEquals(10.0, SidebarOrder.stateSince(row("r", 5000, startedAt = 5000, historyUpdatedAt = 10)))
        assertEquals(null, SidebarOrder.stateSince(JsObj.of("live" to JsObj.of("status" to JsStr("ready")))))
    }
}
