package com.tether.app.ui.overview

import com.tether.app.protocol.i18n.I18n
import com.tether.app.protocol.model.OverviewAttention
import com.tether.app.protocol.model.OverviewCard
import com.tether.app.protocol.model.OverviewCounts
import com.tether.app.protocol.model.OverviewExcerpt
import com.tether.app.protocol.model.OverviewFacets
import com.tether.app.protocol.model.OverviewFilters
import com.tether.app.protocol.model.OverviewPending
import com.tether.app.protocol.model.OverviewWorkspaceFacet
import com.tether.app.protocol.overview.OverviewClientState
import com.tether.app.protocol.overview.OverviewPhase
import com.tether.app.protocol.overview.OverviewSubscription
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsStr
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

/**
 * T15.2: components/overview/overview-format.ts, overview-card.tsx (cardStatus, the state clock),
 * overview.tsx (tabs, subscription, counts, empty states, the arrival announcement) and
 * dashboard.tsx reviewRequest's pending check, ported as pure rules.
 */
class OverviewPresentationTest {

    private fun card(status: String, attention: OverviewAttention? = null, pending: List<OverviewPending> = emptyList(), excerpt: OverviewExcerpt? = null) =
        OverviewCard(sessionId = "s", status = status, attention = attention, pending = pending, excerpt = excerpt, statusSince = 500, turnStartedAt = 100)

    @Test fun `formatDuration and describeDuration read like the web`() {
        assertEquals("<1m", OverviewFormat.duration(59_999))
        assertEquals("4m", OverviewFormat.duration(4 * 60_000L + 5))
        assertEquals("2h 14m", OverviewFormat.duration((2 * 60 + 14) * 60_000L))
        assertEquals("2h", OverviewFormat.duration(2 * 3_600_000L))
        assertEquals("3d", OverviewFormat.duration(3 * 86_400_000L + 5))
        assertEquals("less than a minute", OverviewFormat.describeDuration(0))
        assertEquals("1 minute", OverviewFormat.describeDuration(60_000))
        assertEquals("1 hour 1 minute", OverviewFormat.describeDuration(61 * 60_000L))
        assertEquals("2 hours", OverviewFormat.describeDuration(2 * 3_600_000L))
        assertEquals("1 day", OverviewFormat.describeDuration(86_400_000L))
        assertEquals("09:05", OverviewFormat.clock(9 * 3_600_000L + 5 * 60_000L, ZoneOffset.UTC))
        assertEquals("", OverviewFormat.ago(null, 5))
        assertEquals("just now", OverviewFormat.ago(1_000, 30_000))
        assertEquals("3m ago", OverviewFormat.ago(1_000, 1_000 + 3 * 60_000L))
        assertEquals("1 active workspace", OverviewPhrases.activeWorkspaces(1))
        assertEquals("2 active workspaces", OverviewPhrases.activeWorkspaces(2))
    }

    @Test fun `every status has words and a glyph of its own`() {
        assertEquals(CardStatus("Running", CardTone.Running, StatusGlyph.Running), OverviewPresentation.cardStatus(card("running")))
        val waiting = OverviewPresentation.cardStatus(card("waiting", OverviewAttention("approval", "Approval needed: Bash")))
        assertEquals(CardStatus("Waiting for you", CardTone.Waiting, StatusGlyph.Waiting, "Approval needed: Bash"), waiting)
        val kinds = mapOf(
            "rate_limit" to ("Rate limited" to StatusGlyph.RateLimit),
            "auth" to ("Signed out" to StatusGlyph.Auth),
            "outcome_unknown" to ("Outcome unknown" to StatusGlyph.OutcomeUnknown),
            "interrupted" to ("Interrupted" to StatusGlyph.Interrupted),
            "error" to ("Turn failed" to StatusGlyph.Failed),
        )
        for ((kind, expected) in kinds) {
            val status = OverviewPresentation.cardStatus(card("attention", OverviewAttention(kind, "why")))
            assertEquals(kind, expected.first, status.label)
            assertEquals(kind, expected.second, status.glyph)
            assertEquals("only a failure is danger-toned", if (kind == "error") CardTone.Danger else CardTone.Attention, status.tone)
            assertEquals("why", status.detail)
        }
        assertEquals("Needs attention", OverviewPresentation.cardStatus(card("attention")).label)
        assertEquals(CardTone.Ready, OverviewPresentation.cardStatus(card("ready")).tone)
        assertEquals("Ended", OverviewPresentation.cardStatus(card("ended")).label)
        assertEquals("unknown statuses read as ended", "Ended", OverviewPresentation.cardStatus(card("bogus")).label)
    }

    @Test fun `the clock measures the current state, and only a waiting card reviews`() {
        assertEquals("running measures the open turn", 100L, OverviewPresentation.stateSince(card("running")))
        assertEquals(500L, OverviewPresentation.stateSince(card("waiting")))
        assertEquals("working for", OverviewPresentation.durationVerb(card("running")))
        assertEquals("waiting for", OverviewPresentation.durationVerb(card("waiting")))
        assertEquals("in this state for", OverviewPresentation.durationVerb(card("ready")))
        val refs = listOf(OverviewPending("s", "r1"), OverviewPending("s", "r2"))
        assertEquals("r1", OverviewPresentation.reviewTarget(card("waiting", pending = refs))?.requestId)
        assertNull(OverviewPresentation.reviewTarget(card("attention", pending = refs)))
    }

    @Test fun `the excerpt repeats the status detail only when it adds something`() {
        val same = card("waiting", OverviewAttention("question", "Question waiting for your answer"), excerpt = OverviewExcerpt("request", "Question waiting for your answer"))
        assertNull(OverviewPresentation.shownExcerpt(same))
        val adds = card("waiting", OverviewAttention("approval", "Approval needed: Bash"), excerpt = OverviewExcerpt("request", "Approve Bash: npm test"))
        assertEquals("Approve Bash: npm test", OverviewPresentation.shownExcerpt(adds)?.text)
    }

    /**
     * tether #244 part A (lib/overview-model.mjs ATTENTION_STALE_MS, 24h): a dead turn's failure, usage limit or
     * resetsAt-less rate-limit rejection older than a day stops demanding action. That derivation is the SERVER's
     * (the card's status and attention arrive already decided, overview-feed.mjs); the app draws what it is
     * sent, so an expired card is a Ready one that still says the last turn failed, and a fresh failure stays
     * Needs attention, with nothing app-side that could keep it standing.
     */
    @Test fun `a failure the server has expired reads as Ready with the failure in its excerpt, a fresh one keeps its attention`() {
        val expired = card("ready", attention = null, excerpt = OverviewExcerpt("error", "Last turn failed: tsc exited 2"))
        val status = OverviewPresentation.cardStatus(expired)
        assertEquals(CardStatus("Ready", CardTone.Ready, StatusGlyph.Ready), status)
        assertEquals("the failure is never hidden", "Last turn failed: tsc exited 2", OverviewPresentation.shownExcerpt(expired, status)?.text)
        assertEquals("error", OverviewPresentation.shownExcerpt(expired, status)?.kind)

        val fresh = card("attention", OverviewAttention("error", "Turn failed: tsc exited 2"), excerpt = OverviewExcerpt("error", "tsc exited 2"))
        val freshStatus = OverviewPresentation.cardStatus(fresh)
        assertEquals(CardTone.Danger, freshStatus.tone)
        assertEquals("Turn failed", freshStatus.label)
        assertEquals("tsc exited 2", OverviewPresentation.shownExcerpt(fresh, freshStatus)?.text)

        // The same for a usage limit or a rate-limit rejection that aged out: an idle card, no rate-limit pill.
        val limitExpired = card("ready", attention = null, excerpt = OverviewExcerpt("assistant", "Done."))
        assertEquals(CardTone.Ready, OverviewPresentation.cardStatus(limitExpired).tone)
    }

    @Test fun `tabs, subscription and counts follow overview-tsx`() {
        assertEquals(OverviewSubscription(OverviewFilters(), 0, 24), OverviewPresentation.subscriptionFor(OverviewChoice(), 0))
        assertEquals(
            OverviewSubscription(OverviewFilters(listOf("/w"), listOf("codex"), listOf("waiting")), 2, 24),
            OverviewPresentation.subscriptionFor(OverviewChoice("/w", "codex", StatusTab.Waiting), 2),
        )
        val counts = OverviewCounts(running = 2, waiting = 1, attention = 3, ready = 4, workspaces = 2, total = 10)
        assertEquals(6, OverviewPresentation.tabCount(counts, StatusTab.Active))
        assertEquals(4, OverviewPresentation.tabCount(counts, StatusTab.Ready))
        assertNull(OverviewPresentation.tabCount(null, StatusTab.Ready))
        assertEquals(
            listOf(OverviewPresentation.CountPart("2 running"), OverviewPresentation.CountPart("1 waiting for you", waiting = true), OverviewPresentation.CountPart("4 ready")),
            OverviewPresentation.countsParts(counts, offline = false),
        )
        assertEquals(
            listOf(OverviewPresentation.CountPart("0 running"), OverviewPresentation.CountPart("0 waiting for you", waiting = false), OverviewPresentation.CountPart("0 ready")),
            OverviewPresentation.countsParts(OverviewCounts(workspaces = 3), offline = false),
        )
        assertEquals("2 active workspaces", OverviewPresentation.countsParts(counts, offline = false, wide = true).last().text)
        assertEquals("1 active workspace", OverviewPresentation.countsParts(counts.copy(workspaces = 1), offline = false, wide = true).last().text)
        assertEquals(listOf(OverviewPresentation.CountPart("Loading sessions…")), OverviewPresentation.countsParts(null, offline = false))
        assertEquals(listOf(OverviewPresentation.CountPart("Waiting for the secure link…")), OverviewPresentation.countsParts(null, offline = true))
    }

    @Test fun `offline, live and the no-sessions state`() {
        val live = OverviewClientState(phase = OverviewPhase.Live)
        assertTrue(OverviewPresentation.live(live, connected = true))
        assertFalse(OverviewPresentation.live(live, connected = false))
        assertTrue(OverviewPresentation.offline(live, connected = false))
        assertTrue(OverviewPresentation.offline(OverviewClientState(phase = OverviewPhase.Offline), connected = true))
        assertTrue(OverviewPresentation.noSessionsAtAll(OverviewFacets()))
        assertFalse(OverviewPresentation.noSessionsAtAll(OverviewFacets(workspaces = listOf(OverviewWorkspaceFacet("/w", "w", 1)))))
        assertFalse("no data yet is loading, not empty", OverviewPresentation.noSessionsAtAll(null))
    }

    @Test fun `an empty page offers the ways out overview-tsx offers`() {
        val counts = OverviewCounts(ready = 2)
        val filtered = OverviewPresentation.emptyPage(OverviewChoice(workspace = "/w"), counts)
        assertEquals("No sessions match these filters", filtered.title)
        assertEquals("Other workspaces or providers have sessions. 2 sessions are ready.", filtered.hint)
        assertTrue(filtered.showAll && filtered.showReady && !filtered.showActive)
        val active = OverviewPresentation.emptyPage(OverviewChoice(), OverviewCounts(ready = 1))
        assertEquals("Nothing is running or waiting", active.title)
        assertEquals("1 session is ready.", active.hint)
        val ready = OverviewPresentation.emptyPage(OverviewChoice(status = StatusTab.Ready), counts)
        assertEquals("No sessions in this state", ready.title)
        assertTrue(!ready.showReady && ready.showActive)
        assertEquals(1 to 24, OverviewPresentation.pageRange(0, 24, 30))
        assertEquals(25 to 30, OverviewPresentation.pageRange(1, 6, 30))
        assertEquals(0 to 0, OverviewPresentation.pageRange(0, 0, 0))
    }

    @Test fun `only requests that arrive while watching are announced`() {
        val a = OverviewPending("s1", "r1", "approval", title = "Build", summary = "Bash")
        val b = OverviewPending("s2", "r2", "question", title = "Docs", summary = "Which?")
        assertNull("the first snapshot announces nothing", OverviewPresentation.announcement(null, listOf(a)))
        val seen = setOf(com.tether.app.protocol.overview.OverviewClient.pendingKey(a))
        assertNull(OverviewPresentation.announcement(seen, listOf(a)))
        assertEquals("New question from Docs: Which?", OverviewPresentation.announcement(seen, listOf(a, b)))
        assertEquals("2 new requests need your attention.", OverviewPresentation.announcement(emptySet(), listOf(a, b)))
    }

    @Test fun `console items are announced on arrival only`() {
        val ask = com.tether.app.protocol.model.OverviewConsoleItem("c1", "client_ip_ask", askKind = "choose", summary = "How?")
        val warn = com.tether.app.protocol.model.OverviewConsoleItem("c2", "client_ip_warning", source = "nginx", summary = "Shared")
        assertNull("the first snapshot announces nothing", OverviewPresentation.announcement(null, emptyList(), listOf(ask)))
        assertEquals("Sign-in limits need your answer.", OverviewPresentation.announcement(emptySet(), emptyList(), listOf(ask)))
        assertEquals(
            "Sign-in limits are shared: your proxy isn't sending visitor addresses.",
            OverviewPresentation.announcement(emptySet(), emptyList(), listOf(warn)),
        )
        assertNull("the same key again", OverviewPresentation.announcement(setOf(OverviewPresentation.consoleKey(ask)), emptyList(), listOf(ask)))
        val a = OverviewPending("s1", "r1", "approval", title = "Build", summary = "Bash")
        assertEquals(
            "New approval request from Build: Bash Sign-in limits need your answer.",
            OverviewPresentation.announcement(emptySet(), listOf(a), listOf(ask)),
        )
    }

    @Test fun `the announcement speaks the panel's cleaned values, bounded`() {
        fun one(title: String, summary: String) =
            OverviewPresentation.announcement(emptySet(), listOf(OverviewPending("s", "r", "approval", title = title, summary = summary)))!!
        assertEquals("New approval request from evil x: sum mary", one("ev\u202Eil\nx", "sum\u2066\nmary"))
        assertEquals(
            "a title of invisibles is spelled out; an empty summary reads as the panel draws it",
            "New approval request from \\u{200B}\\u{200B}\\u{202E}: Tool approval",
            one("\u200B\u200B\u202E", ""),
        )
        val long = one("T".repeat(5_000), "S".repeat(50_000))
        assertTrue("bounded: ${long.length}", long.length <= 500)
        assertTrue(long, long.startsWith("New approval request from TTT") && long.endsWith("…"))
    }

    @Test fun `the review hand-off reads the open turn's pending requests`() {
        fun tree(approvals: Map<String, JsObj> = emptyMap(), questions: Map<String, JsObj> = emptyMap(), active: String? = "t1") = JsObj.of(
            "activeTurnId" to (active?.let(::JsStr) ?: com.tether.app.protocol.tree.JsNull),
            "turnsById" to JsObj.of("t1" to JsObj.of("turnId" to JsStr("t1"), "pendingApprovals" to JsObj.of(*approvals.toList().toTypedArray()), "pendingQuestions" to JsObj.of(*questions.toList().toTypedArray()))),
        )
        val request = JsObj.of("requestId" to JsStr("r1"))
        assertNull("no projection yet", OverviewPresentation.reviewStillPending(null, "r1"))
        assertEquals(true, OverviewPresentation.reviewStillPending(tree(approvals = mapOf("r1" to request)), "r1"))
        assertEquals(true, OverviewPresentation.reviewStillPending(tree(questions = mapOf("r1" to request)), "r1"))
        assertEquals(false, OverviewPresentation.reviewStillPending(tree(), "r1"))
        assertEquals("a closed turn holds no live request", false, OverviewPresentation.reviewStillPending(tree(approvals = mapOf("r1" to request), active = null), "r1"))
    }

    /** W127-A8: the glossary's units in Portuguese; the English above is the web's. */
    @Test
    fun durationsTakeThePortugueseUnits() {
        I18n.use("pt-BR") {
            assertEquals("<1 min", OverviewFormat.duration(59_999))
            assertEquals("4 min", OverviewFormat.duration(4 * 60_000L))
            assertEquals("2 h 14 min", OverviewFormat.duration((2 * 60 + 14) * 60_000L))
            assertEquals("26 d", OverviewFormat.duration(26 * 86_400_000L))
        }
    }

    /** W127 design finding 7: the tab counts sessions, so it is plural. */
    @Test fun theActiveTabIsPluralInPortuguese() {
        com.tether.app.protocol.i18n.I18n.use(com.tether.app.protocol.i18n.I18n.ENGLISH) { assertEquals("Active", StatusTab.Active.label) }
        com.tether.app.protocol.i18n.I18n.use(com.tether.app.protocol.i18n.I18n.PT_BR) { assertEquals("Ativas", StatusTab.Active.label) }
    }
}
