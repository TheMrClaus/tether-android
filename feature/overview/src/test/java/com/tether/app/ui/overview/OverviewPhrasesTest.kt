package com.tether.app.ui.overview

import org.junit.Assert.assertEquals
import org.junit.Test

/** The English of every counted and composed overview sentence. */
class OverviewPhrasesTest {
    @Test fun `counts line`() {
        assertEquals("0 running", OverviewPhrases.running(0))
        assertEquals("1 running", OverviewPhrases.running(1))
        assertEquals("2 running", OverviewPhrases.running(2))
        assertEquals("1500 running", OverviewPhrases.running(1500))
        assertEquals("0 waiting for you", OverviewPhrases.waiting(0))
        assertEquals("1 waiting for you", OverviewPhrases.waiting(1))
        assertEquals("2 waiting for you", OverviewPhrases.waiting(2))
        assertEquals("1500 waiting for you", OverviewPhrases.waiting(1500))
        assertEquals("0 ready", OverviewPhrases.ready(0))
        assertEquals("1 ready", OverviewPhrases.ready(1))
        assertEquals("2 ready", OverviewPhrases.ready(2))
        assertEquals("1500 ready", OverviewPhrases.ready(1500))
        assertEquals("0 active workspaces", OverviewPhrases.activeWorkspaces(0))
        assertEquals("1 active workspace", OverviewPhrases.activeWorkspaces(1))
        assertEquals("2 active workspaces", OverviewPhrases.activeWorkspaces(2))
        assertEquals("1500 active workspaces", OverviewPhrases.activeWorkspaces(1500))
        assertEquals("0 sessions are ready.", OverviewPhrases.sessionsReady(0))
        assertEquals("1 session is ready.", OverviewPhrases.sessionsReady(1))
        assertEquals("2 sessions are ready.", OverviewPhrases.sessionsReady(2))
        assertEquals("1500 sessions are ready.", OverviewPhrases.sessionsReady(1500))
    }

    @Test fun `requests and runs`() {
        assertEquals("0 new requests need your attention.", OverviewPhrases.newRequests(0))
        assertEquals("1 new request needs your attention.", OverviewPhrases.newRequests(1))
        assertEquals("2 new requests need your attention.", OverviewPhrases.newRequests(2))
        assertEquals("1500 new requests need your attention.", OverviewPhrases.newRequests(1500))
        assertEquals("Needs your attention: 0 requests", OverviewPhrases.needsAttention(0))
        assertEquals("Needs your attention: 1 request", OverviewPhrases.needsAttention(1))
        assertEquals("Needs your attention: 2 requests", OverviewPhrases.needsAttention(2))
        assertEquals("Needs your attention: 1500 requests", OverviewPhrases.needsAttention(1500))
        assertEquals("Pending, 0 requests", OverviewPhrases.panelRequests("Pending", 0))
        assertEquals("Pending, 1 request", OverviewPhrases.panelRequests("Pending", 1))
        assertEquals("Pending, 2 requests", OverviewPhrases.panelRequests("Pending", 2))
        assertEquals("Pending, 1500 requests", OverviewPhrases.panelRequests("Pending", 1500))
        assertEquals("0 more requests — open their sessions from the cards.", OverviewPhrases.moreRequests(0))
        assertEquals("1 more request — open their sessions from the cards.", OverviewPhrases.moreRequests(1))
        assertEquals("2 more requests — open their sessions from the cards.", OverviewPhrases.moreRequests(2))
        assertEquals("1500 more requests — open their sessions from the cards.", OverviewPhrases.moreRequests(1500))
        assertEquals("0 requests waiting outside these filters — show all", OverviewPhrases.outsideRequests(0))
        assertEquals("1 request waiting outside these filters — show all", OverviewPhrases.outsideRequests(1))
        assertEquals("2 requests waiting outside these filters — show all", OverviewPhrases.outsideRequests(2))
        assertEquals("1500 requests waiting outside these filters — show all", OverviewPhrases.outsideRequests(1500))
        assertEquals("0 waiting sessions are in the banner above, ready to review.", OverviewPhrases.waitingInBanner(0))
        assertEquals("1 waiting session is in the banner above, ready to review.", OverviewPhrases.waitingInBanner(1))
        assertEquals("2 waiting sessions are in the banner above, ready to review.", OverviewPhrases.waitingInBanner(2))
        assertEquals("1500 waiting sessions are in the banner above, ready to review.", OverviewPhrases.waitingInBanner(1500))
        assertEquals("0 agent runs in progress", OverviewPhrases.agentRuns(0))
        assertEquals("1 agent run in progress", OverviewPhrases.agentRuns(1))
        assertEquals("2 agent runs in progress", OverviewPhrases.agentRuns(2))
        assertEquals("1500 agent runs in progress", OverviewPhrases.agentRuns(1500))
    }

    @Test fun `spoken durations`() {
        assertEquals("less than a minute", OverviewFormat.describeDuration(0 * 60_000L))
        assertEquals("1 minute", OverviewFormat.describeDuration(1 * 60_000L))
        assertEquals("2 minutes", OverviewFormat.describeDuration(2 * 60_000L))
        assertEquals("1 day", OverviewFormat.describeDuration(1500 * 60_000L))
        assertEquals("1 hour", OverviewFormat.describeDuration(3_600_000L))
        assertEquals("2 hours", OverviewFormat.describeDuration(7_200_000L))
        assertEquals("1 hour 1 minute", OverviewFormat.describeDuration(61 * 60_000L))
        assertEquals("1 hour 2 minutes", OverviewFormat.describeDuration(62 * 60_000L))
        assertEquals("2 hours 1 minute", OverviewFormat.describeDuration(121 * 60_000L))
        assertEquals("2 hours 2 minutes", OverviewFormat.describeDuration(122 * 60_000L))
        assertEquals("1 day", OverviewFormat.describeDuration(86_400_000L))
        assertEquals("2 days", OverviewFormat.describeDuration(2 * 86_400_000L))
        assertEquals("1500 days", OverviewFormat.describeDuration(1500 * 86_400_000L))
    }

    @Test fun `composed sentences`() {
        assertEquals("New approval request from Sync: Run tests", OverviewPhrases.newRequest(true, "Sync", "Run tests"))
        assertEquals("New question from Sync: Which one?", OverviewPhrases.newRequest(false, "Sync", "Which one?"))
        assertEquals("Reconnecting — showing the last update from 14:02. Nothing here is live until the link returns.", OverviewPhrases.reconnecting("14:02"))
        assertEquals("Reconnecting — showing the last update. Nothing here is live until the link returns.", OverviewPhrases.reconnecting(null))
        assertEquals("Waiting for you, waiting 4 minutes", OverviewPhrases.waitSpoken(true, "4 minutes"))
        assertEquals("Question, waiting 4 minutes", OverviewPhrases.waitSpoken(false, "4 minutes"))
        assertEquals("working for 1 hour", OverviewPhrases.durationSpoken("running", "1 hour"))
        assertEquals("waiting for 1 hour", OverviewPhrases.durationSpoken("waiting", "1 hour"))
        assertEquals("in this state for 1 hour", OverviewPhrases.durationSpoken("ready", "1 hour"))
        assertEquals("branch main", OverviewPhrases.branch("main"))
        assertEquals("1–24 of 30 · page 1 of 2", OverviewPhrases.pageLine(1, 24, 30, 1, 2))
    }
}
