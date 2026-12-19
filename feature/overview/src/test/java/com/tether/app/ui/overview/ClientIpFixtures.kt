package com.tether.app.ui.overview

import com.tether.app.protocol.model.OverviewConsoleItem
import com.tether.app.protocol.model.OverviewPendingPanel
import com.tether.app.protocol.overview.OverviewClientState

/** L7c: the banner's states (console items, outside-only, a question) over the populated feed. */
object ClientIpFixtures {
    val ask = OverviewConsoleItem(
        id = "client-ip-ask", kind = "client_ip_ask", askKind = "choose", summary = "How do visitors reach Tether?",
    )
    val askConfirm = OverviewConsoleItem(
        id = "client-ip-ask", kind = "client_ip_ask", askKind = "confirm", suggestedSource = "cloudflare",
        summary = "Visitors seem to reach Tether through Cloudflare. Is that right?",
    )
    val warning = OverviewConsoleItem(
        id = "client-ip-warning", kind = "client_ip_warning", source = "nginx", since = OverviewFixtures.NOW - 7 * 60_000L,
        summary = "Your proxy isn't sending the visitor's address, so sign-in limits are shared.",
    )
    val warningOverride = warning.copy(source = "override")

    private val base = OverviewFixtures.populated

    /** The populated feed (one approval) plus [items]. */
    fun withConsole(vararg items: OverviewConsoleItem): OverviewClientState =
        base.copy(data = base.data!!.copy(pending = base.data!!.pending.copy(consoleItems = items.toList())))

    /** Nothing waits on a session; only [items] (the Client IP question or warning). */
    fun consoleOnly(vararg items: OverviewConsoleItem): OverviewClientState =
        OverviewFixtures.clear.let { s -> s.copy(data = s.data!!.copy(pending = OverviewPendingPanel(emptyList(), 0, 0, consoleItems = items.toList()))) }

    /** A filter is on and 2 requests wait outside it: the amber box with only the empty line and the link. */
    val outsideOnly: OverviewClientState =
        OverviewFixtures.clear.let { s -> s.copy(data = s.data!!.copy(pending = OverviewPendingPanel(emptyList(), 0, 2))) }

    /** The same request as a question (no command chip). */
    val question: OverviewClientState =
        base.copy(
            data = base.data!!.copy(
                pending = OverviewPendingPanel(
                    listOf(OverviewFixtures.pending.copy(kind = "question", summary = "Which branch should the release come from?", detail = null)), 1, 0,
                ),
            ),
        )
}
